package local.gripdrop.android.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import local.gripdrop.android.ui.theme.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

data class TrayFile(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val mime: String,
    val uriString: String = ""
) {
    val formattedSize: String
        get() = when {
            sizeBytes < 1024 -> "$sizeBytes B"
            sizeBytes < 1024 * 1024 -> String.format("%.1f KB", sizeBytes / 1024.0)
            sizeBytes < 1024 * 1024 * 1024 -> String.format("%.1f MB", sizeBytes / (1024.0 * 1024.0))
            else -> String.format("%.2f GB", sizeBytes / (1024.0 * 1024.0 * 1024.0))
        }

    val icon: ImageVector
        get() = when {
            mime.startsWith("image/") -> Icons.Default.Image
            mime.startsWith("video/") -> Icons.Default.Movie
            else -> Icons.Default.Description
        }
}

enum class ArtPreset(val colors: List<Color>, val displayName: String) {
    AURORA(AuroraColors, "Aurora"),
    EMBER(EmberColors, "Ember"),
    GLACIER(GlacierColors, "Glacier"),
    VERDANT(VerdantColors, "Verdant")
}

private fun shortestAngleDelta(target: Float, current: Float): Float {
    val twoPi = (2.0 * PI).toFloat()
    var diff = (target - current) % twoPi
    if (diff > PI.toFloat()) diff -= twoPi
    if (diff < -PI.toFloat()) diff += twoPi
    return diff
}

private fun findFrontCardIndex(ringYaw: Float, total: Int): Int {
    if (total <= 1) return 0
    var bestIdx = 0
    var bestCos = -2f
    for (i in 0 until total) {
        val theta = (2.0 * PI * i / total).toFloat() + ringYaw
        val c = cos(theta.toDouble()).toFloat()
        if (c > bestCos) {
            bestCos = c
            bestIdx = i
        }
    }
    return bestIdx
}

/**
 * Refined Spatial Drop Stage & Force-Momentum Halo Orbit Pocket:
 * - High-responsiveness VelocityTracker fling physics (swiping whips across multiple cards with inertia + magnetic detent)
 * - Strictly opaque layered card sheets sorted by orbital depth (zero overlapping ghost text)
 * - Zero idle CPU: settles into rest on the focused front card
 */
