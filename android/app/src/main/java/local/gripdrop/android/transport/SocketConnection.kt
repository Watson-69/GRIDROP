package local.gripdrop.android.transport

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

/**
 * Manages length-prefixed stream framing, encryption, replay protection, and dispatch over a raw Socket.
 */
class SocketConnection(
    val socket: Socket,
    val role: Int = Crypto.ROLE_JOINER
) {
    private val inputStream = DataInputStream(socket.getInputStream())
    private val outputStream = DataOutputStream(socket.getOutputStream())
    private val sendMutex = Mutex()

    private var sessionKey: ByteArray? = null
    private var sendCounter = 1L
    private var lastRecvCounter = 0L

    fun setSessionKey(key: ByteArray) {
        this.sessionKey = key
    }

    val isEncrypted: Boolean get() = sessionKey != null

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
        val payloadLen = inputStream.readInt()
        require(payloadLen in 1..32 * 1024 * 1024) { "Invalid frame length: $payloadLen" }

        val framePayload = ByteArray(payloadLen)
        inputStream.readFully(framePayload)

        // If the payload starts with '{' (0x7B), it's plaintext JSON (e.g. handshake or unauthenticated error)
        if (framePayload.isNotEmpty() && framePayload[0] == 0x7B.toByte()) {
            return@withContext String(framePayload, StandardCharsets.UTF_8)
        }

        val key = sessionKey
        if (key != null) {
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

    fun close() {
        try {
            socket.close()
        } catch (_: Exception) {}
    }
}
