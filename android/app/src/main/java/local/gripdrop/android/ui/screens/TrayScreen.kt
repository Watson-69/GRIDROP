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
import local.gripdrop.android.ui.components.TrayFile
import local.gripdrop.android.ui.theme.LocalGripDropTokens
import kotlin.math.roundToInt

/**
 * Desk / Tray Screen (Overcut-inspired Bento stack for Mobile):
 * - Interactive Halo Ring spatial file pocket + Art Preset selector (>=48dp targets)
 * - 2-column Bento telemetry tiles (04 Streams, 512K Chunk, Completed count, Port 52821)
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
    val tokens = LocalGripDropTokens.current
    var selectedPreset by remember { mutableStateOf(ArtPreset.GLACIER) }
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bg)
            .padding(horizontal = 16.dp)
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        // Top section meta + Peer badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "01 / DESK STAGE",
                    color = tokens.fgTertiary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                Text(
                    text = "Drop Workspace",
                    color = tokens.fg,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.8).sp
                )
            }

            if (isPairedWithPeer) {
                Surface(
                    shape = RoundedCornerShape(tokens.controlRadius),
                    color = tokens.success.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, tokens.success.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = tokens.success,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = pairedPeerName ?: "Paired",
                            color = tokens.success,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(tokens.rule))
        Spacer(modifier = Modifier.height(14.dp))

        // Art Preset Selector (animated container/text morph + 44dp touch targets)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ArtPreset.values().forEach { preset ->
                val isSelected = selectedPreset == preset
                val pillBg by androidx.compose.animation.animateColorAsState(
                    targetValue = if (isSelected) tokens.accent else tokens.surface,
                    animationSpec = androidx.compose.animation.core.tween(260),
                    label = "presetBg_${preset.name}"
                )
                val pillFg by androidx.compose.animation.animateColorAsState(
                    targetValue = if (isSelected) tokens.onAccent else tokens.fgSecondary,
                    animationSpec = androidx.compose.animation.core.tween(260),
                    label = "presetFg_${preset.name}"
                )
                val pillBorder by androidx.compose.animation.animateColorAsState(
                    targetValue = if (isSelected) tokens.accent else tokens.border,
                    animationSpec = androidx.compose.animation.core.tween(260),
                    label = "presetBorder_${preset.name}"
                )
                Button(
                    onClick = { selectedPreset = preset },
                    colors = ButtonDefaults.buttonColors(containerColor = pillBg),
                    border = BorderStroke(1.dp, pillBorder),
                    shape = RoundedCornerShape(tokens.controlRadius),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                ) {
                    Text(
                        text = preset.displayName,
                        color = pillFg,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        GlassFolderCards(
            files = files,
            selectedFileId = selectedFile?.id,
            isOpen = isTrayOpen,
            onToggleOpen = onToggleTray,
            onAddFile = onAddFile,
            onSelectFile = onSelectFile,
            preset = selectedPreset
        )

        Spacer(modifier = Modifier.height(16.dp))

        if (selectedFile != null) {
            FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "READY TO DISPATCH",
                        color = tokens.fgTertiary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = selectedFile.name,
                        color = tokens.fg,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${selectedFile.formattedSize} • ${selectedFile.mime}",
                        color = tokens.fgSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = onSendSelectedFile,
                        enabled = isPairedWithPeer,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            disabledContainerColor = tokens.surfaceElevated
                        ),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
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
                            tint = if (isPairedWithPeer) tokens.onAccent else tokens.fgTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isPairedWithPeer) "Send Card to Peer →" else "Pair with Peer to Send",
                            color = if (isPairedWithPeer) tokens.onAccent else tokens.fgTertiary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        if (gestureEnabled) {
            if (gestureState == GestureState.HOLDING || gestureState == GestureState.ARMED) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(88.dp)
                        .clip(RoundedCornerShape(tokens.cardRadius))
                        .background(if (gestureState == GestureState.ARMED) tokens.accent.copy(alpha = 0.2f) else tokens.surface)
                        .border(BorderStroke(1.5.dp, if (gestureState == GestureState.ARMED) tokens.accent else tokens.border), RoundedCornerShape(tokens.cardRadius)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (gestureState == GestureState.ARMED) "ARMED — OPEN PALM TO DROP" else "HOLDING — LIFT TO TOP HALF",
                        color = tokens.fg,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    ((smoothedAnchor.x - 0.5f) * 200f).roundToInt(),
                                    ((smoothedAnchor.y - 0.5f) * 60f).roundToInt()
                                )
                            }
                            .size(width = 76.dp, height = 28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(tokens.accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = selectedFile?.name?.take(8) ?: "Card",
                            color = tokens.onAccent,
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
            Spacer(modifier = Modifier.height(14.dp))
        }

        // Stacked 2x2 Bento Telemetry Grid matching Laptop Workspace
        val streamsStat by androidx.compose.animation.core.animateIntAsState(targetValue = 4, label = "streams")
        val chunkStat by androidx.compose.animation.core.animateIntAsState(targetValue = 512, label = "chunks")
        val doneStat by androidx.compose.animation.core.animateIntAsState(targetValue = completedTransfersCount, label = "done")

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BentoMetricTile(label = "STREAMS", value = "0$streamsStat", modifier = Modifier.weight(1f))
            BentoMetricTile(label = "CHUNK WINDOW", value = "${chunkStat}K", highlight = true, modifier = Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BentoMetricTile(label = "COMPLETED", value = "$doneStat", modifier = Modifier.weight(1f))
            BentoMetricTile(label = "LAN PORT", value = "52821", modifier = Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(14.dp))

        FrostedGlassBox(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = buildAnnotatedString {
                    append("Peer transfers run ")
                    withStyle(SpanStyle(textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Bold, color = tokens.fg)) {
                        append("directly")
                    }
                    append(" across LAN, ")
                    withStyle(SpanStyle(textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Bold, color = tokens.fg)) {
                        append("encrypted")
                    }
                    append(" with zero cloud.")
                },
                color = tokens.fgSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
        }

        Spacer(modifier = Modifier.height(28.dp))
    }
}

@Composable
private fun BentoMetricTile(
    label: String,
    value: String,
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGripDropTokens.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(tokens.cardRadius))
            .background(tokens.surface)
            .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.cardRadius))
            .padding(14.dp)
    ) {
        Text(
            text = label,
            color = tokens.fgTertiary,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            color = if (highlight) tokens.accent else tokens.fg,
            fontFamily = FontFamily.Monospace,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
