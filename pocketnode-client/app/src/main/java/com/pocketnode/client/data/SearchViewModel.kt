package com.pocketnode.client.data

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

// ── UI states ─────────────────────────────────────────────────────────────────

sealed interface SearchUiState {
    data object Idle    : SearchUiState
    data object Loading : SearchUiState
    data class  Results(
        val items: List<SearchResultDto>,
        val disabledSources: List<String>,
        val slowSources: List<String>
    ) : SearchUiState
    data class Error(val message: String, val partial: List<SearchResultDto> = emptyList()) : SearchUiState
}

data class SearchFilters(
    val quality: String = "Any",             // Any | 720p | 1080p | 4K
    val sources: Set<SearchSource> = setOf(SearchSource.TORRENT, SearchSource.TELEGRAM)
)

// ── ViewModel ─────────────────────────────────────────────────────────────────

class SearchViewModel : ViewModel() {

    private val _uiState = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val _filters = MutableStateFlow(SearchFilters())
    val filters: StateFlow<SearchFilters> = _filters.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChanged(q: String) {
        _query.value = q
        searchJob?.cancel()
        if (q.isBlank()) {
            _uiState.value = SearchUiState.Idle
            return
        }
        searchJob = viewModelScope.launch {
            delay(400)   // debounce
            executeSearch(q)
        }
    }

    fun setQualityFilter(quality: String) {
        _filters.value = _filters.value.copy(quality = quality)
        if (_query.value.isNotBlank()) retrigger()
    }

    fun toggleSourceFilter(source: SearchSource) {
        val current = _filters.value.sources.toMutableSet()
        if (source in current && current.size > 1) current.remove(source)
        else current.add(source)
        _filters.value = _filters.value.copy(sources = current)
        if (_query.value.isNotBlank()) retrigger()
    }

    fun retry() {
        if (_query.value.isNotBlank()) retrigger()
    }

    private fun retrigger() {
        searchJob?.cancel()
        searchJob = viewModelScope.launch { executeSearch(_query.value) }
    }

    private suspend fun executeSearch(q: String) {
        _uiState.value = SearchUiState.Loading
        val f = _filters.value
        val base = ConnectionResolver.defaultInstance.lastGoodUrl ?: ClientRepository.serverBaseUrl
        try {
            val response = SearchRepository.search(base, q, f.sources, f.quality.takeIf { it != "Any" })
            _uiState.value = SearchUiState.Results(
                items           = response.results,
                disabledSources = response.disabledSources,
                slowSources     = response.slowSources
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _uiState.value = SearchUiState.Error(toPlainLanguageError(e, action = "search"))
        }
    }

    // Download action — called from UI, result via callback
    fun download(
        item: SearchResultDto,
        onSuccess: (queueId: String) -> Unit,
        onError: (String) -> Unit
    ) {
        val base = ConnectionResolver.defaultInstance.lastGoodUrl ?: ClientRepository.serverBaseUrl
        viewModelScope.launch {
            try {
                val queueId = SearchRepository.download(base, item.id, item.sourceEnum)
                onSuccess(queueId)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                onError(toPlainLanguageError(e, action = "download"))
            }
        }
    }

    private fun toPlainLanguageError(e: Exception, action: String): String = when (e) {
        is HttpStatusException -> "Server returned an error (HTTP ${e.code}). Please try again."
        is SocketTimeoutException -> "The server took too long to respond. Please retry."
        is ConnectException, is UnknownHostException ->
            "Couldn't reach your server. Check your home Wi-Fi or Tailscale connection."
        is IOException -> "Connection interrupted during $action. Please try again."
        else -> "Unable to complete $action right now. Please try again."
    }
}
