package local.gripdrop.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.ui.theme.LocalGripDropTokens

/**
 * Protocol Error Banner surfacing all seven spec error codes:
 * CODE_MISMATCH, PEER_BUSY, PEER_LEFT, HASH_MISMATCH, DISK_FULL, RESUME_FAILED, RATE_LIMITED
 */
@Composable
fun ErrorBanner(
    code: String,
    detail: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGripDropTokens.current
    val friendlyDescription = when (code) {
        "CODE_MISMATCH" -> "The 16-digit code did not match. Please verify the numbers on the host screen."
        "PEER_BUSY" -> "The peer is already in an active session with another device."
        "PEER_LEFT" -> "The peer disconnected unexpectedly. Please re-pair to resume."
        "HASH_MISMATCH" -> "Data integrity check failed! File payload was corrupted on the wire and was deleted."
        "DISK_FULL" -> "Storage space exhausted. Free up disk space before receiving this file."
        "RESUME_FAILED" -> "Offset resume failed. Restarting transfer from byte zero."
        "RATE_LIMITED" -> "Permanently locked out after 10 failed code attempts. Restart host app to reset."
        "TRANSFER_ERROR", "RECEIVE_ERROR" -> detail.ifBlank { "The active file stream was interrupted by the peer or storage." }
        else -> detail.ifBlank { "An unexpected protocol error occurred." }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.cardRadius))
            .background(tokens.error.copy(alpha = 0.14f))
            .border(BorderStroke(1.dp, tokens.error.copy(alpha = 0.6f)), RoundedCornerShape(tokens.cardRadius))
            .padding(14.dp)
            .semantics { contentDescription = "Error $code: $friendlyDescription" }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = tokens.error,
                modifier = Modifier
                    .size(22.dp)
                    .padding(top = 2.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ERROR // $code",
                    color = tokens.error,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = friendlyDescription,
                    color = tokens.fg,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(44.dp)
                    .semantics { contentDescription = "Dismiss error message" }
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = null,
                    tint = tokens.fgSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
