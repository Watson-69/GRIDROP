package local.gripdrop.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.gesture.GestureState
import local.gripdrop.android.gesture.LandmarkPoint
import local.gripdrop.android.gesture.MisTriggerLog
import local.gripdrop.android.gesture.TransitionLog
import local.gripdrop.android.ui.components.ArtPreset
import local.gripdrop.android.ui.components.FrostedGlassBox
import local.gripdrop.android.ui.components.GestureDebugOverlay
import local.gripdrop.android.ui.components.GlassFolderCards
import local.gripdrop.android.ui.components.GripDropAppLogo
import local.gripdrop.android.ui.components.TrayFile
import local.gripdrop.android.ui.theme.*
import kotlin.math.roundToInt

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
    gestureEnabled: Boolean = false,
    gestureState: GestureState = GestureState.IDLE,
    smoothedAnchor: LandmarkPoint = LandmarkPoint(0.5f, 0.7f, 0f),
    gestureTransitions: List<TransitionLog> = emptyList(),
    gestureMisTriggers: List<MisTriggerLog> = emptyList(),
    gesturePipelineNotice: String? = null,
    onReplay30sLog: () -> Unit = {},
    completedTransfersCount: Int = 0,
    onReplayPreloader: () -> Unit = {},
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                GripDropAppLogo(modifier = Modifier.size(34.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "GripDrop.",
                        color = GlassTextPrimary,
                        fontFamily = FontFamily.Serif,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Normal
                    )
                    Text(
                        text = "Direct LAN • Spin tray or drop cards",
                        color = GlassTextSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onReplayPreloader,
                    modifier = Modifier.semantics { contentDescription = "Replay intro animation" }
                ) {
                    Icon(
                        imageVector = Icons.Default.Replay,
                        contentDescription = null,
                        tint = GlassTextSecondary,
                        modifier = Modifier.size(18.dp)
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

        // Glass Folder Cards (Halo Ring Spatial Orbit + Three-layer frosted tray)
        GlassFolderCards(
            files = files,
            selectedFileId = selectedFile?.id,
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
                            imageVector = Icons.AutoMirrored.Filled.Send,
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

        if (gestureEnabled) {
            Spacer(modifier = Modifier.height(16.dp))

            // Send Zone Visual Indicator & Lerped Card Preview when HOLDING / ARMED
            if (gestureState == GestureState.HOLDING || gestureState == GestureState.ARMED) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(90.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (gestureState == GestureState.ARMED) GlassAccentCyan.copy(alpha = 0.25f)
                            else GlassSurface
                        )
                        .border(
                            BorderStroke(
                                1.5.dp,
                                if (gestureState == GestureState.ARMED) GlassAccentCyan else GlassBorder
                            ),
                            RoundedCornerShape(16.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (gestureState == GestureState.ARMED) {
                            "ARMED IN SEND ZONE — Open palm to drop"
                        } else {
                            "HOLDING CARD — Lift hand to top half to arm"
                        },
                        color = if (gestureState == GestureState.ARMED) GlassAccentCyan else GlassTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )

                    // Floating card marker following lerped hand anchor
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    ((smoothedAnchor.x - 0.5f) * 200f).roundToInt(),
                                    ((smoothedAnchor.y - 0.5f) * 60f).roundToInt()
                                )
                            }
                            .size(width = 76.dp, height = 28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(GlassAccentCyan.copy(alpha = 0.85f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = selectedFile?.name?.take(8) ?: "Card",
                            color = GlassBackground,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            GestureDebugOverlay(
                currentState = gestureState,
                smoothedAnchor = smoothedAnchor,
                transitions = gestureTransitions,
                misTriggers = gestureMisTriggers,
                pipelineNotice = gesturePipelineNotice,
                onReplay30sLog = onReplay30sLog
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Framed Editorial Footer + Telemetry Stats (inspired by Halo Ring Hero)
        val streamsStat by androidx.compose.animation.core.animateIntAsState(targetValue = 4, label = "streams")
        val chunkStat by androidx.compose.animation.core.animateIntAsState(targetValue = 512, label = "chunks")
        val doneStat by androidx.compose.animation.core.animateIntAsState(targetValue = completedTransfersCount, label = "done")

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = buildAnnotatedString {
                    append("Peer transfers run ")
                    withStyle(SpanStyle(textDecoration = TextDecoration.Underline, color = GlassAccentCyan)) {
                        append("directly")
                    }
                    append(" across LAN, ")
                    withStyle(SpanStyle(textDecoration = TextDecoration.Underline, color = GlassAccentCyan)) {
                        append("encrypted")
                    }
                    append(" with zero cloud.")
                },
                color = GlassTextSecondary,
                fontFamily = FontFamily.Serif,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("$streamsStat", color = GlassTextPrimary, fontFamily = FontFamily.Serif, fontSize = 20.sp)
                    Text("STREAMS", color = GlassTextTertiary, fontSize = 9.sp, letterSpacing = 1.4.sp)
                }
                Column {
                    Text("${chunkStat}K", color = GlassTextPrimary, fontFamily = FontFamily.Serif, fontSize = 20.sp)
                    Text("CHUNK SIZE", color = GlassTextTertiary, fontSize = 9.sp, letterSpacing = 1.4.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("$doneStat", color = GlassAccentCyan, fontFamily = FontFamily.Serif, fontSize = 20.sp)
                    Text("COMPLETED", color = GlassTextTertiary, fontSize = 9.sp, letterSpacing = 1.4.sp)
                }
            }
        }
    }
}
