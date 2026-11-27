package local.gripdrop.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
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
import local.gripdrop.android.gesture.TransitionLog
import local.gripdrop.android.ui.theme.*

/**
 * Debug view logging every gesture state transition {from, to, ts, frames}
 * and mis-triggers separately per spec/gestures.md, plus 30s log replay trigger.
 */
@Composable
fun GestureDebugOverlay(
    currentState: GestureState,
    smoothedAnchor: LandmarkPoint,
    transitions: List<TransitionLog>,
    misTriggers: List<MisTriggerLog>,
    pipelineNotice: String?,
    onReplay30sLog: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GlassSurface)
            .border(BorderStroke(1.dp, GlassBorder), RoundedCornerShape(16.dp))
            .padding(14.dp)
            .semantics { contentDescription = "Gesture engine debug panel, state is $currentState" }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.BugReport,
                        contentDescription = null,
                        tint = GlassAccentCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "GESTURE DEBUG: ${currentState.name}",
                        color = GlassAccentCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                TextButton(
                    onClick = onReplay30sLog,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.semantics { contentDescription = "Replay 30 second recorded gesture log" }
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = GlassAccentCyan, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Replay 30s", color = GlassAccentCyan, fontSize = 11.sp)
                }
            }

            Text(
                text = "Anchor (LERP 0.25): x=${String.format("%.2f", smoothedAnchor.x)}, y=${String.format("%.2f", smoothedAnchor.y)}",
                color = GlassTextSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )

            if (!pipelineNotice.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = pipelineNotice,
                    color = GlassWarning,
                    fontSize = 11.sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Transitions (${transitions.size}) • Mis-triggers (${misTriggers.size})",
                color = GlassTextTertiary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )

            if (transitions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 110.dp)
                ) {
                    items(transitions.reversed()) { t ->
                        Text(
                            text = "${t.from} -> ${t.to} @ ${t.ts}ms (frames=${t.frames})",
                            color = GlassSuccess,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    items(misTriggers.reversed()) { m ->
                        Text(
                            text = "[MIS-TRIGGER] ${m.candidate} (${m.matchedFrames}/${m.required}) @ ${m.ts}ms",
                            color = GlassWarning,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}
