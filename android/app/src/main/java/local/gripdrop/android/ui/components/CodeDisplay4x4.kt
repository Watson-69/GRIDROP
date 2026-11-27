package local.gripdrop.android.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Timer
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import local.gripdrop.android.ui.theme.*

/**
 * 16-digit code display in bold 4x4 boxes for Host mode,
 * including copy button and 10-minute TTL countdown timer.
 */
@Composable
fun CodeDisplay4x4(
    modifier: Modifier = Modifier,
    code: String,
    initialTtlSeconds: Long = 600L,
    onExpired: () -> Unit = {}
) {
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

    // Split 16 digits into four 4-digit groups
    val groups = remember(code) {
        val sanitized = code.filter { it.isDigit() }.padEnd(16, '•')
        listOf(
            sanitized.substring(0, 4),
            sanitized.substring(4, 8),
            sanitized.substring(8, 12),
            sanitized.substring(12, 16)
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(GlassSurface)
            .border(BorderStroke(1.dp, GlassBorder), RoundedCornerShape(20.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "PAIRING CODE",
            color = GlassAccentCyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 4x4 Digit Grid Display
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = "Pairing code: ${groups.joinToString(" ")}"
                },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            groups.forEachIndexed { idx, group ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(GlassSurfaceElevated)
                        .border(BorderStroke(1.dp, GlassBorder), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = group,
                        color = GlassTextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        letterSpacing = 2.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // TTL Timer
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Timer,
                    contentDescription = null,
                    tint = if (remainingSeconds < 60) GlassError else GlassTextTertiary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Expires in $timerString",
                    color = if (remainingSeconds < 60) GlassError else GlassTextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.semantics {
                        contentDescription = "Code expires in $minutes minutes and $seconds seconds"
                    }
                )
            }

            // Copy Button
            Button(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("GripDrop Code", code))
                    Toast.makeText(context, "Pairing code copied to clipboard", Toast.LENGTH_SHORT).show()
                },
                colors = ButtonDefaults.buttonColors(containerColor = GlassSurfaceElevated),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.semantics { contentDescription = "Copy 16 digit code to clipboard" }
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = null,
                    tint = GlassAccentCyan,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Copy",
                    color = GlassTextPrimary,
                    fontSize = 13.sp
                )
            }
        }
    }
}
