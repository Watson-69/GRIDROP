package local.gripdrop.android.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import local.gripdrop.android.gesture.*
import local.gripdrop.android.model.TransferEntity
import local.gripdrop.android.service.TransferForegroundService
import local.gripdrop.android.transfer.TransferManager
import local.gripdrop.android.transport.ConnectionDiagnosticException
import local.gripdrop.android.transport.DiscoveredPeer
import local.gripdrop.android.transport.Discovery
import local.gripdrop.android.transport.HostServer
import local.gripdrop.android.transport.JoinerClient
import local.gripdrop.android.transport.SocketConnection
import local.gripdrop.android.ui.components.GripDropAppLogo
import local.gripdrop.android.ui.components.LiquidGlassPreloader
import local.gripdrop.android.ui.components.PairingQrUtils
import local.gripdrop.android.ui.components.TrayFile
import local.gripdrop.android.ui.screens.*
import local.gripdrop.android.ui.theme.*

enum class AppTab(val label: String, val icon: ImageVector, val inBottomBar: Boolean = true) {
    TRAY("Desk", Icons.Default.Folder, true),
    HOST("Host", Icons.Default.Lan, true),
    JOIN("Join", Icons.Default.GroupAdd, true),
    TRANSFER("Transfer", Icons.Default.SwapHoriz, true),
    HISTORY("History", Icons.Default.History, true),
    SETTINGS("Settings", Icons.Default.Settings, false)
}

class MainActivity : ComponentActivity() {

    private lateinit var transferManager: TransferManager
    private var discovery: Discovery? = null
    private var hostServer: HostServer? = null
    private var joinerClient: JoinerClient? = null
    private var cameraPipeline: CameraGesturePipeline? = null
    private var pendingCameraStart: (() -> Unit)? = null
    private var pendingCameraDenied: (() -> Unit)? = null
    private var hasPromptedCameraThisSession = false

