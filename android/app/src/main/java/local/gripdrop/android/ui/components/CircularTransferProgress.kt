package local.gripdrop.android.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.ui.theme.LocalGripDropTokens

/**
 * Circular progress ring with speed (MB/s), ETA calculation,
 * and >=48dp Pause/Resume/Cancel controls matching Overcut theme tokens.
 */
@Composable
fun CircularTransferProgress(
    modifier: Modifier = Modifier,
    fileName: String,
    percent: Double,
    bytesTransferred: Long,
    totalBytes: Long,
    bytesPerSecond: Long,
    isPaused: Boolean,
    isCompleted: Boolean = false,
    onTogglePause: () -> Unit,
    onCancel: () -> Unit,
    onOpenCompleted: (() -> Unit)? = null,
    onBackToDesk: (() -> Unit)? = null
) {
    val tokens = LocalGripDropTokens.current
    val effectivePercent = if (isCompleted) 100.0 else percent
    val effectiveBytesDone = if (isCompleted && totalBytes > 0) totalBytes else bytesTransferred
    val animatedProgress by animateFloatAsState(
        targetValue = (effectivePercent / 100.0).toFloat().coerceIn(0f, 1f),
        label = "transferRingProgress"
    )

    val speedMbS = bytesPerSecond / (1024.0 * 1024.0)
    val formattedSpeed = if (speedMbS >= 1.0) {
        String.format("%.1f MB/s", speedMbS)
    } else {
        String.format("%.0f KB/s", bytesPerSecond / 1024.0)
    }

    val remainingBytes = (totalBytes - effectiveBytesDone).coerceAtLeast(0L)
    val etaSeconds = if (bytesPerSecond > 0) remainingBytes / bytesPerSecond else 0L
    val formattedEta = when {
        isCompleted -> "Transfer Complete"
        isPaused -> "Paused"
        bytesPerSecond <= 0 -> "Calculating ETA..."
        etaSeconds < 60 -> "ETA: ${etaSeconds}s"
        else -> "ETA: ${etaSeconds / 60}m ${etaSeconds % 60}s"
    }

    val formattedTotal = when {
        totalBytes < 1024 * 1024 -> String.format("%.1f KB", totalBytes / 1024.0)
        totalBytes < 1024 * 1024 * 1024 -> String.format("%.1f MB", totalBytes / (1024.0 * 1024.0))
        else -> String.format("%.2f GB", totalBytes / (1024.0 * 1024.0 * 1024.0))
    }
    val formattedCurrent = when {
        effectiveBytesDone < 1024 * 1024 -> String.format("%.1f KB", effectiveBytesDone / 1024.0)
        effectiveBytesDone < 1024 * 1024 * 1024 -> String.format("%.1f MB", effectiveBytesDone / (1024.0 * 1024.0))
        else -> String.format("%.2f GB", effectiveBytesDone / (1024.0 * 1024.0 * 1024.0))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.cardRadius))
            .background(tokens.surface)
            .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.cardRadius))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = fileName,
            color = tokens.fg,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "$formattedCurrent / $formattedTotal",
            color = tokens.fgSecondary,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(24.dp))

        Box(
            modifier = Modifier
                .size(190.dp)
                .semantics {
                    contentDescription = "Transfer progress ${percent.toInt()} percent, $formattedSpeed, $formattedEta"
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 12.dp.toPx()
                val diameter = size.minDimension - strokeWidth
                val topLeft = Offset(strokeWidth / 2, strokeWidth / 2)
                val arcSize = Size(diameter, diameter)

                drawArc(
                    color = tokens.surfaceElevated,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth)
                )

                drawArc(
                    color = if (isCompleted) tokens.success else tokens.accent,
                    startAngle = -90f,
                    sweepAngle = animatedProgress * 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${effectivePercent.toInt()}%",
                    color = if (isCompleted) tokens.success else tokens.fg,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        isCompleted -> "DONE"
                        isPaused -> "PAUSED"
                        else -> formattedSpeed
                    },
                    color = when {
                        isCompleted -> tokens.success
                        isPaused -> tokens.warning
                        else -> tokens.fg
                    },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = formattedEta,
                    color = tokens.fgTertiary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isCompleted) {
                if (onOpenCompleted != null) {
                    Button(
                        onClick = onOpenCompleted,
                        colors = ButtonDefaults.buttonColors(containerColor = tokens.ctaBg),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = null,
                            tint = tokens.ctaFg,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open File", color = tokens.ctaFg, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                }
                if (onBackToDesk != null) {
                    Button(
                        onClick = onBackToDesk,
                        colors = ButtonDefaults.buttonColors(containerColor = tokens.surfaceElevated),
                        border = BorderStroke(1.dp, tokens.border),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = tokens.fg,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Back to Desk", color = tokens.fg, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                Button(
                    onClick = onTogglePause,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isPaused) tokens.accent else tokens.surfaceElevated
                    ),
                    shape = RoundedCornerShape(tokens.controlRadius),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .semantics { contentDescription = if (isPaused) "Resume transfer" else "Pause transfer" }
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = null,
                        tint = if (isPaused) tokens.onAccent else tokens.fg
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isPaused) "Resume" else "Pause",
                        color = if (isPaused) tokens.onAccent else tokens.fg,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Button(
                    onClick = onCancel,
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.error.copy(alpha = 0.16f)),
                    shape = RoundedCornerShape(tokens.controlRadius),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .semantics { contentDescription = "Cancel transfer" }
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        tint = tokens.error
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Cancel",
                        color = tokens.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
