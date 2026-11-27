package local.gripdrop.android.transport

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.Socket

class JoinerClient(
    val hostIp: String,
    val hostPort: Int = 52821,
    val devId: String = "android-joiner-${System.currentTimeMillis() % 10000}",
    val name: String = "Android-Joiner"
) {
    val salt = Crypto.generateSalt()
    var connection: SocketConnection? = null
        private set
    var hostSalt: String? = null
        private set
    var hostDevId: String? = null
        private set
    var hostName: String? = null
        private set
    var isPaired = false
        private set

    suspend fun connectAndHandshake(
        onConfirmHost: (suspend (hostDevId: String, hostName: String) -> Boolean)? = null
    ): SocketConnection = withContext(Dispatchers.IO) {
        val socket = Socket(hostIp, hostPort)
        val conn = SocketConnection(socket, Crypto.ROLE_JOINER)
        connection = conn

        // 1. Send plain hello
        conn.sendPlain("""{"type":"hello","devId":"$devId","name":"$name","salt":"$salt"}""")

        // 2. Receive welcome
        val welcomeRaw = conn.receiveMessage()
        val json = Json.parseToJsonElement(welcomeRaw).jsonObject
        val type = json["type"]?.jsonPrimitive?.content

        if (type == "error") {
            val code = json["code"]?.jsonPrimitive?.content ?: "UNKNOWN"
            val detail = json["detail"]?.jsonPrimitive?.content ?: ""
            throw IllegalStateException("$code: $detail")
        }

        require(type == "welcome") { "Expected welcome, got $type" }
        hostSalt = checkNotNull(json["salt"]?.jsonPrimitive?.content) { "Missing host salt" }
        hostDevId = json["devId"]?.jsonPrimitive?.content
        hostName = json["name"]?.jsonPrimitive?.content

        if (onConfirmHost != null) {
            val approved = onConfirmHost(hostDevId ?: "Host", hostName ?: "Host")
            if (!approved) {
                conn.close()
                throw IllegalStateException("Pairing cancelled by user")
            }
        }

        conn
    }

    suspend fun submitCode(code: String) = withContext(Dispatchers.IO) {
        val conn = checkNotNull(connection) { "Must call connectAndHandshake first" }
        val hSalt = checkNotNull(hostSalt) { "Missing host salt" }

        // Derive key
        val key = Crypto.deriveSessionKey(code, hSalt, salt)
        conn.setSessionKey(key)

        // Send auth_verify plain frame
        conn.sendPlain("""{"type":"auth_verify","code":"$code"}""")

        // Await heartbeat_ack or error
        val responseRaw = conn.receiveMessage()
        val json = Json.parseToJsonElement(responseRaw).jsonObject
        val type = json["type"]?.jsonPrimitive?.content

        if (type == "error") {
            val codeErr = json["code"]?.jsonPrimitive?.content ?: "UNKNOWN"
            val detail = json["detail"]?.jsonPrimitive?.content ?: ""
            throw IllegalStateException("$codeErr: $detail")
        }

        require(type == "heartbeat_ack") { "Expected heartbeat_ack, got $type" }
        isPaired = true
    }

    fun disconnect() {
        try {
            connection?.close()
        } catch (_: Exception) {}
        connection = null
        isPaired = false
    }
}
