package local.gripdrop.android.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import local.gripdrop.android.ui.theme.LocalGripDropTokens

/**
 * 16-digit pairing key card + crisp scannable QR code for Host mode,
 * with Copy Code, Copy Pairing URI, and 10-minute TTL countdown timer.
 */
@Composable
fun CodeDisplay4x4(
    modifier: Modifier = Modifier,
    code: String,
    hostIp: String? = PairingQrUtils.getLocalIpv4Address(),
    hostPort: Int = 52821,
    initialTtlSeconds: Long = 600L,
    onExpired: () -> Unit = {}
) {
    val tokens = LocalGripDropTokens.current
    val context = LocalContext.current
    var remainingSeconds by remember { mutableStateOf(initialTtlSeconds) }

    LaunchedEffect(code) {
        remainingSeconds = initialTtlSeconds
        while (remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds--
        }
        onExpired()
    }

    val minutes = remainingSeconds / 60
    val seconds = remainingSeconds % 60
    val timerString = String.format("%02d:%02d", minutes, seconds)

    val groups = remember(code) {
        val sanitized = code.filter { it.isDigit() }.padEnd(16, '•')
        listOf(
            sanitized.substring(0, 4),
            sanitized.substring(4, 8),
            sanitized.substring(8, 12),
            sanitized.substring(12, 16)
        )
    }

    val pairingUri = remember(code, hostIp, hostPort) {
        PairingQrUtils.buildPairingUri(code, hostIp, hostPort)
    }
    val qrBitmap = remember(pairingUri) {
        PairingQrUtils.generateQrImageBitmap(pairingUri, sizePx = 480)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.cardRadius))
            .background(tokens.surface)
            .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.cardRadius))
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (remainingSeconds < 60) tokens.error else tokens.success)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "PAIRING KEY",
                    color = tokens.fg,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.8.sp
                )
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = tokens.surfaceElevated
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Timer,
                        contentDescription = null,
                        tint = if (remainingSeconds < 60) tokens.error else tokens.fgTertiary,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = timerString,
                        color = if (remainingSeconds < 60) tokens.error else tokens.fgSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics {
                            contentDescription = "Code expires in $minutes minutes and $seconds seconds"
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = "Pairing code: ${groups.joinToString(" ")}"
                },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            groups.forEach { group ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clip(RoundedCornerShape(tokens.controlRadius))
                        .background(tokens.bg)
                        .border(BorderStroke(1.dp, tokens.border), RoundedCornerShape(tokens.controlRadius)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = group,
                        color = tokens.fg,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        letterSpacing = 1.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("GripDrop Code", code))
                    Toast.makeText(context, "16-digit code copied", Toast.LENGTH_SHORT).show()
                },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.fg),
                border = BorderStroke(1.dp, tokens.border),
                shape = RoundedCornerShape(tokens.controlRadius),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 46.dp)
                    .semantics { contentDescription = "Copy 16 digit code to clipboard" }
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = null,
                    tint = tokens.accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy Code", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }

            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("GripDrop Pairing URI", pairingUri))
                    Toast.makeText(context, "Pairing URI copied", Toast.LENGTH_SHORT).show()
                },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.fg),
                border = BorderStroke(1.dp, tokens.border),
                shape = RoundedCornerShape(tokens.controlRadius),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 46.dp)
                    .semantics { contentDescription = "Copy pairing link to clipboard" }
            ) {
                Icon(
                    imageVector = Icons.Default.Link,
                    contentDescription = null,
                    tint = tokens.accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy Link", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (qrBitmap != null) {
            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = tokens.border, thickness = 1.dp)
            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(136.dp)
                        .clip(RoundedCornerShape(tokens.controlRadius))
                        .background(Color(0xFFF8FAFC))
                        .border(BorderStroke(1.5.dp, tokens.accent), RoundedCornerShape(tokens.controlRadius))
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = qrBitmap,
                        contentDescription = "QR code for 16-digit pairing key",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.QrCode2,
                            contentDescription = null,
                            tint = tokens.fg,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "INSTANT QR PAIR",
                            color = tokens.fg,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Scan from Join Mode on another phone to auto-fill IP and all 16 digits.",
                        color = tokens.fgSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = tokens.surfaceElevated
                    ) {
                        Text(
                            text = if (hostIp != null) "$hostIp:$hostPort" else "Port $hostPort",
                            color = tokens.fg,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
