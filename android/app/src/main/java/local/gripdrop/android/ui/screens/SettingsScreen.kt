package local.gripdrop.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import local.gripdrop.android.ui.theme.GripDropThemePreset
import local.gripdrop.android.ui.theme.LocalGripDropTokens

/**
 * Settings Screen (Unified 4-Theme Engine + WCAG-compliant controls):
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
    currentThemePreset: GripDropThemePreset = GripDropThemePreset.GRAPHITE,
    onThemePresetChange: (GripDropThemePreset) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tokens = LocalGripDropTokens.current
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bg)
            .padding(horizontal = 16.dp)
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.Start
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "06 / PREFERENCES",
            color = tokens.fgTertiary,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp
        )
        Text(
            text = "System & Theme",
            color = tokens.fg,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.8).sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(tokens.rule))
        Spacer(modifier = Modifier.height(16.dp))

        // 2x2 Theme Mode Grid (Aurora / Ember / Glacier / Verdant)
        FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "VISUAL THEME ENGINE",
                    color = tokens.fgTertiary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                val rows = GripDropThemePreset.values().toList().chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowPresets.forEach { preset ->
                                val active = currentThemePreset == preset
                                OutlinedButton(
                                    onClick = { onThemePresetChange(preset) },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (active) tokens.accent else tokens.surfaceElevated
                                    ),
                                    border = BorderStroke(1.dp, if (active) tokens.accent else tokens.border),
                                    shape = RoundedCornerShape(tokens.controlRadius),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(if (active) tokens.onAccent else preset.dotColor)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = preset.displayName,
                                        color = if (active) tokens.onAccent else tokens.fg,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Gesture Theatrics (OFF by default)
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
                            tint = if (gestureEnabled) tokens.accent else tokens.fgTertiary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Gesture Theatrics",
                                color = tokens.fg,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Palm open to open tray, fist to grab, release to send",
                                color = tokens.fgSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }

                    Switch(
                        checked = gestureEnabled,
                        onCheckedChange = onGestureToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = tokens.onAccent,
                            checkedTrackColor = tokens.accent,
                            uncheckedThumbColor = tokens.fgSecondary,
                            uncheckedTrackColor = tokens.surfaceElevated
                        ),
                        modifier = Modifier.semantics {
                            contentDescription = "Toggle gesture theatrics. Currently ${if (gestureEnabled) "Enabled" else "Disabled, using tactile buttons"}"
                        }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (gestureEnabled) {
                        "Status: Active & auto-resuming. On-device MediaPipe landmarks only; never recorded or uploaded."
                    } else {
                        "Status: OFF (default). Enable once to auto-start on launch; tactile controls remain active."
                    },
                    color = if (gestureEnabled) tokens.accent else tokens.fgTertiary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Device Name
        FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "DEVICE NAME",
                    color = tokens.fgTertiary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = deviceName,
                    onValueChange = onDeviceNameChange,
                    label = { Text("Display Name on LAN") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = tokens.fg,
                        unfocusedTextColor = tokens.fg,
                        focusedBorderColor = tokens.accent,
                        unfocusedBorderColor = tokens.border
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Device display name on local network" }
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Network Diagnostics
        FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Wifi,
                        contentDescription = null,
                        tint = tokens.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "LOCAL NETWORK DIAGNOSTICS",
                        color = tokens.fg,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                DiagnosticRow(label = "Local IP Address", value = localIp.ifEmpty { "127.0.0.1 (Loopback)" })
                DiagnosticRow(label = "UDP Discovery Port", value = "$discoveryPort")
                DiagnosticRow(label = "TCP Transfer Port", value = "$transferPort")
                DiagnosticRow(label = "Parallel Streams", value = "4 streams")
                DiagnosticRow(label = "Chunk Window", value = "512 KB")
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = tokens.success,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "SECURITY & PRIVACY",
                        color = tokens.success,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "• NO SERVER: Transfers are direct device-to-device across LAN.\n" +
                        "• ENCRYPTION: HKDF-SHA256 + AES-256-GCM chunk framing.\n" +
                        "• RATE LIMITING: Host locks out after 10 failed attempts.",
                    color = tokens.fgSecondary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    val tokens = LocalGripDropTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = tokens.fgSecondary, fontSize = 12.sp)
        Text(
            text = value,
            color = tokens.fg,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
    }
}
