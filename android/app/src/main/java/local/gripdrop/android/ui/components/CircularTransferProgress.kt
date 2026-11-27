package local.gripdrop.android.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.ui.theme.*

/**
 * Circular progress ring with speed (MB/s), ETA calculation,
 * and Pause/Resume/Cancel controls.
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
    onTogglePause: () -> Unit,
    onCancel: () -> Unit
) {
    val animatedProgress by animateFloatAsState(
        targetValue = (percent / 100.0).toFloat().coerceIn(0f, 1f),
        label = "transferRingProgress"
    )

    val speedMbS = bytesPerSecond / (1024.0 * 1024.0)
    val formattedSpeed = if (speedMbS >= 1.0) {
        String.format("%.1f MB/s", speedMbS)
    } else {
        String.format("%.0f KB/s", bytesPerSecond / 1024.0)
    }

    val remainingBytes = (totalBytes - bytesTransferred).coerceAtLeast(0L)
    val etaSeconds = if (bytesPerSecond > 0) remainingBytes / bytesPerSecond else 0L
    val formattedEta = when {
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
        bytesTransferred < 1024 * 1024 -> String.format("%.1f KB", bytesTransferred / 1024.0)
        bytesTransferred < 1024 * 1024 * 1024 -> String.format("%.1f MB", bytesTransferred / (1024.0 * 1024.0))
        else -> String.format("%.2f GB", bytesTransferred / (1024.0 * 1024.0 * 1024.0))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(GlassSurface)
            .border(BorderStroke(1.dp, GlassBorder), RoundedCornerShape(24.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // File Name
        Text(
            text = fileName,
            color = GlassTextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "$formattedCurrent / $formattedTotal",
            color = GlassTextSecondary,
            fontSize = 13.sp
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Circular Progress Ring
        Box(
            modifier = Modifier
                .size(190.dp)
                .semantics {
                    contentDescription = "Transfer progress ${percent.toInt()} percent, $formattedSpeed, $formattedEta"
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 14.dp.toPx()
                val diameter = size.minDimension - strokeWidth
                val topLeft = Offset(strokeWidth / 2, strokeWidth / 2)
                val arcSize = Size(diameter, diameter)

                // Background track
                drawArc(
                    color = GlassSurfaceElevated,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth)
                )

                // Active progress arc
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(GlassAccentCyan, GlassAccentViolet, GlassAccentCyan)
                    ),
                    startAngle = -90f,
                    sweepAngle = animatedProgress * 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }

            // Central Stats
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${percent.toInt()}%",
                    color = GlassTextPrimary,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (isPaused) "PAUSED" else formattedSpeed,
                    color = if (isPaused) GlassWarning else GlassAccentCyan,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = formattedEta,
                    color = GlassTextTertiary,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Control Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Pause / Resume
            Button(
                onClick = onTogglePause,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isPaused) GlassAccentCyan else GlassSurfaceElevated
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .semantics { contentDescription = if (isPaused) "Resume transfer" else "Pause transfer" }
            ) {
                Icon(
                    imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    contentDescription = null,
                    tint = if (isPaused) GlassBackground else GlassTextPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isPaused) "Resume" else "Pause",
                    color = if (isPaused) GlassBackground else GlassTextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Cancel Button
            Button(
                onClick = onCancel,
                colors = ButtonDefaults.buttonColors(containerColor = GlassError.copy(alpha = 0.2f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .semantics { contentDescription = "Cancel transfer" }
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = null,
                    tint = GlassError
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Cancel",
                    color = GlassError,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
