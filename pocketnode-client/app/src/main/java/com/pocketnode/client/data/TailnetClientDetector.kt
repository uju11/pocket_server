package com.pocketnode.client.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import java.net.NetworkInterface

object TailnetClientDetector {
    const val TAILSCALE_PKG = "com.tailscale.ipn"

    fun isInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(TAILSCALE_PKG, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun isConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        for (network in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(network) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            val linkProps = cm.getLinkProperties(network) ?: continue
            for (la in linkProps.linkAddresses) {
                val addr = la.address
                if (addr.address.size == 4 && isTailscaleRange(addr.address)) {
                    return true
                }
            }
        }
        for (iface in NetworkInterface.getNetworkInterfaces()?.toList() ?: emptyList()) {
            for (addr in iface.inetAddresses.toList()) {
                val raw = addr.address
                if (raw.size == 4 && isTailscaleRange(raw)) {
                    return true
                }
            }
        }
        return false
    }

    fun isHostSaved(context: Context): Boolean =
        ConnectionResolver.getSavedTailscaleHost(context).isNotBlank()

    fun openTailscaleApp(context: Context) {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(TAILSCALE_PKG)
        if (launchIntent != null) {
            context.startActivity(launchIntent)
        } else {
            openPlayStore(context)
        }
    }

    fun openPlayStore(context: Context) {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=$TAILSCALE_PKG")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {}
    }

    private fun isTailscaleRange(raw: ByteArray): Boolean {
        val b0 = raw[0].toInt() and 0xFF
        val b1 = raw[1].toInt() and 0xFF
        return b0 == 100 && b1 in 64..127
    }
}
