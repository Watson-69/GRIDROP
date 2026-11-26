package local.gripdrop.android.transport

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import java.nio.charset.StandardCharsets

/**
 * Manages length-prefixed stream framing, encryption, and dispatch over a raw Socket.
 */
class SocketConnection(
    val socket: Socket,
    val role: Int = Crypto.ROLE_JOINER
) {
    private val inputStream = DataInputStream(socket.getInputStream())
    private val outputStream = DataOutputStream(socket.getOutputStream())

    private var sessionKey: ByteArray? = null
    private var sendCounter = 1L

    fun setSessionKey(key: ByteArray) {
        this.sessionKey = key
    }

    val isEncrypted: Boolean get() = sessionKey != null

    suspend fun sendPlain(json: String) = withContext(Dispatchers.IO) {
        val utf8 = json.toByteArray(StandardCharsets.UTF_8)
        val frame = Crypto.packPlainFrame(utf8)
        outputStream.write(frame)
        outputStream.flush()
    }

    suspend fun sendEncrypted(json: String) = withContext(Dispatchers.IO) {
        val key = checkNotNull(sessionKey) { "Session key not established" }
        val utf8 = json.toByteArray(StandardCharsets.UTF_8)
        val frame = Crypto.packEncryptedFrame(utf8, key, role, sendCounter++)
        outputStream.write(frame)
        outputStream.flush()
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
            val decrypted = Crypto.unpackEncryptedFrame(framePayload, key)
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
