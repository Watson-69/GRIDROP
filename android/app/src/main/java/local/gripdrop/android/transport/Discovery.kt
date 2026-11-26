package local.gripdrop.android.transport

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

data class DiscoveredPeer(
    val name: String,
    val ip: String,
    val port: Int,
    val fingerprint: String
)

class Discovery(
    val context: Context,
    val deviceName: String,
    val tcpPort: Int = 52821,
    val discoveryPort: Int = 52820
) {
    val fingerprint = Crypto.generateSalt().take(12)
    private var broadcastSocket: DatagramSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private val _peers = MutableSharedFlow<DiscoveredPeer>(extraBufferCapacity = 10)
    val peers = _peers.asSharedFlow()

    fun start(scope: CoroutineScope) {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        multicastLock = wifi?.createMulticastLock("GripDropDiscovery")?.apply {
            setReferenceCounted(true)
            acquire()
        }

        scope.launch(Dispatchers.IO) {
            try {
                val socket = DatagramSocket(discoveryPort).apply {
                    broadcast = true
                }
                broadcastSocket = socket

                // Listener job
                launch {
                    val buf = ByteArray(2048)
                    while (isActive && !socket.isClosed) {
                        try {
                            val packet = DatagramPacket(buf, buf.size)
                            socket.receive(packet)
                            val str = String(packet.data, 0, packet.length, Charsets.UTF_8)
                            val json = Json.parseToJsonElement(str).jsonObject
                            val fp = json["fingerprint"]?.jsonPrimitive?.content

                            if (fp != null && fp != fingerprint) {
                                val name = json["name"]?.jsonPrimitive?.content ?: "Unknown"
                                val port = json["port"]?.jsonPrimitive?.content?.toIntOrNull() ?: 52821
                                val ip = packet.address.hostAddress ?: "127.0.0.1"
                                _peers.tryEmit(DiscoveredPeer(name, ip, port, fp))
                            }
                        } catch (_: Exception) {}
                    }
                }

                // Periodic broadcaster job
                launch {
                    val broadcastAddr = InetAddress.getByName("255.255.255.255")
                    while (isActive && !socket.isClosed) {
                        try {
                            val msg = """{"name":"$deviceName","port":$tcpPort,"fingerprint":"$fingerprint"}"""
                            val data = msg.toByteArray(Charsets.UTF_8)
                            val packet = DatagramPacket(data, data.size, broadcastAddr, discoveryPort)
                            socket.send(packet)
                        } catch (_: Exception) {}
                        delay(2000L)
                    }
                }
            } catch (_: Exception) {}
        }
    }

    fun stop() {
        try {
            broadcastSocket?.close()
            multicastLock?.release()
        } catch (_: Exception) {}
        broadcastSocket = null
        multicastLock = null
    }
}
