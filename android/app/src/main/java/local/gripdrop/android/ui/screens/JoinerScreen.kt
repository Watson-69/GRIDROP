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
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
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
import local.gripdrop.android.ui.theme.*

/**
 * Joiner Screen:
 * - Peer Chip Discovery List: UDP broadcast/mDNS discovered devices
 * - Manual IP Fallback Tab: Enter IP and Port directly
 * - 4x4 Code Entry: 4 digit input boxes with paste-from-clipboard support
 * - Confirm-tap dialog before handshake completion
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
    val scrollState = rememberScrollState()

    var manualIp by remember { mutableStateOf(if (selectedIp.isNotEmpty()) selectedIp else "127.0.0.1") }
    var manualPort by remember { mutableStateOf("52821") }
    var currentCode by remember { mutableStateOf("") }
    var selectedTab by remember { mutableStateOf(0) } // 0: Discovered Peers, 1: Manual IP

    // Confirm-tap dialog
    if (confirmHostData != null) {
        ConfirmTapDialog(
            peerName = confirmHostData.second,
            peerDevId = confirmHostData.first,
            isHostSide = false,
            onConfirm = onConfirmHost,
            onReject = onRejectHost
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GlassBackground)
            .padding(horizontal = 20.dp)
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Join Host",
            color = GlassTextPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.Start)
        )
        Text(
            text = "Discover a host on LAN or connect via IP, then enter its 16-digit code",
            color = GlassTextSecondary,
            fontSize = 14.sp,
            modifier = Modifier.align(Alignment.Start)
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Tab Row: Discovery vs Manual IP
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = GlassSurface,
            contentColor = GlassAccentCyan,
            divider = {}
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Discovered Peers", fontWeight = FontWeight.SemiBold) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Manual IP", fontWeight = FontWeight.SemiBold) }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (selectedTab == 0) {
            // Discovered Peers Chip List
            if (discoveredPeers.isEmpty()) {
                FrostedGlassBox(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            color = GlassAccentCyan,
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Scanning LAN for hosts...",
                            color = GlassTextSecondary,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Make sure the host is on the same Wi-Fi with Host Mode active.",
                            color = GlassTextTertiary,
                            fontSize = 12.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            } else {
                Text(
                    text = "DISCOVERED ON LAN",
                    color = GlassAccentCyan,
                    fontSize = 11.sp,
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
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) GlassAccentCyan.copy(alpha = 0.15f) else GlassSurface)
                            .border(
                                BorderStroke(
                                    1.dp,
                                    if (isSelected) GlassAccentCyan else GlassBorder
                                ),
                                RoundedCornerShape(14.dp)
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
                                tint = if (isSelected) GlassAccentCyan else GlassTextSecondary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = peer.name,
                                    color = GlassTextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${peer.ip}:${peer.port}",
                                    color = GlassTextSecondary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            if (isSelected) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = GlassAccentCyan
                                ) {
                                    Text(
                                        text = "SELECTED",
                                        color = GlassBackground,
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
            // Manual IP Fallback Tab
            FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "MANUAL PEER ADDRESS",
                        color = GlassAccentCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = manualIp,
                        onValueChange = { manualIp = it },
                        label = { Text("Host IP Address (e.g. 192.168.1.100)") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "Host IP Address input" },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = GlassTextPrimary,
                            unfocusedTextColor = GlassTextPrimary,
                            focusedBorderColor = GlassAccentCyan,
                            unfocusedBorderColor = GlassBorder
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
                            focusedTextColor = GlassTextPrimary,
                            unfocusedTextColor = GlassTextPrimary,
                            focusedBorderColor = GlassAccentCyan,
                            unfocusedBorderColor = GlassBorder
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // 4x4 Code Input Box
        CodeInput4x4(
            onCodeComplete = { code ->
                currentCode = code
            }
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Connect & Join Button
        Button(
            onClick = {
                val port = manualPort.toIntOrNull() ?: 52821
                onConnectAndJoin(manualIp.trim(), port, currentCode.trim())
            },
            enabled = !isConnecting && currentCode.length == 16,
            colors = ButtonDefaults.buttonColors(
                containerColor = GlassAccentCyan,
                disabledContainerColor = GlassSurfaceElevated
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .semantics { contentDescription = "Connect and authenticate with the host" }
        ) {
            if (isConnecting) {
                CircularProgressIndicator(
                    color = GlassBackground,
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Authenticating...",
                    color = GlassBackground,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Text(
                    text = if (isPaired) "Paired & Connected" else "Connect & Join",
                    color = if (currentCode.length == 16) GlassBackground else GlassTextTertiary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
        }

        if (statusText.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = statusText,
                color = GlassTextSecondary,
                fontSize = 13.sp
            )
        }

        Spacer(modifier = Modifier.height(40.dp))
    }
}
