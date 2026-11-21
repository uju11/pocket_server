package com.pocketnode.client.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for SearchViewModel: filter state, debounce timing signal,
 * and SearchResultDto result mapping (source/quality).
 *
 * Network calls are NOT made — tests verify the ViewModel's state machine
 * and DTO mapping in isolation.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUpDispatcher() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDownDispatcher() {
        Dispatchers.resetMain()
    }

    // ── 1. Initial state is Idle ───────────────────────────────────────────────

    @Test
    fun `initial state is Idle`() = runTest {
        val vm = SearchViewModel()
        assertEquals(SearchUiState.Idle, vm.uiState.first())
    }

    // ── 2. Blank query resets to Idle ─────────────────────────────────────────

    @Test
    fun `blank query resets state to Idle`() = runTest {
        val vm = SearchViewModel()
        vm.onQueryChanged("abc")
        advanceTimeBy(100)         // before debounce fires
        vm.onQueryChanged("")      // clear → cancel job
        advanceUntilIdle()
        assertEquals(SearchUiState.Idle, vm.uiState.first())
    }

    // ── 3. Query is tracked in flow ───────────────────────────────────────────

    @Test
    fun `query flow reflects typed text`() = runTest {
        val vm = SearchViewModel()
        vm.onQueryChanged("inception")
        assertEquals("inception", vm.query.first())
    }

    // ── 4. Quality filter state changes ───────────────────────────────────────

    @Test
    fun `setQualityFilter updates filters flow`() = runTest {
        val vm = SearchViewModel()
        vm.setQualityFilter("1080p")
        assertEquals("1080p", vm.filters.first().quality)
        vm.setQualityFilter("4K")
        assertEquals("4K", vm.filters.first().quality)
        vm.setQualityFilter("Any")
        assertEquals("Any", vm.filters.first().quality)
    }

    // ── 5. Source filter toggle adds and removes sources ──────────────────────

    @Test
    fun `toggleSourceFilter adds missing source`() = runTest {
        val vm = SearchViewModel()
        // Start with default (TORRENT + TELEGRAM)
        val initial = vm.filters.first().sources
        // Toggle TORRENT off (keeps at least one)
        vm.toggleSourceFilter(SearchSource.TORRENT)
        val after = vm.filters.first().sources
        // If only TORRENT was in set, it stays (guard: can't remove last)
        // With both in default, TORRENT is removed
        if (initial.size > 1) {
            assertTrue(SearchSource.TORRENT !in after)
        } else {
            // Guard: can't remove last source
            assertTrue(SearchSource.TORRENT in after)
        }
    }

    @Test
    fun `toggleSourceFilter cannot remove last source`() = runTest {
        val vm = SearchViewModel()
        // Remove all but one
        SearchSource.entries.dropLast(1).forEach { vm.toggleSourceFilter(it) }
        val beforeLast = vm.filters.first().sources
        val lastSource = beforeLast.first()
        // Try to remove the last remaining
        vm.toggleSourceFilter(lastSource)
        val afterAttempt = vm.filters.first().sources
        assertTrue(lastSource in afterAttempt)
        assertEquals(1, afterAttempt.size)
    }

    // ── 6. SearchResultDto source mapping ─────────────────────────────────────

    @Test
    fun `SearchResultDto TORRENT source maps to enum correctly`() {
        val dto = SearchResultDto(id = "magnet:?xt=abc", title = "Test", source = "TORRENT")
        assertEquals(SearchSource.TORRENT, dto.sourceEnum)
    }

    @Test
    fun `SearchResultDto TELEGRAM source maps to enum correctly`() {
        val dto = SearchResultDto(id = "tg_12345", title = "Test", source = "TELEGRAM")
        assertEquals(SearchSource.TELEGRAM, dto.sourceEnum)
    }

    @Test
    fun `SearchResultDto unknown source defaults to TORRENT`() {
        val dto = SearchResultDto(id = "x", title = "Test", source = "UNKNOWN")
        assertEquals(SearchSource.TORRENT, dto.sourceEnum)
    }

    // ── 7. SearchResponseDto disabled sources list ────────────────────────────

    @Test
    fun `SearchResponseDto preserves disabledSources and slowSources`() {
        val resp = SearchResponseDto(
            results = emptyList(),
            disabledSources = listOf("TELEGRAM"),
            slowSources = listOf("TORRENT")
        )
        assertTrue("TELEGRAM" in resp.disabledSources)
        assertTrue("TORRENT" in resp.slowSources)
    }

    // ── 8. Debounce: state transitions to Loading after 400ms ────────────────

    @Test
    fun `state transitions to Loading after debounce fires`() = runTest {
        val vm = SearchViewModel()
        vm.onQueryChanged("interstellar")
        // Before debounce: state is still Idle
        assertEquals(SearchUiState.Idle, vm.uiState.first())
        advanceTimeBy(401)
        // After debounce: state is Loading or Error (network unavailable in unit test)
        val state = vm.uiState.first()
        assertTrue(state is SearchUiState.Loading || state is SearchUiState.Error)
    }
}
