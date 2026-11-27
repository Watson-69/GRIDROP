package local.gripdrop.android.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.gripdrop.android.ui.theme.*
import kotlin.math.floor
import kotlin.math.pow

/**
 * Unified Preloader:
 * - Centerpiece matches the exact GripDrop App Icon (GripDropAppLogo: Halo Ring + Liquid Droplet)
 *   housed inside a Liquid Glass squircle that dives into the framed workspace.
 * - Top-left rising editorial wordmark + bottom-right mechanical odometer (000% -> 100%).
 */
@Composable
fun LiquidGlassPreloader(
    modifier: Modifier = Modifier,
    onComplete: () -> Unit
) {
    val dropProgress = remember { Animatable(0f) }
    val spreadProgress = remember { Animatable(0f) }
    val sheenProgress = remember { Animatable(-1f) }
    val countAnim = remember { Animatable(0f) }
    val skyGlow = remember { Animatable(0f) }
    val fadeOut = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        val countJob = launch {
            countAnim.animateTo(
                targetValue = 100f,
                animationSpec = tween(durationMillis = 1200, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
            )
        }
        dropProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing)
        )
        spreadProgress.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow)
        )
        launch { skyGlow.animateTo(1f, animationSpec = tween(durationMillis = 500)) }
        sheenProgress.animateTo(
            targetValue = 2f,
            animationSpec = tween(durationMillis = 550, easing = LinearOutSlowInEasing)
        )
        countJob.join()
        delay(260)
        fadeOut.animateTo(0f, animationSpec = tween(durationMillis = 320))
        onComplete()
    }

    val c = countAnim.value
    fun odometerDigit(place: Int): Int {
        val unit = 10.0.pow(place).toFloat()
        val whole = floor(c / unit).toInt()
        return if (c >= 99.9f && place == 2) 1 else whole % 10
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(GlassBackground)
            .alpha(fadeOut.value)
            .clickable { onComplete() }
            .semantics { contentDescription = "GripDrop startup intro, tap anywhere to skip" }
    ) {
        // Atmospheric sunset/aurora halo bloom fading in
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .alpha(skyGlow.value * 0.55f)
        ) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        GlassAccentCyan.copy(alpha = 0.28f),
                        GlassAccentViolet.copy(alpha = 0.22f),
                        GlassAccentAmber.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.42f),
                    radius = size.maxDimension * 0.65f
                )
            )
        }

        // Top-Left Editorial Wordmark
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 24.dp, top = (44 - spreadProgress.value * 14).dp)
        ) {
            Text(
                text = "GripDrop.",
                color = GlassTextPrimary.copy(alpha = dropProgress.value.coerceIn(0f, 1f)),
                fontFamily = FontFamily.Serif,
                fontSize = (40 - spreadProgress.value * 14).sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = (-0.8).sp
            )
            if (spreadProgress.value > 0.45f) {
                Text(
                    text = "Direct LAN • Zero Cloud",
                    color = GlassAccentCyan.copy(alpha = ((spreadProgress.value - 0.45f) * 2f).coerceIn(0f, 1f)),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
            }
        }

        // Centerpiece: Exact GripDrop App Icon inside Liquid Glass Squircle
        Box(modifier = Modifier.align(Alignment.Center), contentAlignment = Alignment.Center) {
            if (spreadProgress.value > 0.08f) {
                Canvas(
                    modifier = Modifier
                        .size(280.dp)
                        .scale(0.85f + spreadProgress.value * 0.55f)
                        .alpha(1f - spreadProgress.value * 0.78f)
                ) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                GlassAccentCyan.copy(alpha = 0.32f),
                                GlassAccentAmber.copy(alpha = 0.14f),
                                Color.Transparent
                            )
                        ),
                        radius = size.minDimension / 2
                    )
                    drawCircle(
                        color = GlassAccentCyan.copy(alpha = 0.45f),
                        radius = size.minDimension / 2,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            val boxSize = (64 + spreadProgress.value * 96).dp
            val cornerRadius = (48 - spreadProgress.value * 12).coerceAtLeast(32f).dp

            Box(
                modifier = Modifier
                    .size(boxSize)
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF0A0E17),
                                Color(0xFF111827)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                GripDropAppLogo(
                    modifier = Modifier.fillMaxSize(0.88f),
                    sheenOffset = sheenProgress.value
                )
            }
        }

        // Bottom-Right Mechanical Odometer Counter
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 36.dp)
        ) {
            Text(
                text = "INITIALIZING P2P RING",
                color = GlassTextTertiary,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.6.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "${odometerDigit(2)}${odometerDigit(1)}${odometerDigit(0)}",
                    color = GlassTextPrimary,
                    fontSize = 48.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-2).sp
                )
                Text(
                    text = "%",
                    color = GlassAccentCyan,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(start = 4.dp, bottom = 9.dp)
                )
            }
        }

        Text(
            text = "Tap to skip",
            color = GlassTextTertiary,
            fontSize = 11.sp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 24.dp, bottom = 44.dp)
        )
    }
}
