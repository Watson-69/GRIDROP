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
import java.io.InputStream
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
        // Query SAF metadata
        contentResolver.query(fileUri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex != -1) fileName = cursor.getString(nameIndex) ?: "file.bin"
                if (sizeIndex != -1) fileSize = cursor.getLong(sizeIndex)
            }
        }
    }

    suspend fun start(startOffset: Long = 0L): String = withContext(Dispatchers.IO) {
        _status.value = "sending"

        // Compute SHA-256
        val md = MessageDigest.getInstance("SHA-256")
        contentResolver.openInputStream(fileUri)?.use { stream ->
            val buf = ByteArray(64 * 1024)
            var read: Int
            while (stream.read(buf).also { read = it } != -1) {
                md.update(buf, 0, read)
            }
        }
        fileSha256 = md.digest().joinToString("") { "%02x".format(it) }

        val totalChunks = Math.ceil(fileSize.toDouble() / chunkSize).toInt()

        // 1. Send offer message
        val offerMsg = """{"type":"offer","fileId":"$fileId","name":"$fileName","size":$fileSize,"mime":"application/octet-stream","sha256":"$fileSha256","chunks":$totalChunks}"""
        connection.sendEncrypted(offerMsg)

        // 2. Await accept
        val acceptRaw = connection.receiveMessage()
        val acceptJson = Json.parseToJsonElement(acceptRaw).jsonObject
        val acceptType = acceptJson["type"]?.jsonPrimitive?.content

        if (acceptType == "reject") {
            _status.value = "failed"
            throw IllegalStateException("Transfer rejected: ${acceptJson["reason"]?.jsonPrimitive?.content}")
        }
        require(acceptType == "accept") { "Expected accept, got $acceptType" }

        // Start ack listening coroutine
        val ackJob = launch {
            while (isActive && ackedSeq.size < totalChunks && !isCancelled) {
                try {
                    val raw = connection.receiveMessage()
                    val json = Json.parseToJsonElement(raw).jsonObject
                    if (json["type"]?.jsonPrimitive?.content == "ack") {
                        val seq = json["seq"]?.jsonPrimitive?.intOrNull ?: continue
                        ackMutex.withLock {
                            ackedSeq.add(seq)
                            val pct = (ackedSeq.size.toDouble() / totalChunks.coerceAtLeast(1)) * 100.0
                            _progress.value = pct
                        }
                    }
                } catch (_: Exception) {
                    break
                }
            }
        }

        // 3. Stream chunks with 4 parallel sliding window
        val startSeq = (startOffset / chunkSize).toInt()
        var nextSeq = startSeq
        val inFlight = mutableSetOf<Int>()

        contentResolver.openInputStream(fileUri)?.use { stream ->
            // Skip to offset if resuming
            if (startOffset > 0) {
                stream.skip(startOffset)
            }

            while (ackedSeq.size < totalChunks && !isCancelled && !isPaused) {
                // Dispatch up to 4 parallel chunks in flight
                while (inFlight.size < 4 && nextSeq < totalChunks && !isCancelled && !isPaused) {
                    val seq = nextSeq++
                    val offset = seq.toLong() * chunkSize
                    val length = Math.min(chunkSize.toLong(), fileSize - offset).toInt()
                    val buffer = ByteArray(length)

                    var readTotal = 0
                    while (readTotal < length) {
                        val r = stream.read(buffer, readTotal, length - readTotal)
                        if (r == -1) break
                        readTotal += r
                    }

                    val base64Data = Base64.encodeToString(buffer, 0, readTotal, Base64.NO_WRAP)
                    inFlight.add(seq)

                    connection.sendEncrypted(
                        """{"type":"chunk","fileId":"$fileId","seq":$seq,"offset":$offset,"bytes":"$base64Data"}"""
                    )
                }

                delay(5)

                // Clean acknowledged chunks from inFlight
                ackMutex.withLock {
                    inFlight.removeAll(ackedSeq)
                }
            }
        }

        ackJob.join()

        // 4. Send done message
        connection.sendEncrypted("""{"type":"done","fileId":"$fileId","sha256":"$fileSha256"}""")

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
