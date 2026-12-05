package local.gripdrop.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PlayArrow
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
import local.gripdrop.android.gesture.GestureState
import local.gripdrop.android.gesture.LandmarkPoint
import local.gripdrop.android.gesture.MisTriggerLog
import local.gripdrop.android.gesture.RecognizedPose
import local.gripdrop.android.gesture.TransitionLog
import local.gripdrop.android.ui.theme.LocalGripDropTokens

/**
 * Clean, plain-language Hand Gesture card with optional expandable diagnostics.
 * Keeps technical telemetry secondary so basic transfers stay front and center.
 */
@Composable
fun GestureDebugOverlay(
    currentState: GestureState,
    smoothedAnchor: LandmarkPoint,
    transitions: List<TransitionLog>,
    misTriggers: List<MisTriggerLog>,
    pipelineNotice: String?,
    onReplay30sLog: () -> Unit,
    currentPose: RecognizedPose = RecognizedPose.NO_HAND,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGripDropTokens.current
    var showDiagnostics by remember { mutableStateOf(false) }

    val stateLabel = when (currentState) {
        GestureState.IDLE -> "Ready"
        GestureState.TRAY_OPEN -> "Selecting"
        GestureState.HOLDING -> "Holding File"
        GestureState.ARMED -> "Ready to Drop"
        GestureState.SENDING -> "Sending"
        GestureState.DONE -> "Sent"
    }

    val nextStepCue = when (currentState) {
        GestureState.IDLE -> "Hold an open palm toward the camera (~0.4s) to grab a file."
        GestureState.TRAY_OPEN -> "Close your hand into a fist to pick up the selected file."
        GestureState.HOLDING -> "Move your fist to the other device (or lift high here) and open your palm."
        GestureState.ARMED -> "Open your palm now to send the file."
        GestureState.SENDING -> "Sending file to paired device…"
        GestureState.DONE -> "Transfer complete!"
    }

    val poseDetected = currentPose != RecognizedPose.NO_HAND
    val poseBadgeColor = when (currentPose) {
        RecognizedPose.OPEN_PALM, RecognizedPose.FIST -> tokens.accent
        RecognizedPose.NEUTRAL -> tokens.fgSecondary
        RecognizedPose.NO_HAND -> tokens.fgTertiary
    }
    val poseLabel = when (currentPose) {
        RecognizedPose.OPEN_PALM -> "Open Palm"
        RecognizedPose.FIST -> "Closed Fist"
        RecognizedPose.NEUTRAL -> "Hand Detected"
        RecognizedPose.NO_HAND -> "Waiting for Hand"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.cardRadius))
            .background(tokens.surface)
            .border(
                BorderStroke(
                    1.dp,
                    if (currentState == GestureState.ARMED || currentPose == RecognizedPose.OPEN_PALM || currentPose == RecognizedPose.FIST)
                        tokens.accent
                    else
                        tokens.border
                ),
                RoundedCornerShape(tokens.cardRadius)
            )
            .padding(14.dp)
            .semantics { contentDescription = "Hand gestures, status $stateLabel, pose $poseLabel" }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.PanTool,
                        contentDescription = null,
                        tint = tokens.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Hand Gestures",
                        color = tokens.fg,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = tokens.surfaceElevated,
                    border = BorderStroke(1.dp, poseBadgeColor.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(poseBadgeColor)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "$stateLabel • $poseLabel",
                            color = if (poseDetected) tokens.fg else tokens.fgSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = nextStepCue,
                color = tokens.fgSecondary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )

            if (!pipelineNotice.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = pipelineNotice,
                    color = tokens.warning,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { showDiagnostics = !showDiagnostics }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (showDiagnostics) "Hide Gesture Diagnostics" else "Gesture Diagnostics & Replay",
                    color = tokens.fgTertiary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    imageVector = if (showDiagnostics) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = tokens.fgTertiary,
                    modifier = Modifier.size(16.dp)
                )
            }

            AnimatedVisibility(visible = showDiagnostics) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Anchor: x=${String.format("%.2f", smoothedAnchor.x)}, y=${String.format("%.2f", smoothedAnchor.y)}",
                            color = tokens.fgSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        TextButton(
                            onClick = onReplay30sLog,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.semantics { contentDescription = "Replay 30 second recorded gesture log" }
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Replay 30s", color = tokens.accent, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Text(
                        text = "Transitions (${transitions.size}) • Mis-triggers (${misTriggers.size})",
                        color = tokens.fgTertiary,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace
                    )

                    if (transitions.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 96.dp)
                        ) {
                            items(transitions.reversed()) { t ->
                                Text(
                                    text = "${t.from} -> ${t.to} @ ${t.ts}ms (${t.frames}f)",
                                    color = tokens.success,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            items(misTriggers.reversed()) { m ->
                                Text(
                                    text = "[IGNORED] ${m.candidate} (${m.matchedFrames}/${m.required}) @ ${m.ts}ms",
                                    color = tokens.warning,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