@Composable
fun GlassFolderCards(
    modifier: Modifier = Modifier,
    files: List<TrayFile>,
    selectedFileId: String? = null,
    isOpen: Boolean,
    onToggleOpen: () -> Unit,
    onAddFile: () -> Unit,
    onSelectFile: (TrayFile) -> Unit,
    preset: ArtPreset = ArtPreset.GLACIER
) {
    val tokens = LocalGripDropTokens.current

    val morphEase = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    val c0 by animateColorAsState(preset.colors[0], tween(520, easing = morphEase), label = "art0")
    val c1 by animateColorAsState(preset.colors[1], tween(520, easing = morphEase), label = "art1")
    val c2 by animateColorAsState(preset.colors[2], tween(520, easing = morphEase), label = "art2")
    val c3 by animateColorAsState(preset.colors[3], tween(520, easing = morphEase), label = "art3")

    val orbPhase by animateFloatAsState(
        targetValue = preset.ordinal * 0.95f,
        animationSpec = tween(640, easing = morphEase),
        label = "orbPhase"
    )

    val containerHeight by animateDpAsState(
        targetValue = if (files.isEmpty()) 176.dp else 296.dp,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
        label = "containerHeight"
    )
    val backdropHeight by animateDpAsState(
        targetValue = if (files.isEmpty()) 168.dp else 274.dp,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
        label = "backdropHeight"
    )

    val fanProgress by animateFloatAsState(
        targetValue = if (isOpen) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 320f),
        label = "trayFanAnimation"
    )

    var ringYaw by remember { mutableFloatStateOf(0f) }
    var angularVelocityRadPerSec by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var snapTargetYaw by remember { mutableStateOf<Float?>(null) }
    var motionEpoch by remember { mutableIntStateOf(0) }

    val latestFiles by rememberUpdatedState(files)
    val latestSelectedId by rememberUpdatedState(selectedFileId)
    val latestOnSelectFile by rememberUpdatedState(onSelectFile)

    fun rotateToCardIndex(index: Int) {
        val list = latestFiles
        if (list.isEmpty()) return
        val safeIdx = ((index % list.size) + list.size) % list.size
        val idealMod = -(2.0 * PI * safeIdx / list.size).toFloat()
        angularVelocityRadPerSec = 0f
        snapTargetYaw = ringYaw + shortestAngleDelta(idealMod, ringYaw)
        motionEpoch++
        if (list[safeIdx].id != latestSelectedId) {
            latestOnSelectFile(list[safeIdx])
        }
    }

    // Center externally newly added/selected files smoothly
    LaunchedEffect(selectedFileId, files.size) {
        if (files.isEmpty()) {
            ringYaw = 0f
            angularVelocityRadPerSec = 0f
            snapTargetYaw = null
            return@LaunchedEffect
        }
        val idx = files.indexOfFirst { it.id == selectedFileId }
        if (idx >= 0 && !isDragging) {
            val frontIdx = findFrontCardIndex(ringYaw, files.size)
            if (frontIdx != idx) {
                val idealMod = -(2.0 * PI * idx / files.size).toFloat()
                snapTargetYaw = ringYaw + shortestAngleDelta(idealMod, ringYaw)
                angularVelocityRadPerSec = 0f
                motionEpoch++
            }
        }
    }

    // VSync inertia + magnetic detent physics loop (auto-stops cleanly at 0% idle CPU)
    LaunchedEffect(isOpen, isDragging, files.size, motionEpoch) {
        if (!isOpen || isDragging || files.size <= 1) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            var keepRunning = true
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    val total = latestFiles.size
                    if (abs(angularVelocityRadPerSec) > 0.55f) {
                        ringYaw += angularVelocityRadPerSec * dt
                        // Silky momentum bearing decay (~0.8-1.3s glide on forceful multi-card swipe)
                        angularVelocityRadPerSec *= exp((-3.1f * dt).toDouble()).toFloat()
                    } else if (total > 1) {
                        angularVelocityRadPerSec = 0f
                        val frontIdx = findFrontCardIndex(ringYaw, total)
                        val target = snapTargetYaw ?: run {
                            val idealMod = -(2.0 * PI * frontIdx / total).toFloat()
                            (ringYaw + shortestAngleDelta(idealMod, ringYaw)).also { snapTargetYaw = it }
                        }
                        val diff = target - ringYaw
                        if (abs(diff) < 0.0025f) {
                            ringYaw = target
                            snapTargetYaw = null
                            val centeredIdx = findFrontCardIndex(ringYaw, total)
                            val centeredFile = latestFiles.getOrNull(centeredIdx)
                            if (centeredFile != null && centeredFile.id != latestSelectedId) {
                                latestOnSelectFile(centeredFile)
                            }
                            keepRunning = false
                        } else {
                            ringYaw += diff * (1f - exp((-11.5f * dt).toDouble()).toFloat())
                        }
                    } else {
                        keepRunning = false
                    }
                }
                lastNs = frameNs
            }
            if (!keepRunning) break
        }
    }

    val frontIndex = remember(ringYaw, files.size) { findFrontCardIndex(ringYaw, files.size) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(containerHeight)
            .pointerInput(isOpen, files.size) {
                if (!isOpen || files.size <= 1) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                    isDragging = true
                    snapTargetYaw = null
                    angularVelocityRadPerSec = 0f

                    val stageWidth = size.width.toFloat().coerceAtLeast(320f)
                    val twoPi = (2.0 * PI).toFloat()
                    // High-response drag gain: ~68% stage width sweeps a full 360° across all cards
                    val radPerPx = twoPi / (stageWidth * 0.68f)

                    val finishedNormally = horizontalDrag(down.id) { change ->
                        val dx = change.positionChange().x
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        ringYaw += dx * radPerPx
                    }

                    val vxPxPerSec = velocityTracker.calculateVelocity().x
                    val normalizedVx = vxPxPerSec / stageWidth
                    // Exponential-feel force boost so rapid flicks fly smoothly through 3..8+ cards
                    val forceMultiplier = 1f + (abs(normalizedVx) * 0.35f).coerceAtMost(0.9f)
                    val flingRadPerSec = (normalizedVx * (twoPi / 0.68f) * forceMultiplier)
                        .coerceIn(-24f, 24f)

                    angularVelocityRadPerSec = if (finishedNormally && abs(flingRadPerSec) > 0.7f) {
                        flingRadPerSec
                    } else {
                        0f
                    }
                    isDragging = false
                    motionEpoch++
                }
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        // LAYER 1: SUBTLE AMBIENT STUDIO STAGE BACKDROP
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(backdropHeight)
                .clip(RoundedCornerShape(tokens.cardRadius))
                .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.cardRadius))
                .drawWithCache {
                    val bgBrush = Brush.linearGradient(
                        colors = listOf(c0, c1, c3),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                    val orbX = size.width * (0.5f + 0.24f * cos(orbPhase.toDouble()).toFloat())
                    val orbY = size.height * (0.28f + 0.08f * sin(orbPhase.toDouble()).toFloat())
                    val orbBrush = Brush.radialGradient(
                        colors = listOf(
                            c2.copy(alpha = 0.42f),
                            c1.copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(orbX, orbY),
                        radius = size.width * 0.62f
                    )
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f), 0f)
                    onDrawBehind {
                        drawRect(brush = bgBrush)
                        drawCircle(brush = orbBrush, center = Offset(orbX, orbY), radius = size.width * 0.62f)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.09f),
                            radius = size.minDimension * 0.35f,
                            center = Offset(size.width * 0.5f, size.height * 0.33f),
                            style = Stroke(width = 1.dp.toPx(), pathEffect = dashEffect)
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.05f),
                            radius = size.minDimension * 0.50f,
                            center = Offset(size.width * 0.5f, size.height * 0.33f),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
        )

        // LAYER 2: EMPTY STAGING PROMPT OR OPAQUE DEPTH-LAYERED ORBIT CARDS
        if (files.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 104.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(c2)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Stage empty — tap + to queue files for LAN drop",
                    color = Color(0xFFF1EFEA).copy(alpha = 0.86f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        } else {
            val total = files.size
            files.forEachIndexed { index, file ->
                val theta = (2.0 * PI * index / total).toFloat() + ringYaw
                val sinT = sin(theta.toDouble()).toFloat()
                val cosT = cos(theta.toDouble()).toFloat()
                val depthNorm = ((cosT + 1f) * 0.5f).coerceIn(0f, 1f)

                val isFront = index == frontIndex
                val isSelected = file.id == selectedFileId
                val orbitX = sinT * 116f * fanProgress
                val orbitY = (-96f - cosT * 15f) * fanProgress - (if (isFront) 6f else 0f)
                val perspectiveScale = (0.76f + 0.25f * depthNorm) * (0.86f + 0.14f * fanProgress)
                val rotationYDeg = -sinT * 20f * fanProgress
                val tiltZ = sinT * 3.5f * fanProgress

                // Solid opaque card slab prevents underlying filenames bleeding through stacked cards!
                val cardBg = lerp(tokens.bg, tokens.surfaceElevated, 0.32f + 0.68f * depthNorm)
                val contentAlpha = if (isOpen) (0.42f + 0.58f * depthNorm) else 0.72f
                val cardShape = RoundedCornerShape(13.dp)

                val borderBrush = if (isFront || isSelected) {
                    Brush.linearGradient(
                        colors = listOf(tokens.accent, tokens.accent.copy(alpha = 0.35f)),
                        start = Offset.Zero,
                        end = Offset(400f, 300f)
                    )
                } else {
                    Brush.linearGradient(
                        colors = listOf(tokens.border.copy(alpha = 0.9f), tokens.border.copy(alpha = 0.45f))
                    )
                }

                Box(
                    modifier = Modifier
                        .zIndex(cosT)
                        .graphicsLayer {
                            translationX = orbitX.dp.toPx()
                            translationY = orbitY.dp.toPx()
                            scaleX = perspectiveScale
                            scaleY = perspectiveScale
                            rotationY = rotationYDeg
                            rotationZ = tiltZ
                            cameraDistance = 16f * density
                        }
                        .width(192.dp)
                        .height(136.dp)
                        .clip(cardShape)
                        .background(cardBg)
                        .border(
                            BorderStroke(if (isFront || isSelected) 1.5.dp else 1.dp, borderBrush),
                            cardShape
                        )
                        .clickable {
                            if (total > 1) rotateToCardIndex(index)
                            else onSelectFile(file)
                        }
                        .semantics { contentDescription = "File ${file.name}, size ${file.formattedSize}" }
                        .padding(13.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = contentAlpha },
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = tokens.bg,
                                border = BorderStroke(1.dp, tokens.border.copy(alpha = 0.7f))
                            ) {
                                Text(
                                    text = file.mime.substringAfterLast("/").uppercase().take(5),
                                    color = if (isFront) tokens.accent else tokens.fgSecondary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isFront && total > 1) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(tokens.accent)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Icon(
                                    imageVector = file.icon,
                                    contentDescription = null,
                                    tint = if (isFront || isSelected) tokens.accent else tokens.fgSecondary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }

                        Column {
                            Text(
                                text = file.name,
                                color = tokens.fg,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = file.formattedSize,
                                color = tokens.fgSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // Orbit Card Counter & Quick Step Nudge Pills (for 2+ cards)
            if (isOpen && total > 1) {
                Row(
                    modifier = Modifier
                        .zIndex(4f)
                        .padding(bottom = 90.dp)
                        .clip(RoundedCornerShape(100.dp))
                        .background(tokens.bg.copy(alpha = 0.84f))
                        .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(100.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { rotateToCardIndex(frontIndex - 1) },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Previous card",
                            tint = tokens.fgSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = "${frontIndex + 1} / $total  •  FLICK TO SPIN",
                        color = tokens.fgSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                    IconButton(
                        onClick = { rotateToCardIndex(frontIndex + 1) },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Next card",
                            tint = tokens.fgSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // LAYER 3: SLEEK CHARCOAL FRONT POCKET + HIGH-CONTRAST + CTA
        Box(
            modifier = Modifier
                .zIndex(5f)
                .fillMaxWidth()
                .height(82.dp)
                .clip(RoundedCornerShape(tokens.cardRadius))
                .background(tokens.surface)
                .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.cardRadius))
                .clickable { onToggleOpen() }
                .semantics {
                    contentDescription = "GripDrop Halo Tray, ${files.size} files, ${if (isOpen) "Open" else "Closed"}, tap to toggle or flick horizontally to spin"
                }
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(tokens.controlRadius))
                            .background(tokens.surfaceElevated)
                            .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.controlRadius)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = tokens.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "GRIPDROP POCKET",
                            color = tokens.fg,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp
                        )
                        Text(
                            text = if (files.isEmpty()) "0 files • Ready for transfer"
                            else "${files.size} ${if (files.size == 1) "file" else "files"} • ${if (isOpen) "Swipe fast to spin" else "Tap to expand"}",
                            color = tokens.fgSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                }

                IconButton(
                    onClick = onAddFile,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(tokens.controlRadius))
                        .background(tokens.ctaBg)
                        .semantics { contentDescription = "Add file to tray via system picker" }
                ) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = null, tint = tokens.ctaFg)
                }
            }
        }
    }
}
