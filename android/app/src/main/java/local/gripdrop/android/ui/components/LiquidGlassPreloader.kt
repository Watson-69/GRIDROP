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
import androidx.compose.ui.graphics.PathEffect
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
import kotlin.math.roundToInt

/**
 * Theme-Aware Geometric LAN P2P Preloader:
 * - Zero purple elements: strictly pulls background, surface, border & accent from active theme
 *   (Aurora / Ember / Glacier / Verdant)
 * - Concentric dashed LAN radar pulse + directional packet sweep across the Interlocking Drop-Link mark
 * - Rolling monospace link odometer (000% -> 100%)
 */
@Composable
fun LiquidGlassPreloader(
    modifier: Modifier = Modifier,
    onComplete: () -> Unit
) {
    val tokens = LocalGripDropTokens.current
    val dropProgress = remember { Animatable(0f) }
    val radarExpand = remember { Animatable(0f) }
    val sheenProgress = remember { Animatable(-1f) }
    val countAnim = remember { Animatable(0f) }
    val ambientGlow = remember { Animatable(0f) }
    val fadeOut = remember { Animatable(1f) }

    val scope = rememberCoroutineScope()
    var isDismissing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val countJob = launch {
            countAnim.animateTo(
                targetValue = 100f,
                animationSpec = tween(durationMillis = 1850, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
            )
        }
        launch { ambientGlow.animateTo(1f, animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing)) }
        launch {
            dropProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 620, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
            )
        }
        launch {
            delay(220)
            radarExpand.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 900, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
            )
        }
        val sheenJob = launch {
            delay(850)
            sheenProgress.animateTo(
                targetValue = 1.6f,
                animationSpec = tween(durationMillis = 800, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
            )
        }
        countJob.join()
        sheenJob.join()
        delay(90)
        if (!isDismissing) {
            isDismissing = true
            fadeOut.animateTo(0f, animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing))
            onComplete()
        }
    }

    val displayPct = countAnim.value.roundToInt().coerceIn(0, 100)
    val pctText = String.format("%03d", displayPct)
    val exitScale = 1f + (1f - fadeOut.value) * 0.03f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bg.copy(alpha = fadeOut.value))
            .statusBarsPadding()
            .navigationBarsPadding()
            .alpha(fadeOut.value)
            .scale(exitScale)
            .clickable {
                if (!isDismissing) {
                    isDismissing = true
                    scope.launch {
                        fadeOut.animateTo(0f, animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing))
                        onComplete()
                    }
                }
            }
            .semantics { contentDescription = "GripDrop startup intro, tap anywhere to skip" }
    ) {
        // Active-Theme Radial LAN Field Glow
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .alpha(ambientGlow.value * 0.55f)
        ) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        tokens.accent.copy(alpha = 0.24f),
                        tokens.accentSecondary.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.45f),
                    radius = size.maxDimension * 0.58f
                )
            )
        }

        // Top-Left Theme-Matched Brand Wordmark + Accent Rule
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 24.dp, top = (36 - radarExpand.value * 10).dp)
        ) {
            Text(
                text = "GRIPDROP®",
                color = tokens.fg.copy(alpha = dropProgress.value.coerceIn(0f, 1f)),
                fontSize = (32 - radarExpand.value * 6).sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1.1).sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .width((124 * (0.2f + 0.8f * dropProgress.value)).dp)
                    .height(3.dp)
                    .background(tokens.accent)
            )
            if (dropProgress.value > 0.35f) {
                Spacer(modifier = Modifier.height(7.dp))
                Text(
                    text = "${tokens.preset.displayName.uppercase()} EDITION • E2E LAN",
                    color = tokens.fgSecondary.copy(alpha = ((dropProgress.value - 0.35f) * 1.6f).coerceIn(0f, 1f)),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
            }
        }

        // Centerpiece: Concentric Peer-to-Peer Radar Rings + Interlocking Drop-Link Mark
        Box(modifier = Modifier.align(Alignment.Center), contentAlignment = Alignment.Center) {
            if (radarExpand.value > 0.04f) {
                Canvas(
                    modifier = Modifier
                        .size(276.dp)
                        .scale(0.62f + radarExpand.value * 0.52f)
                        .alpha((1f - radarExpand.value * 0.82f).coerceAtLeast(0.06f))
                ) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                    drawCircle(
                        color = tokens.accent.copy(alpha = 0.55f),
                        style = Stroke(width = 1.8.dp.toPx(), pathEffect = dash)
                    )
                    drawCircle(
                        color = tokens.accentSecondary.copy(alpha = 0.30f),
                        radius = size.minDimension * 0.37f,
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                }
            }

            Box(
                modifier = Modifier
                    .offset(y = (-64 * (1f - dropProgress.value)).dp)
                    .scale(0.55f + dropProgress.value * 0.45f)
                    .size(144.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(tokens.surface)
                    .border(BorderStroke(1.5.dp, tokens.border), RoundedCornerShape(32.dp)),
                contentAlignment = Alignment.Center
            ) {
                GripDropAppLogo(
                    modifier = Modifier.size(114.dp),
                    sheenOffset = sheenProgress.value
                )
            }
        }

        // Bottom-Left Skip Hint
        Text(
            text = "TAP TO SKIP",
            color = tokens.fgTertiary,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.3.sp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 24.dp, bottom = 36.dp)
        )

        // Bottom-Right Monospace Link Counter
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 30.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = "MESH LINK",
                color = tokens.fgTertiary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.6.sp
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = pctText,
                    color = tokens.fg,
                    fontSize = 36.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1).sp
                )
                Text(
                    text = "%",
                    color = tokens.accent,
                    fontSize = 16.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 3.dp, bottom = 7.dp)
                )
            }
        }
    }
}
