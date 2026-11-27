package local.gripdrop.android.transfer

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.*
import local.gripdrop.android.transport.SocketConnection
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

class ChunkReceiver(
    val context: Context,
    val connection: SocketConnection
) {
    private val _progress = MutableStateFlow(0.0)
    val progress = _progress.asStateFlow()

    private val _status = MutableStateFlow("queued")
    val status = _status.asStateFlow()

    var savedFileUri: Uri? = null
        private set
    var receivedSha256: String? = null
        private set
    var receivedMime: String = "application/octet-stream"
        private set

    companion object {
        const val MAX_FILENAME_LENGTH = 200
        private val BLOCKED_EXTENSIONS = setOf("exe", "bat", "cmd", "sh", "apk", "msi", "vbs", "ps1")

        fun sanitizeFilename(rawName: String): String {
            if (rawName.isBlank()) return "gripdrop_${System.currentTimeMillis()}.bin"
            val noNulls = rawName.replace("\u0000", "")
            val baseName = File(noNulls.replace('\\', '/')).name
            var cleaned = if (baseName.isBlank() || baseName == "." || baseName == "..") {
                "gripdrop_${System.currentTimeMillis()}.bin"
            } else {
                baseName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            }
            if (cleaned.length > MAX_FILENAME_LENGTH) {
                val dot = cleaned.lastIndexOf('.')
                cleaned = if (dot > 0) {
                    val ext = cleaned.substring(dot)
                    val stem = cleaned.substring(0, (MAX_FILENAME_LENGTH - ext.length).coerceAtLeast(1))
                    stem + ext
                } else {
                    cleaned.take(MAX_FILENAME_LENGTH)
                }
            }
            val ext = cleaned.substringAfterLast('.', "").lowercase()
            if (ext in BLOCKED_EXTENSIONS) {
                cleaned = "$cleaned.gripdrop_quarantine"
            }
            return cleaned
        }
    }

    var receivedFileName: String = "Incoming File"
        private set
    var receivedFileSize: Long = 0L
        private set

    suspend fun startReceive(onOffer: ((fileName: String, fileSize: Long) -> Unit)? = null): Uri = withContext(Dispatchers.IO) {
        _status.value = "receiving"

        // 1. Receive offer via demuxed receiver channel
        var offerJson: JsonObject? = null
        while (offerJson == null) {
            val raw = connection.receiveForReceiver()
            val parsed = Json.parseToJsonElement(raw).jsonObject
            when (parsed["type"]?.jsonPrimitive?.content) {
                "offer" -> offerJson = parsed
                "error" -> {
                    val code = parsed["code"]?.jsonPrimitive?.content ?: "ERROR"
                    val detail = parsed["detail"]?.jsonPrimitive?.content ?: "Peer reported error"
                    throw IllegalStateException("$code: $detail")
                }
                "leave" -> throw IllegalStateException("PEER_LEFT: Peer disconnected")
            }
        }

        val rawFileId = offerJson["fileId"]?.jsonPrimitive?.content ?: "unknown"
        val fileId = sanitizeFilename(rawFileId)
        val rawFileName = offerJson["name"]?.jsonPrimitive?.content ?: "file.bin"
        val fileName = sanitizeFilename(rawFileName)
        val fileSize = offerJson["size"]?.jsonPrimitive?.longOrNull ?: 0L
        val expectedSha256 = offerJson["sha256"]?.jsonPrimitive?.content ?: ""
        val totalChunks = offerJson["chunks"]?.jsonPrimitive?.intOrNull ?: 0
        val rawMime = offerJson["mime"]?.jsonPrimitive?.content ?: ""
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val guessedMime = if (ext.isNotEmpty()) MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) else null
        val resolvedMime = when {
            !guessedMime.isNullOrBlank() -> guessedMime
            rawMime.isNotBlank() && rawMime != "application/octet-stream" -> rawMime
            else -> "application/octet-stream"
        }

        receivedFileName = fileName
        receivedFileSize = fileSize
        receivedMime = resolvedMime
        onOffer?.invoke(fileName, fileSize)

        // 2. Pre-check disk space (fileSize + 10MB headroom)
        val filesDir = context.filesDir
        val stat = StatFs(filesDir.path)
        val availableBytes = stat.availableBytes
        if (availableBytes < (fileSize + 10 * 1024 * 1024)) {
            connection.sendEncrypted(
                buildJsonObject {
                    put("type", "reject")
                    put("fileId", rawFileId)
                    put("reason", "DISK_FULL")
                }.toString()
            )
            _status.value = "failed"
            throw IllegalStateException("DISK_FULL: Insufficient disk space on device")
        }

        // Accept offer (preserve sender's exact rawFileId so Windows ChunkSender matches acc.FileId)
        connection.sendEncrypted(
            buildJsonObject {
                put("type", "accept")
                put("fileId", rawFileId)
            }.toString()
        )

        // Open temp file for random access
        val tmpFile = File(context.cacheDir, ".gripdrop_$fileId.tmp")
        val raf = RandomAccessFile(tmpFile, "rw")
        val receivedChunks = mutableSetOf<Int>()

        try {
            while (isActive && receivedChunks.size < totalChunks) {
                val rawMsg = connection.receiveForReceiver()
                val json = Json.parseToJsonElement(rawMsg).jsonObject
                val type = json["type"]?.jsonPrimitive?.content

                if (type == "chunk") {
                    val seq = json["seq"]?.jsonPrimitive?.intOrNull ?: continue
                    val offset = json["offset"]?.jsonPrimitive?.longOrNull ?: continue
                    val bytesBase64 = json["bytes"]?.jsonPrimitive?.content ?: continue

                    val chunkBytes = Base64.decode(bytesBase64, Base64.NO_WRAP)
                    require(offset >= 0L && offset + chunkBytes.size <= fileSize) { "RESUME_FAILED: Chunk offset out of bounds" }
                    raf.seek(offset)
                    raf.write(chunkBytes)
                    receivedChunks.add(seq)

                    // Send ack
                    val ackMsg = buildJsonObject {
                        put("type", "ack")
                        put("fileId", rawFileId)
                        put("seq", seq)
                        put("offset", offset)
                    }.toString()
                    connection.sendEncrypted(ackMsg)

                    val pct = (receivedChunks.size.toDouble() / totalChunks.coerceAtLeast(1)) * 100.0
                    _progress.value = pct
                } else if (type == "cancel") {
                    tmpFile.delete()
                    _status.value = "failed"
                    throw IllegalStateException("Transfer cancelled by peer")
                } else if (type == "error") {
                    tmpFile.delete()
                    _status.value = "failed"
                    throw IllegalStateException("${json["code"]?.jsonPrimitive?.content}: ${json["detail"]?.jsonPrimitive?.content}")
                }
            }

            // Receive done message
            val doneRaw = connection.receiveForReceiver()
            val doneJson = Json.parseToJsonElement(doneRaw).jsonObject
            val doneSha256 = doneJson["sha256"]?.jsonPrimitive?.content ?: ""

            raf.close()

            // Verify SHA-256
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(tmpFile).use { fis ->
                val buf = ByteArray(64 * 1024)
                var r: Int
                while (fis.read(buf).also { r = it } != -1) {
                    md.update(buf, 0, r)
                }
            }
            val computedHash = md.digest().joinToString("") { "%02x".format(it) }

            if (!computedHash.equals(doneSha256, ignoreCase = true) || !computedHash.equals(expectedSha256, ignoreCase = true)) {
                tmpFile.delete()
                connection.sendEncrypted("""{"type":"error","code":"HASH_MISMATCH","detail":"Computed $computedHash != $doneSha256"}""")
                _status.value = "failed"
                throw IllegalStateException("HASH_MISMATCH: Computed hash does not match expected")
            }

            receivedSha256 = computedHash

            // Save to Downloads via MediaStore (Android 10+) with real MIME type so viewers & Gallery open directly
            val finalUri = saveToDownloads(tmpFile, fileName, resolvedMime)
            tmpFile.delete()

            savedFileUri = finalUri
            _status.value = "done"
            _progress.value = 100.0

            finalUri
        } finally {
            try { raf.close() } catch (_: Exception) {}
        }
    }

    private fun saveToDownloads(srcFile: File, displayName: String, mimeType: String): Uri {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                ?: throw IllegalStateException("Failed to create MediaStore entry")
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(srcFile).use { it.copyTo(out) }
            }
            uri
        } else {
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            downloadsDir.mkdirs()
            val dest = File(downloadsDir, displayName)
            FileInputStream(srcFile).use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output)
                }
            }
            FileProvider.getUriForFile(context, "local.gripdrop.android.fileprovider", dest)
        }
    }
}
