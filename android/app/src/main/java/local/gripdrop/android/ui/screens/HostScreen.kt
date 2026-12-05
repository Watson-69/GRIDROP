package local.gripdrop.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.ui.components.CodeDisplay4x4
import local.gripdrop.android.ui.components.ConfirmTapDialog
import local.gripdrop.android.ui.components.FrostedGlassBox
import local.gripdrop.android.ui.theme.LocalGripDropTokens

/**
 * Host Screen (Overcut-inspired Swiss Mobile Layout):
 * Displays 16-digit 4x4 PIN key + Instant QR Pair card + >=48dp action controls.
 */
@Composable
fun HostScreen(
    isHosting: Boolean,
    hostCode: String,
    hostPort: Int = 52821,
    isPaired: Boolean,
    statusText: String,
    incomingPairingPeer: Pair<String, String>?, // (devId, name)
    onStartHost: () -> Unit,
    onStopHost: () -> Unit,
    onConfirmPairing: () -> Unit,
    onRejectPairing: () -> Unit,
    onSelectFileToSend: () -> Unit,
    allowWifiDirect: Boolean = true,
    onToggleWifiDirect: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tokens = LocalGripDropTokens.current
    val scrollState = rememberScrollState()

    if (incomingPairingPeer != null) {
        ConfirmTapDialog(
            peerName = incomingPairingPeer.second,
            peerDevId = incomingPairingPeer.first,
            isHostSide = true,
            onConfirm = onConfirmPairing,
            onReject = onRejectPairing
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

        Text(
            text = "02 / HOST NODE",
            color = tokens.fgTertiary,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp,
            modifier = Modifier.align(Alignment.Start)
        )
        Text(
            text = "Host Mode",
            color = tokens.fg,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.8).sp,
            modifier = Modifier.align(Alignment.Start)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(tokens.rule))
        Spacer(modifier = Modifier.height(16.dp))

        if (!isHosting) {
            FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Lan,
                        contentDescription = null,
                        tint = tokens.accent,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Ready to Host",
                        color = tokens.fg,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Generate an instant QR pairing code or accept same-Wi-Fi peers over LAN UDP 52820 / TCP $hostPort.",
                        color = tokens.fgSecondary,
                        fontSize = 13.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Button(
                        onClick = onStartHost,
                        colors = ButtonDefaults.buttonColors(containerColor = tokens.ctaBg),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .semantics { contentDescription = "Start hosting and generate pairing code" }
                    ) {
                        Text(
                            text = "Start Hosting →",
                            color = tokens.ctaFg,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        } else {
            CodeDisplay4x4(
                code = hostCode,
                hostPort = hostPort,
                initialTtlSeconds = 600L,
                onExpired = onStopHost
            )

            Spacer(modifier = Modifier.height(16.dp))

            FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isPaired) Icons.Default.CheckCircle else Icons.Default.Lan,
                            contentDescription = null,
                            tint = if (isPaired) tokens.success else tokens.fg,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (isPaired) "Paired & Connected" else "Listening for Peer...",
                            color = if (isPaired) tokens.success else tokens.fg,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = statusText,
                        color = tokens.fgSecondary,
                        fontSize = 13.sp
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Common Wi-Fi Quick Pair",
                                color = tokens.fg,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (allowWifiDirect) "Same Wi-Fi peers can pair with Confirm Tap (or QR Code)" else "Requires scanning Host QR Code only",
                                color = tokens.fgTertiary,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = allowWifiDirect,
                            onCheckedChange = onToggleWifiDirect
                        )
                    }

                    if (isPaired) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = onSelectFileToSend,
                            colors = ButtonDefaults.buttonColors(containerColor = tokens.ctaBg),
                            shape = RoundedCornerShape(tokens.controlRadius),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .semantics { contentDescription = "Select a file to send to the paired peer" }
                        ) {
                            Text(
                                text = "Send File to Peer →",
                                color = tokens.ctaFg,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedButton(
                        onClick = onStopHost,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.error),
                        border = BorderStroke(1.dp, tokens.error.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .semantics { contentDescription = "Stop hosting and close listening socket" }
                    ) {
                        Icon(
                            imageVector = Icons.Default.StopCircle,
                            contentDescription = null,
                            tint = tokens.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stop Hosting", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
    }
}
