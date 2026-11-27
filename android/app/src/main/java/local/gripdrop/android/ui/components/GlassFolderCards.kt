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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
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

/**
 * Refined Spatial Drop Stage & Halo Orbit Pocket:
 * - Intentional charcoal dropzone with subtle 550ms chromatic ambient wash on preset switch
 * - Compact 194dp height when empty so all telemetry cards sit comfortably above the fold
 * - VSync frame-locked Halo Ring orbit with zero idle CPU usage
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
    val c0 by animateColorAsState(preset.colors[0], tween(560, easing = morphEase), label = "art0")
    val c1 by animateColorAsState(preset.colors[1], tween(560, easing = morphEase), label = "art1")
    val c2 by animateColorAsState(preset.colors[2], tween(560, easing = morphEase), label = "art2")
    val c3 by animateColorAsState(preset.colors[3], tween(560, easing = morphEase), label = "art3")

    val orbPhase by animateFloatAsState(
        targetValue = preset.ordinal * 0.95f,
        animationSpec = tween(680, easing = morphEase),
        label = "orbPhase"
    )

    val containerHeight by animateDpAsState(
        targetValue = if (files.isEmpty()) 198.dp else 326.dp,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 340f),
        label = "containerHeight"
    )
    val backdropHeight by animateDpAsState(
        targetValue = if (files.isEmpty()) 188.dp else 292.dp,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 340f),
        label = "backdropHeight"
    )

    val fanProgress by animateFloatAsState(
        targetValue = if (isOpen) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 300f),
        label = "trayFanAnimation"
    )

    var ringYaw by remember { mutableFloatStateOf(0f) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }

    val needsMotion = isOpen && !isDragging && (files.size > 1 || abs(dragVelocity) > 0.0002f)
    LaunchedEffect(needsMotion) {
        if (!needsMotion) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    val frameScale = dt * 60f
                    ringYaw += (0.0042f + dragVelocity) * frameScale
                    dragVelocity *= Math.pow(0.93, frameScale.toDouble()).toFloat()
                    if (abs(dragVelocity) < 0.0001f) dragVelocity = 0f
                }
                lastNs = frameNs
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(containerHeight)
            .pointerInput(isOpen, files.size) {
                if (!isOpen || files.isEmpty()) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { isDragging = true },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { _, dragAmount ->
                        val delta = dragAmount / 240f
                        ringYaw += delta
                        dragVelocity = delta * 0.45f
                    }
                )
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
                    val orbY = size.height * (0.3f + 0.08f * sin(orbPhase.toDouble()).toFloat())
                    val orbBrush = Brush.radialGradient(
                        colors = listOf(
                            c2.copy(alpha = 0.38f),
                            c1.copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(orbX, orbY),
                        radius = size.width * 0.58f
                    )
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                    onDrawBehind {
                        drawRect(brush = bgBrush)
                        drawCircle(brush = orbBrush, center = Offset(orbX, orbY), radius = size.width * 0.58f)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.10f),
                            radius = size.minDimension * 0.34f,
                            center = Offset(size.width * 0.5f, size.height * 0.34f),
                            style = Stroke(width = 1.dp.toPx(), pathEffect = dashEffect)
                        )
                    }
                }
        )

        // LAYER 2: EMPTY STAGING PROMPT OR HALO RING ORBIT CARDS
        if (files.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 114.dp),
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
                    color = Color(0xFFF1EFEA).copy(alpha = 0.82f),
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

                val isSelected = file.id == selectedFileId
                val orbitX = sinT * 104f * fanProgress
                val orbitY = (-96f - cosT * 16f) * fanProgress - (if (isSelected) 8f else 0f)
                val perspectiveScale = (0.74f + 0.26f * ((cosT + 1f) / 2f)) * (0.86f + 0.14f * fanProgress)
                val perspectiveAlpha = (0.5f + 0.5f * ((cosT + 1f) / 2f))
                val rotationYDeg = -sinT * 22f * fanProgress
                val tiltZ = sinT * 4f * fanProgress

                Box(
                    modifier = Modifier
                        .zIndex(cosT + (if (isSelected) 2f else 0f))
                        .graphicsLayer {
                            translationX = orbitX.dp.toPx()
                            translationY = orbitY.dp.toPx()
                            scaleX = perspectiveScale
                            scaleY = perspectiveScale
                            rotationY = rotationYDeg
                            rotationZ = tiltZ
                            alpha = if (isOpen) perspectiveAlpha else 0.75f
                            cameraDistance = 14f * density
                        }
                        .width(204.dp)
                        .height(152.dp)
                        .clip(RoundedCornerShape(tokens.cardRadius))
                        .background(tokens.surfaceElevated)
                        .border(
                            BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) tokens.accent else tokens.border),
                            RoundedCornerShape(tokens.cardRadius)
                        )
                        .clickable { onSelectFile(file) }
                        .semantics { contentDescription = "File ${file.name}, size ${file.formattedSize}" }
                        .padding(14.dp)
                ) {
                    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(shape = RoundedCornerShape(6.dp), color = tokens.bg) {
                                Text(
                                    text = file.mime.substringAfterLast("/").uppercase().take(5),
                                    color = tokens.accent,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Icon(
                                imageVector = file.icon,
                                contentDescription = null,
                                tint = if (isSelected) tokens.accent else tokens.fgSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Column {
                            Text(
                                text = file.name,
                                color = tokens.fg,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = file.formattedSize,
                                color = tokens.fgTertiary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        // LAYER 3: RESTRAINED CHARCOAL FRONT POCKET + HIGH-CONTRAST + CTA
        Box(
            modifier = Modifier
                .zIndex(5f)
                .fillMaxWidth()
                .height(94.dp)
                .clip(RoundedCornerShape(tokens.cardRadius))
                .background(tokens.surface)
                .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.cardRadius))
                .clickable { onToggleOpen() }
                .semantics {
                    contentDescription = "GripDrop Halo Tray, ${files.size} files, ${if (isOpen) "Open" else "Closed"}, tap to toggle or drag horizontally to spin"
                }
                .padding(horizontal = 16.dp, vertical = 12.dp)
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
                            else "${files.size} ${if (files.size == 1) "file" else "files"} • ${if (isOpen) "Drag to orbit" else "Tap to expand"}",
                            color = tokens.fgSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                IconButton(
                    onClick = onAddFile,
                    modifier = Modifier
                        .size(46.dp)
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
