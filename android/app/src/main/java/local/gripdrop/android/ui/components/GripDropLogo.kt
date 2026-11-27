package local.gripdrop.android.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * Overcut-inspired GripDrop Registration-Cut Mark matching gripdrop-icon.svg,
 * Android adaptive launcher icon, and Windows GripDrop.ico.
 */
@Composable
fun GripDropAppLogo(
    modifier: Modifier = Modifier.size(44.dp),
    sheenOffset: Float = -1f
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val s = minOf(w, h)
        val cx = w / 2f
        val cy = h / 2f

        val chassisColor = Color(0xFF111112)
        val boneColor = Color(0xFFE8E4DC)
        val signalColor = Color(0xFF0032FF)
        val hairlineColor = Color(0xFF2C2C30)

        val inset = s * 0.03f
        val rectSize = Size(s - inset * 2, s - inset * 2)
        val rectTopLeft = Offset(cx - rectSize.width / 2f, cy - rectSize.height / 2f)
        val corner = s * 0.22f

        // 1. Graphite chassis
        drawRoundRect(
            color = chassisColor,
            topLeft = rectTopLeft,
            size = rectSize,
            cornerRadius = CornerRadius(corner, corner)
        )
        drawRoundRect(
            color = hairlineColor,
            topLeft = rectTopLeft,
            size = rectSize,
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = (s * 0.014f).coerceAtLeast(1f))
        )

        // 2. N/E/S/W architectural registration crosshairs
        val regStroke = (s * 0.034f).coerceAtLeast(1.4f)
        val outer = s * 0.365f
        val inner = s * 0.25f
        drawLine(boneColor, Offset(cx, cy - outer), Offset(cx, cy - inner), strokeWidth = regStroke, cap = StrokeCap.Square)
        drawLine(boneColor, Offset(cx, cy + inner), Offset(cx, cy + outer), strokeWidth = regStroke, cap = StrokeCap.Square)
        drawLine(boneColor, Offset(cx - outer, cy), Offset(cx - inner, cy), strokeWidth = regStroke, cap = StrokeCap.Square)
        drawLine(boneColor, Offset(cx + inner, cy), Offset(cx + outer, cy), strokeWidth = regStroke, cap = StrokeCap.Square)

        // 3. Signal Blue precision halo ring
        val ringR = s * 0.238f
        drawCircle(
            color = signalColor,
            radius = ringR,
            center = Offset(cx, cy),
            style = Stroke(width = (s * 0.044f).coerceAtLeast(1.8f))
        )

        // 4. Central minimalist droplet
        val topY = cy - s * 0.19f
        val shoulderY = cy - s * 0.025f
        val bottomY = cy + s * 0.135f
        val halfW = s * 0.115f

        val dropPath = Path().apply {
            moveTo(cx, topY)
            lineTo(cx + halfW, shoulderY)
            cubicTo(
                cx + halfW * 1.18f, cy + s * 0.015f,
                cx + halfW * 1.12f, cy + s * 0.08f,
                cx + halfW * 0.86f, cy + s * 0.105f
            )
            cubicTo(cx + halfW * 0.55f, bottomY, cx + halfW * 0.28f, bottomY, cx, bottomY)
            cubicTo(cx - halfW * 0.28f, bottomY, cx - halfW * 0.55f, bottomY, cx - halfW * 0.86f, cy + s * 0.105f)
            cubicTo(cx - halfW * 1.12f, cy + s * 0.08f, cx - halfW * 1.18f, cy + s * 0.015f, cx - halfW, shoulderY)
            close()
        }
        drawPath(path = dropPath, color = boneColor)

        // 5. Cut-twice diagonal slice + Signal anchor dot
        val cutSpan = s * 0.155f
        drawLine(
            color = chassisColor,
            start = Offset(cx - cutSpan, cy + cutSpan),
            end = Offset(cx + cutSpan, cy - cutSpan),
            strokeWidth = (s * 0.052f).coerceAtLeast(2.2f),
            cap = StrokeCap.Square
        )
        drawLine(
            color = signalColor,
            start = Offset(cx - cutSpan * 0.94f, cy + cutSpan * 0.94f),
            end = Offset(cx + cutSpan * 0.94f, cy - cutSpan * 0.94f),
            strokeWidth = (s * 0.026f).coerceAtLeast(1.2f),
            cap = StrokeCap.Square
        )
        drawCircle(
            color = signalColor,
            radius = (s * 0.024f).coerceAtLeast(1.3f),
            center = Offset(cx, cy)
        )

        if (sheenOffset in 0f..1f) {
            val sx = rectTopLeft.x + rectSize.width * sheenOffset
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, Color(0x44FFFFFF), Color.Transparent),
                    startX = sx - s * 0.14f,
                    endX = sx + s * 0.14f
                ),
                start = Offset(sx - s * 0.24f, rectTopLeft.y + rectSize.height),
                end = Offset(sx + s * 0.24f, rectTopLeft.y),
                strokeWidth = s * 0.18f
            )
        }
    }
}
