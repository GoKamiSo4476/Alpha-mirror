package com.example.core.connection

import android.content.Context
import android.net.wifi.WifiManager
import com.example.core.model.DiscoveredCamera
import com.example.core.model.SourceProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Probes well-known local camera Wi-Fi endpoints and the current DHCP gateway
 * to quickly discover active camera streams without leaving the app.
 */
class SubnetCameraScanner(private val context: Context) {

    @Suppress("DEPRECATION")
    suspend fun scan(): List<DiscoveredCamera> = withContext(Dispatchers.IO) {
        val candidates = mutableListOf<Triple<String, Int, Pair<String, SourceProtocol>>>()

        // Try current Wi-Fi DHCP gateway
        try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val dhcp = wifiManager.dhcpInfo
            if (dhcp != null && dhcp.gateway != 0) {
                val gw = intToIp(dhcp.gateway)
                candidates += Triple(gw, 8080, "Gateway Wi-Fi (8080)" to SourceProtocol.MJPEG_HTTP)
                candidates += Triple(gw, 80, "Gateway Wi-Fi (80)" to SourceProtocol.HTTP_SNAPSHOT)
                candidates += Triple(gw, 4747, "DroidCam / IP Cam" to SourceProtocol.MJPEG_HTTP)
            }
        } catch (_: Throwable) {
        }

        // Standard direct Wi-Fi camera AP addresses
        candidates += Triple("192.168.122.1", 8080, "Sony Alpha Direct AP" to SourceProtocol.SONY_REMOTE)
        candidates += Triple("192.168.1.1", 8080, "Canon EOS CCAPI" to SourceProtocol.CANON_CCAPI)
        candidates += Triple("192.168.0.1", 8080, "Nikon / Fujifilm AP" to SourceProtocol.MJPEG_HTTP)
        candidates += Triple("192.168.0.10", 8080, "IP Stream / MJPEG" to SourceProtocol.MJPEG_HTTP)
        candidates += Triple("10.5.5.9", 8080, "GoPro Wi-Fi AP" to SourceProtocol.MJPEG_HTTP)
        candidates += Triple("192.168.54.1", 80, "Panasonic Lumix AP" to SourceProtocol.HTTP_SNAPSHOT)

        val unique = candidates.distinctBy { "${it.first}:${it.second}" }
        coroutineScope {
            unique.map { (ip, port, info) ->
                async {
                    val start = System.currentTimeMillis()
                    try {
                        Socket().use { socket ->
                            socket.connect(InetSocketAddress(ip, port), 350)
                        }
                        val ms = System.currentTimeMillis() - start
                        DiscoveredCamera(
                            ip = ip,
                            port = port,
                            hintLabel = info.first,
                            protocol = info.second,
                            responseMs = ms,
                        )
                    } catch (_: Throwable) {
                        null
                    }
                }
            }.awaitAll().filterNotNull().sortedBy { it.responseMs }
        }
    }

    private fun intToIp(ipInt: Int): String =
        "${ipInt and 0xFF}.${(ipInt shr 8) and 0xFF}.${(ipInt shr 16) and 0xFF}.${(ipInt shr 24) and 0xFF}"
}
