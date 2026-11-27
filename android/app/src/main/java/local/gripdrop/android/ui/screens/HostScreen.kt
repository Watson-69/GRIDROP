package local.gripdrop.android.ui.screens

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.ui.components.CodeDisplay4x4
import local.gripdrop.android.ui.components.ConfirmTapDialog
import local.gripdrop.android.ui.components.FrostedGlassBox
import local.gripdrop.android.ui.theme.*

/**
 * Host Screen:
 * Displays the 16-digit code in bold 4x4 digit boxes, TTL timer,
 * advertising status, incoming pairing request confirm-tap dialog.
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
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    // Confirm-tap dialog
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
            .background(GlassBackground)
            .padding(horizontal = 20.dp)
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Host Mode",
            color = GlassTextPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.Start)
        )
        Text(
            text = "Generate a 16-digit code for a nearby peer to join",
            color = GlassTextSecondary,
            fontSize = 14.sp,
            modifier = Modifier.align(Alignment.Start)
        )

        Spacer(modifier = Modifier.height(24.dp))

        if (!isHosting) {
            // Idle State: Start Hosting Card
            FrostedGlassBox(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Lan,
                        contentDescription = null,
                        tint = GlassAccentCyan,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Ready to Host",
                        color = GlassTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Start listening on LAN and broadcast your presence over UDP port 52820.",
                        color = GlassTextSecondary,
                        fontSize = 13.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = onStartHost,
                        colors = ButtonDefaults.buttonColors(containerColor = GlassAccentCyan),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .semantics { contentDescription = "Start hosting and generate pairing code" }
                    ) {
                        Text(
                            text = "Start Hosting",
                            color = GlassBackground,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                }
            }
        } else {
            // Active Hosting State
            CodeDisplay4x4(
                code = hostCode,
                hostPort = hostPort,
                initialTtlSeconds = 600L,
                onExpired = onStopHost
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Hosting Status Card
            FrostedGlassBox(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isPaired) Icons.Default.CheckCircle else Icons.Default.Lan,
                            contentDescription = null,
                            tint = if (isPaired) GlassSuccess else GlassAccentCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (isPaired) "Paired & Connected" else "Listening for Peer...",
                            color = if (isPaired) GlassSuccess else GlassTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = statusText,
                        color = GlassTextSecondary,
                        fontSize = 13.sp
                    )

                    if (isPaired) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = onSelectFileToSend,
                            colors = ButtonDefaults.buttonColors(containerColor = GlassAccentCyan),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .semantics { contentDescription = "Select a file to send to the paired peer" }
                        ) {
                            Text(
                                text = "Send File to Peer",
                                color = GlassBackground,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedButton(
                        onClick = onStopHost,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = GlassError),
                        border = androidx.compose.foundation.BorderStroke(1.dp, GlassError.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .semantics { contentDescription = "Stop hosting and close listening socket" }
                    ) {
                        Icon(
                            imageVector = Icons.Default.StopCircle,
                            contentDescription = null,
                            tint = GlassError,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stop Hosting")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(40.dp))
    }
}
