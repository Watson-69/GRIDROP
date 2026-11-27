package local.gripdrop.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCodeScanner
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
import local.gripdrop.android.transport.DiscoveredPeer
import local.gripdrop.android.ui.components.CodeInput4x4
import local.gripdrop.android.ui.components.ConfirmTapDialog
import local.gripdrop.android.ui.components.FrostedGlassBox
import local.gripdrop.android.ui.components.PairingQrUtils
import local.gripdrop.android.ui.components.QrScannerDialog
import local.gripdrop.android.ui.theme.LocalGripDropTokens

/**
 * Joiner Screen (Overcut Swiss Layout):
 * - Peer discovery + Manual IP toggle
 * - Live CameraX QR Scanner + multi-box 16-digit / URI paste
 * - >=48dp touch targets across all actions
 */
@Composable
fun JoinerScreen(
    discoveredPeers: List<DiscoveredPeer>,
    selectedIp: String,
    onIpSelected: (String) -> Unit,
    isConnecting: Boolean,
    isPaired: Boolean,
    statusText: String,
    confirmHostData: Pair<String, String>?, // (devId, name)
    onConfirmHost: () -> Unit,
    onRejectHost: () -> Unit,
    onConnectAndJoin: (ip: String, port: Int, code: String) -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGripDropTokens.current
    val scrollState = rememberScrollState()

    var manualIp by remember { mutableStateOf(if (selectedIp.isNotEmpty()) selectedIp else "127.0.0.1") }
    var manualPort by remember { mutableStateOf("52821") }
    var currentCode by remember { mutableStateOf("") }
    var externalScannedCode by remember { mutableStateOf("") }
    var showQrScanner by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) }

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
                }
            },
            onDismiss = { showQrScanner = false }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bg)
            .padding(horizontal = 16.dp)
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(14.dp))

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
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.8).sp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            OutlinedButton(
                onClick = { showQrScanner = true },
                border = BorderStroke(1.dp, tokens.accent),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.fg),
                shape = RoundedCornerShape(tokens.controlRadius),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .heightIn(min = 46.dp)
                    .semantics { contentDescription = "Open QR scanner to pair with host" }
            ) {
                Icon(
                    imageVector = Icons.Default.QrCodeScanner,
                    contentDescription = null,
                    tint = tokens.accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Scan QR", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(tokens.rule))
        Spacer(modifier = Modifier.height(14.dp))

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = tokens.surface,
            contentColor = tokens.fg,
            divider = { HorizontalDivider(color = tokens.border) }
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                modifier = Modifier.heightIn(min = 48.dp),
                text = { Text("Discovered Peers", fontWeight = FontWeight.SemiBold, color = tokens.fg) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                modifier = Modifier.heightIn(min = 48.dp),
                text = { Text("Manual IP", fontWeight = FontWeight.SemiBold, color = tokens.fg) }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (selectedTab == 0) {
            if (discoveredPeers.isEmpty()) {
                FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            color = tokens.accent,
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Scanning LAN for hosts...",
                            color = tokens.fgSecondary,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Make sure the host is on the same Wi-Fi, or tap Scan QR above.",
                            color = tokens.fgTertiary,
                            fontSize = 12.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            } else {
                Text(
                    text = "DISCOVERED ON LAN",
                    color = tokens.fgTertiary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.align(Alignment.Start)
                )
                Spacer(modifier = Modifier.height(8.dp))

                discoveredPeers.forEach { peer ->
                    val isSelected = manualIp == peer.ip
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(tokens.cardRadius))
                            .background(if (isSelected) tokens.accent.copy(alpha = 0.14f) else tokens.surface)
                            .border(
                                BorderStroke(
                                    1.dp,
                                    if (isSelected) tokens.accent else tokens.border
                                ),
                                RoundedCornerShape(tokens.cardRadius)
                            )
                            .clickable {
                                manualIp = peer.ip
                                manualPort = peer.port.toString()
                                onIpSelected(peer.ip)
                            }
                            .semantics {
                                contentDescription = "Peer ${peer.name} at IP ${peer.ip}, tap to select"
                            }
                            .padding(14.dp)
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
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = peer.name,
                                    color = tokens.fg,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${peer.ip}:${peer.port}",
                                    color = tokens.fgSecondary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            if (isSelected) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = tokens.accent
                                ) {
                                    Text(
                                        text = "SELECTED",
                                        color = tokens.onAccent,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "MANUAL PEER ADDRESS",
                        color = tokens.fgTertiary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = manualIp,
                        onValueChange = { manualIp = it },
                        label = { Text("Host IP Address") },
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
                        label = { Text("Port (default 52821)") },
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

        Spacer(modifier = Modifier.height(16.dp))

        CodeInput4x4(
            externalCode = externalScannedCode,
            onCodeChanged = { currentCode = it },
            onPairingUriParsed = { ip, port ->
                if (!ip.isNullOrBlank()) {
                    manualIp = ip
                    onIpSelected(ip)
                    selectedTab = 1
                }
                if (port != null) {
                    manualPort = port.toString()
                }
            },
            onScanQrClick = { showQrScanner = true },
            onCodeComplete = { code ->
                currentCode = code
            }
        )

        Spacer(modifier = Modifier.height(18.dp))

        Button(
            onClick = {
                val port = manualPort.toIntOrNull() ?: 52821
                onConnectAndJoin(manualIp.trim(), port, currentCode.trim())
            },
            enabled = !isConnecting && currentCode.length == 16,
            colors = ButtonDefaults.buttonColors(
                containerColor = tokens.accent,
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
                    color = tokens.onAccent,
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Authenticating...",
                    color = tokens.onAccent,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Text(
                    text = if (currentCode.length == 16) "Connect & Pair →" else "Enter 16-Digit Key (${currentCode.length}/16)",
                    color = if (currentCode.length == 16) tokens.onAccent else tokens.fgTertiary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
        }

        if (statusText.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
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

        Spacer(modifier = Modifier.height(32.dp))
    }
}
