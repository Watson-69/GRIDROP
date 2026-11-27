package local.gripdrop.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.ui.components.CircularTransferProgress
import local.gripdrop.android.ui.components.ErrorBanner
import local.gripdrop.android.ui.theme.LocalGripDropTokens

/**
 * Transfer Screen (Overcut Swiss Stream Engine):
 */
@Composable
fun TransferScreen(
    fileName: String,
    direction: String,
    percent: Double,
    bytesTransferred: Long,
    totalBytes: Long,
    bytesPerSecond: Long,
    isPaused: Boolean,
    isCompleted: Boolean = false,
    errorCode: String?,
    errorDetail: String?,
    onTogglePause: () -> Unit,
    onCancel: () -> Unit,
    onOpenCompleted: (() -> Unit)? = null,
    onBackToDesk: (() -> Unit)? = null,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGripDropTokens.current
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

        Text(
            text = "04 / STREAM ENGINE",
            color = tokens.fgTertiary,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp,
            modifier = Modifier.align(Alignment.Start)
        )
        Text(
            text = when {
                isCompleted && direction.equals("Receiving", ignoreCase = true) -> "File Received"
                isCompleted && direction.equals("Sending", ignoreCase = true) -> "File Sent"
                else -> "$direction File"
            },
            color = tokens.fg,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.8).sp,
            modifier = Modifier.align(Alignment.Start)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(tokens.rule))
        Spacer(modifier = Modifier.height(16.dp))

        if (!errorCode.isNullOrEmpty()) {
            ErrorBanner(
                code = errorCode,
                detail = errorDetail ?: "",
                onDismiss = onDismissError
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        CircularTransferProgress(
            fileName = fileName,
            percent = percent,
            bytesTransferred = bytesTransferred,
            totalBytes = totalBytes,
            bytesPerSecond = bytesPerSecond,
            isPaused = isPaused,
            isCompleted = isCompleted,
            onTogglePause = onTogglePause,
            onCancel = onCancel,
            onOpenCompleted = onOpenCompleted,
            onBackToDesk = onBackToDesk
        )

        Spacer(modifier = Modifier.height(32.dp))
    }
}
