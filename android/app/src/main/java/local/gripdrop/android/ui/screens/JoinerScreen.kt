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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.transport.Crypto
import local.gripdrop.android.transport.DiscoveredPeer
import local.gripdrop.android.ui.components.CodeInput4x4
import local.gripdrop.android.ui.components.ConfirmTapDialog
import local.gripdrop.android.ui.components.FrostedGlassBox
import local.gripdrop.android.ui.components.PairingQrUtils
import local.gripdrop.android.ui.components.QrScannerDialog
import local.gripdrop.android.ui.theme.LocalGripDropTokens

data class ConnectionErrorUi(
    val title: String,
    val message: String,
    val technicalDetail: String
)

/**
 * Joiner Screen:
 * - Resolves host IP strictly from discovered LAN peers, scanned QR URI, or explicit Manual IP (never blindly dialing 127.0.0.1)
 * - Surfaces friendly actionable connection states with Retry, Manual IP shortcut, and expandable technical details
 * - Crisp Overcut-inspired charcoal surfaces, subtle hairlines, and high-contrast Bone CTA
 */
@Composable
fun JoinerScreen(
    discoveredPeers: List<DiscoveredPeer>,
    selectedIp: String,
    onIpSelected: (String) -> Unit,
    isConnecting: Boolean,
    isPaired: Boolean,
    statusText: String,
    connectionError: ConnectionErrorUi? = null,
    onDismissConnectionError: () -> Unit = {},
    confirmHostData: Pair<String, String>?, // (devId, name)
    onConfirmHost: () -> Unit,
    onRejectHost: () -> Unit,
    onConnectAndJoin: (ip: String, port: Int, code: String) -> Unit,
    onConnectWifiDirect: (ip: String, port: Int) -> Unit = { _, _ -> },
    preferWifiDirectMode: Boolean = true,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGripDropTokens.current
    val scrollState = rememberScrollState()

    var useWifiDirectMode by remember { mutableStateOf(preferWifiDirectMode) }
    LaunchedEffect(preferWifiDirectMode) {
        useWifiDirectMode = preferWifiDirectMode
    }

    var manualIp by remember { mutableStateOf(selectedIp) }
    var manualPort by remember { mutableStateOf("52821") }
    var currentCode by remember { mutableStateOf("") }
    var externalScannedCode by remember { mutableStateOf("") }
    var qrLinkInput by remember { mutableStateOf("") }
    var showQrScanner by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) }
    var localValidationError by remember { mutableStateOf<ConnectionErrorUi?>(null) }
    var showTechDetails by remember { mutableStateOf(false) }

    // Keep synced if discovery auto-selects a peer while no manual IP was typed
    LaunchedEffect(selectedIp) {
        if (selectedIp.isNotBlank() && manualIp.isBlank()) {
            manualIp = selectedIp
        }
    }

    LaunchedEffect(discoveredPeers.size) {
        if (discoveredPeers.size == 1 && manualIp.isBlank()) {
            val sole = discoveredPeers.first()
            manualIp = sole.ip
            manualPort = sole.port.toString()
            onIpSelected(sole.ip)
        }
    }

    val keyMatchedPeer = remember(currentCode, discoveredPeers.toList()) {
        val tag = Crypto.computeKeyTag(currentCode.trim())
        if (tag.isNotEmpty()) discoveredPeers.firstOrNull { it.keyTag == tag } else null
    }
    val hostingPeers = remember(discoveredPeers.toList()) {
        discoveredPeers.filter { it.isHosting }
    }
    val activeTargetIp = if (selectedTab == 0) {
        selectedIp.ifBlank {
            keyMatchedPeer?.ip
                ?: hostingPeers.firstOrNull()?.ip
                ?: manualIp
        }.trim()
    } else {
        manualIp.trim()
    }
    val activeTargetPort = keyMatchedPeer?.port
        ?: hostingPeers.firstOrNull { it.ip == activeTargetIp }?.port
        ?: manualPort.toIntOrNull()
        ?: 52821
    val displayedError = localValidationError ?: connectionError

    if (confirmHostData != null) {
        ConfirmTapDialog(
            peerName = confirmHostData.second,
            peerDevId = confirmHostData.first,
            isHostSide = false,
            onConfirm = onConfirmHost,
            onReject = onRejectHost
        )
    }

    if (showQrScanner) {
        QrScannerDialog(
            onScanned = { rawQr ->
                showQrScanner = false
                localValidationError = null
                onDismissConnectionError()
                val parsed = PairingQrUtils.parsePairingPayload(rawQr)
                if (!parsed.ip.isNullOrBlank()) {
                    manualIp = parsed.ip
                    onIpSelected(parsed.ip)
                    selectedTab = 1
                }
                if (parsed.port != null) {
                    manualPort = parsed.port.toString()
                }
                val digits = parsed.code.orEmpty().take(16)
                if (digits.isNotEmpty()) {
                    externalScannedCode = digits
                    currentCode = digits
                    qrLinkInput = rawQr.trim()
                }
            },
            onDismiss = { showQrScanner = false }
        )
    }

    fun triggerConnect() {
        localValidationError = null
        onDismissConnectionError()
        val ip = activeTargetIp
        if (ip.isBlank()) {
            localValidationError = ConnectionErrorUi(
                title = "No host target selected",
                message = "No peer has been discovered on this Wi-Fi yet. Keep both devices on the same Wi-Fi, tap Scan QR, or enter Manual IP.",
                technicalDetail = "DiscoveredPeers=${discoveredPeers.size}, ManualIp=\"$manualIp\", SelectedTab=$selectedTab"
            )
            return
        }
        if (useWifiDirectMode) {
            onConnectWifiDirect(ip, activeTargetPort)
        } else {
            onConnectAndJoin(ip, activeTargetPort, currentCode.trim())
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bg)
            .padding(horizontal = 16.dp)
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "03 / JOIN PEER",
                    color = tokens.fgTertiary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                Text(
                    text = "Join Host",
                    color = tokens.fg,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp
                )
            }

            OutlinedButton(
                onClick = { showQrScanner = true },
                border = BorderStroke(1.dp, tokens.border),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = tokens.surface,
                    contentColor = tokens.fg
                ),
                shape = RoundedCornerShape(tokens.controlRadius),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .semantics { contentDescription = "Open QR scanner to pair with host" }
            ) {
                Icon(
                    imageVector = Icons.Default.QrCodeScanner,
                    contentDescription = null,
                    tint = tokens.accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Scan QR", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(tokens.rule))
        Spacer(modifier = Modifier.height(12.dp))

        // Connection Mode Selector: Common Wi-Fi vs QR Code
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(tokens.controlRadius))
                .background(tokens.surface)
                .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.controlRadius))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("Common Wi-Fi" to true, "QR Code" to false).forEach { (label, wifiMode) ->
                val active = useWifiDirectMode == wifiMode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (active) tokens.surfaceElevated else tokens.surface)
                        .border(BorderStroke(1.dp, if (active) tokens.accent else tokens.surface), RoundedCornerShape(6.dp))
                        .clickable {
                            useWifiDirectMode = wifiMode
                            localValidationError = null
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) tokens.fg else tokens.fgSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Segmented Peer Source Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(tokens.controlRadius))
                .background(tokens.surface)
                .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.controlRadius))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("Discovered Peers", "Manual IP").forEachIndexed { idx, label ->
                val active = selectedTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (active) tokens.surfaceElevated else tokens.surface)
                        .clickable { selectedTab = idx },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) tokens.fg else tokens.fgSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (selectedTab == 0) {
            if (discoveredPeers.isEmpty()) {
                FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                color = tokens.accent,
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Scanning LAN for active hosts...",
                                color = tokens.fg,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Keep both devices on the same Wi-Fi, or enter the host's IPv4 directly.",
                            color = tokens.fgSecondary,
                            fontSize = 12.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        TextButton(
                            onClick = { selectedTab = 1 },
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Text(
                                text = "Enter Manual IP instead →",
                                color = tokens.accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                discoveredPeers.forEach { peer ->
                    val isSelected = activeTargetIp == peer.ip
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(tokens.cardRadius))
                            .background(if (isSelected) tokens.surfaceElevated else tokens.surface)
                            .border(
                                BorderStroke(1.dp, if (isSelected) tokens.accent else tokens.border),
                                RoundedCornerShape(tokens.cardRadius)
                            )
                            .clickable {
                                manualIp = peer.ip
                                manualPort = peer.port.toString()
                                onIpSelected(peer.ip)
                                localValidationError = null
                            }
                            .semantics {
                                contentDescription = "Peer ${peer.name} at IP ${peer.ip}, tap to select"
                            }
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (peer.name.contains("Windows", ignoreCase = true)) {
                                    Icons.Default.Computer
                                } else {
                                    Icons.Default.PhoneAndroid
                                },
                                contentDescription = null,
                                tint = if (isSelected) tokens.accent else tokens.fgSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (peer.isHosting) "${peer.name} • HOSTING" else peer.name,
                                    color = tokens.fg,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${peer.ip}:${peer.port}" + if (peer.isHosting && peer.allowsWifiDirect) " • Common Wi-Fi Ready" else "",
                                    color = if (peer.isHosting) tokens.accent else tokens.fgSecondary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(tokens.success)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "TARGET HOST ENDPOINT",
                        color = tokens.fgTertiary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = manualIp,
                        onValueChange = {
                            manualIp = it
                            onIpSelected(it.trim())
                            localValidationError = null
                        },
                        label = { Text("Host LAN IPv4 (e.g. 192.168.1.42)") },
                        placeholder = { Text("192.168.1.42", color = tokens.fgTertiary) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "Host IP Address input" },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = tokens.fg,
                            unfocusedTextColor = tokens.fg,
                            focusedBorderColor = tokens.accent,
                            unfocusedBorderColor = tokens.border
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = manualPort,
                        onValueChange = { manualPort = it.filter { ch -> ch.isDigit() } },
                        label = { Text("TCP Port (default 52821)") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "Host Port input" },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = tokens.fg,
                            unfocusedTextColor = tokens.fg,
                            focusedBorderColor = tokens.accent,
                            unfocusedBorderColor = tokens.border
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Target Readiness Indicator Chip (prevents silent 127.0.0.1 connections)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(tokens.controlRadius))
                .background(tokens.surface)
                .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.controlRadius))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (activeTargetIp.isNotBlank()) tokens.success else tokens.warning)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (activeTargetIp.isNotBlank()) "Target: $activeTargetIp:$activeTargetPort"
                    else "No host targeted yet",
                    color = if (activeTargetIp.isNotBlank()) tokens.fg else tokens.fgSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }
            if (activeTargetIp.isBlank()) {
                Text(
                    text = "Set IP / QR",
                    color = tokens.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { selectedTab = 1 }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (!useWifiDirectMode) {
            FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "QR CODE PAIRING",
                        color = tokens.accent,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Scan the Host QR code or paste a gripdrop:// pairing link.",
                        color = tokens.fgSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { showQrScanner = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.fg),
                        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .semantics { contentDescription = "Scan Host QR Code" }
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = null,
                            tint = tokens.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Scan Host QR Code", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = qrLinkInput,
                        onValueChange = { raw ->
                            qrLinkInput = raw
                            val parsed = PairingQrUtils.parsePairingPayload(raw)
                            if (!parsed.ip.isNullOrBlank()) {
                                manualIp = parsed.ip
                                onIpSelected(parsed.ip)
                                selectedTab = 1
                            }
                            if (parsed.port != null) {
                                manualPort = parsed.port.toString()
                            }
                            val digits = parsed.code.orEmpty().take(16)
                            if (digits.length == 16) {
                                currentCode = digits
                                externalScannedCode = digits
                            }
                            localValidationError = null
                        },
                        label = { Text("Or paste gripdrop:// QR link", fontSize = 12.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = tokens.accent,
                            unfocusedBorderColor = tokens.border,
                            focusedTextColor = tokens.fg,
                            unfocusedTextColor = tokens.fg,
                            focusedLabelColor = tokens.accent,
                            unfocusedLabelColor = tokens.fgSecondary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (currentCode.length == 16) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "✓ QR pairing token ready",
                            color = tokens.success,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        } else {
            FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "COMMON WI-FI DIRECT",
                        color = tokens.accent,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Connect straight over the same Wi-Fi without scanning. Both devices still show a Confirm-Tap check & encrypt via AES-256-GCM.",
                        color = tokens.fgSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        val readyToConnect = if (useWifiDirectMode) activeTargetIp.isNotBlank() else currentCode.length == 16
        Button(
            onClick = { triggerConnect() },
            enabled = !isConnecting && readyToConnect,
            colors = ButtonDefaults.buttonColors(
                containerColor = tokens.ctaBg,
                disabledContainerColor = tokens.surfaceElevated
            ),
            shape = RoundedCornerShape(tokens.controlRadius),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .semantics { contentDescription = "Connect and authenticate with the host" }
        ) {
            if (isConnecting) {
                CircularProgressIndicator(
                    color = tokens.ctaFg,
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Connecting...",
                    color = tokens.ctaFg,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Text(
                    text = when {
                        useWifiDirectMode && activeTargetIp.isNotBlank() -> "Connect on Common Wi-Fi →"
                        useWifiDirectMode -> "Select Same Wi-Fi Host Above"
                        currentCode.length == 16 -> "Connect via QR Code →"
                        else -> "Scan or Paste QR Code Above"
                    },
                    color = if (readyToConnect) tokens.ctaFg else tokens.fgTertiary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }

        // Actionable Connection Troubleshooting Card (replaces raw ECONNREFUSED socket dumps)
        if (displayedError != null) {
            Spacer(modifier = Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(tokens.cardRadius))
                    .background(tokens.error.copy(alpha = 0.08f))
                    .border(BorderStroke(1.dp, tokens.error.copy(alpha = 0.45f)), RoundedCornerShape(tokens.cardRadius))
                    .padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.WifiOff,
                        contentDescription = null,
                        tint = tokens.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = displayedError.title,
                        color = tokens.fg,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = displayedError.message,
                    color = tokens.fgSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "• Same Wi-Fi / LAN on both devices\n• Host Mode active & showing 16-digit key\n• TCP port $activeTargetPort open in firewall",
                    color = tokens.fgTertiary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { triggerConnect() },
                        enabled = !isConnecting && readyToConnect,
                        border = BorderStroke(1.dp, tokens.border),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 40.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = tokens.fg, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry", color = tokens.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedButton(
                        onClick = { selectedTab = 1 },
                        border = BorderStroke(1.dp, tokens.border),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 40.dp)
                    ) {
                        Text("Manual IP", color = tokens.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showTechDetails = !showTechDetails }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Technical details",
                        color = tokens.fgTertiary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = if (showTechDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = tokens.fgTertiary,
                        modifier = Modifier.size(15.dp)
                    )
                }

                AnimatedVisibility(visible = showTechDetails) {
                    Text(
                        text = displayedError.technicalDetail,
                        color = tokens.fgTertiary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(tokens.bg)
                            .padding(8.dp)
                    )
                }
            }
        } else if (statusText.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isPaired) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = tokens.success,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = statusText,
                        color = if (isPaired) tokens.success else tokens.fgSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
