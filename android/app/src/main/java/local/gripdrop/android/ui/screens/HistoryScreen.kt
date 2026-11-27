package local.gripdrop.android.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.model.TransferEntity
import local.gripdrop.android.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

/**
 * History Screen per DATA MODEL:
 * Tabs: Sent / Received / All, search bar, MIME type filter, status icon,
 * retry / open / share / delete, empty state.
 */
@Composable
fun HistoryScreen(
    transfers: List<TransferEntity>,
    onRetryTransfer: (TransferEntity) -> Unit,
    onDeleteTransfer: (TransferEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    var selectedTabIndex by remember { mutableStateOf(0) } // 0: All, 1: Sent, 2: Received
    var searchQuery by remember { mutableStateOf("") }
    var selectedMimeCategory by remember { mutableStateOf("All") }

    val mimeCategories = listOf("All", "Images", "Videos", "Audio", "Documents", "Archives")

    // Filter by Tab (direction)
    val tabFiltered = remember(transfers, selectedTabIndex) {
        when (selectedTabIndex) {
            1 -> transfers.filter { it.dir.equals("send", ignoreCase = true) }
            2 -> transfers.filter { it.dir.equals("receive", ignoreCase = true) }
            else -> transfers
        }
    }

    // Filter by MIME Category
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

    // Filter by Search Query
    val filteredList = remember(mimeFiltered, searchQuery) {
        if (searchQuery.isBlank()) mimeFiltered
        else mimeFiltered.filter {
            it.name.contains(searchQuery, ignoreCase = true) || it.peer.contains(searchQuery, ignoreCase = true)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GlassBackground)
            .padding(horizontal = 20.dp)
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Transfer History",
            color = GlassTextPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Local transfers recorded on this device",
            color = GlassTextSecondary,
            fontSize = 14.sp
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search by filename or peer...", color = GlassTextTertiary) },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null, tint = GlassTextSecondary)
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search", tint = GlassTextSecondary)
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Search transfer history" },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = GlassSurface,
                unfocusedContainerColor = GlassSurface,
                focusedBorderColor = GlassAccentCyan,
                unfocusedBorderColor = GlassBorder,
                focusedTextColor = GlassTextPrimary,
                unfocusedTextColor = GlassTextPrimary
            ),
            shape = RoundedCornerShape(14.dp)
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Direction Tabs: All, Sent, Received
        TabRow(
            selectedTabIndex = selectedTabIndex,
            containerColor = GlassSurface,
            contentColor = GlassAccentCyan,
            divider = {}
        ) {
            Tab(
                selected = selectedTabIndex == 0,
                onClick = { selectedTabIndex = 0 },
                text = { Text("All (${transfers.size})", fontWeight = FontWeight.SemiBold) }
            )
            Tab(
                selected = selectedTabIndex == 1,
                onClick = { selectedTabIndex = 1 },
                text = { Text("Sent", fontWeight = FontWeight.SemiBold) }
            )
            Tab(
                selected = selectedTabIndex == 2,
                onClick = { selectedTabIndex = 2 },
                text = { Text("Received", fontWeight = FontWeight.SemiBold) }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // MIME Filter Chips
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
                        selectedContainerColor = GlassAccentCyan.copy(alpha = 0.25f),
                        selectedLabelColor = GlassAccentCyan,
                        containerColor = GlassSurface,
                        labelColor = GlassTextSecondary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = GlassBorder,
                        selectedBorderColor = GlassAccentCyan
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Transfers List or Empty State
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
                        tint = GlassTextTertiary,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No transfers found",
                        color = GlassTextSecondary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Transfers between devices will appear here.",
                        color = GlassTextTertiary,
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

        Spacer(modifier = Modifier.height(16.dp))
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
    val isDone = item.status.equals("done", ignoreCase = true)
    val isFailed = item.status.equals("failed", ignoreCase = true)
    val isPaused = item.status.equals("paused", ignoreCase = true)

    val statusColor = when {
        isDone -> GlassSuccess
        isFailed -> GlassError
        isPaused -> GlassWarning
        else -> GlassAccentCyan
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
            .clip(RoundedCornerShape(16.dp))
            .background(GlassSurface)
            .border(BorderStroke(1.dp, GlassBorder), RoundedCornerShape(16.dp))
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
                // Direction & Status Badge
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
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = formattedDate,
                    color = GlassTextTertiary,
                    fontSize = 11.sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // File Name & Peer
            Text(
                text = item.name,
                color = GlassTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "$formattedSize • Peer: ${item.peer}",
                color = GlassTextSecondary,
                fontSize = 12.sp
            )

            // Progress bar if not done
            if (!isDone && !isFailed) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (item.pct / 100.0).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = GlassAccentCyan,
                    trackColor = GlassSurfaceElevated
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isDone && item.path.isNotEmpty()) {
                    TextButton(onClick = onOpen) {
                        Icon(Icons.Default.Visibility, contentDescription = null, tint = GlassAccentCyan, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Open", color = GlassAccentCyan, fontSize = 12.sp)
                    }
                    TextButton(onClick = onShare) {
                        Icon(Icons.Default.Share, contentDescription = null, tint = GlassAccentCyan, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Share", color = GlassAccentCyan, fontSize = 12.sp)
                    }
                }

                if (isFailed || isPaused) {
                    TextButton(onClick = onRetry) {
                        Icon(Icons.Default.Replay, contentDescription = null, tint = GlassWarning, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Retry", color = GlassWarning, fontSize = 12.sp)
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete transfer from history",
                        tint = GlassTextTertiary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

private fun openFile(context: Context, entity: TransferEntity) {
    try {
        if (entity.path.isEmpty()) return
        val uri = Uri.parse(entity.path)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, entity.mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    } catch (_: Exception) {}
}

private fun shareFile(context: Context, entity: TransferEntity) {
    try {
        if (entity.path.isEmpty()) return
        val uri = Uri.parse(entity.path)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = entity.mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share file"))
    } catch (_: Exception) {}
}
