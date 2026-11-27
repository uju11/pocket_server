package com.pocketnode.client.data

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// ── UI State ──────────────────────────────────────────────────────────────────

sealed interface WatchPartyUiState {
    /** Create-room sheet is visible; no active room. */
    data class Creating(
        val mediaId: String,
        val mediaTitle: String,
        val expiry: PartyExpiry = PartyExpiry.H1,
        val maxViewers: Int = 4,
        val password: String = generatePassword(),
        val loading: Boolean = false,
        val error: String? = null
    ) : WatchPartyUiState

    /** Room is live; polling viewer count. */
    data class RoomActive(
        val partyId: String,
        val publicUrl: String,
        val password: String,
        val expiresAtMs: Long,
        val viewerCount: Int = 0,
        val tunnelUnavailable: Boolean = false,
        val endConfirmVisible: Boolean = false
    ) : WatchPartyUiState

    /** Room was ended or never started. */
    data object Idle : WatchPartyUiState
}

enum class PartyExpiry(val label: String, val ms: Long) {
    M30("30 min", 30 * 60 * 1_000L),
    H1("1 h", 60 * 60 * 1_000L),
    H3("3 h", 3 * 60 * 60 * 1_000L),
    H6("6 h", 6 * 60 * 60 * 1_000L)
}

private fun generatePassword(): String {
    val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    return (1..6).map { chars.random() }.joinToString("")
}

// ── ViewModel ─────────────────────────────────────────────────────────────────

class WatchPartyViewModel : ViewModel() {

    private val _uiState = MutableStateFlow<WatchPartyUiState>(WatchPartyUiState.Idle)
    val uiState: StateFlow<WatchPartyUiState> = _uiState.asStateFlow()

    private var pollJob: Job? = null

    // ── Sheet open/close ──────────────────────────────────────────────────────

    fun openCreateSheet(mediaId: String, mediaTitle: String) {
        _uiState.value = WatchPartyUiState.Creating(
            mediaId = mediaId,
            mediaTitle = mediaTitle
        )
    }

    fun dismissSheet() {
        if (_uiState.value is WatchPartyUiState.Creating) {
            _uiState.value = WatchPartyUiState.Idle
        }
    }

    // ── Sheet field mutations ─────────────────────────────────────────────────

    fun setExpiry(expiry: PartyExpiry) {
        (_uiState.value as? WatchPartyUiState.Creating)?.let {
            _uiState.value = it.copy(expiry = expiry)
        }
    }

    fun setMaxViewers(count: Int) {
        (_uiState.value as? WatchPartyUiState.Creating)?.let {
            _uiState.value = it.copy(maxViewers = count.coerceIn(1, 10))
        }
    }

    fun setPassword(pwd: String) {
        (_uiState.value as? WatchPartyUiState.Creating)?.let {
            _uiState.value = it.copy(password = pwd.take(20))
        }
    }

    fun regeneratePassword() {
        (_uiState.value as? WatchPartyUiState.Creating)?.let {
            _uiState.value = it.copy(password = generatePassword())
        }
    }

    // ── Create room ───────────────────────────────────────────────────────────

    fun createRoom() {
        val s = _uiState.value as? WatchPartyUiState.Creating ?: return
        _uiState.value = s.copy(loading = true, error = null)
        viewModelScope.launch {
            try {
                val result = WatchPartyRepository.createRoom(
                    mediaId = s.mediaId,
                    ttlMs = s.expiry.ms,
                    maxViewers = s.maxViewers,
                    password = s.password
                )
                _uiState.value = WatchPartyUiState.RoomActive(
                    partyId = result.partyId,
                    publicUrl = result.publicUrl,
                    password = s.password,
                    expiresAtMs = result.expiresAtMs
                )
                startPolling(result.partyId)
            } catch (e: Exception) {
                val isTunnel = e.message?.contains("tunnel", ignoreCase = true) == true ||
                    e.message?.contains("refused", ignoreCase = true) == true ||
                    e.message?.contains("connect", ignoreCase = true) == true
                if (isTunnel) {
                    _uiState.value = s.copy(
                        loading = false,
                        error = "Public tunnel unavailable — connect via Tailscale or LAN first."
                    )
                } else {
                    _uiState.value = s.copy(loading = false, error = e.message ?: "Failed to create room")
                }
            }
        }
    }

    // ── Polling ───────────────────────────────────────────────────────────────

    private fun startPolling(partyId: String) {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (isActive) {
                delay(5_000)
                val active = _uiState.value as? WatchPartyUiState.RoomActive ?: break
                if (active.endConfirmVisible) continue
                try {
                    val status = WatchPartyRepository.getStatus(partyId)
                    _uiState.value = active.copy(
                        viewerCount = status.viewerCount,
                        tunnelUnavailable = false
                    )
                } catch (_: Exception) {
                    _uiState.value = active.copy(tunnelUnavailable = true)
                }
            }
        }
    }

    // ── End confirm ───────────────────────────────────────────────────────────

    fun showEndConfirm() {
        (_uiState.value as? WatchPartyUiState.RoomActive)?.let {
            _uiState.value = it.copy(endConfirmVisible = true)
        }
    }

    fun dismissEndConfirm() {
        (_uiState.value as? WatchPartyUiState.RoomActive)?.let {
            _uiState.value = it.copy(endConfirmVisible = false)
        }
    }

    fun confirmEnd() {
        val active = _uiState.value as? WatchPartyUiState.RoomActive ?: return
        pollJob?.cancel()
        viewModelScope.launch {
            try { WatchPartyRepository.endRoom(active.partyId) } catch (_: Exception) {}
            _uiState.value = WatchPartyUiState.Idle
        }
    }

    override fun onCleared() {
        super.onCleared()
        pollJob?.cancel()
    }
}
