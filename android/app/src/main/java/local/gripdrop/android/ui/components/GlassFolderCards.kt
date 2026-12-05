package local.gripdrop.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
    val formattedSize: String by lazy(LazyThreadSafetyMode.NONE) {
        when {
            sizeBytes < 1024 -> "$sizeBytes B"
            sizeBytes < 1024 * 1024 -> String.format("%.1f KB", sizeBytes / 1024.0)
            sizeBytes < 1024 * 1024 * 1024 -> String.format("%.1f MB", sizeBytes / (1024.0 * 1024.0))
            else -> String.format("%.2f GB", sizeBytes / (1024.0 * 1024.0 * 1024.0))
        }
    }

    val icon: ImageVector
        get() = when {
            mime.startsWith("image/") -> Icons.Default.Image
            mime.startsWith("video/") -> Icons.Default.Movie
            else -> Icons.Default.Description
        }
}

/**
 * Clean, familiar File Drop Stage & Queue:
 * - Static drop/browse card with clear empty state
 * - Readable active file preview with Open, Remove, Add actions
 * - Visible Previous/Next pagination & thumbnail strip when multiple files are queued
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
    onRemoveFile: (TrayFile) -> Unit = {},
    onOpenFile: (TrayFile) -> Unit = {},
    preset: GripDropThemePreset? = null
) {
    val tokens = LocalGripDropTokens.current
    val resolvedPreset = preset ?: tokens.preset
    remember(resolvedPreset) { tokensForPreset(resolvedPreset) }

    val selectedIndex = remember(files, selectedFileId) {
        val idx = files.indexOfFirst { it.id == selectedFileId }
        if (idx >= 0) idx else 0
    }
    val activeFile = files.getOrNull(selectedIndex)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.cardRadius))
            .background(tokens.surface)
            .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.cardRadius))
            .padding(14.dp)
    ) {
        // Header row: GripDrop Pocket count + Add More button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(tokens.controlRadius))
                        .background(tokens.surfaceElevated)
                        .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.controlRadius)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = tokens.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "GripDrop Pocket",
                        color = tokens.fg,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (files.isEmpty()) "No files selected"
                        else "${files.size} ${if (files.size == 1) "file" else "files"} queued",
                        color = tokens.fgSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            OutlinedButton(
                onClick = onAddFile,
                border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.65f)),
                shape = RoundedCornerShape(tokens.controlRadius),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .height(40.dp)
                    .semantics { contentDescription = "Add files to GripDrop Pocket" }
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = tokens.accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Add",
                    color = tokens.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (activeFile == null) {
            // Clear, large empty drop area
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(tokens.controlRadius))
                    .background(tokens.bg.copy(alpha = 0.65f))
                    .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.controlRadius))
                    .clickable { onAddFile() }
                    .padding(horizontal = 18.dp, vertical = 22.dp)
                    .semantics { contentDescription = "Empty drop zone. Tap to choose files to send." },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.CloudUpload,
                    contentDescription = null,
                    tint = tokens.accent,
                    modifier = Modifier.size(30.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Tap to choose files",
                    color = tokens.fg,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Select photos, videos, or documents from this phone to prepare a transfer.",
                    color = tokens.fgSecondary,
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 17.sp
                )
            }
        } else {
            // Clear Static Active File Preview Card
            val extLabel = activeFile.mime.substringAfterLast("/").uppercase().take(8)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(tokens.controlRadius))
                    .background(tokens.surfaceElevated)
                    .border(BorderStroke(1.dp, tokens.accent.copy(alpha = 0.55f)), RoundedCornerShape(tokens.controlRadius))
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(tokens.controlRadius))
                            .background(tokens.bg)
                            .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.controlRadius)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = activeFile.icon,
                            contentDescription = null,
                            tint = tokens.accent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeFile.name,
                            color = tokens.fg,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "${activeFile.formattedSize} • $extLabel" +
                                if (files.size > 1) " • File ${selectedIndex + 1} of ${files.size}" else "",
                            color = tokens.fgSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Obvious, labeled Open & Remove buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onOpenFile(activeFile) },
                        border = BorderStroke(1.dp, tokens.border),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .semantics { contentDescription = "Open or preview ${activeFile.name}" }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            tint = tokens.fg,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open", color = tokens.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { onRemoveFile(activeFile) },
                        border = BorderStroke(1.dp, tokens.error.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .semantics { contentDescription = "Remove ${activeFile.name} from queue" }
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = null,
                            tint = tokens.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Remove", color = tokens.error, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Visible Previous / Next Pagination & Thumbnail Queue Strip when 2+ files are selected
            if (files.size > 1) {
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            val prev = (selectedIndex - 1 + files.size) % files.size
                            onSelectFile(files[prev])
                        },
                        border = BorderStroke(1.dp, tokens.border),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.height(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = null,
                            tint = tokens.fg,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Previous", color = tokens.fg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Text(
                        text = "${selectedIndex + 1} of ${files.size}",
                        color = tokens.fgSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedButton(
                        onClick = {
                            val next = (selectedIndex + 1) % files.size
                            onSelectFile(files[next])
                        },
                        border = BorderStroke(1.dp, tokens.border),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.height(40.dp)
                    ) {
                        Text("Next", color = tokens.fg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = tokens.fg,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(files, key = { _, f -> f.id }) { idx, file ->
                        val isSelected = idx == selectedIndex
                        Row(
                            modifier = Modifier
                                .widthIn(min = 132.dp, max = 186.dp)
                                .clip(RoundedCornerShape(tokens.controlRadius))
                                .background(if (isSelected) tokens.accent.copy(alpha = 0.14f) else tokens.bg)
                                .border(
                                    BorderStroke(1.dp, if (isSelected) tokens.accent else tokens.border),
                                    RoundedCornerShape(tokens.controlRadius)
                                )
                                .clickable { onSelectFile(file) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = file.icon,
                                contentDescription = null,
                                tint = if (isSelected) tokens.accent else tokens.fgSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = file.name,
                                    color = tokens.fg,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = file.formattedSize,
                                    color = tokens.fgSecondary,
                                    fontSize = 10.5.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
