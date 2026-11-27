package local.gripdrop.android.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import local.gripdrop.android.ui.theme.*
import kotlin.math.PI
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
 * Spatial Glass Folder Cards with Halo Ring Drag-to-Spin Orbit:
 * Perspective curved orbit cards inspired by Halo Ring Hero nested inside the
 * 3-layer frosted glass pocket. Swipe horizontally to spin staged files in 3D space.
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
    val fanProgress by animateFloatAsState(
        targetValue = if (isOpen) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 280f),
        label = "trayFanAnimation"
    )

    var ringYaw by remember { mutableFloatStateOf(0f) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(isOpen, files.size) {
        while (true) {
            delay(16L)
            if (isOpen && files.size > 1 && !isDragging) {
                ringYaw += 0.0045f + dragVelocity
                dragVelocity *= 0.94f
                if (kotlin.math.abs(dragVelocity) < 0.0001f) dragVelocity = 0f
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(380.dp)
            .pointerInput(isOpen, files.size) {
                if (!isOpen || files.isEmpty()) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { isDragging = true },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { _, dragAmount ->
                        val delta = (dragAmount / 240f)
                        ringYaw += delta
                        dragVelocity = delta * 0.45f
                    }
                )
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        // LAYER 1: BACK PANEL (Atmospheric Liquid Art)
        Box(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .height(325.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(GlassSurface)
                .border(BorderStroke(1.dp, GlassBorder), RoundedCornerShape(24.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = preset.colors,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height)
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.24f), GlassAccentAmber.copy(alpha = 0.12f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.28f),
                        radius = size.width * 0.65f
                    )
                )
            }
        }

        // LAYER 2: HALO RING ORBITING FILE SHEETS
        if (files.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(210.dp)
                    .padding(bottom = 70.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Ring is empty\nTap + to stage files into orbit",
                    color = GlassTextPrimary.copy(alpha = 0.85f),
                    fontSize = 14.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    lineHeight = 20.sp
                )
            }
        } else {
            val total = files.size
            files.forEachIndexed { index, file ->
                val theta = (2.0 * PI * index / total).toFloat() + ringYaw
                val sinT = sin(theta.toDouble()).toFloat()
                val cosT = cos(theta.toDouble()).toFloat()

                val isSelected = file.id == selectedFileId
                val orbitX = sinT * 108f * fanProgress
                val orbitY = (-104f - cosT * 18f) * fanProgress - (if (isSelected) 10f else 0f)
                val perspectiveScale = (0.72f + 0.28f * ((cosT + 1f) / 2f)) * (0.85f + 0.15f * fanProgress)
                val perspectiveAlpha = (0.45f + 0.55f * ((cosT + 1f) / 2f))
                val rotationYDeg = -sinT * 26f * fanProgress
                val tiltZ = sinT * 4.5f * fanProgress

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
                            alpha = if (isOpen) perspectiveAlpha else 0.7f
                            cameraDistance = 14f * density
                        }
                        .width(210.dp)
                        .height(168.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF1E293B), Color(0xFF0F172A))))
                        .border(
                            BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) GlassAccentCyan else GlassBorder),
                            RoundedCornerShape(16.dp)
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
                            Surface(shape = RoundedCornerShape(8.dp), color = GlassSurfaceElevated) {
                                Text(
                                    text = file.mime.substringAfterLast("/").uppercase().take(5),
                                    color = GlassAccentCyan,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Icon(
                                imageVector = file.icon,
                                contentDescription = null,
                                tint = if (isSelected) GlassAccentCyan else GlassTextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Column {
                            Text(
                                text = file.name,
                                color = GlassTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(text = file.formattedSize, color = GlassTextTertiary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // LAYER 3: FROSTED FRONT GLASS POCKET
        Box(
            modifier = Modifier
                .zIndex(5f)
                .fillMaxWidth(0.95f)
                .height(124.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.verticalGradient(listOf(GlassSurfaceElevated.copy(alpha = 0.88f), GlassSurface.copy(alpha = 0.96f))))
                .border(BorderStroke(1.dp, GlassBorder), RoundedCornerShape(24.dp))
                .clickable { onToggleOpen() }
                .semantics {
                    contentDescription = "GripDrop Halo Tray, ${files.size} files, ${if (isOpen) "Open" else "Closed"}, tap to toggle or drag horizontally to spin"
                }
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = GlassAccentCyan,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(text = "GripDrop Halo Tray", color = GlassTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "${files.size} ${if (files.size == 1) "file" else "files"} • ${if (isOpen) "Drag ring to spin" else "Tap to orbit"}",
                            color = GlassTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                IconButton(
                    onClick = onAddFile,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(GlassAccentCyan.copy(alpha = 0.2f))
                        .semantics { contentDescription = "Add file to tray via system picker" }
                ) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = null, tint = GlassAccentCyan)
                }
            }
        }
    }
}
