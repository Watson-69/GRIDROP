package local.gripdrop.android.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.gesture.GestureState
import local.gripdrop.android.gesture.LandmarkPoint
import local.gripdrop.android.gesture.MisTriggerLog
import local.gripdrop.android.gesture.RecognizedPose
import local.gripdrop.android.gesture.TransitionLog
import local.gripdrop.android.ui.components.FrostedGlassBox
import local.gripdrop.android.ui.components.GestureDebugOverlay
import local.gripdrop.android.ui.components.GlassFolderCards
import local.gripdrop.android.ui.components.TrayFile
import local.gripdrop.android.ui.theme.GripDropThemePreset
import local.gripdrop.android.ui.theme.LocalGripDropTokens
import kotlin.math.roundToInt

/**
 * Redesigned Drop Workspace (Desk Screen):
 * - Clear visual separation: 1) Files & Drop Area, 2) Connection & Send, 3) Optional Gestures, 4) Network Details
 * - Plain-language labels, accessible icon+text status cues (never color alone), comfortable one-handed tap targets
 * - Explicit empty, connecting, ready, transferring, completed, and error states
 */
@Composable
fun TrayScreen(
    files: List<TrayFile>,
    selectedFile: TrayFile?,
    isTrayOpen: Boolean,
    onToggleTray: () -> Unit,
    onAddFile: () -> Unit,
    onSelectFile: (TrayFile) -> Unit,
    onRemoveFile: (TrayFile) -> Unit = {},
    onOpenFile: (TrayFile) -> Unit = {},
    isPairedWithPeer: Boolean,
    pairedPeerName: String?,
    onSendSelectedFile: () -> Unit,
    gestureEnabled: Boolean = false,
    gestureState: GestureState = GestureState.IDLE,
    gesturePose: RecognizedPose = RecognizedPose.NO_HAND,
    smoothedAnchor: LandmarkPoint = LandmarkPoint(0.5f, 0.7f, 0f),
    gestureTransitions: List<TransitionLog> = emptyList(),
    gestureMisTriggers: List<MisTriggerLog> = emptyList(),
    gesturePipelineNotice: String? = null,
    onReplay30sLog: () -> Unit = {},
    completedTransfersCount: Int = 0,
    onThemePresetChange: (GripDropThemePreset) -> Unit = {},
    onReplayPreloader: () -> Unit = {},
    onOpenKeyPairing: () -> Unit = {},
    onOpenWifiPairing: () -> Unit = {},
    isConnecting: Boolean = false,
    isTransferring: Boolean = false,
    transferProgress: Float = 0f,
    transferFileName: String? = null,
    lastCompletedFileName: String? = null,
    errorMessage: String? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGripDropTokens.current
    val selectedPreset = tokens.preset
    val scrollState = rememberScrollState()
    var showNetworkDetails by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bg)
            .padding(horizontal = 16.dp)
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.Start
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        // 1. Workspace Header & Accessible Connection Status
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Drop Workspace",
                    color = tokens.fg,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Share files directly over local Wi-Fi",
                    color = tokens.fgSecondary,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            ConnectionStatusPill(
                isPaired = isPairedWithPeer,
                peerName = pairedPeerName,
                isConnecting = isConnecting
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Live Transfer / Error / Completion Feedback Banners
        if (!errorMessage.isNullOrBlank()) {
            StatusFeedbackBanner(
                icon = Icons.Default.ErrorOutline,
                title = "Transfer Needs Attention",
                detail = errorMessage,
                tint = tokens.error
            )
            Spacer(modifier = Modifier.height(12.dp))
        } else if (isTransferring) {
            val pct = (transferProgress * 100).roundToInt().coerceIn(0, 100)
            FrostedGlassBox(
                modifier = Modifier.fillMaxWidth(),
                borderColor = tokens.accent.copy(alpha = 0.65f)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Sending ${transferFileName ?: "file"}…",
                            color = tokens.fg,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "$pct%",
                            color = tokens.accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { transferProgress.coerceIn(0f, 1f) },
                        color = tokens.accent,
                        trackColor = tokens.surfaceElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        } else if (!lastCompletedFileName.isNullOrBlank()) {
            StatusFeedbackBanner(
                icon = Icons.Default.CheckCircle,
                title = "Transfer Complete",
                detail = "$lastCompletedFileName delivered over LAN",
                tint = tokens.success
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        // 2. Primary Section: Drop Area & GripDrop Pocket
        SectionHeaderLabel(text = "FILES & DROP POCKET")
        Spacer(modifier = Modifier.height(8.dp))

        GlassFolderCards(
            files = files,
            selectedFileId = selectedFile?.id,
            isOpen = isTrayOpen,
            onToggleOpen = onToggleTray,
            onAddFile = onAddFile,
            onSelectFile = onSelectFile,
            onRemoveFile = onRemoveFile,
            onOpenFile = onOpenFile,
            preset = selectedPreset
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Obvious primary CTA when queue is empty; or Selected File Dispatch Card when queued
        if (files.isEmpty()) {
            Button(
                onClick = onAddFile,
                colors = ButtonDefaults.buttonColors(containerColor = tokens.ctaBg),
                shape = RoundedCornerShape(tokens.controlRadius),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .semantics { contentDescription = "Add files to drop workspace" }
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = tokens.ctaFg,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Add Files to Drop",
                    color = tokens.ctaFg,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        } else if (selectedFile != null) {
            FrostedGlassBox(
                modifier = Modifier.fillMaxWidth(),
                borderColor = if (isPairedWithPeer) tokens.accent.copy(alpha = 0.55f) else tokens.border
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isPairedWithPeer) "Ready to Send" else "Step 2: Connect First",
                            color = if (isPairedWithPeer) tokens.success else tokens.accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${selectedFile.formattedSize} • ${selectedFile.mime.substringAfterLast("/").uppercase()}",
                            color = tokens.fgSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = selectedFile.name,
                        color = tokens.fg,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!isPairedWithPeer) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Connect via Common Wi-Fi or QR Code below before sending.",
                            color = tokens.fgSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onSendSelectedFile,
                        enabled = isPairedWithPeer && !isTransferring,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.ctaBg,
                            disabledContainerColor = tokens.surfaceElevated
                        ),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .semantics {
                                contentDescription = if (isPairedWithPeer) {
                                    "Send ${selectedFile.name} to $pairedPeerName"
                                } else {
                                    "Connect to a device below before sending"
                                }
                            }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            tint = if (isPairedWithPeer && !isTransferring) tokens.ctaFg else tokens.fgTertiary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                isTransferring -> "Sending…"
                                isPairedWithPeer -> "Send to ${pairedPeerName ?: "Peer"} →"
                                else -> "Connect a Device Below to Send"
                            },
                            color = if (isPairedWithPeer && !isTransferring) tokens.ctaFg else tokens.fgSecondary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 3. Connection Setup Section (clear, unclipped one-handed buttons)
        SectionHeaderLabel(
            text = if (isPairedWithPeer) "CONNECTION" else "CONNECT TO A NEARBY DEVICE"
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (isPairedWithPeer) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(tokens.cardRadius))
                    .background(tokens.surface)
                    .border(BorderStroke(1.dp, tokens.success.copy(alpha = 0.4f)), RoundedCornerShape(tokens.cardRadius))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = tokens.success,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Connected to ${pairedPeerName ?: "Nearby Device"}",
                        color = tokens.fg,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Encrypted LAN session active on port 52821",
                        color = tokens.fgSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            Text(
                text = "Pick a pairing method on the same Wi-Fi network:",
                color = tokens.fgSecondary,
                fontSize = 12.5.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ConnectionOptionButton(
                    icon = Icons.Default.Wifi,
                    title = "Common Wi-Fi",
                    subtitle = "Same network",
                    highlighted = true,
                    onClick = onOpenWifiPairing,
                    modifier = Modifier.weight(1f)
                )
                ConnectionOptionButton(
                    icon = Icons.Default.QrCodeScanner,
                    title = "Scan QR Code",
                    subtitle = "Camera pair",
                    highlighted = false,
                    onClick = onOpenKeyPairing,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4. Optional Hand Gestures Section (non-distracting, plain-language)
        SectionHeaderLabel(text = "HAND GESTURES (OPTIONAL)")
        Spacer(modifier = Modifier.height(8.dp))

        if (gestureEnabled) {
            if (gestureState == GestureState.HOLDING || gestureState == GestureState.ARMED) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .clip(RoundedCornerShape(tokens.cardRadius))
                        .background(if (gestureState == GestureState.ARMED) tokens.accent.copy(alpha = 0.16f) else tokens.surface)
                        .border(BorderStroke(1.dp, if (gestureState == GestureState.ARMED) tokens.accent else tokens.border), RoundedCornerShape(tokens.cardRadius)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (gestureState == GestureState.ARMED) "Ready to Drop — Open Palm" else "Holding File — Lift High or Move to Peer",
                        color = tokens.fg,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    ((smoothedAnchor.x - 0.5f) * 200f).roundToInt(),
                                    ((smoothedAnchor.y - 0.5f) * 60f).roundToInt()
                                )
                            }
                            .size(width = 76.dp, height = 28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(tokens.ctaBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = selectedFile?.name?.take(8) ?: "File",
                            color = tokens.ctaFg,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            GestureDebugOverlay(
                currentState = gestureState,
                currentPose = gesturePose,
                smoothedAnchor = smoothedAnchor,
                transitions = gestureTransitions,
                misTriggers = gestureMisTriggers,
                pipelineNotice = gesturePipelineNotice,
                onReplay30sLog = onReplay30sLog
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(tokens.cardRadius))
                    .background(tokens.surface)
                    .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.cardRadius))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.PanTool,
                    contentDescription = null,
                    tint = tokens.fgSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Air-grab & drop is off",
                        color = tokens.fg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Optional: Tap CAM in the top bar to grab files with a palm-to-fist gesture.",
                        color = tokens.fgSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 5. Secondary Stats & Network Details (compact, readable)
        val doneStat by androidx.compose.animation.core.animateIntAsState(targetValue = completedTransfersCount, label = "done")

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(tokens.cardRadius))
                .background(tokens.surface)
                .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.cardRadius))
                .clickable { showNetworkDetails = !showNetworkDetails }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Lan,
                    contentDescription = null,
                    tint = tokens.fgSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Transfer & Network Stats • $doneStat sent",
                    color = tokens.fg,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Icon(
                imageVector = if (showNetworkDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (showNetworkDetails) "Collapse details" else "Expand details",
                tint = tokens.fgSecondary,
                modifier = Modifier.size(18.dp)
            )
        }

        AnimatedVisibility(visible = showNetworkDetails) {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BentoMetricTile(label = "Parallel Streams", value = "4", modifier = Modifier.weight(1f))
                    BentoMetricTile(label = "Chunk Window", value = "512 KB", highlight = true, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BentoMetricTile(label = "Completed", value = "$doneStat", modifier = Modifier.weight(1f))
                    BentoMetricTile(
                        label = if (isPairedWithPeer) "LAN Port (Active)" else "LAN Port (Listening)",
                        value = "52821",
                        statusDotColor = if (isPairedWithPeer) tokens.success else tokens.accent,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = tokens.fgTertiary,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Direct device-to-device LAN transfer • End-to-end encrypted • Zero cloud",
                color = tokens.fgTertiary,
                fontSize = 11.5.sp
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SectionHeaderLabel(text: String) {
    val tokens = LocalGripDropTokens.current
    Text(
        text = text,
        color = tokens.fgTertiary,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp
    )
}

@Composable
private fun ConnectionStatusPill(
    isPaired: Boolean,
    peerName: String?,
    isConnecting: Boolean
) {
    val tokens = LocalGripDropTokens.current
    val (bg, border, fg, label, icon) = when {
        isPaired -> Tuple5(
            tokens.success.copy(alpha = 0.14f),
            tokens.success.copy(alpha = 0.48f),
            tokens.success,
            peerName ?: "Connected",
            Icons.Default.CheckCircle
        )
        isConnecting -> Tuple5(
            tokens.accent.copy(alpha = 0.14f),
            tokens.accent.copy(alpha = 0.48f),
            tokens.accent,
            "Connecting…",
            Icons.Default.Wifi
        )
        else -> Tuple5(
            tokens.surface,
            tokens.border,
            tokens.fgSecondary,
            "Listening :52821",
            Icons.Default.Lan
        )
    }

    Surface(
        shape = RoundedCornerShape(100.dp),
        color = bg,
        border = BorderStroke(1.dp, border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = fg,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)

@Composable
private fun ConnectionOptionButton(
    icon: ImageVector,
    title: String,
    subtitle: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGripDropTokens.current
    OutlinedButton(
        onClick = onClick,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (highlighted) tokens.accent.copy(alpha = 0.10f) else tokens.surface
        ),
        border = BorderStroke(
            1.dp,
            if (highlighted) tokens.accent.copy(alpha = 0.7f) else tokens.border
        ),
        shape = RoundedCornerShape(tokens.controlRadius),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = modifier.heightIn(min = 54.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (highlighted) tokens.accent else tokens.fg,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.Start) {
            Text(
                text = title,
                color = if (highlighted) tokens.accent else tokens.fg,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = tokens.fgSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StatusFeedbackBanner(
    icon: ImageVector,
    title: String,
    detail: String,
    tint: Color
) {
    val tokens = LocalGripDropTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.cardRadius))
            .background(tint.copy(alpha = 0.12f))
            .border(BorderStroke(1.dp, tint.copy(alpha = 0.45f)), RoundedCornerShape(tokens.cardRadius))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = tint, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            Text(text = detail, color = tokens.fg, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun BentoMetricTile(
    label: String,
    value: String,
    highlight: Boolean = false,
    statusDotColor: Color? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGripDropTokens.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(tokens.cardRadius))
            .background(tokens.surface)
            .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.cardRadius))
            .padding(horizontal = 13.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = tokens.fgSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (statusDotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusDotColor)
                )
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            color = if (highlight) tokens.accent else tokens.fg,
            fontFamily = FontFamily.Monospace,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
