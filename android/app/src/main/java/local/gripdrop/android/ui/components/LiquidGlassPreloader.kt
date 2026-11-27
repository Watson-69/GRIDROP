package local.gripdrop.android.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import local.gripdrop.android.ui.theme.LocalGripDropTokens
import kotlin.math.floor
import kotlin.math.pow

/**
 * Overcut-Inspired Unified Preloader:
 * - Adapts live to Graphite / Bone Ink / Signal Blue tokens
 * - Exact Registration-Cut GripDropAppLogo inside framed centerpiece
 * - Top-left architectural GRIPDROP® mark + 3dp rule + bottom-right rolling odometer (000% -> 100%)
 */
@Composable
fun LiquidGlassPreloader(
    modifier: Modifier = Modifier,
    onComplete: () -> Unit
) {
    val tokens = LocalGripDropTokens.current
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
                animationSpec = tween(durationMillis = 1200, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
            )
        }
        dropProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
        )
        spreadProgress.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow)
        )
        launch { skyGlow.animateTo(1f, animationSpec = tween(durationMillis = 480)) }
        sheenProgress.animateTo(
            targetValue = 2f,
            animationSpec = tween(durationMillis = 520, easing = LinearOutSlowInEasing)
        )
        countJob.join()
        delay(240)
        fadeOut.animateTo(0f, animationSpec = tween(durationMillis = 280))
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
            .background(tokens.bg)
            .alpha(fadeOut.value)
            .clickable { onComplete() }
            .semantics { contentDescription = "GripDrop startup intro, tap anywhere to skip" }
    ) {
        // Subtle Signal Blue radial field
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .alpha(skyGlow.value * 0.45f)
        ) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        tokens.accent.copy(alpha = 0.28f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.44f),
                    radius = size.maxDimension * 0.6f
                )
            )
        }

        // Top-Left Swiss Wordmark + 3dp Rule
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 24.dp, top = (48 - spreadProgress.value * 16).dp)
        ) {
            Text(
                text = "GRIPDROP®",
                color = tokens.fg.copy(alpha = dropProgress.value.coerceIn(0f, 1f)),
                fontSize = (34 - spreadProgress.value * 8).sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1.2).sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .width((120 * spreadProgress.value).dp)
                    .height(3.dp)
                    .background(tokens.accent)
            )
            if (spreadProgress.value > 0.45f) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "DIRECT LAN • ZERO CLOUD",
                    color = tokens.fgSecondary.copy(alpha = ((spreadProgress.value - 0.45f) * 2f).coerceIn(0f, 1f)),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
            }
        }

        // Centerpiece: Exact Registration-Cut GripDropAppLogo
        Box(modifier = Modifier.align(Alignment.Center), contentAlignment = Alignment.Center) {
            if (spreadProgress.value > 0.08f) {
                Canvas(
                    modifier = Modifier
                        .size(250.dp)
                        .scale(0.85f + spreadProgress.value * 0.45f)
                        .alpha(1f - spreadProgress.value * 0.8f)
                ) {
                    drawCircle(
                        color = tokens.accent.copy(alpha = 0.35f),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            Box(
                modifier = Modifier
                    .offset(y = (-100 * (1f - dropProgress.value)).dp)
                    .scale(0.45f + spreadProgress.value * 0.55f)
                    .size(144.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(tokens.surface)
                    .border(BorderStroke(1.5.dp, tokens.border), RoundedCornerShape(32.dp)),
                contentAlignment = Alignment.Center
            ) {
                GripDropAppLogo(
                    modifier = Modifier.size(116.dp),
                    sheenOffset = sheenProgress.value
                )
            }
        }

        // Bottom-Right Rolling Odometer Counter
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 36.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = "LINK READY",
                color = tokens.fgTertiary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.6.sp
            )
            Row(verticalAlignment = Alignment.Bottom) {
                listOf(2, 1, 0).forEach { place ->
                    Text(
                        text = odometerDigit(place).toString(),
                        color = tokens.fg,
                        fontSize = 38.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1).sp
                    )
                }
                Text(
                    text = "%",
                    color = tokens.accent,
                    fontSize = 18.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 3.dp, bottom = 6.dp)
                )
            }
        }

        Text(
            text = "TAP TO SKIP",
            color = tokens.fgTertiary.copy(alpha = 0.8f),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.4.sp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 24.dp, bottom = 42.dp)
        )
    }
}
