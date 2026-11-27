package local.gripdrop.android.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import local.gripdrop.android.ui.theme.*

/**
 * Shared bespoke GripDrop App Icon vector composable:
 * Matches ic_launcher_foreground.xml on Android and GripDrop.ico on Windows,
 * uniting the Halo Ring + Liquid Droplet identity in both launcher and Preloader.
 */
@Composable
fun GripDropAppLogo(
    modifier: Modifier = Modifier,
    sheenOffset: Float = -1f
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val s = size.minDimension

        // 1. Chromatic Outer Halo Ring
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(GlassAccentCyan, GlassAccentViolet, GlassAccentAmber),
                start = Offset.Zero,
                end = Offset(w, h)
            ),
            radius = s * 0.34f,
            style = Stroke(width = s * 0.038f)
        )

        // 2. Tilted Orbital Halo Arc
        rotate(degrees = -14f, pivot = Offset(w * 0.5f, h * 0.52f)) {
            drawOval(
                color = GlassAccentCyan.copy(alpha = 0.72f),
                topLeft = Offset(w * 0.14f, h * 0.42f),
                size = Size(w * 0.72f, h * 0.22f),
                style = Stroke(width = s * 0.022f)
            )
        }

        // 3. Central Liquid Glass Droplet (exact match to ic_launcher_foreground.xml)
        val droplet = Path().apply {
            moveTo(w * 0.50f, h * 0.26f)
            cubicTo(
                w * 0.50f, h * 0.26f,
                w * 0.67f, h * 0.48f,
                w * 0.67f, h * 0.59f
            )
            cubicTo(
                w * 0.67f, h * 0.685f,
                w * 0.595f, h * 0.76f,
                w * 0.50f, h * 0.76f
            )
            cubicTo(
                w * 0.405f, h * 0.76f,
                w * 0.33f, h * 0.685f,
                w * 0.33f, h * 0.59f
            )
            cubicTo(
                w * 0.33f, h * 0.48f,
                w * 0.50f, h * 0.26f,
                w * 0.50f, h * 0.26f
            )
            close()
        }
        drawPath(
            path = droplet,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFBAE6FD), GlassAccentCyan, GlassAccentIndigo),
                start = Offset(w * 0.38f, h * 0.30f),
                end = Offset(w * 0.65f, h * 0.76f)
            )
        )

        // 4. Inner Specular Sheen Crescent
        val sheenCrescent = Path().apply {
            moveTo(w * 0.43f, h * 0.45f)
            quadraticTo(w * 0.39f, h * 0.52f, w * 0.41f, h * 0.60f)
        }
        drawPath(
            path = sheenCrescent,
            color = Color.White.copy(alpha = 0.85f),
            style = Stroke(width = s * 0.026f, cap = StrokeCap.Round)
        )

        // 5. Optional diagonal specular sheen sweep across glyph
        if (sheenOffset in -0.5f..1.5f) {
            val sheenX = w * sheenOffset
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                    start = Offset(sheenX - s * 0.18f, 0f),
                    end = Offset(sheenX + s * 0.18f, h)
                ),
                start = Offset(sheenX - s * 0.25f, 0f),
                end = Offset(sheenX + s * 0.25f, h),
                strokeWidth = s * 0.14f
            )
        }
    }
}
