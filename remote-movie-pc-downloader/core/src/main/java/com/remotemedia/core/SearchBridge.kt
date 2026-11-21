package com.remotemedia.core

/**
 * Bridge between :sources (JackettServer) and :network (WebHttpServer) to avoid
 * circular module dependency. Wired by ServerForegroundService after JackettServer.init().
 */
object SearchBridge {

    data class SearchResult(
        val id: String,
        val title: String,
        val year: String? = null,
        val quality: String? = null,
        val sizeBytes: Long = 0L,
        val source: String,            // "TORRENT" | "TELEGRAM"
        val magnetUrl: String = "",
        val seeders: Int? = null,
        val language: String? = null
    )

    data class SearchResponse(
        val results: List<SearchResult>,
        val disabledSources: List<String> = emptyList(),
        val slowSources: List<String> = emptyList()
    )

    /** Set by JackettServer wiring in ServerForegroundService. */
    var searchTorrents: (suspend (query: String) -> List<SearchResult>)? = null

    /** Set by TelegramBotEngine wiring (if available). */
    var searchTelegram: (suspend (query: String) -> List<SearchResult>)? = null

    /** Whether the Telegram source is currently enabled/connected. */
    var isTelegramEnabled: (() -> Boolean)? = null

    /** Enqueue a magnet download; returns a queue ID. */
    var downloadMagnet: ((magnetUrl: String, title: String) -> String)? = null
}
