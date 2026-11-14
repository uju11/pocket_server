package com.remotemedia.network

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.NetworkInterface

/**
 * Detects the official Tailscale app (com.tailscale.ipn) and its active 100.64/10 address.
 * Polls every 10 seconds while the scope is active.
 */
object TailnetStatus {

    private const val TAILSCALE_PKG = "com.tailscale.ipn"

    data class Status(
        val installed: Boolean = false,
        val connected: Boolean = false,
        val tailscaleIp: String? = null,
        val lanIp: String? = null
    )

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start(context: Context) {
        _status.value = poll(context)
        scope.launch {
            while (true) {
                delay(10_000)
                _status.value = poll(context)
            }
        }
    }

    fun poll(context: Context): Status {
        val installed = isTailscaleInstalled(context)
        val tsIp = detectTailscaleIp(context)
        val lanIp = NetworkManager.getLocalIp()
        return Status(
            installed = installed,
            connected = tsIp != null,
            tailscaleIp = tsIp,
            lanIp = lanIp?.ifBlank { null }
        )
    }

    private fun isTailscaleInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(TAILSCALE_PKG, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /**
     * Returns the first 100.64.0.0/10 (CGNAT / Tailscale) address found, checking:
     * 1. ConnectivityManager VPN networks' LinkAddresses
     * 2. NetworkInterface fallback
     */
    private fun detectTailscaleIp(context: Context): String? {
        // 1. ConnectivityManager VPN transport check
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        for (network in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(network) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            val linkProps = cm.getLinkProperties(network) ?: continue
            for (la in linkProps.linkAddresses) {
                val addr = la.address
                if (addr.address.size == 4 && isTailscaleRange(addr.address)) {
                    return addr.hostAddress
                }
            }
        }
        // 2. NetworkInterface fallback
        for (iface in NetworkInterface.getNetworkInterfaces()?.toList() ?: emptyList()) {
            for (addr in iface.inetAddresses.toList()) {
                val raw = addr.address
                if (raw.size == 4 && isTailscaleRange(raw)) {
                    return addr.hostAddress
                }
            }
        }
        return null
    }

    /** 100.64.0.0/10 — first byte 100, second byte 64–127 */
    private fun isTailscaleRange(raw: ByteArray): Boolean {
        val b0 = raw[0].toInt() and 0xFF
        val b1 = raw[1].toInt() and 0xFF
        return b0 == 100 && b1 in 64..127
    }
}
