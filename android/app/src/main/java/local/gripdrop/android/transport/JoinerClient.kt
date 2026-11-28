package local.gripdrop.android.transport

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class ConnectionDiagnosticException(
    val userTitle: String,
    val userMessage: String,
    val technicalDetail: String
) : Exception(userMessage)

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

    companion object {
        const val CONNECT_TIMEOUT_MS = 6000

        /**
         * Validates user-supplied host target and resolves preferred IPv4 address where available.
         */
        fun resolveTargetAddress(rawHost: String, port: Int): InetSocketAddress {
            val cleaned = rawHost.trim().substringBefore('%')
            if (cleaned.isEmpty()) {
                throw ConnectionDiagnosticException(
                    userTitle = "No host IP selected",
                    userMessage = "Choose a discovered peer, scan the host's QR code, or enter its LAN IP under Manual IP.",
                    technicalDetail = "Target host string was empty before attempting socket connect."
                )
            }
            if (port !in 1..65535) {
                throw ConnectionDiagnosticException(
                    userTitle = "Invalid TCP port ($port)",
                    userMessage = "Port must be between 1 and 65535 (default is 52821).",
                    technicalDetail = "Port $port out of valid TCP range."
                )
            }
            val resolved = try {
                val all = InetAddress.getAllByName(cleaned)
                all.firstOrNull { it is Inet4Address } ?: all.firstOrNull()
                    ?: throw UnknownHostException(cleaned)
            } catch (e: UnknownHostException) {
                throw ConnectionDiagnosticException(
                    userTitle = "Couldn't resolve host \"$cleaned\"",
                    userMessage = "Check the IP address or hostname under Manual IP and ensure both devices are on the same Wi-Fi.",
                    technicalDetail = e.toString()
                )
            }
            return InetSocketAddress(resolved, port)
        }
    }

    suspend fun connectAndHandshake(
        onConfirmHost: (suspend (hostDevId: String, hostName: String) -> Boolean)? = null
    ): SocketConnection = withContext(Dispatchers.IO) {
        val target = resolveTargetAddress(hostIp, hostPort)
        val socket = Socket()
        try {
            socket.connect(target, CONNECT_TIMEOUT_MS)
        } catch (e: SocketTimeoutException) {
            try { socket.close() } catch (_: Exception) {}
            throw ConnectionDiagnosticException(
                userTitle = "Connection timed out",
                userMessage = "Host ${target.address.hostAddress}:${target.port} didn't respond within ${CONNECT_TIMEOUT_MS / 1000}s.",
                technicalDetail = "${e.javaClass.simpleName}: ${e.message} (target=${target.address.hostAddress}:${target.port})"
            )
        } catch (e: ConnectException) {
            try { socket.close() } catch (_: Exception) {}
            val addr = target.address.hostAddress ?: hostIp
            val hint = if (addr == "127.0.0.1" || addr == "::1") {
                "You dialed localhost ($addr). To reach another laptop or phone, select it in Discovered Peers, scan its QR code, or enter its Wi-Fi IPv4."
            } else {
                "Couldn't reach $addr:${target.port}. Confirm Host Mode is running on that device and TCP port ${target.port} isn't blocked by a firewall."
            }
            throw ConnectionDiagnosticException(
                userTitle = "Couldn't reach host on LAN",
                userMessage = hint,
                technicalDetail = "${e.javaClass.simpleName}: ${e.message}"
            )
        } catch (e: Exception) {
            try { socket.close() } catch (_: Exception) {}
            throw ConnectionDiagnosticException(
                userTitle = "Network connection failed",
                userMessage = "Unable to open direct P2P link to ${target.address.hostAddress}:${target.port}.",
                technicalDetail = "${e.javaClass.simpleName}: ${e.message}"
            )
        }

        val conn = SocketConnection(socket, Crypto.ROLE_JOINER)
        connection = conn

        conn.sendPlain("""{"type":"hello","devId":"$devId","name":"$name","salt":"$salt"}""")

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

        val key = Crypto.deriveSessionKey(code, hSalt, salt)
        conn.setSessionKey(key)

        conn.sendPlain("""{"type":"auth_verify","code":"$code"}""")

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

    suspend fun submitWifiPair() = withContext(Dispatchers.IO) {
        val conn = checkNotNull(connection) { "Must call connectAndHandshake first" }
        val hSalt = checkNotNull(hostSalt) { "Missing host salt" }
        val hDevId = hostDevId ?: "Host"

        val key = Crypto.deriveWifiSessionKey(hDevId, devId, hSalt, salt)
        conn.setSessionKey(key)

        conn.sendPlain("""{"type":"wifi_verify","devId":"$devId"}""")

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
