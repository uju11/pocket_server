package com.pocketnode.client.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

enum class ConnectionVia {
    LAN, TAILNET
}

sealed interface ConnectionState {
    object Resolving : ConnectionState
    data class Connected(val url: String, val via: ConnectionVia) : ConnectionState
    object Offline : ConnectionState
}

data class Candidate(val url: String, val via: ConnectionVia)

val Context.connectionDataStore: DataStore<Preferences> by preferencesDataStore(name = "pocketnode_connection_prefs")
val KEY_DS_TAILSCALE_HOST = stringPreferencesKey("saved_tailscale_host")
val KEY_DS_LAN_IP = stringPreferencesKey("saved_lan_ip")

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
 * Exposes StateFlow<ConnectionState> {Resolving, Connected(url, via: LAN|TAILNET), Offline}.
 */
class ConnectionResolver(
    private val prober: Prober = DefaultHttpProber,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    @Volatile
    var lastGoodUrl: String? = null
        private set

    @Volatile
    var lastGoodVia: ConnectionVia? = null
        private set

    private val _resolvedUrl = MutableStateFlow<String?>(null)
    val resolvedUrl: StateFlow<String?> = _resolvedUrl.asStateFlow()

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Resolving)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _isResolving = MutableStateFlow(false)
    val isResolving: StateFlow<Boolean> = _isResolving.asStateFlow()

    /**
     * Note: mDNS and UDP discovery do not work over Tailscale, so never rely on discovery when connected via tailnet.
     */
    val canUseDiscovery: Boolean
        get() = (connectionState.value as? ConnectionState.Connected)?.via == ConnectionVia.LAN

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
    ): List<String> = buildCandidateEntries(savedLanIp, savedTailscaleHost, port).map { it.url }

    fun buildCandidateEntries(
        savedLanIp: String? = null,
        savedTailscaleHost: String? = null,
        port: Int = 8096
    ): List<Candidate> {
        val list = mutableListOf<Candidate>()

        // 1. mDNS candidate (LAN)
        list.add(Candidate(normalizeUrl("pocketnode.local", port), ConnectionVia.LAN))

        // 2. Saved LAN IP candidate (LAN)
        if (!savedLanIp.isNullOrBlank()) {
            list.add(Candidate(normalizeUrl(savedLanIp, port), ConnectionVia.LAN))
        }

        // 3. Saved Tailscale candidate (TAILNET)
        if (!savedTailscaleHost.isNullOrBlank()) {
            list.add(Candidate(normalizeUrl(savedTailscaleHost, port), ConnectionVia.TAILNET))
        }

        return list.distinctBy { it.url }.filter { it.url.isNotBlank() }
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
    ): String? {
        val entries = candidates.map { url ->
            val via = if (url.contains(".ts.net") || isTailscaleIpString(url)) ConnectionVia.TAILNET else ConnectionVia.LAN
            Candidate(url, via)
        }
        val winner = resolveEntries(entries, timeoutMs)
        return winner?.url ?: lastGoodUrl
    }

    suspend fun resolveEntries(
        candidates: List<Candidate>,
        timeoutMs: Long = 2000L
    ): Candidate? = coroutineScope {
        val valid = candidates.filter { it.url.isNotBlank() }
        if (valid.isEmpty()) {
            val cached = lastGoodUrl
            if (cached != null) {
                _connectionState.value = ConnectionState.Connected(cached, lastGoodVia ?: ConnectionVia.LAN)
                return@coroutineScope Candidate(cached, lastGoodVia ?: ConnectionVia.LAN)
            } else {
                _connectionState.value = ConnectionState.Offline
                return@coroutineScope null
            }
        }

        _isResolving.value = true
        _connectionState.value = ConnectionState.Resolving
        val deferred = CompletableDeferred<Candidate?>()
        val remaining = AtomicInteger(valid.size)

        for (candidate in valid) {
            launch(dispatcher) {
                val ok = try {
                    withTimeoutOrNull(timeoutMs) {
                        prober.probe(candidate.url, timeoutMs)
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
            lastGoodUrl = winner.url
            lastGoodVia = winner.via
            _resolvedUrl.value = winner.url
            _connectionState.value = ConnectionState.Connected(winner.url, winner.via)
            winner
        } else {
            _resolvedUrl.value = lastGoodUrl
            _connectionState.value = ConnectionState.Offline
            null
        }
    }

    private fun isTailscaleIpString(url: String): Boolean {
        val host = runCatching { URI(url).host }.getOrNull() ?: url
        val parts = host.split(".")
        if (parts.size == 4) {
            val b0 = parts[0].toIntOrNull()
            val b1 = parts[1].toIntOrNull()
            if (b0 == 100 && b1 != null && b1 in 64..127) return true
        }
        return false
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

        suspend fun saveTailscaleHostDataStore(context: Context, host: String) {
            saveTailscaleHost(context, host)
            try {
                context.connectionDataStore.edit { prefs ->
                    prefs[KEY_DS_TAILSCALE_HOST] = host.trim()
                }
            } catch (_: Throwable) {}
        }

        fun getTailscaleHostDataStoreFlow(context: Context): Flow<String> =
            context.connectionDataStore.data.map { prefs ->
                prefs[KEY_DS_TAILSCALE_HOST] ?: getSavedTailscaleHost(context)
            }

        /**
         * Resolves the server using preferences and updates ClientRepository base URL.
         */
        suspend fun resolveFromContext(context: Context, port: Int = 8096): String? {
            val lanIp = getSavedLanIp(context)
            val tsHost = getSavedTailscaleHost(context)
            val candidateEntries = defaultInstance.buildCandidateEntries(lanIp, tsHost, port)
            val winner = defaultInstance.resolveEntries(candidateEntries, timeoutMs = 2000L)
            if (winner != null) {
                ClientRepository.serverBaseUrl = winner.url
            }
            return winner?.url ?: defaultInstance.lastGoodUrl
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
