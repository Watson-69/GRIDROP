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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

/**
 * Crisp precision-cut GripDrop emblem matching gripdrop-icon.svg,
 * Android adaptive launcher icon, and Windows GripDrop.ico.
 */
@Composable
fun GripDropAppLogo(
    modifier: Modifier = Modifier.size(48.dp),
    sheenOffset: Float = -1f
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val s = minOf(w, h)
        val cx = w / 2f
        val cy = h / 2f

        // 1. Obsidian squircle chassis
        val corner = s * 0.22f
        val inset = s * 0.04f
        val rectSize = Size(s - inset * 2, s - inset * 2)
        val rectTopLeft = Offset(cx - rectSize.width / 2f, cy - rectSize.height / 2f)

        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF070B12), Color(0xFF0D1524), Color(0xFF080D17)),
                start = rectTopLeft,
                end = Offset(rectTopLeft.x + rectSize.width, rectTopLeft.y + rectSize.height)
            ),
            topLeft = rectTopLeft,
            size = rectSize,
            cornerRadius = CornerRadius(corner, corner)
        )

        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xF238BDF8), Color(0xBF6366F1), Color(0xE622D3EE)),
                start = rectTopLeft,
                end = Offset(rectTopLeft.x + rectSize.width, rectTopLeft.y + rectSize.height)
            ),
            topLeft = rectTopLeft,
            size = rectSize,
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = (s * 0.025f).coerceAtLeast(1.2f))
        )

        // Subtle cyan radial core glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x3838BDF8), Color.Transparent),
                center = Offset(cx, cy - s * 0.02f),
                radius = s * 0.38f
            ),
            radius = s * 0.38f,
            center = Offset(cx, cy - s * 0.02f)
        )

        // 2. Segmented outer precision reticle
        val reticleR = s * 0.33f
        drawCircle(
            color = Color(0xFF1E293B),
            radius = reticleR,
            center = Offset(cx, cy),
            style = Stroke(
                width = (s * 0.012f).coerceAtLeast(1f),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(s * 0.07f, s * 0.028f), 0f)
            )
        )
        drawArc(
            color = Color(0xFF38BDF8),
            startAngle = 205f,
            sweepAngle = 88f,
            useCenter = false,
            topLeft = Offset(cx - reticleR, cy - reticleR),
            size = Size(reticleR * 2, reticleR * 2),
            style = Stroke(width = (s * 0.018f).coerceAtLeast(1.2f), cap = StrokeCap.Round)
        )
        drawArc(
            color = Color(0xFF6366F1),
            startAngle = 25f,
            sweepAngle = 88f,
            useCenter = false,
            topLeft = Offset(cx - reticleR, cy - reticleR),
            size = Size(reticleR * 2, reticleR * 2),
            style = Stroke(width = (s * 0.018f).coerceAtLeast(1.2f), cap = StrokeCap.Round)
        )

        // 3. Tilted orbital arc
        rotate(degrees = -18f, pivot = Offset(cx, cy + s * 0.015f)) {
            val rx = s * 0.365f
            val ry = s * 0.128f
            drawOval(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0x2838BDF8), Color(0xF038BDF8), Color(0x33818CF8)),
                    start = Offset(cx - rx, cy),
                    end = Offset(cx + rx, cy)
                ),
                topLeft = Offset(cx - rx, cy + s * 0.015f - ry),
                size = Size(rx * 2, ry * 2),
                style = Stroke(width = (s * 0.022f).coerceAtLeast(1.2f))
            )
        }

        // 4. Precision faceted droplet
        val topY = cy - s * 0.28f
        val shoulderY = cy - s * 0.028f
        val bottomY = cy + s * 0.255f
        val halfW = s * 0.19f

        val dropPath = Path().apply {
            moveTo(cx, topY)
            lineTo(cx + halfW * 0.94f, shoulderY)
            cubicTo(
                cx + halfW * 1.15f, cy + s * 0.03f,
                cx + halfW * 1.1f, cy + s * 0.12f,
                cx + halfW * 0.84f, cy + s * 0.18f
            )
            cubicTo(
                cx + halfW * 0.6f, bottomY,
                cx + halfW * 0.32f, bottomY,
                cx, bottomY
            )
            cubicTo(
                cx - halfW * 0.32f, bottomY,
                cx - halfW * 0.6f, bottomY,
                cx - halfW * 0.84f, cy + s * 0.18f
            )
            cubicTo(
                cx - halfW * 1.1f, cy + s * 0.12f,
                cx - halfW * 1.15f, cy + s * 0.03f,
                cx - halfW * 0.94f, shoulderY
            )
            close()
        }

        drawPath(
            path = dropPath,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFFE0F2FE), Color(0xFF38BDF8), Color(0xFF3B82F6)),
                startY = topY,
                endY = bottomY
            )
        )
        drawPath(
            path = dropPath,
            color = Color(0xCCBAE6FD),
            style = Stroke(width = (s * 0.012f).coerceAtLeast(0.8f), join = StrokeJoin.Round)
        )

        // Left specular facet
        val facetPath = Path().apply {
            moveTo(cx, topY)
            lineTo(cx, bottomY)
            cubicTo(
                cx - halfW * 0.32f, bottomY,
                cx - halfW * 0.6f, bottomY,
                cx - halfW * 0.84f, cy + s * 0.18f
            )
            cubicTo(
                cx - halfW * 1.1f, cy + s * 0.12f,
                cx - halfW * 1.15f, cy + s * 0.03f,
                cx - halfW * 0.94f, shoulderY
            )
            close()
        }
        drawPath(path = facetPath, color = Color(0x24FFFFFF))

        // Crisp transfer vector chevron & dot
        val chev = Path().apply {
            moveTo(cx - s * 0.062f, cy + s * 0.02f)
            lineTo(cx, cy - s * 0.052f)
            lineTo(cx + s * 0.062f, cy + s * 0.02f)
        }
        drawPath(
            path = chev,
            color = Color(0xFFF8FAFC),
            style = Stroke(
                width = (s * 0.026f).coerceAtLeast(1.4f),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
        drawCircle(
            color = Color(0xFFF8FAFC),
            radius = (s * 0.018f).coerceAtLeast(1.2f),
            center = Offset(cx, cy + s * 0.105f)
        )

        if (sheenOffset in 0f..1f) {
            val sx = rectTopLeft.x + rectSize.width * sheenOffset
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, Color(0x55FFFFFF), Color.Transparent),
                    startX = sx - s * 0.16f,
                    endX = sx + s * 0.16f
                ),
                start = Offset(sx - s * 0.25f, rectTopLeft.y + rectSize.height),
                end = Offset(sx + s * 0.25f, rectTopLeft.y),
                strokeWidth = s * 0.2f
            )
        }
    }
}
