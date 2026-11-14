package com.pocketnode.client.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

fun interface Prober {
    suspend fun probe(candidateUrl: String, timeoutMs: Long): Boolean
}

object DefaultHttpProber : Prober {
    override suspend fun probe(candidateUrl: String, timeoutMs: Long): Boolean = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val endpoint = if (candidateUrl.endsWith("/")) "${candidateUrl}System/Info/Public" else "$candidateUrl/System/Info/Public"
            val u = URL(endpoint)
            conn = (u.openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs.toInt()
                readTimeout = timeoutMs.toInt()
                requestMethod = "GET"
                instanceFollowRedirects = false
            }
            conn.responseCode in 200..399
        } catch (_: Throwable) {
            false
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) {}
        }
    }
}

/**
 * Resolves active PocketNode server address by probing candidate endpoints in parallel:
 * 1. mDNS pocketnode.local
 * 2. Saved LAN IP
 * 3. Saved Tailscale IP / MagicDNS
 *
 * Probes GET /System/Info/Public with 2s timeout, selects the first successful candidate,
 * caches the last good URL, and re-resolves upon network connectivity changes.
 */
class ConnectionResolver(
    private val prober: Prober = DefaultHttpProber,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    @Volatile
    var lastGoodUrl: String? = null
        private set

    private val _resolvedUrl = MutableStateFlow<String?>(null)
    val resolvedUrl: StateFlow<String?> = _resolvedUrl.asStateFlow()

    private val _isResolving = MutableStateFlow(false)
    val isResolving: StateFlow<Boolean> = _isResolving.asStateFlow()

    /**
     * Builds candidate URLs in order:
     * 1. mDNS: pocketnode.local
     * 2. Saved LAN IP
     * 3. Saved Tailscale IP / MagicDNS name
     */
    fun buildCandidates(
        savedLanIp: String? = null,
        savedTailscaleHost: String? = null,
        port: Int = 8096
    ): List<String> {
        val list = mutableListOf<String>()

        // 1. mDNS candidate
        list.add(normalizeUrl("pocketnode.local", port))

        // 2. Saved LAN IP candidate
        if (!savedLanIp.isNullOrBlank()) {
            list.add(normalizeUrl(savedLanIp, port))
        }

        // 3. Saved Tailscale candidate
        if (!savedTailscaleHost.isNullOrBlank()) {
            list.add(normalizeUrl(savedTailscaleHost, port))
        }

        return list.distinct().filter { it.isNotBlank() }
    }

    /**
     * Normalizes a host/IP into an http URL with the requested port if missing.
     */
    fun normalizeUrl(raw: String, defaultPort: Int = 8096): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val withScheme = if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            "http://$trimmed"
        } else {
            trimmed
        }
        val uri = runCatching { URI(withScheme) }.getOrNull()
        return if (uri != null && uri.port == -1) {
            "$withScheme:$defaultPort"
        } else {
            withScheme
        }
    }

    /**
     * Probes candidate URLs in parallel with [timeoutMs] timeout.
     * Selects the first successful candidate, caches it as lastGoodUrl, or falls back to lastGoodUrl.
     */
    suspend fun resolve(
        candidates: List<String>,
        timeoutMs: Long = 2000L
    ): String? = coroutineScope {
        val valid = candidates.filter { it.isNotBlank() }
        if (valid.isEmpty()) return@coroutineScope lastGoodUrl

        _isResolving.value = true
        val deferred = CompletableDeferred<String?>()
        val remaining = AtomicInteger(valid.size)

        for (candidate in valid) {
            launch(dispatcher) {
                val ok = try {
                    withTimeoutOrNull(timeoutMs) {
                        prober.probe(candidate, timeoutMs)
                    } ?: false
                } catch (_: Throwable) {
                    false
                }

                if (ok) {
                    deferred.complete(candidate)
                } else {
                    if (remaining.decrementAndGet() == 0) {
                        deferred.complete(null)
                    }
                }
            }
        }

        val winner = deferred.await()
        _isResolving.value = false

        if (winner != null) {
            lastGoodUrl = winner
            _resolvedUrl.value = winner
            winner
        } else {
            _resolvedUrl.value = lastGoodUrl
            lastGoodUrl
        }
    }

    companion object {
        private const val PREFS_NAME = "pocketnode_client_prefs"
        private const val KEY_LAN_IP = "saved_lan_ip"
        private const val KEY_TAILSCALE_HOST = "saved_tailscale_host"

        val defaultInstance = ConnectionResolver()
        private val resolverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private var isNetworkCallbackRegistered = false

        fun getSavedLanIp(context: Context): String =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LAN_IP, "") ?: ""

        fun saveLanIp(context: Context, ip: String) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAN_IP, ip.trim())
                .apply()
        }

        fun getSavedTailscaleHost(context: Context): String =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_TAILSCALE_HOST, "") ?: ""

        fun saveTailscaleHost(context: Context, host: String) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_TAILSCALE_HOST, host.trim())
                .apply()
        }

        /**
         * Resolves the server using preferences and updates ClientRepository base URL.
         */
        suspend fun resolveFromContext(context: Context, port: Int = 8096): String? {
            val lanIp = getSavedLanIp(context)
            val tsHost = getSavedTailscaleHost(context)
            val candidates = defaultInstance.buildCandidates(lanIp, tsHost, port)
            val resolved = defaultInstance.resolve(candidates, timeoutMs = 2000L)
            if (resolved != null) {
                ClientRepository.serverBaseUrl = resolved
            }
            return resolved
        }

        /**
         * Registers network change callback to re-resolve server whenever network changes.
         */
        @Synchronized
        fun registerNetworkCallback(context: Context) {
            if (isNetworkCallbackRegistered) return
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val request = NetworkRequest.Builder().build()
            try {
                cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        resolverScope.launch { resolveFromContext(context) }
                    }
                    override fun onLost(network: Network) {
                        resolverScope.launch { resolveFromContext(context) }
                    }
                })
                isNetworkCallbackRegistered = true
                // Initial resolve
                resolverScope.launch { resolveFromContext(context) }
            } catch (_: Throwable) {}
        }
    }
}
