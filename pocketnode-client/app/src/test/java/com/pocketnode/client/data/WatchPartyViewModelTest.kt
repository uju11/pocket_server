package com.pocketnode.client.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.ConnectException

/**
 * Phase A3 / A4 — WatchPartyViewModel unit tests with fake [WatchPartyApi].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WatchPartyViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeWatchPartyApi : WatchPartyApi {
        var createResult: WatchPartyRepository.CreateResult = WatchPartyRepository.CreateResult(
            partyId = "p1",
            publicUrl = "http://host:8080/party/tok123",
            expiresAtMs = 9_999_999_999L
        )
        var createError: Exception? = null
        var statusResult: WatchPartyRepository.StatusResult = WatchPartyRepository.StatusResult("p1", 0)
        var statusError: Exception? = null
        var endedPartyId: String? = null

        override suspend fun createRoom(
            mediaId: String,
            ttlMs: Long,
            maxViewers: Int,
            password: String
        ): WatchPartyRepository.CreateResult {
            createError?.let { throw it }
            return createResult
        }

        override suspend fun getStatus(partyId: String): WatchPartyRepository.StatusResult {
            statusError?.let { throw it }
            return statusResult
        }

        override suspend fun endRoom(partyId: String) {
            endedPartyId = partyId
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state is Idle`() = runTest {
        val vm = WatchPartyViewModel(FakeWatchPartyApi())
        assertEquals(WatchPartyUiState.Idle, vm.uiState.first())
    }

    @Test
    fun `openCreateSheet produces Creating state with correct defaults`() = runTest {
        val vm = WatchPartyViewModel(FakeWatchPartyApi())
        vm.openCreateSheet("movie_123", "Interstellar")
        val state = vm.uiState.first() as WatchPartyUiState.Creating
        assertEquals("movie_123", state.mediaId)
        assertEquals("Interstellar", state.mediaTitle)
        assertEquals(PartyExpiry.H1, state.expiry)
        assertEquals(4, state.maxViewers)
        assertEquals(6, state.password.length)
        assertNull(state.error)
    }

    @Test
    fun `dismissSheet from Creating returns to Idle`() = runTest {
        val vm = WatchPartyViewModel(FakeWatchPartyApi())
        vm.openCreateSheet("id", "Title")
        vm.dismissSheet()
        assertEquals(WatchPartyUiState.Idle, vm.uiState.first())
    }

    @Test
    fun `setExpiry and setMaxViewers clamp correctly`() = runTest {
        val vm = WatchPartyViewModel(FakeWatchPartyApi())
        vm.openCreateSheet("id", "Title")
        vm.setExpiry(PartyExpiry.H6)
        vm.setMaxViewers(-5)
        assertEquals(1, (vm.uiState.first() as WatchPartyUiState.Creating).maxViewers)
        vm.setMaxViewers(99)
        val state = vm.uiState.first() as WatchPartyUiState.Creating
        assertEquals(10, state.maxViewers)
        assertEquals(PartyExpiry.H6, state.expiry)
    }

    @Test
    fun `setPassword truncates to 20 chars`() = runTest {
        val vm = WatchPartyViewModel(FakeWatchPartyApi())
        vm.openCreateSheet("id", "Title")
        vm.setPassword("ABCDEFGHIJKLMNOPQRSTUVWXYZ")
        val state = vm.uiState.first() as WatchPartyUiState.Creating
        assertEquals(20, state.password.length)
    }

    @Test
    fun `regeneratePassword produces 6-char password`() = runTest {
        val vm = WatchPartyViewModel(FakeWatchPartyApi())
        vm.openCreateSheet("id", "Title")
        vm.regeneratePassword()
        val state = vm.uiState.first() as WatchPartyUiState.Creating
        assertEquals(6, state.password.length)
    }

    @Test
    fun `createRoom success transitions to RoomActive and updates viewers via poll`() = runTest {
        val fake = FakeWatchPartyApi()
        val vm = WatchPartyViewModel(fake)
        vm.openCreateSheet("movie_1", "Solaris")
        vm.createRoom()
        runCurrent()

        val active = vm.uiState.first() as WatchPartyUiState.RoomActive
        assertEquals("p1", active.partyId)
        assertEquals("http://host:8080/party/tok123", active.publicUrl)
        assertEquals(0, active.viewerCount)
        assertFalse(active.tunnelUnavailable)

        fake.statusResult = WatchPartyRepository.StatusResult("p1", 3)
        advanceTimeBy(5_100)
        runCurrent()

        val updated = vm.uiState.first() as WatchPartyUiState.RoomActive
        assertEquals(3, updated.viewerCount)
        assertFalse(updated.tunnelUnavailable)

        vm.confirmEnd()
        runCurrent()
        assertEquals("p1", fake.endedPartyId)
        assertEquals(WatchPartyUiState.Idle, vm.uiState.first())
    }

    @Test
    fun `createRoom tunnel error stays Creating with TUNNEL_UNAVAILABLE`() = runTest {
        val fake = FakeWatchPartyApi().apply {
            createError = ConnectException("tunnel offline")
        }
        val vm = WatchPartyViewModel(fake)
        vm.openCreateSheet("movie_1", "Solaris")
        vm.createRoom()
        runCurrent()

        val state = vm.uiState.first() as WatchPartyUiState.Creating
        assertFalse(state.loading)
        assertEquals(WatchPartyErrorType.TUNNEL_UNAVAILABLE, state.error)
    }

    @Test
    fun `poll failure marks tunnelUnavailable and retryStatus recovers`() = runTest {
        val fake = FakeWatchPartyApi()
        val vm = WatchPartyViewModel(fake)
        vm.openCreateSheet("movie_1", "Solaris")
        vm.createRoom()
        runCurrent()

        fake.statusError = ConnectException("Connection refused")
        advanceTimeBy(5_100)
        runCurrent()

        val failed = vm.uiState.first() as WatchPartyUiState.RoomActive
        assertTrue(failed.tunnelUnavailable)

        fake.statusError = null
        fake.statusResult = WatchPartyRepository.StatusResult("p1", 2)
        vm.retryStatus()
        runCurrent()

        val recovered = vm.uiState.first() as WatchPartyUiState.RoomActive
        assertFalse(recovered.tunnelUnavailable)
        assertEquals(2, recovered.viewerCount)

        vm.confirmEnd()
        runCurrent()
    }

    @Test
    fun `showEndConfirm and dismissEndConfirm toggle confirm dialog cleanly`() = runTest {
        val fake = FakeWatchPartyApi()
        val vm = WatchPartyViewModel(fake)
        vm.openCreateSheet("m1", "Dune")
        vm.createRoom()
        runCurrent()

        vm.showEndConfirm()
        assertTrue((vm.uiState.first() as WatchPartyUiState.RoomActive).endConfirmVisible)
        vm.dismissEndConfirm()
        assertFalse((vm.uiState.first() as WatchPartyUiState.RoomActive).endConfirmVisible)

        vm.confirmEnd()
        runCurrent()
    }

    @Test
    fun `PartyExpiry entries are ordered by ascending duration`() {
        val durations = PartyExpiry.entries.map { it.ms }
        assertEquals(durations, durations.sorted())
    }
}
