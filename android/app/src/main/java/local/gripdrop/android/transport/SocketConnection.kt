package local.gripdrop.android.transport

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

/**
 * Manages length-prefixed stream framing, encryption, replay protection, and
 * single-reader session demultiplexing so simultaneous send & receive never race on DataInputStream.
 */
class SocketConnection(
    val socket: Socket,
    val role: Int = Crypto.ROLE_JOINER
) {
    private val inputStream = DataInputStream(socket.getInputStream())
    private val outputStream = DataOutputStream(socket.getOutputStream())
    private val sendMutex = Mutex()
    private val recvMutex = Mutex()

    private var sessionKey: ByteArray? = null
    private var sendCounter = 1L
    private var lastRecvCounter = 0L

    @Volatile
    private var demuxActive = false
    private var demuxJob: Job? = null
    private val senderChannel = Channel<String>(Channel.UNLIMITED)
    private val receiverChannel = Channel<String>(Channel.UNLIMITED)

    @Volatile
    var onGrabControl: ((type: String, fileName: String, fileSize: Long) -> Unit)? = null

    suspend fun sendGrabHold(fileName: String, fileSize: Long) {
        val payload = JSONObject().apply {
            put("type", "grab_hold")
            put("fileName", fileName)
            put("fileSize", fileSize)
        }.toString()
        sendEncrypted(payload)
    }

    suspend fun sendGrabCancel() {
        sendEncrypted("""{"type":"grab_cancel"}""")
    }

    suspend fun sendGrabDrop() {
        sendEncrypted("""{"type":"grab_drop"}""")
    }

    suspend fun sendGrabDeclined(reason: String = "No staged file on sender") {
        val payload = JSONObject().apply {
            put("type", "grab_declined")
            put("fileName", reason)
        }.toString()
        sendEncrypted(payload)
    }

    fun setSessionKey(key: ByteArray) {
        this.sessionKey = key
    }

    val isEncrypted: Boolean get() = sessionKey != null
    val isConnected: Boolean get() = !socket.isClosed && socket.isConnected

    suspend fun sendPlain(json: String) = withContext(Dispatchers.IO) {
        val utf8 = json.toByteArray(StandardCharsets.UTF_8)
        val frame = Crypto.packPlainFrame(utf8)
        sendMutex.withLock {
            outputStream.write(frame)
            outputStream.flush()
        }
    }

    suspend fun sendEncrypted(json: String) = withContext(Dispatchers.IO) {
        val key = checkNotNull(sessionKey) { "Session key not established" }
        val utf8 = json.toByteArray(StandardCharsets.UTF_8)
        sendMutex.withLock {
            val frame = Crypto.packEncryptedFrame(utf8, key, role, sendCounter++)
            outputStream.write(frame)
            outputStream.flush()
        }
    }

    suspend fun receiveMessage(): String = withContext(Dispatchers.IO) {
        recvMutex.withLock {
            readNextFrameLocked()
        }
    }

    private fun readNextFrameLocked(): String {
        val payloadLen = inputStream.readInt()
        require(payloadLen in 1..32 * 1024 * 1024) { "Invalid frame length: $payloadLen" }

        val framePayload = ByteArray(payloadLen)
        inputStream.readFully(framePayload)

        if (framePayload.isNotEmpty() && framePayload[0] == 0x7B.toByte()) {
            return String(framePayload, StandardCharsets.UTF_8)
        }

        val key = sessionKey
        return if (key != null) {
            val nonceBuf = ByteBuffer.wrap(framePayload, 0, Crypto.NONCE_LEN)
            val senderRole = nonceBuf.int
            val counter = nonceBuf.long
            val expectedPeerRole = if (role == Crypto.ROLE_HOST) Crypto.ROLE_JOINER else Crypto.ROLE_HOST
            if (senderRole != expectedPeerRole || counter <= lastRecvCounter) {
                throw SecurityException("REPLAY_DETECTED: Invalid nonce role or non-monotonic counter")
            }
            val decrypted = Crypto.unpackEncryptedFrame(framePayload, key)
            lastRecvCounter = counter
            String(decrypted, StandardCharsets.UTF_8)
        } else {
            String(framePayload, StandardCharsets.UTF_8)
        }
    }

    private fun extractJsonType(raw: String): String? {
        val limit = minOf(raw.length, 160)
        val keyIdx = raw.indexOf("\"type\"")
        if (keyIdx in 0 until limit) {
            val colonIdx = raw.indexOf(':', keyIdx + 6)
            if (colonIdx in 0 until limit) {
                var q1 = colonIdx + 1
                while (q1 < limit && raw[q1].isWhitespace()) q1++
                if (q1 < limit && raw[q1] == '"') {
                    val q2 = raw.indexOf('"', q1 + 1)
                    if (q2 > q1) return raw.substring(q1 + 1, q2)
                }
            }
        }
        return try {
            Json.parseToJsonElement(raw).jsonObject["type"]?.jsonPrimitive?.content
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Starts a single sequential reader loop after pairing completes, routing
     * sender responses (accept/resume/reject/ack) and receiver frames (offer/chunk/done/cancel)
     * into disjoint channels with zero stream corruption.
     */
    fun startSessionDemux(scope: CoroutineScope) {
        if (demuxActive) return
        demuxActive = true
        demuxJob = scope.launch(Dispatchers.IO) {
            try {
                while (isActive && isConnected) {
                    val raw = receiveMessage()
                    val type = extractJsonType(raw)
                    when (type) {
                        "accept", "resume", "reject", "ack" -> senderChannel.trySend(raw)
                        "offer", "chunk", "done", "cancel", "leave" -> receiverChannel.trySend(raw)
                        "heartbeat" -> {
                            try { sendEncrypted("""{"type":"heartbeat_ack"}""") } catch (_: Exception) {}
                        }
                        "heartbeat_ack" -> {}
                        "grab_hold", "grab_cancel", "grab_drop", "grab_declined" -> {
                            try {
                                val obj = Json.parseToJsonElement(raw).jsonObject
                                val fName = obj["fileName"]?.jsonPrimitive?.content ?: ""
                                val fSize = obj["fileSize"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
                                onGrabControl?.invoke(type, fName, fSize)
                            } catch (_: Exception) {}
                        }
                        "error" -> {
                            senderChannel.trySend(raw)
                            receiverChannel.trySend(raw)
                        }
                        else -> receiverChannel.trySend(raw)
                    }
                }
            } catch (ce: CancellationException) {
                senderChannel.close(ce)
                receiverChannel.close(ce)
            } catch (e: Exception) {
                senderChannel.close(e)
                receiverChannel.close(e)
            }
        }
    }

    suspend fun receiveForSender(): String =
        if (demuxActive) senderChannel.receive() else receiveMessage()

    suspend fun receiveForReceiver(): String =
        if (demuxActive) receiverChannel.receive() else receiveMessage()

    fun close() {
        demuxJob?.cancel()
        senderChannel.close()
        receiverChannel.close()
        try {
            socket.close()
        } catch (_: Exception) {}
    }
}
