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
import local.gripdrop.android.ui.theme.LocalGripDropTokens

/**
 * Redesigned GripDrop Interlocking Drop-Link Brand Mark:
 * - Zero crosshairs/targets: modern dual-node chamfered dock brackets + central drop diamond
 * - Dynamically mirrors the active theme (Aurora / Ember / Glacier / Verdant)
 */
@Composable
fun GripDropAppLogo(
    modifier: Modifier = Modifier.size(44.dp),
    sheenOffset: Float = -1f
) {
    val tokens = LocalGripDropTokens.current

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val s = minOf(w, h)
        val ox = (w - s) / 2f
        val oy = (h - s) / 2f
        fun pt(nx: Float, ny: Float) = Offset(ox + nx * s, oy + ny * s)

        val chassisColor = tokens.bg
        val borderColor = tokens.border
        val primaryFg = tokens.fg
        val accent = tokens.accent
        val accentSecondary = tokens.accentSecondary

        val inset = s * 0.03f
        val rectSize = Size(s - inset * 2f, s - inset * 2f)
        val rectTopLeft = Offset(ox + inset, oy + inset)
        val corner = s * 0.22f

        // 1. Deep obsidian chassis with subtle bevel border
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(tokens.surfaceElevated, chassisColor),
                center = pt(0.35f, 0.30f),
                radius = s * 0.78f
            ),
            topLeft = rectTopLeft,
            size = rectSize,
            cornerRadius = CornerRadius(corner, corner)
        )
        drawRoundRect(
            color = borderColor,
            topLeft = rectTopLeft,
            size = rectSize,
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = (s * 0.018f).coerceAtLeast(1f))
        )

        // 2. Subtle diagonal peer bridge line
        drawLine(
            color = borderColor,
            start = pt(0.30f, 0.70f),
            end = pt(0.70f, 0.30f),
            strokeWidth = (s * 0.018f).coerceAtLeast(1f),
            cap = StrokeCap.Round
        )

        // 3. Upper-Left Peer Dock Bracket (high-contrast foreground)
        val topLeftDock = Path().apply {
            moveTo(ox + 0.21f * s, oy + 0.54f * s)
            lineTo(ox + 0.21f * s, oy + 0.295f * s)
            lineTo(ox + 0.295f * s, oy + 0.21f * s)
            lineTo(ox + 0.555f * s, oy + 0.21f * s)
            lineTo(ox + 0.555f * s, oy + 0.31f * s)
            lineTo(ox + 0.34f * s, oy + 0.31f * s)
            lineTo(ox + 0.31f * s, oy + 0.34f * s)
            lineTo(ox + 0.31f * s, oy + 0.54f * s)
            close()
        }
        drawPath(topLeftDock, color = primaryFg)

        // 4. Lower-Right Peer Dock Bracket (theme accent)
        val bottomRightDock = Path().apply {
            moveTo(ox + 0.79f * s, oy + 0.46f * s)
            lineTo(ox + 0.79f * s, oy + 0.705f * s)
            lineTo(ox + 0.705f * s, oy + 0.79f * s)
            lineTo(ox + 0.445f * s, oy + 0.79f * s)
            lineTo(ox + 0.445f * s, oy + 0.69f * s)
            lineTo(ox + 0.66f * s, oy + 0.69f * s)
            lineTo(ox + 0.69f * s, oy + 0.66f * s)
            lineTo(ox + 0.69f * s, oy + 0.46f * s)
            close()
        }
        drawPath(
            bottomRightDock,
            brush = Brush.linearGradient(
                colors = listOf(accent, accentSecondary),
                start = pt(0.45f, 0.45f),
                end = pt(0.80f, 0.80f)
            )
        )

        // 5. Central Aerodynamic Drop-Payload Diamond + Inner Core
        val outerDrop = Path().apply {
            moveTo(ox + 0.50f * s, oy + 0.305f * s)
            lineTo(ox + 0.66f * s, oy + 0.47f * s)
            lineTo(ox + 0.50f * s, oy + 0.695f * s)
            lineTo(ox + 0.34f * s, oy + 0.47f * s)
            close()
        }
        drawPath(
            outerDrop,
            brush = Brush.verticalGradient(
                colors = listOf(primaryFg, accent),
                startY = oy + 0.305f * s,
                endY = oy + 0.695f * s
            )
        )

        val innerCut = Path().apply {
            moveTo(ox + 0.50f * s, oy + 0.405f * s)
            lineTo(ox + 0.57f * s, oy + 0.475f * s)
            lineTo(ox + 0.50f * s, oy + 0.575f * s)
            lineTo(ox + 0.43f * s, oy + 0.475f * s)
            close()
        }
        drawPath(innerCut, color = chassisColor)

        val coreDiamond = Path().apply {
            moveTo(ox + 0.50f * s, oy + 0.438f * s)
            lineTo(ox + 0.538f * s, oy + 0.476f * s)
            lineTo(ox + 0.50f * s, oy + 0.53f * s)
            lineTo(ox + 0.462f * s, oy + 0.476f * s)
            close()
        }
        drawPath(coreDiamond, color = primaryFg)

        // 6. Twin Paired Link Nodes
        val nodeR = (s * 0.041f).coerceAtLeast(1.4f)
        drawCircle(color = accent, radius = nodeR, center = pt(0.70f, 0.30f))
        drawCircle(color = primaryFg, radius = nodeR, center = pt(0.30f, 0.70f))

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
