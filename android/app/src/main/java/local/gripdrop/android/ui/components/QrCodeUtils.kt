package local.gripdrop.android.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import local.gripdrop.android.ui.theme.*
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.Executors

data class ParsedPairingPayload(
    val code: String?,
    val ip: String?,
    val port: Int?
)

object PairingQrUtils {
    fun getLocalIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { ni ->
                    val name = ni.name.lowercase()
                    ni.isUp && !ni.isLoopback && !ni.isVirtual &&
                        listOf("tun", "tap", "ppp", "docker", "veth", "rmnet", "dummy").none { name.contains(it) }
                }
                .sortedByDescending { ni ->
                    val n = ni.name.lowercase()
                    when {
                        n.startsWith("wlan") || n.startsWith("wl") || n.startsWith("eth") -> 2
                        else -> 0
                    }
                }
            interfaces
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress
        } catch (_: Exception) {
            null
        }
    }

    fun buildPairingUri(code: String, ip: String?, port: Int): String {
        val cleanCode = code.filter { it.isDigit() }.take(16)
        val cleanIp = ip?.trim()?.takeIf { it.isNotEmpty() }
        return if (cleanIp != null) {
            "gripdrop://pair?c=$cleanCode&ip=$cleanIp&p=$port"
        } else {
            "gripdrop://pair?c=$cleanCode&p=$port"
        }
    }

    fun parsePairingPayload(raw: String): ParsedPairingPayload {
        val trimmed = raw.trim()
        if (trimmed.startsWith("gripdrop://", ignoreCase = true)) {
            return try {
                val uri = java.net.URI(trimmed)
                val queryParams = (uri.rawQuery ?: "")
                    .split("&")
                    .mapNotNull { param ->
                        val eq = param.indexOf('=')
                        if (eq > 0) {
                            java.net.URLDecoder.decode(param.substring(0, eq), "UTF-8").lowercase() to
                                java.net.URLDecoder.decode(param.substring(eq + 1), "UTF-8")
                        } else null
                    }.toMap()
                val codeParam = (queryParams["c"] ?: queryParams["code"] ?: "")
                    .filter { it.isDigit() }
                    .take(16)
                val ipParam = queryParams["ip"]?.trim()?.takeIf { it.isNotEmpty() }
                val portParam = (queryParams["p"] ?: queryParams["port"])?.toIntOrNull()
                ParsedPairingPayload(
                    code = codeParam.takeIf { it.isNotEmpty() },
                    ip = ipParam,
                    port = portParam
                )
            } catch (_: Exception) {
                ParsedPairingPayload(trimmed.filter { it.isDigit() }.take(16).ifEmpty { null }, null, null)
            }
        }
        val digits = trimmed.filter { it.isDigit() }
        return ParsedPairingPayload(
            code = digits.ifEmpty { null },
            ip = null,
            port = null
        )
    }

    private val qrCache = object : LinkedHashMap<String, ImageBitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 4
    }

    fun generateQrImageBitmap(payload: String, sizePx: Int = 512): ImageBitmap? {
        if (payload.isBlank()) return null
        val cacheKey = "$sizePx:$payload"
        synchronized(qrCache) {
            qrCache[cacheKey]?.let { return it }
        }
        return try {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 1
            )
            val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val w = matrix.width
            val h = matrix.height
            val pixels = IntArray(w * h)
            val dark = AndroidColor.rgb(7, 11, 18)
            val light = AndroidColor.rgb(248, 250, 252)
            for (y in 0 until h) {
                val offset = y * w
                for (x in 0 until w) {
                    pixels[offset + x] = if (matrix[x, y]) dark else light
                }
            }
            val bmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
            synchronized(qrCache) { qrCache[cacheKey] = bmp }
            bmp
        } catch (_: Exception) {
            null
        }
    }
}

@Composable
fun QrScannerDialog(
    onScanned: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var scanHandled by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0A0F1A))
                .border(BorderStroke(1.dp, GlassAccentCyan.copy(alpha = 0.5f)), RoundedCornerShape(14.dp))
                .padding(16.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = null,
                            tint = GlassAccentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "SCAN HOST QR",
                            color = GlassTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close scanner", tint = GlassTextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (hasPermission) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black)
                            .border(BorderStroke(1.5.dp, GlassAccentCyan), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
                        DisposableEffect(Unit) {
                            onDispose { analysisExecutor.shutdown() }
                        }

                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val previewView = PreviewView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    scaleType = PreviewView.ScaleType.FILL_CENTER
                                }

                                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                                cameraProviderFuture.addListener({
                                    val cameraProvider = cameraProviderFuture.get()
                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }

                                    val reader = MultiFormatReader().apply {
                                        setHints(
                                            mapOf(
                                                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                                                DecodeHintType.TRY_HARDER to true
                                            )
                                        )
                                    }

                                    val imageAnalysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()
                                        .also { analysis ->
                                            analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                                try {
                                                    if (!scanHandled && imageProxy.planes.isNotEmpty()) {
                                                        val buffer = imageProxy.planes[0].buffer
                                                        val data = ByteArray(buffer.remaining())
                                                        buffer.get(data)
                                                        val source = PlanarYUVLuminanceSource(
                                                            data,
                                                            imageProxy.width,
                                                            imageProxy.height,
                                                            0,
                                                            0,
                                                            imageProxy.width,
                                                            imageProxy.height,
                                                            false
                                                        )
                                                        val bitmap = BinaryBitmap(HybridBinarizer(source))
                                                        val result = reader.decodeWithState(bitmap)
                                                        val text = result?.text
                                                        if (!text.isNullOrBlank()) {
                                                            scanHandled = true
                                                            previewView.post { onScanned(text) }
                                                        }
                                                    }
                                                } catch (_: Exception) {
                                                    // No QR in this frame
                                                } finally {
                                                    reader.reset()
                                                    imageProxy.close()
                                                }
                                            }
                                        }

                                    try {
                                        cameraProvider.unbindAll()
                                        cameraProvider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            imageAnalysis
                                        )
                                    } catch (_: Exception) {
                                    }
                                }, ContextCompat.getMainExecutor(ctx))

                                previewView
                            }
                        )

                        // Targeting reticle frame
                        Box(
                            modifier = Modifier
                                .size(190.dp)
                                .border(BorderStroke(2.dp, GlassAccentCyan.copy(alpha = 0.85f)), RoundedCornerShape(12.dp))
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Align the host's QR code inside the reticle to auto-fill IP and 16-digit key.",
                        color = GlassTextSecondary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.SansSerif,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Text(
                        text = "Camera permission is required to scan the Host QR code.",
                        color = GlassTextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                    Button(
                        onClick = { permLauncher.launch(Manifest.permission.CAMERA) },
                        colors = ButtonDefaults.buttonColors(containerColor = GlassAccentCyan),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Grant Camera Permission", color = GlassBackground, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