    private val prefs by lazy { getSharedPreferences("gripdrop_prefs", MODE_PRIVATE) }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingCameraStart?.invoke()
        } else {
            pendingCameraDenied?.invoke()
            Toast.makeText(this, "Camera permission denied; buttons & replay remain active", Toast.LENGTH_SHORT).show()
        }
        pendingCameraStart = null
        pendingCameraDenied = null
    }

    // Tray files state
    private val trayFiles = mutableStateListOf<TrayFile>()

    // SAF multi-file picker
    private val openDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        uris.forEach { uri -> addFileToTray(uri) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        transferManager = TransferManager(this)

        // Start UDP / mDNS discovery with persisted device name
        val savedDeviceName = prefs.getString("device_name", null)
            ?.takeIf { it.isNotBlank() }
            ?: "Android-${android.os.Build.MODEL}"
        val disc = Discovery(this, savedDeviceName)
        discovery = disc
        disc.start(lifecycleScope)

        setContent {
            val savedThemeName = prefs.getString("theme_preset", GripDropThemePreset.GRAPHITE.name)
            var themePreset by remember {
                mutableStateOf(
                    GripDropThemePreset.values().firstOrNull { it.name == savedThemeName }
                        ?: GripDropThemePreset.GRAPHITE
                )
            }
            GripDropTheme(themePreset = themePreset) {
                MainAppRoot(
                    themePreset = themePreset,
                    onThemePresetChange = { preset ->
                        themePreset = preset
                        prefs.edit().putString("theme_preset", preset.name).apply()
                    }
                )
            }
        }
    }

    private fun addFileToTray(uri: Uri) {
        try {
            var fileName = "file_${System.currentTimeMillis()}"
            var fileSize = 0L
            val mime = contentResolver.getType(uri) ?: "application/octet-stream"

            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex != -1) fileName = cursor.getString(nameIndex) ?: fileName
                    if (sizeIndex != -1) fileSize = cursor.getLong(sizeIndex)
                }
            }

            trayFiles.add(
                TrayFile(
                    id = uri.toString(),
                    name = fileName,
                    sizeBytes = fileSize,
                    mime = mime,
                    uriString = uri.toString()
                )
            )
            Toast.makeText(this, "Added $fileName to GripDrop Tray", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Failed to load file: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    @Composable
    private fun MainAppRoot(
        themePreset: GripDropThemePreset,
        onThemePresetChange: (GripDropThemePreset) -> Unit
    ) {
        val tokens = LocalGripDropTokens.current
        var showPreloader by remember { mutableStateOf(true) }
        var currentTab by remember { mutableStateOf(AppTab.TRAY) }

        // Host Mode State
        var isHosting by remember { mutableStateOf(false) }
        var hostCode by remember { mutableStateOf("") }
        var isHostPaired by remember { mutableStateOf(false) }
        var hostStatusText by remember { mutableStateOf("") }
        var allowWifiDirectHost by remember { mutableStateOf(true) }
        var incomingPairingPeer by remember { mutableStateOf<Pair<String, String>?>(null) }
        var hostPairingDecision by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }

        // Joiner Mode State
        val discoveredPeers = remember { mutableStateListOf<DiscoveredPeer>() }
        var selectedIp by remember { mutableStateOf("") }
        var isJoinerConnecting by remember { mutableStateOf(false) }
        var isJoinerPaired by remember { mutableStateOf(false) }
        var joinerStatusText by remember { mutableStateOf("") }
        var preferWifiJoinMode by remember { mutableStateOf(true) }
        var joinerConnectionError by remember { mutableStateOf<ConnectionErrorUi?>(null) }
        var confirmHostData by remember { mutableStateOf<Pair<String, String>?>(null) }
        var joinerDecisionContinuation by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }

        // Transfer State
        var isTransferActive by remember { mutableStateOf(false) }
        var transferFileName by remember { mutableStateOf("") }
        var transferDirection by remember { mutableStateOf("Sending") }
        var transferPercent by remember { mutableDoubleStateOf(0.0) }
        var transferBytesDone by remember { mutableLongStateOf(0L) }
        var transferBytesTotal by remember { mutableLongStateOf(0L) }
        var transferBytesPerSec by remember { mutableLongStateOf(0L) }
        var isTransferPaused by remember { mutableStateOf(false) }
        var activeErrorCode by remember { mutableStateOf<String?>(null) }
        var activeErrorDetail by remember { mutableStateOf<String?>(null) }
        var lastCompletedTransfer by remember { mutableStateOf<local.gripdrop.android.model.TransferEntity?>(null) }

        // Settings State (persisted across launches & reboots)
        var gestureEnabled by remember { mutableStateOf(prefs.getBoolean("gesture_enabled", false)) }
        var deviceName by remember {
            mutableStateOf(
                prefs.getString("device_name", null)?.takeIf { it.isNotBlank() }
                    ?: "Android-${android.os.Build.MODEL}"
            )
        }

        // Gesture Engine State (Phase 6 + Cross-Device Fist Drop)
        val gestureMachine = remember { GestureStateMachine() }
        val crossCatchTracker = remember { CrossDeviceCatchTracker() }
        val crossHoldTracker = remember { CrossDeviceHoldTracker() }
        var gestureState by remember { mutableStateOf(GestureState.IDLE) }
        var gesturePose by remember { mutableStateOf(RecognizedPose.NO_HAND) }
        var catchPhase by remember { mutableStateOf(CatchPhase.INACTIVE) }
        var remoteGrabOffer by remember { mutableStateOf<RemoteGrabOffer?>(null) }
        var heldFileForCrossDrop by remember { mutableStateOf<TrayFile?>(null) }
        var heldExpiresAtMs by remember { mutableLongStateOf(0L) }
        var awaitingCatchJob by remember { mutableStateOf<Job?>(null) }
        var prevTransitionCount by remember { mutableIntStateOf(0) }
        var prevMisTriggerCount by remember { mutableIntStateOf(0) }
        var lastDispatchedGestureState by remember { mutableStateOf(GestureState.IDLE) }
        var lastCrossFrameTs by remember { mutableLongStateOf(-1L) }
        var smoothedAnchor by remember { mutableStateOf(LandmarkPoint(0.5f, 0.7f, 0f)) }
        var gestureTransitions by remember { mutableStateOf<List<TransitionLog>>(emptyList()) }
        var gestureMisTriggers by remember { mutableStateOf<List<MisTriggerLog>>(emptyList()) }
        var gesturePipelineNotice by remember { mutableStateOf<String?>(null) }

        // History Data
        val allTransfers by transferManager.allTransfers.collectAsState(initial = emptyList())
        val completedTransfersCount by remember {
            derivedStateOf { allTransfers.count { it.status.equals("done", ignoreCase = true) } }
        }

        // Active Connection Reference
        var activeConn by remember { mutableStateOf<SocketConnection?>(null) }
        var pairedPeerName by remember { mutableStateOf<String?>(null) }

        // Tray State
        var isTrayOpen by remember { mutableStateOf(true) }
        var selectedTrayFile by remember { mutableStateOf<TrayFile?>(null) }

        // Listen for discovery peers, keep hosting/keyTag metadata fresh, and auto-target host
        LaunchedEffect(Unit) {
            discovery?.peers?.collect { peer ->
                val idx = discoveredPeers.indexOfFirst { it.fingerprint == peer.fingerprint }
                if (idx >= 0) {
                    if (discoveredPeers[idx] != peer) {
                        discoveredPeers[idx] = peer
                    }
                } else {
                    discoveredPeers.add(peer)
                }
                if (selectedIp.isBlank() && (peer.isHosting || discoveredPeers.size == 1)) {
                    selectedIp = peer.ip
                }
            }
        }

        // Keep Scaffold composed beneath preloader for zero post-intro frame hitch

        fun triggerSendFile(file: TrayFile, conn: SocketConnection, fromGrabDrop: Boolean = false) {
            if (!isTransferActive) {
                val hadPendingHold = heldFileForCrossDrop != null || !crossHoldTracker.heldFileName.isNullOrBlank()
                crossHoldTracker.clear()
                heldFileForCrossDrop = null
                heldExpiresAtMs = 0L
                if (hadPendingHold && !fromGrabDrop && conn.isConnected) {
                    lifecycleScope.launch(Dispatchers.IO) {
                        try { conn.sendGrabCancel() } catch (_: Exception) {}
                    }
                }
                currentTab = AppTab.TRANSFER
                isTransferActive = true
                lastCompletedTransfer = null
                activeErrorCode = null
                activeErrorDetail = null
                transferFileName = file.name
                transferDirection = "Sending"
                transferPercent = 0.0
                transferBytesDone = 0L
                transferBytesTotal = file.sizeBytes
                transferBytesPerSec = 0L

                try { TransferForegroundService.startService(this@MainActivity, "Sending ${file.name}") } catch (_: Exception) {}

                lifecycleScope.launch(Dispatchers.IO) {
                    val startedAtMs = System.currentTimeMillis()
                    var lastProgressUiMs = 0L
                    try {
                        val completed = transferManager.sendFile(
                            connection = conn,
                            uri = Uri.parse(file.uriString),
                            peerName = pairedPeerName ?: "Peer",
                            onProgress = { pct ->
                                val now = System.currentTimeMillis()
                                if (pct < 100.0 && (now - lastProgressUiMs) < 80L) return@sendFile
                                lastProgressUiMs = now
                                val done = (file.sizeBytes * (pct / 100.0)).toLong()
                                val elapsedSec = ((now - startedAtMs) / 1000.0).coerceAtLeast(0.05)
                                val speed = (done / elapsedSec).toLong()
                                runOnUiThread {
                                    transferPercent = pct
                                    transferBytesDone = done
                                    transferBytesPerSec = speed
                                    if (pct >= 100.0) isTransferActive = false
                                }
                            }
                        )
                        val doneTs = cameraPipeline?.lastProcessedFrame?.timestampMs ?: android.os.SystemClock.uptimeMillis()
                        gestureMachine.onTransferComplete(doneTs)
                        withContext(Dispatchers.Main) {
                            lastCompletedTransfer = completed
                            isTransferActive = false
                            transferPercent = 100.0
                            transferBytesDone = completed.size
                            transferBytesTotal = completed.size
                            gestureState = gestureMachine.state
                            lastDispatchedGestureState = gestureMachine.state
                            gesturePose = gestureMachine.currentPose
                        }
                    } catch (e: Exception) {
                        gestureMachine.onTransferAborted()
                        withContext(Dispatchers.Main) {
                            isTransferActive = false
                            gestureState = gestureMachine.state
                            lastDispatchedGestureState = gestureMachine.state
                            prevTransitionCount = gestureMachine.getTransitions().size
                            activeErrorCode = "TRANSFER_ERROR"
                            activeErrorDetail = "${e.javaClass.simpleName}: ${e.message ?: "Stream interrupted"}"
                        }
                    } finally {
                        withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
                            isTransferActive = false
                        }
                        try { TransferForegroundService.stopService(this@MainActivity) } catch (_: Exception) {}
                    }
                }
            }
        }

        val triggerRemoteCatchDrop: (RemoteGrabOffer?, SocketConnection?) -> Unit = { offer, conn ->
            crossCatchTracker.clear()
            remoteGrabOffer = null
            catchPhase = CatchPhase.INACTIVE
            if (conn != null && conn.isConnected) {
                isTransferActive = true
                lastCompletedTransfer = null
                activeErrorCode = null
                activeErrorDetail = null
                transferDirection = "Receiving"
                transferFileName = offer?.fileName ?: "Incoming File"
                transferBytesTotal = offer?.fileSize ?: 0L
                transferBytesDone = 0L
                transferPercent = 0.0
                transferBytesPerSec = 0L
                currentTab = AppTab.TRANSFER
                awaitingCatchJob?.cancel()
                awaitingCatchJob = lifecycleScope.launch {
                    delay(6000L)
                    if (isTransferActive && transferDirection == "Receiving" && transferBytesDone == 0L && transferPercent == 0.0) {
                        isTransferActive = false
                        crossCatchTracker.clear(resetSuppression = true)
                        gesturePipelineNotice = "Sender did not start transfer — re-grab the file in fist on sender"
                        activeErrorCode = "CATCH_TIMEOUT"
                        activeErrorDetail = "No file offer arrived after fist release. Make a fist on sender Desk and retry."
                    }
                }
                lifecycleScope.launch(Dispatchers.IO) {
                    try { conn.sendGrabDrop() } catch (_: Exception) {}
                }
            }
        }

        val attachGrabControl: (SocketConnection) -> Unit = { conn ->
            conn.onGrabControl = { type, fileName, fileSize ->
                runOnUiThread {
                    val now = System.currentTimeMillis()
                    when (type) {
                        "grab_hold" -> {
                            // Suppress overlapping sender hold on receiver while catching
                            crossHoldTracker.clear()
                            heldFileForCrossDrop = null
                            heldExpiresAtMs = 0L
                            crossCatchTracker.onRemoteGrabHold(fileName, fileSize, now)
                            remoteGrabOffer = crossCatchTracker.activeOffer
                            catchPhase = crossCatchTracker.phase
                        }
                        "grab_cancel" -> {
                            crossCatchTracker.clear(resetSuppression = true)
                            remoteGrabOffer = null
                            catchPhase = CatchPhase.INACTIVE
                        }
                        "grab_declined" -> {
                            awaitingCatchJob?.cancel()
                            awaitingCatchJob = null
                            crossCatchTracker.clear(resetSuppression = true)
                            remoteGrabOffer = null
                            catchPhase = CatchPhase.INACTIVE
                            if (isTransferActive && transferDirection == "Receiving" && transferBytesDone == 0L) {
                                isTransferActive = false
                                gesturePipelineNotice = fileName.ifBlank { "Sender has no staged file to transfer" }
                                activeErrorCode = "NO_STAGED_FILE"
                                activeErrorDetail = fileName.ifBlank { "Add/select a file on the sender Desk before making a fist." }
                            }
                        }
                        "grab_drop" -> {
                            val hadHeld = crossHoldTracker.consumeHeld(now)
                            val validHeld = heldFileForCrossDrop?.takeIf { hadHeld || now <= heldExpiresAtMs }
                            val fileToSend = validHeld ?: selectedTrayFile ?: trayFiles.firstOrNull()
                            if (fileToSend != null && !isTransferActive) {
                                crossHoldTracker.clear()
                                heldFileForCrossDrop = null
                                heldExpiresAtMs = 0L
                                selectedTrayFile = fileToSend
                                gestureMachine.reset()
                                prevTransitionCount = 0
                                prevMisTriggerCount = 0
                                gestureState = GestureState.SENDING
                                lastDispatchedGestureState = GestureState.SENDING
                                gesturePipelineNotice = null
                                triggerSendFile(fileToSend, conn, fromGrabDrop = true)
                            } else {
                                val reason = if (isTransferActive) "Sender is busy with another transfer" else "No file staged on sender Desk"
                                lifecycleScope.launch(Dispatchers.IO) {
                                    try { conn.sendGrabDeclined(reason) } catch (_: Exception) {}
                                }
                            }
                        }
                    }
                }
            }
        }

        val startGesturePipelineNow: () -> Unit = {
            if (cameraPipeline == null) {
                gesturePipelineNotice = null
                val pipe = CameraGesturePipeline(
                    context = this@MainActivity,
                    stateMachine = gestureMachine,
                    onStateUpdated = { newState, anchor, pose ->
                        val hasPendingCrossState = remoteGrabOffer != null ||
                            heldFileForCrossDrop != null ||
                            crossHoldTracker.heldFileName != null ||
                            pose != RecognizedPose.NO_HAND ||
                            gesturePose != RecognizedPose.NO_HAND ||
                            newState != gestureState ||
                            gestureMachine.transitionCount != prevTransitionCount ||
                            gestureMachine.misTriggerCount != prevMisTriggerCount
                        if (!hasPendingCrossState) return@CameraGesturePipeline

                        runOnUiThread {
                            val nowMs = System.currentTimeMillis()
                            val rawFrame = cameraPipeline?.lastProcessedFrame
                            val isFreshCrossFrame = rawFrame == null || rawFrame.timestampMs != lastCrossFrameTs
                            if (rawFrame != null && isFreshCrossFrame) {
                                lastCrossFrameTs = rawFrame.timestampMs
                            }

                            val currentOffer = remoteGrabOffer
                            if (currentOffer != null && isFreshCrossFrame) {
                                val nextCatch = if (rawFrame != null) {
                                    crossCatchTracker.processFrame(rawFrame, isMirroredSelfie = true, nowMs = nowMs)
                                } else {
                                    crossCatchTracker.processPose(pose, nowMs)
                                }
                                if (catchPhase != nextCatch) catchPhase = nextCatch
                                remoteGrabOffer = crossCatchTracker.activeOffer
                                if (nextCatch == CatchPhase.TRIGGERED) {
                                    window?.decorView?.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
                                    triggerRemoteCatchDrop(currentOffer, activeConn)
                                }
                            }

                            if (gestureState != newState) gestureState = newState
                            if (gesturePose != pose) gesturePose = pose
                            if (currentTab == AppTab.TRAY && (newState == GestureState.HOLDING || newState == GestureState.ARMED)) {
                                if (kotlin.math.abs(anchor.x - smoothedAnchor.x) > 0.025f ||
                                    kotlin.math.abs(anchor.y - smoothedAnchor.y) > 0.025f
                                ) {
                                    smoothedAnchor = anchor
                                }
                            }

                            val trCount = gestureMachine.transitionCount
                            val misCount = gestureMachine.misTriggerCount
                            if (misCount != prevMisTriggerCount) {
                                prevMisTriggerCount = misCount
                                gestureMisTriggers = gestureMachine.getMisTriggers()
                            }

                            if (newState == GestureState.TRAY_OPEN) {
                                if (!isTrayOpen) isTrayOpen = true
                                if (selectedTrayFile == null && trayFiles.isNotEmpty()) {
                                    selectedTrayFile = trayFiles.first()
                                }
                            }
                            if (newState == GestureState.HOLDING && selectedTrayFile == null && trayFiles.isNotEmpty()) {
                                selectedTrayFile = trayFiles.first()
                            }

                            // Clear stale UI hold state when 30s TTL expires
                            if (heldFileForCrossDrop != null && !crossHoldTracker.isHeldActive(nowMs)) {
                                heldFileForCrossDrop = null
                                heldExpiresAtMs = 0L
                            }

                            // Sender-side quick fist lock (suppressed on receiver during & 2.5s after catch)
                            val conn = activeConn
                            val stagedForGrab = selectedTrayFile ?: trayFiles.firstOrNull()
                            val canSenderGrab = !isTransferActive &&
                                conn != null &&
                                conn.isConnected &&
                                !crossCatchTracker.isCatchSuppressionActive(nowMs)

                            if (isFreshCrossFrame && canSenderGrab && stagedForGrab != null &&
                                (if (rawFrame != null) {
                                    crossHoldTracker.processFrame(rawFrame, stagedForGrab.name, stagedForGrab.sizeBytes, true, nowMs, isMirroredSelfie = true)
                                } else {
                                    crossHoldTracker.processPose(pose, stagedForGrab.name, stagedForGrab.sizeBytes, true, nowMs)
                                })
                            ) {
                                selectedTrayFile = stagedForGrab
                                heldFileForCrossDrop = stagedForGrab
                                heldExpiresAtMs = nowMs + CrossDeviceHoldTracker.HOLD_TTL_MS
                                window?.decorView?.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                                lifecycleScope.launch(Dispatchers.IO) {
                                    try { conn!!.sendGrabHold(stagedForGrab.name, stagedForGrab.sizeBytes) } catch (_: Exception) {}
                                }
                            }

                            if (trCount > prevTransitionCount) {
                                val updatedTransitions = gestureMachine.getTransitions()
                                gestureTransitions = updatedTransitions
                                val lastTr = updatedTransitions.last()
                                prevTransitionCount = trCount
                                if (lastTr.to == GestureState.HOLDING && canSenderGrab && stagedForGrab != null && heldFileForCrossDrop == null) {
                                    selectedTrayFile = stagedForGrab
                                    crossHoldTracker.lock(stagedForGrab.name, stagedForGrab.sizeBytes, nowMs)
                                    heldFileForCrossDrop = stagedForGrab
                                    heldExpiresAtMs = nowMs + CrossDeviceHoldTracker.HOLD_TTL_MS
                                    window?.decorView?.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                                    lifecycleScope.launch(Dispatchers.IO) {
                                        try { conn!!.sendGrabHold(stagedForGrab.name, stagedForGrab.sizeBytes) } catch (_: Exception) {}
                                    }
                                } else if ((lastTr.to == GestureState.SENDING || (lastTr.from == GestureState.HOLDING && lastTr.to == GestureState.IDLE)) && heldFileForCrossDrop != null) {
                                    crossHoldTracker.clear()
                                    heldFileForCrossDrop = null
                                    heldExpiresAtMs = 0L
                                    if (conn != null && conn.isConnected) {
                                        lifecycleScope.launch(Dispatchers.IO) {
                                            try { conn.sendGrabCancel() } catch (_: Exception) {}
                                        }
                                    }
                                }
                            } else if (trCount == 0 && prevTransitionCount > 0) {
                                prevTransitionCount = 0
                                gestureTransitions = emptyList()
                            }

                            if (newState == GestureState.SENDING && lastDispatchedGestureState != GestureState.SENDING) {
                                lastDispatchedGestureState = GestureState.SENDING
                                val file = selectedTrayFile ?: trayFiles.firstOrNull()
                                when {
                                    file == null -> gesturePipelineNotice = "Add a file on Desk first before gesture drop"
                                    conn == null -> gesturePipelineNotice = "Pair with a peer in Host or Join tab first"
                                    else -> {
                                        selectedTrayFile = file
                                        gesturePipelineNotice = null
                                        triggerSendFile(file, conn)
                                    }
                                }
                            } else if (newState != GestureState.SENDING) {
                                lastDispatchedGestureState = newState
                            }
                        }
                    },
                    onPipelineError = { msg ->
                        runOnUiThread { gesturePipelineNotice = msg }
                    }
                )
                cameraPipeline = pipe
                pipe.start(this@MainActivity)
            }
        }

        val ensureCameraAndStartPipeline: (Boolean) -> Unit = { promptIfMissing ->
            if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                startGesturePipelineNow()
            } else if (promptIfMissing && !hasPromptedCameraThisSession) {
                hasPromptedCameraThisSession = true
                pendingCameraStart = startGesturePipelineNow
                pendingCameraDenied = {
                    gesturePipelineNotice = "Camera permission required for selfie gestures — grant access in Settings."
                }
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            } else {
                gesturePipelineNotice = "Camera permission missing — grant CAMERA access or use manual controls."
            }
        }

        DisposableEffect(gestureEnabled, showPreloader) {
            val lifecycle = this@MainActivity.lifecycle
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        if (gestureEnabled && !showPreloader) {
                            ensureCameraAndStartPipeline(true)
                        }
                    }
                    Lifecycle.Event.ON_PAUSE -> {
                        cameraPipeline?.stop()
                        cameraPipeline = null
                        gesturePose = RecognizedPose.NO_HAND
                    }
                    else -> {}
                }
            }
            lifecycle.addObserver(observer)
            if (gestureEnabled && !showPreloader && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                ensureCameraAndStartPipeline(true)
            } else if (!gestureEnabled) {
                cameraPipeline?.stop()
                cameraPipeline = null
                gesturePose = RecognizedPose.NO_HAND
            }
            onDispose {
                lifecycle.removeObserver(observer)
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = tokens.bg,
            topBar = {
                Surface(
                    color = tokens.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clickable { currentTab = AppTab.TRAY }
                                    .padding(vertical = 4.dp)
                            ) {
                                GripDropAppLogo(modifier = Modifier.size(28.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "GRIPDROP®",
                                    color = tokens.fg,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.4).sp
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (gestureEnabled) {
                                    val handActive = gesturePose != RecognizedPose.NO_HAND
                                    val badgeColor = when {
                                        gestureState == GestureState.SENDING || gestureState == GestureState.DONE -> tokens.success
                                        gestureState == GestureState.ARMED || gestureState == GestureState.HOLDING -> tokens.accent
                                        handActive -> tokens.accent
                                        else -> tokens.fgTertiary
                                    }
                                    val badgeLabel = when {
                                        gestureState == GestureState.ARMED -> "ARMED"
                                        gestureState == GestureState.HOLDING -> "HOLD"
                                        gestureState == GestureState.SENDING -> "DROP"
                                        gesturePose == RecognizedPose.OPEN_PALM -> "PALM"
                                        gesturePose == RecognizedPose.FIST -> "FIST"
                                        handActive -> "HAND"
                                        else -> "CAM"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(100.dp),
                                        color = tokens.surfaceElevated,
                                        border = BorderStroke(
                                            1.dp,
                                            if (handActive || gestureState != GestureState.IDLE) badgeColor.copy(alpha = 0.65f) else tokens.border
                                        ),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(100.dp))
                                            .clickable { currentTab = AppTab.TRAY }
                                            .semantics { contentDescription = "Selfie gesture tracking status $badgeLabel" }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(badgeColor)
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = badgeLabel,
                                                color = if (handActive) tokens.fg else tokens.fgSecondary,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                }

                                // Unified 4-Theme Dot Capsule (Graphite / Mist / Sandstone / Sage)
                                Surface(
                                    shape = RoundedCornerShape(100.dp),
                                    color = tokens.surfaceElevated,
                                    border = BorderStroke(1.dp, tokens.border)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        GripDropThemePreset.values().forEach { preset ->
                                            val active = themePreset == preset
                                            Box(
                                                modifier = Modifier
                                                    .size(26.dp)
                                                    .clip(CircleShape)
                                                    .clickable { onThemePresetChange(preset) }
                                                    .semantics { contentDescription = "Switch to ${preset.displayName} theme" },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(if (active) 15.dp else 10.dp)
                                                        .clip(CircleShape)
                                                        .background(preset.dotColor)
                                                        .border(
                                                            BorderStroke(
                                                                if (active) 2.dp else 1.dp,
                                                                if (active) tokens.fg else tokens.border
                                                            ),
                                                            CircleShape
                                                        )
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(4.dp))

                                IconButton(
                                    onClick = { showPreloader = true },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .semantics { contentDescription = "Replay intro animation" }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Replay,
                                        contentDescription = null,
                                        tint = tokens.fgSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { currentTab = AppTab.SETTINGS },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .semantics { contentDescription = "Open settings and diagnostics" }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Settings,
                                        contentDescription = null,
                                        tint = if (currentTab == AppTab.SETTINGS) tokens.accent else tokens.fgSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = tokens.border, thickness = 1.dp)
                    }
                }
            },
            bottomBar = {
                Column {
                    HorizontalDivider(color = tokens.border, thickness = 1.dp)
                    NavigationBar(
                        containerColor = tokens.surface,
                        contentColor = tokens.fg
                    ) {
                        AppTab.values().filter { it.inBottomBar }.forEach { tab ->
                            val isSelected = currentTab == tab
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = { currentTab = tab },
                                icon = {
                                    if (tab == AppTab.TRANSFER && isTransferActive && activeErrorCode == null) {
                                        BadgedBox(
                                            badge = {
                                                if (transferPercent >= 1.0) {
                                                    Badge(
                                                        containerColor = tokens.accent,
                                                        contentColor = tokens.onAccent
                                                    ) {
                                                        Text("${transferPercent.toInt()}%", fontSize = 9.sp)
                                                    }
                                                } else {
                                                    Badge(containerColor = tokens.accent)
                                                }
                                            }
                                        ) {
                                            Icon(tab.icon, contentDescription = null)
                                        }
                                    } else {
                                        Icon(tab.icon, contentDescription = null)
                                    }
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        fontSize = 11.sp
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = tokens.accent,
                                    selectedTextColor = tokens.fg,
                                    indicatorColor = tokens.surfaceElevated,
                                    unselectedIconColor = tokens.fgSecondary,
                                    unselectedTextColor = tokens.fgTertiary
                                ),
                                modifier = Modifier.semantics {
                                    contentDescription = "Navigate to ${tab.label} screen"
                                }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            val saveableStateHolder = rememberSaveableStateHolder()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(tokens.bg)
            ) {
                val activeOffer = remoteGrabOffer
                val localHeld = heldFileForCrossDrop?.takeIf { System.currentTimeMillis() <= heldExpiresAtMs }
                if (activeOffer != null) {
                    val locked = catchPhase == CatchPhase.FIST_DETECTED
                    Surface(
                        color = tokens.surfaceElevated,
                        border = BorderStroke(1.dp, if (locked) tokens.accent else tokens.border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (locked) "FIST LOCKED • OPEN PALM TO CATCH" else "PEER HOLDING ${activeOffer.fileName}",
                                    color = if (locked) tokens.accent else tokens.fg,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (locked) "Release your fist now to start encrypted transfer" else "Hold FIST to selfie cam, then open palm to drop",
                                    color = tokens.fgSecondary,
                                    fontSize = 10.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            TextButton(
                                onClick = {
                                    triggerRemoteCatchDrop(activeOffer, activeConn)
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("Catch", color = tokens.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            TextButton(
                                onClick = {
                                    crossCatchTracker.clear(resetSuppression = true)
                                    remoteGrabOffer = null
                                    catchPhase = CatchPhase.INACTIVE
                                },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text("✕", color = tokens.fgTertiary, fontSize = 12.sp)
                            }
                        }
                    }
                } else if (localHeld != null) {
                    Surface(
                        color = tokens.surfaceElevated,
                        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "IN FIST: ${localHeld.name}",
                                    color = tokens.accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Carry fist to peer's camera & open palm to drop",
                                    color = tokens.fgSecondary,
                                    fontSize = 10.5.sp
                                )
                            }
                            TextButton(
                                onClick = {
                                    crossHoldTracker.clear()
                                    heldFileForCrossDrop = null
                                    heldExpiresAtMs = 0L
                                    val conn = activeConn
                                    if (conn != null && conn.isConnected) {
                                        lifecycleScope.launch(Dispatchers.IO) {
                                            try { conn.sendGrabCancel() } catch (_: Exception) {}
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text("Cancel", color = tokens.fgTertiary, fontSize = 11.sp)
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    saveableStateHolder.SaveableStateProvider(currentTab) {
                        when (currentTab) {
                    AppTab.TRAY -> {
                        TrayScreen(
                            files = trayFiles,
                            selectedFile = selectedTrayFile,
                            isTrayOpen = isTrayOpen,
                            onToggleTray = { isTrayOpen = !isTrayOpen },
                            onAddFile = { openDocumentLauncher.launch(arrayOf("*/*")) },
                            onSelectFile = { picked ->
                                if (heldFileForCrossDrop != null && heldFileForCrossDrop?.id != picked.id) {
                                    crossHoldTracker.clear()
                                    heldFileForCrossDrop = null
                                    heldExpiresAtMs = 0L
                                    val c = activeConn
                                    if (c != null && c.isConnected) {
                                        lifecycleScope.launch(Dispatchers.IO) {
                                            try { c.sendGrabCancel() } catch (_: Exception) {}
                                        }
                                    }
                                }
                                selectedTrayFile = picked
                            },
                            onRemoveFile = { fileToRemove ->
                                val idx = trayFiles.indexOfFirst { it.id == fileToRemove.id }
                                if (idx >= 0) {
                                    trayFiles.removeAt(idx)
                                    if (heldFileForCrossDrop?.id == fileToRemove.id) {
                                        crossHoldTracker.clear()
                                        heldFileForCrossDrop = null
                                        heldExpiresAtMs = 0L
                                        val c = activeConn
                                        if (c != null && c.isConnected) {
                                            lifecycleScope.launch(Dispatchers.IO) {
                                                try { c.sendGrabCancel() } catch (_: Exception) {}
                                            }
                                        }
                                    }
                                    if (selectedTrayFile?.id == fileToRemove.id) {
                                        selectedTrayFile = trayFiles.getOrNull(idx.coerceAtMost(trayFiles.lastIndex))
                                    }
                                }
                            },
                            onOpenFile = { fileToOpen ->
                                try {
                                    val uri = Uri.parse(fileToOpen.uriString)
                                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(uri, fileToOpen.mime.ifBlank { "*/*" })
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    startActivity(Intent.createChooser(viewIntent, "Open ${fileToOpen.name}"))
                                } catch (_: Exception) {
                                    Toast.makeText(this@MainActivity, "No app available to open ${fileToOpen.name}", Toast.LENGTH_SHORT).show()
                                }
                            },
                            isPairedWithPeer = activeConn != null,
                            pairedPeerName = pairedPeerName,
                            onSendSelectedFile = {
                                val file = selectedTrayFile
                                val conn = activeConn
                                if (file != null && conn != null) {
                                    triggerSendFile(file, conn)
                                }
                            },
                            gestureEnabled = gestureEnabled,
                            gestureState = gestureState,
                            gesturePose = gesturePose,
                            smoothedAnchor = smoothedAnchor,
                            gestureTransitions = gestureTransitions,
                            gestureMisTriggers = gestureMisTriggers,
                            gesturePipelineNotice = gesturePipelineNotice,
                            onReplay30sLog = {
                                lifecycleScope.launch(Dispatchers.Default) {
                                    try {
                                        val raw = assets.open("gesture_log_30s.json").bufferedReader().use { it.readText() }
                                        val log = GestureLogReplay.parse(raw)
                                        gestureMachine.reset()
                                        GestureLogReplay.replay(log, gestureMachine)
                                        withContext(Dispatchers.Main) {
                                            gestureState = gestureMachine.state
                                            smoothedAnchor = gestureMachine.smoothedAnchor
                                            gestureTransitions = gestureMachine.getTransitions()
                                            gestureMisTriggers = gestureMachine.getMisTriggers()
                                            gesturePipelineNotice = "Replayed ${log.frames.size} frames (${log.durationMs / 1000}s)"
                                        }
                                    } catch (e: Exception) {
                                        withContext(Dispatchers.Main) {
                                            gesturePipelineNotice = "Replay error: ${e.message}"
                                        }
                                    }
                                }
                            },
                            completedTransfersCount = completedTransfersCount,
                            onThemePresetChange = onThemePresetChange,
                            onReplayPreloader = { showPreloader = true },
                            onOpenKeyPairing = {
                                preferWifiJoinMode = false
                                currentTab = AppTab.JOIN
                            },
                            onOpenWifiPairing = {
                                preferWifiJoinMode = true
                                currentTab = AppTab.JOIN
                            },
                            isConnecting = isJoinerConnecting,
                            isTransferring = isTransferActive,
                            transferProgress = (transferPercent / 100.0).toFloat(),
                            transferFileName = transferFileName.takeIf { it.isNotBlank() },
                            lastCompletedFileName = lastCompletedTransfer?.name,
                            errorMessage = activeErrorDetail
                        )
                    }

                    AppTab.HOST -> {
                        HostScreen(
                            isHosting = isHosting,
                            hostCode = hostCode,
                            hostPort = hostServer?.port ?: 52821,
                            isPaired = isHostPaired,
                            statusText = hostStatusText,
                            incomingPairingPeer = incomingPairingPeer,
                            onStartHost = {
                                val host = HostServer(name = deviceName, allowWifiDirect = allowWifiDirectHost)
                                hostServer = host
                                isHosting = true
                                hostCode = host.code
                                discovery?.setHostingState(true, host.code, allowWifiDirectHost)
                                hostStatusText = "Hosting on port ${host.port}. Share QR code or use Common Wi-Fi."

                                host.onIncomingPairingRequest = { devId, name, onDecision ->
                                    incomingPairingPeer = Pair(devId, name)
                                    hostPairingDecision = onDecision
                                }

                                host.onPairedCallback = { conn ->
                                    discovery?.setHostingState(false)
                                    conn.startSessionDemux(lifecycleScope)
                                    attachGrabControl(conn)
                                    activeConn = conn
                                    isHostPaired = true
                                    pairedPeerName = "Joined Peer"
                                    hostStatusText = "Paired with peer! Ready to send or receive."
                                    currentTab = AppTab.TRAY

                                    // Background incoming-file listener via demuxed receiver channel
                                    lifecycleScope.launch(Dispatchers.IO) {
                                        try {
                                            while (conn.isConnected) {
                                                var offeredSize = 0L
                                                var startedAtMs = System.currentTimeMillis()
                                                var lastRecvProgressUiMs = 0L
                                                val completed = transferManager.receiveFile(
                                                    connection = conn,
                                                    peerName = pairedPeerName ?: "Peer",
                                                    onOffer = { fileName, fileSize ->
                                                        offeredSize = fileSize
                                                        startedAtMs = System.currentTimeMillis()
                                                        lastRecvProgressUiMs = 0L
                                                        try { TransferForegroundService.startService(this@MainActivity, "Receiving $fileName") } catch (_: Exception) {}
                                                        runOnUiThread {
                                                            awaitingCatchJob?.cancel()
                                                            awaitingCatchJob = null
                                                            crossCatchTracker.clear(resetSuppression = true)
                                                            remoteGrabOffer = null
                                                            catchPhase = CatchPhase.INACTIVE
                                                            crossHoldTracker.clear()
                                                            heldFileForCrossDrop = null
                                                            heldExpiresAtMs = 0L
                                                            currentTab = AppTab.TRANSFER
                                                            isTransferActive = true
                                                            lastCompletedTransfer = null
                                                            activeErrorCode = null
                                                            activeErrorDetail = null
                                                            transferDirection = "Receiving"
                                                            transferFileName = fileName
                                                            transferBytesTotal = fileSize
                                                            transferBytesDone = 0L
                                                            transferPercent = 0.0
                                                            transferBytesPerSec = 0L
                                                        }
                                                    },
                                                    onProgress = { pct ->
                                                        val now = System.currentTimeMillis()
                                                        if (pct < 100.0 && (now - lastRecvProgressUiMs) < 80L) return@receiveFile
                                                        lastRecvProgressUiMs = now
                                                        val done = (offeredSize * (pct / 100.0)).toLong()
                                                        val elapsedSec = ((now - startedAtMs) / 1000.0).coerceAtLeast(0.05)
                                                        runOnUiThread {
                                                            transferPercent = pct
                                                            transferBytesDone = done
                                                            transferBytesPerSec = (done / elapsedSec).toLong()
                                                            if (pct >= 100.0) isTransferActive = false
                                                        }
                                                    }
                                                )
                                                withContext(Dispatchers.Main) {
                                                    lastCompletedTransfer = completed
                                                    isTransferActive = false
                                                    transferPercent = 100.0
                                                    transferBytesDone = completed.size
                                                    transferBytesTotal = completed.size
                                                }
                                                try { TransferForegroundService.stopService(this@MainActivity) } catch (_: Exception) {}
                                            }
                                        } catch (e: Exception) {
                                            withContext(Dispatchers.Main) {
                                                isTransferActive = false
                                                if (offeredSizeActiveOrNonEof(e)) {
                                                    activeErrorCode = "RECEIVE_ERROR"
                                                    activeErrorDetail = "${e.javaClass.simpleName}: ${e.message ?: "Failed receiving file"}"
                                                }
                                            }
                                        } finally {
                                            try { TransferForegroundService.stopService(this@MainActivity) } catch (_: Exception) {}
                                        }
                                    }
                                }

                                host.onErrorCallback = { code, detail ->
                                    activeErrorCode = code
                                    activeErrorDetail = detail
                                }

                                lifecycleScope.launch(Dispatchers.IO) {
                                    host.start(this)
                                }
                            },
                            onStopHost = {
                                discovery?.setHostingState(false)
                                hostServer?.stop()
                                hostServer = null
                                isHosting = false
                                isHostPaired = false
                                hostStatusText = ""
                            },
                            onConfirmPairing = {
                                hostPairingDecision?.invoke(true)
                                incomingPairingPeer = null
                                hostPairingDecision = null
                            },
                            onRejectPairing = {
                                hostPairingDecision?.invoke(false)
                                incomingPairingPeer = null
                                hostPairingDecision = null
                            },
                            onSelectFileToSend = {
                                openDocumentLauncher.launch(arrayOf("*/*"))
                            },
                            allowWifiDirect = allowWifiDirectHost,
                            onToggleWifiDirect = { enabled ->
                                allowWifiDirectHost = enabled
                                hostServer?.allowWifiDirect = enabled
                                discovery?.setHostingState(isHosting, hostCode.takeIf { isHosting }, enabled)
                            }
                        )
                    }

                    AppTab.JOIN -> {
                        val connectAndAuthenticate: (ip: String, port: Int, wifiDirect: Boolean, code: String) -> Unit = { ip, port, wifiDirect, code ->
                            isJoinerConnecting = true
                            joinerConnectionError = null
                            joinerStatusText = "Connecting to $ip:$port..."

                            lifecycleScope.launch(Dispatchers.IO) {
                                try {
                                    val joiner = JoinerClient(hostIp = ip, hostPort = port, name = deviceName)
                                    joinerClient = joiner

                                    val conn = joiner.connectAndHandshake(
                                        onConfirmHost = { hostDevId, hostName ->
                                            withContext(Dispatchers.Main) {
                                                confirmHostData = Pair(hostDevId, hostName)
                                            }
                                            val deferred = kotlinx.coroutines.CompletableDeferred<Boolean>()
                                            joinerDecisionContinuation = { approved ->
                                                deferred.complete(approved)
                                            }
                                            deferred.await()
                                        }
                                    )

                                    withContext(Dispatchers.Main) {
                                        joinerStatusText = if (wifiDirect) {
                                            "Confirming Common Wi-Fi encrypted session..."
                                        } else {
                                            "Handshake verified. Authenticating QR pairing..."
                                        }
                                    }

                                    if (wifiDirect) {
                                        joiner.submitWifiPair()
                                    } else {
                                        joiner.submitCode(code)
                                    }

                                    withContext(Dispatchers.Main) {
                                        conn.startSessionDemux(lifecycleScope)
                                        attachGrabControl(conn)
                                        isJoinerConnecting = false
                                        isJoinerPaired = true
                                        activeConn = conn
                                        pairedPeerName = joiner.hostName ?: "Host"
                                        joinerStatusText = if (wifiDirect) {
                                            "Paired via Common Wi-Fi!"
                                        } else {
                                            "Authenticated via QR Code!"
                                        }
                                        joinerConnectionError = null
                                        currentTab = AppTab.TRAY
                                        Toast.makeText(this@MainActivity, "Paired with ${pairedPeerName}! Tap + to send a file.", Toast.LENGTH_SHORT).show()
                                    }

                                    try {
                                        while (conn.isConnected) {
                                            var offeredSize = 0L
                                            var startedAtMs = System.currentTimeMillis()
                                            var lastRecvProgressUiMs = 0L
                                            val completed = transferManager.receiveFile(
                                                connection = conn,
                                                peerName = joiner.hostName ?: "Host",
                                                onOffer = { fileName, fileSize ->
                                                    offeredSize = fileSize
                                                    startedAtMs = System.currentTimeMillis()
                                                    lastRecvProgressUiMs = 0L
                                                    try { TransferForegroundService.startService(this@MainActivity, "Receiving $fileName") } catch (_: Exception) {}
                                                    runOnUiThread {
                                                        awaitingCatchJob?.cancel()
                                                        awaitingCatchJob = null
                                                        crossCatchTracker.clear(resetSuppression = true)
                                                        remoteGrabOffer = null
                                                        catchPhase = CatchPhase.INACTIVE
                                                        crossHoldTracker.clear()
                                                        heldFileForCrossDrop = null
                                                        heldExpiresAtMs = 0L
                                                        currentTab = AppTab.TRANSFER
                                                        isTransferActive = true
                                                        lastCompletedTransfer = null
                                                        activeErrorCode = null
                                                        activeErrorDetail = null
                                                        transferDirection = "Receiving"
                                                        transferFileName = fileName
                                                        transferBytesTotal = fileSize
                                                        transferBytesDone = 0L
                                                        transferPercent = 0.0
                                                        transferBytesPerSec = 0L
                                                    }
                                                },
                                                onProgress = { pct ->
                                                    val now = System.currentTimeMillis()
                                                    if (pct < 100.0 && (now - lastRecvProgressUiMs) < 80L) return@receiveFile
                                                    lastRecvProgressUiMs = now
                                                    val done = (offeredSize * (pct / 100.0)).toLong()
                                                    val elapsedSec = ((now - startedAtMs) / 1000.0).coerceAtLeast(0.05)
                                                    runOnUiThread {
                                                        transferPercent = pct
                                                        transferBytesDone = done
                                                        transferBytesPerSec = (done / elapsedSec).toLong()
                                                        if (pct >= 100.0) isTransferActive = false
                                                    }
                                                }
                                            )
                                            withContext(Dispatchers.Main) {
                                                lastCompletedTransfer = completed
                                                isTransferActive = false
                                                transferPercent = 100.0
                                                transferBytesDone = completed.size
                                                transferBytesTotal = completed.size
                                            }
                                            try { TransferForegroundService.stopService(this@MainActivity) } catch (_: Exception) {}
                                        }
                                    } catch (e: Exception) {
                                        withContext(Dispatchers.Main) {
                                            isTransferActive = false
                                            if (offeredSizeActiveOrNonEof(e)) {
                                                activeErrorCode = "RECEIVE_ERROR"
                                                activeErrorDetail = "${e.javaClass.simpleName}: ${e.message ?: "Failed receiving file"}"
                                            } else {
                                                isJoinerPaired = false
                                                activeConn = null
                                                joinerStatusText = "Peer disconnected."
                                            }
                                        }
                                    }
                                } catch (e: ConnectionDiagnosticException) {
                                    withContext(Dispatchers.Main) {
                                        isJoinerConnecting = false
                                        joinerStatusText = ""
                                        joinerConnectionError = ConnectionErrorUi(
                                            title = e.userTitle,
                                            message = e.userMessage,
                                            technicalDetail = e.technicalDetail
                                        )
                                    }
                                } catch (e: Exception) {
                                    withContext(Dispatchers.Main) {
                                        isJoinerConnecting = false
                                        val rawMsg = e.message ?: "Authentication failed"
                                        val title = if (rawMsg.contains("CODE_MISMATCH")) {
                                            "QR pairing token mismatch"
                                        } else if (rawMsg.contains("RATE_LIMITED")) {
                                            "Host locked out"
                                        } else {
                                            "Pairing failed"
                                        }
                                        joinerStatusText = ""
                                        joinerConnectionError = ConnectionErrorUi(
                                            title = title,
                                            message = rawMsg,
                                            technicalDetail = e.toString()
                                        )
                                        activeErrorCode = if (rawMsg.contains("CODE_MISMATCH")) "CODE_MISMATCH" else "JOIN_FAILED"
                                        activeErrorDetail = rawMsg
                                    }
                                } finally {
                                    TransferForegroundService.stopService(this@MainActivity)
                                }
                            }
                        }

                        JoinerScreen(
                            discoveredPeers = discoveredPeers,
                            selectedIp = selectedIp,
                            onIpSelected = { selectedIp = it },
                            isConnecting = isJoinerConnecting,
                            isPaired = isJoinerPaired,
                            statusText = joinerStatusText,
                            connectionError = joinerConnectionError,
                            onDismissConnectionError = { joinerConnectionError = null },
                            confirmHostData = confirmHostData,
                            onConfirmHost = {
                                joinerDecisionContinuation?.invoke(true)
                                confirmHostData = null
                                joinerDecisionContinuation = null
                            },
                            onRejectHost = {
                                joinerDecisionContinuation?.invoke(false)
                                confirmHostData = null
                                joinerDecisionContinuation = null
                            },
                            onConnectAndJoin = { ip, port, code -> connectAndAuthenticate(ip, port, false, code) },
                            onConnectWifiDirect = { ip, port -> connectAndAuthenticate(ip, port, true, "") },
                            preferWifiDirectMode = preferWifiJoinMode,
                            onDisconnect = {
                                joinerClient?.disconnect()
                                joinerClient = null
                                isJoinerPaired = false
                                joinerStatusText = ""
                            }
                        )
                    }

                    AppTab.TRANSFER -> {
                        val isCompleted = !isTransferActive && transferPercent >= 100.0 && activeErrorCode == null
                        TransferScreen(
                            fileName = transferFileName.ifEmpty { "Active Transfer" },
                            direction = transferDirection,
                            percent = transferPercent,
                            bytesTransferred = transferBytesDone,
                            totalBytes = transferBytesTotal,
                            bytesPerSecond = transferBytesPerSec,
                            isPaused = isTransferPaused,
                            isCompleted = isCompleted,
                            errorCode = activeErrorCode,
                            errorDetail = activeErrorDetail,
                            onTogglePause = {
                                if (isTransferPaused) {
                                    transferManager.resume()
                                    isTransferPaused = false
                                } else {
                                    transferManager.pause()
                                    isTransferPaused = true
                                }
                            },
                            onCancel = {
                                transferManager.cancel()
                                isTransferActive = false
                                gestureMachine.onTransferAborted()
                                gestureState = gestureMachine.state
                                lastDispatchedGestureState = gestureMachine.state
                                prevTransitionCount = gestureMachine.getTransitions().size
                            },
                            onOpenCompleted = lastCompletedTransfer?.let { entity ->
                                { local.gripdrop.android.ui.screens.openTransferEntity(this@MainActivity, entity) }
                            },
                            onBackToDesk = { currentTab = AppTab.TRAY },
                            onDismissError = {
                                activeErrorCode = null
                                activeErrorDetail = null
                            }
                        )
                    }

                    AppTab.HISTORY -> {
                        HistoryScreen(
                            transfers = allTransfers,
                            onRetryTransfer = { entity ->
                                Toast.makeText(this@MainActivity, "Retrying ${entity.name}", Toast.LENGTH_SHORT).show()
                            },
                            onDeleteTransfer = { entity ->
                                lifecycleScope.launch(Dispatchers.IO) {
                                    transferManager.deleteTransfer(entity.id)
                                }
                            }
                        )
                    }

                    AppTab.SETTINGS -> {
                        SettingsScreen(
                            gestureEnabled = gestureEnabled,
                            onGestureToggle = { enabled ->
                                gestureEnabled = enabled
                                prefs.edit().putBoolean("gesture_enabled", enabled).apply()
                                if (enabled) {
                                    hasPromptedCameraThisSession = false
                                    ensureCameraAndStartPipeline(true)
                                } else {
                                    cameraPipeline?.stop()
                                    cameraPipeline = null
                                    gestureMachine.reset()
                                    crossCatchTracker.clear()
                                    crossHoldTracker.clear()
                                    awaitingCatchJob?.cancel()
                                    awaitingCatchJob = null
                                    heldFileForCrossDrop = null
                                    heldExpiresAtMs = 0L
                                    prevTransitionCount = 0
                                    prevMisTriggerCount = 0
                                    gestureState = GestureState.IDLE
                                    gesturePose = RecognizedPose.NO_HAND
                                    gesturePipelineNotice = null
                                }
                                Toast.makeText(
                                    this@MainActivity,
                                    if (enabled) "Gesture engine enabled" else "Gesture engine disabled",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            deviceName = deviceName,
                            onDeviceNameChange = { name ->
                                deviceName = name
                                prefs.edit().putString("device_name", name).apply()
                                discovery?.deviceName = name
                            },
                            localIp = PairingQrUtils.getLocalIpv4Address() ?: "127.0.0.1",
                            currentThemePreset = themePreset,
                            onThemePresetChange = onThemePresetChange
                        )
                    }
                }
                }
                }
            }
        }
        if (showPreloader) {
            LiquidGlassPreloader(
                onComplete = { showPreloader = false }
            )
        }
        }
    }

    private fun offeredSizeActiveOrNonEof(e: Exception): Boolean =
        e !is java.io.EOFException && e !is kotlinx.coroutines.channels.ClosedReceiveChannelException

    override fun onDestroy() {
        super.onDestroy()
        cameraPipeline?.stop()
        discovery?.stop()
        hostServer?.stop()
        joinerClient?.disconnect()
    }
}
