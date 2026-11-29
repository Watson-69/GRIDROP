package local.gripdrop.android.transport

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface

data class DiscoveredPeer(
    val name: String,
    val ip: String,
    val port: Int,
    val fingerprint: String,
    val isHosting: Boolean = false,
    val keyTag: String = "",
    val allowsWifiDirect: Boolean = true
)

class Discovery(
    val context: Context,
    @Volatile var deviceName: String,
    val tcpPort: Int = 52821,
    val discoveryPort: Int = 52820
) {
    val fingerprint = Crypto.generateSalt().take(12)
    private var broadcastSocket: DatagramSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    @Volatile
    private var hostingActive: Boolean = false

    @Volatile
    private var activeKeyTag: String = ""

    @Volatile
    private var wifiDirectAllowed: Boolean = true

    private val _peers = kotlinx.coroutines.flow.MutableSharedFlow<DiscoveredPeer>(extraBufferCapacity = 32)
    val peers: kotlinx.coroutines.flow.SharedFlow<DiscoveredPeer> = _peers

    fun setHostingState(isHosting: Boolean, keyCode: String? = null, allowsWifiDirect: Boolean = true) {
        hostingActive = isHosting
        activeKeyTag = if (isHosting && !keyCode.isNullOrBlank()) Crypto.computeKeyTag(keyCode) else ""
        wifiDirectAllowed = allowsWifiDirect
    }

    private fun getBroadcastTargets(): List<InetAddress> {
        val targets = linkedSetOf<InetAddress>()
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            for (ni in ifaces) {
                if (!ni.isUp || ni.isLoopback) continue
                for (ifAddr in ni.interfaceAddresses) {
                    val addr = ifAddr.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        ifAddr.broadcast?.let { targets.add(it) }
                    }
                }
            }
        } catch (_: Exception) {}
        try {
            targets.add(InetAddress.getByName("255.255.255.255"))
        } catch (_: Exception) {}
        return targets.toList()
    }

    fun start(scope: CoroutineScope) {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        multicastLock = wifi?.createMulticastLock("GripDropDiscovery")?.apply {
            setReferenceCounted(true)
            acquire()
        }

        scope.launch(Dispatchers.IO) {
            try {
                val socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(discoveryPort))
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
                                val hosting = json["hosting"]?.jsonPrimitive?.booleanOrNull ?: false
                                val keyTag = json["keyTag"]?.jsonPrimitive?.content ?: ""
                                val wifiDirect = json["wifiDirect"]?.jsonPrimitive?.booleanOrNull ?: true
                                val ip = packet.address.hostAddress?.substringBefore('%') ?: ""
                                if (ip.isNotEmpty() && ip != "0.0.0.0") {
                                    _peers.tryEmit(
                                        DiscoveredPeer(
                                            name = name,
                                            ip = ip,
                                            port = port,
                                            fingerprint = fp,
                                            isHosting = hosting,
                                            keyTag = keyTag,
                                            allowsWifiDirect = wifiDirect
                                        )
                                    )
                                }
                            }
                        } catch (_: Exception) {}
                    }
                }

                // Periodic broadcaster job (subnet directed broadcast + 255.255.255.255, cached 10s)
                launch {
                    var cachedTargets: List<InetAddress> = emptyList()
                    var lastRefreshMs = 0L
                    while (isActive && !socket.isClosed) {
                        val now = System.currentTimeMillis()
                        if (cachedTargets.isEmpty() || (now - lastRefreshMs) > 10_000L) {
                            cachedTargets = getBroadcastTargets()
                            lastRefreshMs = now
                        }
                        val payload = JSONObject().apply {
                            put("name", deviceName)
                            put("port", tcpPort)
                            put("fingerprint", fingerprint)
                            put("hosting", hostingActive)
                            if (activeKeyTag.isNotEmpty()) put("keyTag", activeKeyTag)
                            put("wifiDirect", wifiDirectAllowed)
                        }.toString()
                        val data = payload.toByteArray(Charsets.UTF_8)
                        for (addr in cachedTargets) {
                            try {
                                val packet = DatagramPacket(data, data.size, addr, discoveryPort)
                                socket.send(packet)
                            } catch (_: Exception) {}
                        }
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
