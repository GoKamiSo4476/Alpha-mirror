package com.example.core.connection

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.Build

data class WifiHealth(
    val rssiDbm: Int? = null,
    val freqMhz: Int? = null,
    val isWifiConnected: Boolean = false,
    val isBoundToWifi: Boolean = false,
    val isWifiLockHeld: Boolean = false,
)

/**
 * Keeps camera Wi-Fi hotspots (which have NO internet access) pinned as the active
 * process network so Android does NOT silently switch traffic back to mobile data,
 * and acquires a low-latency WifiLock while actively monitoring.
 */
class NetworkStabilityGuard(private val context: Context) {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var boundNetwork: Network? = null

    var onStateChanged: ((String, Boolean) -> Unit)? = null

    fun acquire(bindNoInternetWifi: Boolean, acquireWifiLock: Boolean) {
        release()
        if (acquireWifiLock) {
            try {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wifiManager.createWifiLock(mode, "CineLink:MonitorStreamLock").apply {
                    setReferenceCounted(false)
                    acquire()
                }
                onStateChanged?.invoke("Đã bật khóa Wi-Fi độ trễ thấp", true)
            } catch (_: Throwable) {
                wifiLock = null
            }
        }

        if (bindNoInternetWifi) {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    super.onAvailable(network)
                    try {
                        connectivityManager.bindProcessToNetwork(network)
                        boundNetwork = network
                        onStateChanged?.invoke("Đã ghim mạng Wi-Fi máy ảnh (không Internet)", true)
                    } catch (_: Throwable) {
                        boundNetwork = null
                    }
                }

                override fun onLost(network: Network) {
                    super.onLost(network)
                    if (boundNetwork == network) {
                        try {
                            connectivityManager.bindProcessToNetwork(null)
                        } catch (_: Throwable) {
                        }
                        boundNetwork = null
                        onStateChanged?.invoke("Mất tín hiệu Wi-Fi máy ảnh", false)
                    }
                }
            }
            try {
                connectivityManager.requestNetwork(request, callback)
                networkCallback = callback
            } catch (_: Throwable) {
                networkCallback = null
            }
        }
    }

    fun release() {
        networkCallback?.let { cb ->
            try {
                connectivityManager.unregisterNetworkCallback(cb)
            } catch (_: Throwable) {
            }
        }
        networkCallback = null
        if (boundNetwork != null) {
            try {
                connectivityManager.bindProcessToNetwork(null)
            } catch (_: Throwable) {
            }
            boundNetwork = null
        }
        wifiLock?.let { lock ->
            try {
                if (lock.isHeld) lock.release()
            } catch (_: Throwable) {
            }
        }
        wifiLock = null
    }

    @Suppress("DEPRECATION")
    fun readWifiHealth(): WifiHealth {
        val activeNetwork = boundNetwork ?: connectivityManager.activeNetwork
        val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        var rssi: Int? = null
        var freq: Int? = null
        if (isWifi) {
            try {
                val info = wifiManager.connectionInfo
                if (info != null && info.rssi in -120..-1) {
                    rssi = info.rssi
                }
                if (info != null && info.frequency > 2000) {
                    freq = info.frequency
                }
            } catch (_: Throwable) {
            }
        }
        return WifiHealth(
            rssiDbm = rssi,
            freqMhz = freq,
            isWifiConnected = isWifi,
            isBoundToWifi = boundNetwork != null,
            isWifiLockHeld = wifiLock?.isHeld == true,
        )
    }
}
