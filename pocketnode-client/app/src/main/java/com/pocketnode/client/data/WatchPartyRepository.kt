package com.pocketnode.client.data

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Phase A3 — Watch Party host actions.
 * Routes: POST /api/party/invite  |  GET /api/party/status  |  DELETE /api/party
 * Token is never stored; only url + partyId are kept locally for display.
 */
object WatchPartyRepository {

    private val gson = Gson()

    data class CreateResult(
        val partyId: String,
        val publicUrl: String,  // full URL including host, never raw token
        val expiresAtMs: Long
    )

    data class StatusResult(
        val partyId: String,
        val viewerCount: Int
    )

    private fun baseUrl(): String =
        ConnectionResolver.defaultInstance.lastGoodUrl
            ?: ClientRepository.serverBaseUrl

    // ── Create room ───────────────────────────────────────────────────────────
    suspend fun createRoom(
        mediaId: String,
        ttlMs: Long,
        maxViewers: Int,         // stored only on server via meta; server doesn't enforce it yet
        password: String         // sent as query param; server embeds in PWA page via invite token
    ): CreateResult = withContext(Dispatchers.IO) {
        val base = baseUrl()
        val urlStr = "$base/api/party/invite" +
            "?party_id=${System.currentTimeMillis()}" +
            "&media_id=${java.net.URLEncoder.encode(mediaId, "UTF-8")}" +
            "&ttl_ms=$ttlMs" +
            "&max_viewers=$maxViewers" +
            "&pwd=${java.net.URLEncoder.encode(password, "UTF-8")}"
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 5_000
        conn.readTimeout = 5_000
        conn.connect()
        if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
        val body = conn.inputStream.bufferedReader().readText()
        val json = JsonParser.parseString(body).asJsonObject
        val token = json["token"].asString
        val partyId = json["party_id"].asString
        val expiresAt = json["expires_at"].asLong
        // Build public URL: use relay/tailnet base, path = /party/{token}
        CreateResult(
            partyId = partyId,
            publicUrl = "$base/party/$token",
            expiresAtMs = expiresAt
        )
    }

    // ── Poll status ───────────────────────────────────────────────────────────
    suspend fun getStatus(partyId: String): StatusResult = withContext(Dispatchers.IO) {
        val base = baseUrl()
        val conn = URL("$base/api/party/status?party_id=$partyId")
            .openConnection() as HttpURLConnection
        conn.connectTimeout = 4_000
        conn.readTimeout = 4_000
        conn.connect()
        if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
        val json = JsonParser.parseString(conn.inputStream.bufferedReader().readText()).asJsonObject
        StatusResult(
            partyId = partyId,
            viewerCount = json["viewer_count"]?.asInt ?: 0
        )
    }

    // ── End room ──────────────────────────────────────────────────────────────
    suspend fun endRoom(partyId: String) = withContext(Dispatchers.IO) {
        val base = baseUrl()
        val conn = URL("$base/api/party?party_id=$partyId")
            .openConnection() as HttpURLConnection
        conn.requestMethod = "DELETE"
        conn.connectTimeout = 5_000
        conn.readTimeout = 5_000
        conn.connect()
        // ignore response body; swallow errors (room may already be gone)
    }
}
