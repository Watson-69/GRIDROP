package local.gripdrop.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.ui.components.CircularTransferProgress
import local.gripdrop.android.ui.components.ErrorBanner
import local.gripdrop.android.ui.theme.GlassBackground
import local.gripdrop.android.ui.theme.GlassTextPrimary
import local.gripdrop.android.ui.theme.GlassTextSecondary

/**
 * Transfer Screen:
 * Displays active transfer progress with live speed, ETA, pause/resume, cancel controls,
 * and surfaces any of the 7 protocol error codes.
 */
@Composable
fun TransferScreen(
    fileName: String,
    direction: String, // "Sending" or "Receiving"
    percent: Double,
    bytesTransferred: Long,
    totalBytes: Long,
    bytesPerSecond: Long,
    isPaused: Boolean,
    errorCode: String?,
    errorDetail: String?,
    onTogglePause: () -> Unit,
    onCancel: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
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

        Text(
            text = "$direction File",
            color = GlassTextPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.Start)
        )
        Text(
            text = "Direct peer-to-peer 4-stream encrypted transfer",
            color = GlassTextSecondary,
            fontSize = 14.sp,
            modifier = Modifier.align(Alignment.Start)
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Protocol Error Banner if active
        if (!errorCode.isNullOrEmpty()) {
            ErrorBanner(
                code = errorCode,
                detail = errorDetail ?: "",
                onDismiss = onDismissError
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Circular Transfer Progress Widget
        CircularTransferProgress(
            fileName = fileName,
            percent = percent,
            bytesTransferred = bytesTransferred,
            totalBytes = totalBytes,
            bytesPerSecond = bytesPerSecond,
            isPaused = isPaused,
            onTogglePause = onTogglePause,
            onCancel = onCancel
        )

        Spacer(modifier = Modifier.height(40.dp))
    }
}
