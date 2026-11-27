package local.gripdrop.android.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.ui.theme.*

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
 * Glass Folder Cards per docs/UI_UX_DESIGN.md:
 * - Layer 1: Generative liquid noise artwork back panel.
 * - Layer 2: Nested file sheets fanning out along arc upon tray open.
 * - Layer 3: Frosted front glass panel with bottom hinge leaning forward.
 */
@Composable
fun GlassFolderCards(
    modifier: Modifier = Modifier,
    files: List<TrayFile>,
    isOpen: Boolean,
    onToggleOpen: () -> Unit,
    onAddFile: () -> Unit,
    onSelectFile: (TrayFile) -> Unit,
    preset: ArtPreset = ArtPreset.GLACIER
) {
    val fanProgress by animateFloatAsState(
        targetValue = if (isOpen) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 300f),
        label = "trayFanAnimation"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(380.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        // ==========================================
        // LAYER 1: BACK PANEL (Liquid Art Recipe)
        // ==========================================
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .height(300.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(GlassSurface)
                .border(
                    BorderStroke(1.dp, GlassBorder),
                    shape = RoundedCornerShape(24.dp)
                )
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Generative liquid field simulation
                drawRect(
                    brush = Brush.linearGradient(
                        colors = preset.colors,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height)
                    )
                )
                // Diagonal liquid wave overlay
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.18f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.35f, size.height * 0.25f),
                        radius = size.width * 0.6f
                    )
                )
            }
        }

        // ==========================================
        // LAYER 2: NESTED FILE SHEETS (Fanning arc)
        // ==========================================
        if (files.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(200.dp)
                    .padding(bottom = 60.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Tray is empty\nTap + to add files to drop",
                    color = GlassTextSecondary,
                    fontSize = 14.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    lineHeight = 20.sp
                )
            }
        } else {
            val total = files.size
            files.forEachIndexed { index, file ->
                val slot = if (total > 1) {
                    ((2f * index) / (total - 1)) - 1f // Range -1.0 to 1.0
                } else 0f

                val offsetX = (slot * 38f * fanProgress).dp
                val offsetY = (-24f - (fanProgress * 90f) + (Math.abs(slot) * 12f * fanProgress)).dp
                val rotationAngle = slot * 5.5f * fanProgress

                Box(
                    modifier = Modifier
                        .offset(x = offsetX, y = offsetY)
                        .rotate(rotationAngle)
                        .fillMaxWidth(0.78f)
                        .height(180.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF1E293B),
                                    Color(0xFF0F172A)
                                )
                            )
                        )
                        .border(
                            BorderStroke(
                                1.dp,
                                if (isOpen) GlassAccentCyan.copy(alpha = 0.5f) else GlassBorder
                            ),
                            RoundedCornerShape(16.dp)
                        )
                        .clickable { onSelectFile(file) }
                        .semantics { contentDescription = "File ${file.name}, size ${file.formattedSize}" }
                        .padding(14.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = GlassSurfaceElevated
                            ) {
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
                                tint = GlassTextSecondary,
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
                            Text(
                                text = file.formattedSize,
                                color = GlassTextTertiary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }

        // ==========================================
        // LAYER 3: FROSTED FRONT GLASS PANEL
        // ==========================================
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .height(140.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            GlassSurfaceElevated.copy(alpha = 0.85f),
                            GlassSurface.copy(alpha = 0.95f)
                        )
                    )
                )
                .border(
                    BorderStroke(1.dp, GlassBorder),
                    shape = RoundedCornerShape(24.dp)
                )
                .clickable { onToggleOpen() }
                .semantics {
                    contentDescription = "GripDrop Tray, ${files.size} files, ${if (isOpen) "Open" else "Closed"}, tap to toggle"
                }
                .padding(horizontal = 20.dp, vertical = 16.dp)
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
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "GripDrop Tray",
                            color = GlassTextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${files.size} ${if (files.size == 1) "file" else "files"} • ${if (isOpen) "Open" else "Tap to open"}",
                            color = GlassTextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }

                // Action button: + Add File
                IconButton(
                    onClick = onAddFile,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(GlassAccentCyan.copy(alpha = 0.2f))
                        .semantics { contentDescription = "Add file to tray via system picker" }
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = GlassAccentCyan
                    )
                }
            }
        }
    }
}
