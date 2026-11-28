package local.gripdrop.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
 * Live Hand Gesture HUD & Debug Panel synchronized to the active matte theme tokens:
 * Shows active gesture step instruction, tracked anchor, transition audit log, and 30s replay.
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

    val nextStepCue = when (currentState) {
        GestureState.IDLE -> "Step 1: Hold OPEN PALM toward camera (~0.4s) to grab from Desk"
        GestureState.TRAY_OPEN -> "Step 2: Close hand into a FIST to grab the front file card"
        GestureState.HOLDING -> "Step 3: Move FIST to peer's camera & open palm (or lift high here) to send!"
        GestureState.ARMED -> "Step 4: ARMED — OPEN PALM now to drop & send!"
        GestureState.SENDING -> "Hand drop triggered — sending file to paired peer..."
        GestureState.DONE -> "Transfer complete!"
    }

    val poseDetected = currentPose != RecognizedPose.NO_HAND
    val poseBadgeColor = when (currentPose) {
        RecognizedPose.OPEN_PALM, RecognizedPose.FIST -> tokens.accent
        RecognizedPose.NEUTRAL -> tokens.fgSecondary
        RecognizedPose.NO_HAND -> tokens.fgTertiary
    }
    val poseLabel = when (currentPose) {
        RecognizedPose.OPEN_PALM -> "OPEN PALM"
        RecognizedPose.FIST -> "FIST"
        RecognizedPose.NEUTRAL -> "HAND"
        RecognizedPose.NO_HAND -> "LISTENING"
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
            .semantics { contentDescription = "Gesture engine panel, state is $currentState, pose $poseLabel" }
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
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${currentState.name} • ",
                        color = tokens.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(poseBadgeColor)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = poseLabel,
                        color = if (poseDetected) tokens.fg else tokens.fgTertiary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                TextButton(
                    onClick = onReplay30sLog,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.semantics { contentDescription = "Replay 30 second recorded gesture log" }
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Replay 30s", color = tokens.accent, fontSize = 11.sp)
                }
            }

            Text(
                text = nextStepCue,
                color = tokens.fg,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 16.sp
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Anchor (LERP 0.25): x=${String.format("%.2f", smoothedAnchor.x)}, y=${String.format("%.2f", smoothedAnchor.y)}",
                color = tokens.fgSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )

            if (!pipelineNotice.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = pipelineNotice,
                    color = tokens.warning,
                    fontSize = 11.sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Transitions (${transitions.size}) • Mis-triggers (${misTriggers.size})",
                color = tokens.fgTertiary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )

            if (transitions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 100.dp)
                ) {
                    items(transitions.reversed()) { t ->
                        Text(
                            text = "${t.from} -> ${t.to} @ ${t.ts}ms (frames=${t.frames})",
                            color = tokens.success,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    items(misTriggers.reversed()) { m ->
                        Text(
                            text = "[MIS-TRIGGER] ${m.candidate} (${m.matchedFrames}/${m.required}) @ ${m.ts}ms",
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
