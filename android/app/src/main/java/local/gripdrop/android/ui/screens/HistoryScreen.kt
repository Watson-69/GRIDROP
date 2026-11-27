package local.gripdrop.android.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.model.TransferEntity
import local.gripdrop.android.ui.theme.LocalGripDropTokens
import java.text.SimpleDateFormat
import java.util.*

/**
 * History Screen (Overcut Swiss Audit Log):
 * Tabs: All / Sent / Received, search bar, MIME type filter, status badge,
 * open / share / retry / delete with >=44dp touch targets.
 */
@Composable
fun HistoryScreen(
    transfers: List<TransferEntity>,
    onRetryTransfer: (TransferEntity) -> Unit,
    onDeleteTransfer: (TransferEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGripDropTokens.current
    val context = LocalContext.current

    var selectedTabIndex by remember { mutableStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedMimeCategory by remember { mutableStateOf("All") }

    val mimeCategories = listOf("All", "Images", "Videos", "Audio", "Documents", "Archives")

    val tabFiltered = remember(transfers, selectedTabIndex) {
        when (selectedTabIndex) {
            1 -> transfers.filter { it.dir.equals("send", ignoreCase = true) }
            2 -> transfers.filter { it.dir.equals("receive", ignoreCase = true) }
            else -> transfers
        }
    }

    val mimeFiltered = remember(tabFiltered, selectedMimeCategory) {
        if (selectedMimeCategory == "All") tabFiltered
        else tabFiltered.filter { entity ->
            when (selectedMimeCategory) {
                "Images" -> entity.mime.startsWith("image/")
                "Videos" -> entity.mime.startsWith("video/")
                "Audio" -> entity.mime.startsWith("audio/")
                "Documents" -> entity.mime.contains("pdf") || entity.mime.contains("text") || entity.mime.contains("document")
                "Archives" -> entity.mime.contains("zip") || entity.mime.contains("tar") || entity.mime.contains("gz")
                else -> true
            }
        }
    }

    val filteredList = remember(mimeFiltered, searchQuery) {
        if (searchQuery.isBlank()) mimeFiltered
        else mimeFiltered.filter {
            it.name.contains(searchQuery, ignoreCase = true) || it.peer.contains(searchQuery, ignoreCase = true)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bg)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "05 / AUDIT LOG",
            color = tokens.fgTertiary,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp
        )
        Text(
            text = "Transfer History",
            color = tokens.fg,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.8).sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(tokens.rule))
        Spacer(modifier = Modifier.height(14.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search filename or peer...", color = tokens.fgTertiary) },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null, tint = tokens.fgSecondary)
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search", tint = tokens.fgSecondary)
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Search transfer history" },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = tokens.surface,
                unfocusedContainerColor = tokens.surface,
                focusedBorderColor = tokens.accent,
                unfocusedBorderColor = tokens.border,
                focusedTextColor = tokens.fg,
                unfocusedTextColor = tokens.fg
            ),
            shape = RoundedCornerShape(tokens.controlRadius)
        )

        Spacer(modifier = Modifier.height(10.dp))

        TabRow(
            selectedTabIndex = selectedTabIndex,
            containerColor = tokens.surface,
            contentColor = tokens.fg,
            divider = { HorizontalDivider(color = tokens.border) }
        ) {
            Tab(
                selected = selectedTabIndex == 0,
                onClick = { selectedTabIndex = 0 },
                modifier = Modifier.heightIn(min = 48.dp),
                text = { Text("All (${transfers.size})", fontWeight = FontWeight.SemiBold, color = tokens.fg) }
            )
            Tab(
                selected = selectedTabIndex == 1,
                onClick = { selectedTabIndex = 1 },
                modifier = Modifier.heightIn(min = 48.dp),
                text = { Text("Sent", fontWeight = FontWeight.SemiBold, color = tokens.fg) }
            )
            Tab(
                selected = selectedTabIndex == 2,
                onClick = { selectedTabIndex = 2 },
                modifier = Modifier.heightIn(min = 48.dp),
                text = { Text("Received", fontWeight = FontWeight.SemiBold, color = tokens.fg) }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(mimeCategories) { category ->
                val isSelected = selectedMimeCategory == category
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedMimeCategory = category },
                    label = { Text(category, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tokens.accent,
                        selectedLabelColor = tokens.onAccent,
                        containerColor = tokens.surface,
                        labelColor = tokens.fgSecondary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = tokens.border,
                        selectedBorderColor = tokens.accent
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (filteredList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Inbox,
                        contentDescription = null,
                        tint = tokens.fgTertiary,
                        modifier = Modifier.size(52.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "No transfers found",
                        color = tokens.fgSecondary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Transfers between devices will appear here.",
                        color = tokens.fgTertiary,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredList, key = { it.id }) { item ->
                    HistoryItemCard(
                        item = item,
                        onOpen = { openFile(context, item) },
                        onShare = { shareFile(context, item) },
                        onRetry = { onRetryTransfer(item) },
                        onDelete = { onDeleteTransfer(item) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}

@Composable
private fun HistoryItemCard(
    item: TransferEntity,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    val tokens = LocalGripDropTokens.current
    val isDone = item.status.equals("done", ignoreCase = true)
    val isFailed = item.status.equals("failed", ignoreCase = true)
    val isPaused = item.status.equals("paused", ignoreCase = true)

    val statusColor = when {
        isDone -> tokens.success
        isFailed -> tokens.error
        isPaused -> tokens.warning
        else -> tokens.accent
    }

    val formattedDate = remember(item.ts) {
        val sdf = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
        sdf.format(Date(item.ts))
    }

    val formattedSize = remember(item.size) {
        when {
            item.size < 1024 -> "${item.size} B"
            item.size < 1024 * 1024 -> String.format("%.1f KB", item.size / 1024.0)
            item.size < 1024 * 1024 * 1024 -> String.format("%.1f MB", item.size / (1024.0 * 1024.0))
            else -> String.format("%.2f GB", item.size / (1024.0 * 1024.0 * 1024.0))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.cardRadius))
            .background(tokens.surface)
            .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.cardRadius))
            .padding(14.dp)
            .semantics {
                contentDescription = "Transfer ${item.name}, status ${item.status}, size $formattedSize, peer ${item.peer}"
            }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (item.dir == "send") Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${item.dir.uppercase()} • ${item.status.uppercase()}",
                        color = statusColor,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = formattedDate,
                    color = tokens.fgTertiary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = item.name,
                color = tokens.fg,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "$formattedSize • Peer: ${item.peer}",
                color = tokens.fgSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            )

            if (!isDone && !isFailed) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (item.pct / 100.0).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = tokens.accent,
                    trackColor = tokens.surfaceElevated
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isDone && item.path.isNotEmpty()) {
                    TextButton(onClick = onOpen, modifier = Modifier.heightIn(min = 44.dp)) {
                        Icon(Icons.Default.Visibility, contentDescription = null, tint = tokens.fg, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Open", color = tokens.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onShare, modifier = Modifier.heightIn(min = 44.dp)) {
                        Icon(Icons.Default.Share, contentDescription = null, tint = tokens.fg, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Share", color = tokens.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (isFailed || isPaused) {
                    TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 44.dp)) {
                        Icon(Icons.Default.Replay, contentDescription = null, tint = tokens.warning, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Retry", color = tokens.warning, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete transfer from history",
                        tint = tokens.fgTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun resolveTransferMime(context: Context, uri: Uri, fileName: String, storedMime: String): String {
    if (storedMime.isNotBlank() && storedMime != "application/octet-stream" && storedMime != "*/*") {
        return storedMime
    }
    val resolvedFromContent = try { context.contentResolver.getType(uri) } catch (_: Exception) { null }
    if (!resolvedFromContent.isNullOrBlank() && resolvedFromContent != "application/octet-stream") {
        return resolvedFromContent
    }
    val ext = fileName.substringAfterLast('.', "").lowercase()
    if (ext.isNotEmpty()) {
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
    }
    return "*/*"
}

private fun resolveAccessibleMediaUri(context: Context, rawUri: Uri, fileName: String, mime: String): Uri {
    // If stored Downloads MediaStore URI exists and is readable, keep it; if not or for Samsung Gallery compatibility, resolve fallback
    try {
        context.contentResolver.openAssetFileDescriptor(rawUri, "r")?.use { return rawUri }
    } catch (_: Exception) {}

    val collection = when {
        mime.startsWith("image/") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        mime.startsWith("video/") -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        mime.startsWith("audio/") -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        else -> return rawUri
    }
    try {
        context.contentResolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
            arrayOf(fileName),
            "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(0)
                return android.content.ContentUris.withAppendedId(collection, id)
            }
        }
    } catch (_: Exception) {}
    return rawUri
}

fun openTransferEntity(context: Context, entity: TransferEntity) {
    if (entity.path.isEmpty()) {
        Toast.makeText(context, "No local file path recorded", Toast.LENGTH_SHORT).show()
        return
    }
    val parsedUri = Uri.parse(entity.path)
    val mime = resolveTransferMime(context, parsedUri, entity.name, entity.mime)
    val uri = resolveAccessibleMediaUri(context, parsedUri, entity.name, mime)

    fun buildViewIntent(targetMime: String): Intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, targetMime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    try {
        context.startActivity(buildViewIntent(mime))
    } catch (_: Exception) {
        try {
            val chooser = Intent.createChooser(buildViewIntent(if (mime == "*/*") "*/*" else mime), "Open ${entity.name}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (_: Exception) {
            try {
                val genericChooser = Intent.createChooser(buildViewIntent("*/*"), "Open ${entity.name}").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(genericChooser)
            } catch (e: Exception) {
                Toast.makeText(context, "No app available to open ${entity.name}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

private fun openFile(context: Context, entity: TransferEntity) = openTransferEntity(context, entity)

private fun shareFile(context: Context, entity: TransferEntity) {
    try {
        if (entity.path.isEmpty()) return
        val parsedUri = Uri.parse(entity.path)
        val mime = resolveTransferMime(context, parsedUri, entity.name, entity.mime)
        val uri = resolveAccessibleMediaUri(context, parsedUri, entity.name, mime)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share ${entity.name}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    } catch (e: Exception) {
        Toast.makeText(context, "Unable to share ${entity.name}", Toast.LENGTH_SHORT).show()
    }
}
