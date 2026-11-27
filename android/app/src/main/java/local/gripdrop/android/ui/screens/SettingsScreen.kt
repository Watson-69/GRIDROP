package local.gripdrop.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.ui.components.FrostedGlassBox
import local.gripdrop.android.ui.theme.*

/**
 * Settings Screen:
 * - Gesture Theatrics toggle: OFF by default per Master Build Prompt
 * - Device Display Name
 * - Network Diagnostics & Ports
 * - Security & Privacy notes (LAN-only, no cloud, AES-256-GCM)
 */
@Composable
fun SettingsScreen(
    gestureEnabled: Boolean,
    onGestureToggle: (Boolean) -> Unit,
    deviceName: String,
    onDeviceNameChange: (String) -> Unit,
    localIp: String,
    discoveryPort: Int = 52820,
    transferPort: Int = 52821,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GlassBackground)
            .padding(horizontal = 20.dp)
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.Start
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Settings",
            color = GlassTextPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Preferences, gesture controls, and network diagnostics",
            color = GlassTextSecondary,
            fontSize = 14.sp
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Section 1: Gesture Theatrics (OFF by default)
        FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PanTool,
                            contentDescription = null,
                            tint = if (gestureEnabled) GlassAccentCyan else GlassTextTertiary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Gesture Theatrics",
                                color = GlassTextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Palm open to open tray, fist to grab, release to send",
                                color = GlassTextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }

                    Switch(
                        checked = gestureEnabled,
                        onCheckedChange = onGestureToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = GlassBackground,
                            checkedTrackColor = GlassAccentCyan,
                            uncheckedThumbColor = GlassTextSecondary,
                            uncheckedTrackColor = GlassSurfaceElevated
                        ),
                        modifier = Modifier.semantics {
                            contentDescription = "Toggle gesture theatrics. Currently ${if (gestureEnabled) "Enabled" else "Disabled, using tactile buttons"}"
                        }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (gestureEnabled) {
                        "Status: Active. Front camera computes on-device landmarks (MediaPipe GPU). Never records or uploads video."
                    } else {
                        "Status: OFF (default). Tactile buttons and drag-and-drop are fully active."
                    },
                    color = if (gestureEnabled) GlassAccentCyan else GlassTextTertiary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Section 2: Device Profile
        FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "DEVICE NAME",
                    color = GlassAccentCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = deviceName,
                    onValueChange = onDeviceNameChange,
                    label = { Text("Display Name on LAN") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GlassTextPrimary,
                        unfocusedTextColor = GlassTextPrimary,
                        focusedBorderColor = GlassAccentCyan,
                        unfocusedBorderColor = GlassBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Device display name on local network" }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Section 3: Network Diagnostics
        FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Wifi,
                        contentDescription = null,
                        tint = GlassAccentCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "LOCAL NETWORK DIAGNOSTICS",
                        color = GlassAccentCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

                DiagnosticRow(label = "Local IP Address", value = localIp.ifEmpty { "127.0.0.1 (Loopback)" })
                DiagnosticRow(label = "UDP Discovery Port", value = "$discoveryPort (Broadcast / mDNS)")
                DiagnosticRow(label = "TCP Transfer Port", value = "$transferPort (Direct P2P)")
                DiagnosticRow(label = "Parallel Streams", value = "4 concurrent chunk streams")
                DiagnosticRow(label = "Chunk Window Size", value = "512 KB per sliding frame")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Section 4: Architecture & Security Limits
        FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = GlassSuccess,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "SECURITY & PRIVACY DISCLOSURE",
                        color = GlassSuccess,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "• NO SERVER: Transfers are direct device-to-device across LAN.\n" +
                            "• ENCRYPTION: HKDF-SHA256 key derivation with random peer salts -> AES-256-GCM chunk framing.\n" +
                            "• ENTROPY: 16-digit decimal code provides ~53 bits of entropy. Designed for casual local file sharing.\n" +
                            "• RATE LIMITING: Host permanently locks out after 10 invalid attempts until restarted.\n" +
                            "• VISION SAFETY: All MediaPipe hand landmarks are computed locally in memory. Zero frames are ever written to disk or sent across the network.",
                    color = GlassTextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(40.dp))
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = GlassTextSecondary, fontSize = 13.sp)
        Text(
            text = value,
            color = GlassTextPrimary,
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium
        )
    }
}
