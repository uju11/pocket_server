package com.pocketnode.client.data

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// ── DTOs ──────────────────────────────────────────────────────────────────────

enum class SearchSource { TORRENT, TELEGRAM }

data class SearchResultDto(
    @SerializedName("id")          val id: String = "",
    @SerializedName("title")       val title: String = "",
    @SerializedName("year")        val year: String? = null,
    @SerializedName("quality")     val quality: String? = null,
    @SerializedName("sizeBytes")   val sizeBytes: Long = 0L,
    @SerializedName("source")      val source: String = "TORRENT",
    @SerializedName("seeders")     val seeders: Int? = null,
    @SerializedName("language")    val language: String? = null
) {
    val sourceEnum: SearchSource get() =
        if (source == "TELEGRAM") SearchSource.TELEGRAM else SearchSource.TORRENT
}

data class SearchResponseDto(
    @SerializedName("results")         val results: List<SearchResultDto> = emptyList(),
    @SerializedName("disabledSources") val disabledSources: List<String> = emptyList(),
    @SerializedName("slowSources")     val slowSources: List<String> = emptyList()
)

class HttpStatusException(val code: Int) : IOException("HTTP $code")

// ── Repository ────────────────────────────────────────────────────────────────

object SearchRepository {

    private val gson = Gson()
    // in-memory cache: last 20 queries → results (access-order LRU, evict beyond 20)
    private val cache: LinkedHashMap<String, SearchResponseDto> =
        object : LinkedHashMap<String, SearchResponseDto>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, SearchResponseDto>) = size > 20
        }

    /**
     * Calls GET /api/search on the host. Returns [SearchResponseDto].
     * Throws on HTTP error or network failure so the ViewModel can display a retry state.
     */
    suspend fun search(
        baseUrl: String,
        query: String,
        sources: Set<SearchSource> = setOf(SearchSource.TORRENT),
        quality: String? = null
    ): SearchResponseDto = withContext(Dispatchers.IO) {
        val cacheKey = "$baseUrl|$query|$sources|$quality"
        cache[cacheKey]?.let { return@withContext it }

        val encodedQ = URLEncoder.encode(query, "UTF-8")
        val srcParam = sources.joinToString(",") { it.name }
        val qualParam = if (quality != null && quality != "Any") "&quality=${URLEncoder.encode(quality, "UTF-8")}" else ""
        val url = "${baseUrl.trimEnd('/')}/api/search?q=$encodedQ&sources=$srcParam$qualParam"

        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8_000
        conn.readTimeout    = 12_000
        conn.setRequestProperty("Accept", "application/json")
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw HttpStatusException(code)
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val dto  = gson.fromJson(body, SearchResponseDto::class.java) ?: SearchResponseDto()
            cache[cacheKey] = dto
            dto
        } finally {
            conn.disconnect()
        }
    }

    /**
     * POSTs to /api/download. Returns the queue ID string.
     */
    suspend fun download(
        baseUrl: String,
        id: String,
        source: SearchSource
    ): String = withContext(Dispatchers.IO) {
        val url  = "${baseUrl.trimEnd('/')}/api/download"
        val body = gson.toJson(mapOf("id" to id, "source" to source.name)).toByteArray()
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("Accept", "application/json")
        conn.connectTimeout = 8_000
        conn.readTimeout    = 8_000
        try {
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            if (code !in 200..299) throw HttpStatusException(code)
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
