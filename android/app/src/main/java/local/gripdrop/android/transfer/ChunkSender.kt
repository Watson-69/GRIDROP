package local.gripdrop.android.transfer

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import local.gripdrop.android.transport.SocketConnection
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.UUID

class ChunkSender(
    val connection: SocketConnection,
    val contentResolver: ContentResolver,
    val fileUri: Uri
) {
    val fileId = "f-${UUID.randomUUID()}"
    val chunkSize = 512 * 1024 // 512 KB

    private val _progress = MutableStateFlow(0.0)
    val progress = _progress.asStateFlow()

    private val _status = MutableStateFlow("queued")
    val status = _status.asStateFlow()

    private var isCancelled = false
    private var isPaused = false

    private val ackedSeq = mutableSetOf<Int>()
    private val ackMutex = Mutex()

    var fileName: String = "file.bin"
        private set
    var fileSize: Long = 0L
        private set
    var fileSha256: String = ""
        private set

    init {
        contentResolver.query(fileUri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex != -1) fileName = cursor.getString(nameIndex) ?: "file.bin"
                if (sizeIndex != -1 && !cursor.isNull(sizeIndex)) fileSize = cursor.getLong(sizeIndex)
            }
        }
    }

    suspend fun start(startOffset: Long = 0L): String = withContext(Dispatchers.IO) {
        _status.value = "sending"

        // Compute SHA-256 & confirm exact byte size cleanly
        val md = MessageDigest.getInstance("SHA-256")
        var measuredSize = 0L
        val hashStream = contentResolver.openInputStream(fileUri)
            ?: throw FileNotFoundException("Cannot open selected file URI: $fileUri")
        hashStream.use { stream ->
            val buf = ByteArray(64 * 1024)
            var read: Int
            while (stream.read(buf).also { read = it } != -1) {
                md.update(buf, 0, read)
                measuredSize += read
            }
        }
        if (fileSize <= 0L && measuredSize > 0L) {
            fileSize = measuredSize
        }
        fileSha256 = md.digest().joinToString("") { "%02x".format(it) }

        val totalChunks = if (fileSize == 0L) 0 else Math.ceil(fileSize.toDouble() / chunkSize).toInt()

        // 1. Send safe JSON offer message
        val offerMsg = buildJsonObject {
            put("type", "offer")
            put("fileId", fileId)
            put("name", fileName)
            put("size", fileSize)
            put("mime", "application/octet-stream")
            put("sha256", fileSha256)
            put("chunks", totalChunks)
        }.toString()
        connection.sendEncrypted(offerMsg)

        // 2. Await accept / resume / reject / error via demuxed sender channel
        var effectiveStartOffset = startOffset
        while (true) {
            val rawResp = connection.receiveForSender()
            val respJson = Json.parseToJsonElement(rawResp).jsonObject
            when (val respType = respJson["type"]?.jsonPrimitive?.content) {
                "accept" -> break
                "resume" -> {
                    effectiveStartOffset = respJson["offset"]?.jsonPrimitive?.longOrNull ?: startOffset
                    break
                }
                "reject" -> {
                    _status.value = "failed"
                    throw IllegalStateException("Peer rejected file: ${respJson["reason"]?.jsonPrimitive?.content ?: "Unknown reason"}")
                }
                "error" -> {
                    _status.value = "failed"
                    val code = respJson["code"]?.jsonPrimitive?.content ?: "ERROR"
                    val detail = respJson["detail"]?.jsonPrimitive?.content ?: "Peer reported an error"
                    throw IllegalStateException("$code: $detail")
                }
                else -> {
                    _status.value = "failed"
                    throw IllegalStateException("Unexpected response waiting for accept: $respType")
                }
            }
        }

        if (totalChunks == 0) {
            val doneMsg = buildJsonObject {
                put("type", "done")
                put("fileId", fileId)
                put("sha256", fileSha256)
            }.toString()
            connection.sendEncrypted(doneMsg)
            _progress.value = 100.0
            _status.value = "done"
            return@withContext fileSha256
        }

        val startSeq = (effectiveStartOffset / chunkSize).toInt()
        val expectedAcks = totalChunks - startSeq

        val ackJob = launch {
            while (isActive && !isCancelled && !isPaused) {
                val ackCount = ackMutex.withLock { ackedSeq.size }
                if (ackCount >= expectedAcks) break

                val raw = connection.receiveForSender()
                val json = Json.parseToJsonElement(raw).jsonObject
                when (json["type"]?.jsonPrimitive?.content) {
                    "ack" -> {
                        val seq = json["seq"]?.jsonPrimitive?.intOrNull ?: continue
                        ackMutex.withLock {
                            ackedSeq.add(seq)
                            val pct = (ackedSeq.size.toDouble() / expectedAcks.coerceAtLeast(1)) * 100.0
                            _progress.value = pct.coerceIn(0.0, 100.0)
                        }
                    }
                    "error" -> {
                        val code = json["code"]?.jsonPrimitive?.content ?: "ERROR"
                        val detail = json["detail"]?.jsonPrimitive?.content ?: "Peer reported an error"
                        throw IllegalStateException("$code: $detail")
                    }
                }
            }
        }

        // 3. Stream chunks with 4-parallel sliding window (reuse single 512KB buffer to avoid GC churn)
        var nextSeq = startSeq
        val inFlight = mutableSetOf<Int>()
        val reusableBuffer = ByteArray(chunkSize)

        val dataStream = contentResolver.openInputStream(fileUri)
            ?: throw FileNotFoundException("Cannot reopen file URI for streaming: $fileUri")
        dataStream.use { stream ->
            if (effectiveStartOffset > 0) {
                var remaining = effectiveStartOffset
                while (remaining > 0) {
                    val skipped = stream.skip(remaining)
                    if (skipped <= 0) break
                    remaining -= skipped
                }
            }

            while (!isCancelled && !isPaused) {
                val ackCount = ackMutex.withLock {
                    inFlight.removeAll(ackedSeq)
                    ackedSeq.size
                }
                if (ackCount >= expectedAcks) break

                while (inFlight.size < 4 && nextSeq < totalChunks && !isCancelled && !isPaused) {
                    val seq = nextSeq++
                    val offset = seq.toLong() * chunkSize
                    val length = Math.min(chunkSize.toLong(), fileSize - offset).toInt()

                    var readTotal = 0
                    while (readTotal < length) {
                        val r = stream.read(reusableBuffer, readTotal, length - readTotal)
                        if (r == -1) break
                        readTotal += r
                    }

                    val base64Data = Base64.encodeToString(reusableBuffer, 0, readTotal, Base64.NO_WRAP)
                    inFlight.add(seq)

                    val chunkMsg = buildJsonObject {
                        put("type", "chunk")
                        put("fileId", fileId)
                        put("seq", seq)
                        put("offset", offset)
                        put("bytes", base64Data)
                    }.toString()
                    connection.sendEncrypted(chunkMsg)
                }

                delay(5)
            }
        }

        if (isCancelled) {
            ackJob.cancel()
            val cancelMsg = buildJsonObject {
                put("type", "cancel")
                put("fileId", fileId)
            }.toString()
            try { connection.sendEncrypted(cancelMsg) } catch (_: Exception) {}
            _status.value = "failed"
            throw IllegalStateException("Transfer cancelled")
        }

        ackJob.join()

        // 4. Send done message
        val doneMsg = buildJsonObject {
            put("type", "done")
            put("fileId", fileId)
            put("sha256", fileSha256)
        }.toString()
        connection.sendEncrypted(doneMsg)

        _progress.value = 100.0
        _status.value = "done"
        fileSha256
    }

    fun pause() {
        isPaused = true
        _status.value = "paused"
    }

    fun resume() {
        isPaused = false
        _status.value = "sending"
    }

    fun cancel() {
        isCancelled = true
        _status.value = "failed"
    }
}
