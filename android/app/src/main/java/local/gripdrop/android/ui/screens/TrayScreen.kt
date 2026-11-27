package local.gripdrop.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.ui.components.ArtPreset
import local.gripdrop.android.ui.components.FrostedGlassBox
import local.gripdrop.android.ui.components.GlassFolderCards
import local.gripdrop.android.ui.components.TrayFile
import local.gripdrop.android.ui.theme.*

/**
 * Tray Screen:
 * Visual glass folder card tray where user manages files ready to drop,
 * chooses visual liquid art themes, and triggers transfers to paired peers.
 */
@Composable
fun TrayScreen(
    files: List<TrayFile>,
    selectedFile: TrayFile?,
    isTrayOpen: Boolean,
    onToggleTray: () -> Unit,
    onAddFile: () -> Unit,
    onSelectFile: (TrayFile) -> Unit,
    isPairedWithPeer: Boolean,
    pairedPeerName: String?,
    onSendSelectedFile: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedPreset by remember { mutableStateOf(ArtPreset.GLACIER) }
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GlassBackground)
            .padding(horizontal = 20.dp)
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "GripDrop",
                    color = GlassTextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Drop cards into peer targets",
                    color = GlassTextSecondary,
                    fontSize = 14.sp
                )
            }

            // Paired Peer Chip
            if (isPairedWithPeer) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = GlassSuccess.copy(alpha = 0.2f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, GlassSuccess.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = GlassSuccess,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = pairedPeerName ?: "Peer Paired",
                            color = GlassSuccess,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Art Preset Selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ArtPreset.values().forEach { preset ->
                val isSelected = selectedPreset == preset
                Button(
                    onClick = { selectedPreset = preset },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSelected) GlassAccentCyan.copy(alpha = 0.25f) else GlassSurface
                    ),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (isSelected) GlassAccentCyan else GlassBorder
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = preset.displayName,
                        color = if (isSelected) GlassAccentCyan else GlassTextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Glass Folder Cards (Three-layer interactive folder)
        GlassFolderCards(
            files = files,
            isOpen = isTrayOpen,
            onToggleOpen = onToggleTray,
            onAddFile = onAddFile,
            onSelectFile = onSelectFile,
            preset = selectedPreset
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Send Card Action
        if (selectedFile != null) {
            FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "SELECTED CARD",
                        color = GlassAccentCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = selectedFile.name,
                        color = GlassTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${selectedFile.formattedSize} • ${selectedFile.mime}",
                        color = GlassTextSecondary,
                        fontSize = 13.sp
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = onSendSelectedFile,
                        enabled = isPairedWithPeer,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlassAccentCyan,
                            disabledContainerColor = GlassSurfaceElevated
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .semantics {
                                contentDescription = if (isPairedWithPeer) {
                                    "Send ${selectedFile.name} to $pairedPeerName"
                                } else {
                                    "Cannot send, no peer connected. Go to Host or Join tab to pair."
                                }
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Send,
                            contentDescription = null,
                            tint = if (isPairedWithPeer) GlassBackground else GlassTextTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isPairedWithPeer) "Send Card to Peer" else "Pair with Peer to Send",
                            color = if (isPairedWithPeer) GlassBackground else GlassTextTertiary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(40.dp))
    }
}
