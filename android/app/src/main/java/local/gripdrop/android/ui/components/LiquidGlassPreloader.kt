package local.gripdrop.android.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import local.gripdrop.android.ui.theme.*

/**
 * Liquid Glass Reveal Preloader per docs/UI_UX_DESIGN.md:
 * 1. Droplet drop with spring deceleration.
 * 2. Squircle spread & landing with chromatic dispersion rim lighting.
 * 3. Specular band sheen sweep at 45 degrees.
 * 4. Dissolve transition into the main workspace.
 */
@Composable
fun LiquidGlassPreloader(
    modifier: Modifier = Modifier,
    onComplete: () -> Unit
) {
    var animationState by remember { mutableStateOf(0) }

    // 1. Droplet descent (0f -> 1f)
    val dropProgress = remember { Animatable(0f) }
    // 2. Squircle expansion & ripple (0f -> 1f)
    val spreadProgress = remember { Animatable(0f) }
    // 3. Specular sheen sweep (-1f -> 2f)
    val sheenProgress = remember { Animatable(-1f) }
    // 4. Fade out
    val fadeOut = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        // Step 1: Droplet falling
        dropProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing)
        )
        animationState = 1

        // Step 2: Squircle spread & ripple
        spreadProgress.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow)
        )
        animationState = 2

        // Step 3: Specular light sheen
        sheenProgress.animateTo(
            targetValue = 2f,
            animationSpec = tween(durationMillis = 600, easing = LinearOutSlowInEasing)
        )
        animationState = 3

        delay(400)
        // Step 4: Dissolve
        fadeOut.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 350)
        )
        onComplete()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(GlassBackground)
            .alpha(fadeOut.value)
            .clickable { onComplete() }
            .semantics { contentDescription = "GripDrop loading sequence, tap to skip" },
        contentAlignment = Alignment.Center
    ) {
        // Backdrop ripple ring expanding
        if (spreadProgress.value > 0.1f) {
            Canvas(
                modifier = Modifier
                    .size(280.dp)
                    .scale(1f + spreadProgress.value * 0.4f)
                    .alpha(1f - spreadProgress.value * 0.8f)
            ) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            GlassAccentCyan.copy(alpha = 0.35f),
                            GlassAccentViolet.copy(alpha = 0.15f),
                            Color.Transparent
                        )
                    ),
                    radius = size.minDimension / 2
                )
                drawCircle(
                    color = GlassAccentCyan.copy(alpha = 0.4f),
                    radius = size.minDimension / 2,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        // Central Squircle / Droplet
        val boxWidth = if (animationState == 0) (40 + dropProgress.value * 20).dp else (120 + spreadProgress.value * 40).dp
        val boxHeight = if (animationState == 0) (40 + dropProgress.value * 20).dp else (120 + spreadProgress.value * 40).dp
        val cornerRadius = if (animationState == 0) 50.dp else ((50 - spreadProgress.value * 18).coerceAtLeast(28f)).dp

        Box(
            modifier = Modifier
                .size(boxWidth, boxHeight)
                .clip(RoundedCornerShape(cornerRadius))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            GlassSurfaceElevated.copy(alpha = 0.8f),
                            GlassSurface.copy(alpha = 0.6f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            // Chromatic dispersion rim highlight
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeW = 2.dp.toPx()
                // Top-left cyan highlight
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(GlassAccentCyan, GlassAccentViolet, GlassAccentAmber),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height)
                    ),
                    radius = size.minDimension / 2,
                    style = Stroke(width = strokeW)
                )

                // Specular sheen highlight sweep
                if (sheenProgress.value in -0.5f..1.5f) {
                    val sheenX = size.width * sheenProgress.value
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.6f),
                                Color.Transparent
                            ),
                            start = Offset(sheenX - 40f, 0f),
                            end = Offset(sheenX + 40f, size.height)
                        ),
                        start = Offset(sheenX - 60f, 0f),
                        end = Offset(sheenX + 60f, size.height),
                        strokeWidth = 24f
                    )
                }
            }

            // GripDrop Glyph & Title
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Air,
                    contentDescription = null,
                    tint = GlassAccentCyan,
                    modifier = Modifier.size(36.dp)
                )
                if (spreadProgress.value > 0.4f) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "GripDrop",
                        color = GlassTextPrimary,
                        fontSize = 15.sp,
                        letterSpacing = 1.sp
                    )
                }
            }
        }

        // Bottom skip text
        Text(
            text = "Tap anywhere to skip",
            color = GlassTextTertiary,
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 36.dp)
        )
    }
}
