package com.pocketnode.client.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectionResolverTest {

    @Test
    fun testCandidateOrder() {
        val resolver = ConnectionResolver()
        val candidates = resolver.buildCandidates(
            savedLanIp = "192.168.1.50",
            savedTailscaleHost = "100.64.1.20",
            port = 8096
        )

        assertEquals(3, candidates.size)
        assertEquals("http://pocketnode.local:8096", candidates[0])
        assertEquals("http://192.168.1.50:8096", candidates[1])
        assertEquals("http://100.64.1.20:8096", candidates[2])
    }

    @Test
    fun testCandidateOrderWithoutOptionalInputs() {
        val resolver = ConnectionResolver()
        val candidates = resolver.buildCandidates(
            savedLanIp = null,
            savedTailscaleHost = "",
            port = 8096
        )

        assertEquals(1, candidates.size)
        assertEquals("http://pocketnode.local:8096", candidates[0])
    }

    @Test
    fun testParallelProbePicksFirstSuccessful() = runBlocking {
        val fakeProber = Prober { candidateUrl, _ ->
            when {
                candidateUrl.contains("pocketnode.local") -> {
                    // Simulates mDNS timeout or offline
                    delay(3000)
                    false
                }
                candidateUrl.contains("192.168.1.50") -> {
                    // Responds quickly on LAN
                    delay(50)
                    true
                }
                candidateUrl.contains("100.64.1.20") -> {
                    // Tailscale would respond after 300ms
                    delay(300)
                    true
                }
                else -> false
            }
        }

        val resolver = ConnectionResolver(prober = fakeProber)
        val candidates = listOf(
            "http://pocketnode.local:8096",
            "http://192.168.1.50:8096",
            "http://100.64.1.20:8096"
        )

        val resolved = resolver.resolve(candidates, timeoutMs = 2000L)
        assertEquals("http://192.168.1.50:8096", resolved)
        assertEquals("http://192.168.1.50:8096", resolver.lastGoodUrl)
    }

    @Test
    fun testFallbackToTailscaleWhenLanOffline() = runBlocking {
        val fakeProber = Prober { candidateUrl, _ ->
            when {
                candidateUrl.contains("pocketnode.local") -> false
                candidateUrl.contains("192.168.1.50") -> false
                candidateUrl.contains("100.64.1.20") -> {
                    delay(20)
                    true
                }
                else -> false
            }
        }

        val resolver = ConnectionResolver(prober = fakeProber)
        val candidates = listOf(
            "http://pocketnode.local:8096",
            "http://192.168.1.50:8096",
            "http://100.64.1.20:8096"
        )

        val resolved = resolver.resolve(candidates, timeoutMs = 500L)
        assertEquals("http://100.64.1.20:8096", resolved)
        assertEquals("http://100.64.1.20:8096", resolver.lastGoodUrl)
    }

    @Test
    fun testAllFailReturnsLastGoodUrl() = runBlocking {
        val fakeProber = Prober { candidateUrl, _ ->
            candidateUrl.contains("100.64.1.20")
        }

        val resolver = ConnectionResolver(prober = fakeProber)
        // First successful resolve
        resolver.resolve(listOf("http://100.64.1.20:8096"))
        assertEquals("http://100.64.1.20:8096", resolver.lastGoodUrl)

        // Now all fail
        val failingProber = Prober { _, _ -> false }
        val failingResolver = ConnectionResolver(prober = failingProber)
        val noCandidateResolved = failingResolver.resolve(listOf("http://pocketnode.local:8096"), timeoutMs = 200L)
        assertNull(noCandidateResolved)
    }
}
