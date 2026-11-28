package local.gripdrop.android.transport

import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.ServerSocket
import java.net.Socket

class HostServer(
    val port: Int = 52821,
    var code: String = Crypto.generateCode(),
    val devId: String = "android-host-${System.currentTimeMillis() % 10000}",
    val name: String = "Android-Host",
    @Volatile var allowWifiDirect: Boolean = true
) {
    private var serverSocket: ServerSocket? = null
    private var codeCreatedAt = System.currentTimeMillis()
    val salt = Crypto.generateSalt()

    private var badCodeAttempts = 0
    var isLockedOut = false
        private set

    var activeConnection: SocketConnection? = null
        private set
    var isPaired = false
        private set

    var onPairedCallback: ((SocketConnection) -> Unit)? = null
    var onErrorCallback: ((String, String) -> Unit)? = null
    var onIncomingPairingRequest: ((devId: String, name: String, onDecision: (Boolean) -> Unit) -> Unit)? = null

    val isCodeValid: Boolean
        get() = (System.currentTimeMillis() - codeCreatedAt) < 600_000L // 10 minutes TTL

    suspend fun start(scope: CoroutineScope) = withContext(Dispatchers.IO) {
        val server = ServerSocket(port)
        serverSocket = server

        scope.launch(Dispatchers.IO) {
            while (isActive && !server.isClosed) {
                try {
                    val clientSocket = server.accept()
                    handleClient(clientSocket, this)
                } catch (e: Exception) {
                    if (server.isClosed) break
                }
            }
        }
    }

    private suspend fun handleClient(socket: Socket, scope: CoroutineScope) {
        val conn = SocketConnection(socket, Crypto.ROLE_HOST)

        // 1. Permanent lockout check
        if (isLockedOut) {
            conn.sendPlain("""{"type":"error","code":"RATE_LIMITED","detail":"Permanently locked out after 10 failed attempts"}""")
            conn.close()
            return
        }

        // 2. Single pairing check
        if (isPaired || activeConnection != null) {
            conn.sendPlain("""{"type":"error","code":"PEER_BUSY","detail":"Host is in session with another peer"}""")
            conn.close()
            return
        }

        activeConnection = conn

        scope.launch(Dispatchers.IO) {
            try {
                var peerSalt: String? = null
                var peerDevId = "Unknown"

                while (isActive && !socket.isClosed) {
                    val rawMsg = conn.receiveMessage()
                    val json = Json.parseToJsonElement(rawMsg).jsonObject
                    val type = json["type"]?.jsonPrimitive?.content

                    when (type) {
                        "hello" -> {
                            if (!isCodeValid) {
                                conn.sendPlain("""{"type":"error","code":"CODE_MISMATCH","detail":"Host code expired"}""")
                                conn.close()
                                activeConnection = null
                                break
                            }

                            peerSalt = json["salt"]?.jsonPrimitive?.content
                            peerDevId = json["devId"]?.jsonPrimitive?.content ?: "Unknown"
                            val peerName = json["name"]?.jsonPrimitive?.content ?: "Unknown"

                            val confirmCallback = onIncomingPairingRequest
                            if (confirmCallback != null) {
                                val decisionCompletable = CompletableDeferred<Boolean>()
                                confirmCallback(peerDevId, peerName) { approved ->
                                    decisionCompletable.complete(approved)
                                }
                                val approved = decisionCompletable.await()
                                if (!approved) {
                                    conn.sendPlain("""{"type":"error","code":"PEER_BUSY","detail":"Pairing declined by host"}""")
                                    conn.close()
                                    activeConnection = null
                                    break
                                }
                            }

                            val remainingTtl = (600_000L - (System.currentTimeMillis() - codeCreatedAt)) / 1000L

                            // Respond with welcome
                            conn.sendPlain("""{"type":"welcome","devId":"$devId","name":"$name","salt":"$salt","codeTtlSec":$remainingTtl}""")
                        }

                        "auth_verify" -> {
                            val candidateCode = json["code"]?.jsonPrimitive?.content
                            if (candidateCode != code) {
                                badCodeAttempts++
                                if (badCodeAttempts >= 10) {
                                    isLockedOut = true
                                    conn.sendPlain("""{"type":"error","code":"CODE_MISMATCH","detail":"Lockout at attempt 10"}""")
                                    onErrorCallback?.invoke("CODE_MISMATCH", "Host permanently locked out")
                                } else {
                                    conn.sendPlain("""{"type":"error","code":"CODE_MISMATCH","detail":"Attempt $badCodeAttempts of 10"}""")
                                }
                                conn.close()
                                activeConnection = null
                                break
                            }

                            // Match! Derive key and authenticate
                            val key = Crypto.deriveSessionKey(code, salt, checkNotNull(peerSalt))
                            conn.setSessionKey(key)
                            isPaired = true
                            badCodeAttempts = 0

                            // Send heartbeat_ack
                            conn.sendEncrypted("""{"type":"heartbeat_ack"}""")
                            onPairedCallback?.invoke(conn)
                            break // Hand connection off to transfer receiver
                        }

                        "wifi_verify" -> {
                            if (!allowWifiDirect) {
                                conn.sendPlain("""{"type":"error","code":"PEER_BUSY","detail":"Host requires 16-digit pairing key"}""")
                                conn.close()
                                activeConnection = null
                                break
                            }
                            val jDevId = json["devId"]?.jsonPrimitive?.content ?: peerDevId
                            val key = Crypto.deriveWifiSessionKey(devId, jDevId, salt, checkNotNull(peerSalt))
                            conn.setSessionKey(key)
                            isPaired = true
                            badCodeAttempts = 0

                            conn.sendEncrypted("""{"type":"heartbeat_ack"}""")
                            onPairedCallback?.invoke(conn)
                            break
                        }
                    }
                }
            } catch (e: Exception) {
                activeConnection = null
                isPaired = false
            }
        }
    }

    fun stop() {
        try {
            activeConnection?.close()
            serverSocket?.close()
        } catch (_: Exception) {}
        activeConnection = null
        isPaired = false
    }
}
