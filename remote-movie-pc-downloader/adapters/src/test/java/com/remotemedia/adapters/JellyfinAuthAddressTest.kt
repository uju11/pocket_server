package com.remotemedia.adapters

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JellyfinAuthAddressTest {

    @Test
    fun testLoopbackAddresses() {
        assertTrue(JellyfinServer.isRfc1918OrLoopback("127.0.0.1"))
        assertTrue(JellyfinServer.isRfc1918OrLoopback("127.0.0.1:8096"))
        assertTrue(JellyfinServer.isRfc1918OrLoopback("localhost"))
        assertTrue(JellyfinServer.isRfc1918OrLoopback("::1"))
        assertTrue(JellyfinServer.isRfc1918OrLoopback("[::1]:8096"))
    }

    @Test
    fun testRfc1918PrivateRanges() {
        // 10.0.0.0/8
        assertTrue(JellyfinServer.isRfc1918OrLoopback("10.0.0.1"))
        assertTrue(JellyfinServer.isRfc1918OrLoopback("10.254.1.99:12345"))

        // 172.16.0.0/12
        assertTrue(JellyfinServer.isRfc1918OrLoopback("172.16.0.1"))
        assertTrue(JellyfinServer.isRfc1918OrLoopback("172.31.255.254"))

        // 192.168.0.0/16
        assertTrue(JellyfinServer.isRfc1918OrLoopback("192.168.1.1"))
        assertTrue(JellyfinServer.isRfc1918OrLoopback("192.168.0.100:8096"))
    }

    @Test
    fun testTailscaleAddressesRequireAuth() {
        // 100.64.0.0/10 CGNAT used by Tailscale
        assertFalse(JellyfinServer.isRfc1918OrLoopback("100.64.0.1"))
        assertFalse(JellyfinServer.isRfc1918OrLoopback("100.100.100.100:8096"))
        assertFalse(JellyfinServer.isRfc1918OrLoopback("100.127.255.254"))
    }

    @Test
    fun testPublicAndInvalidAddressesRequireAuth() {
        assertFalse(JellyfinServer.isRfc1918OrLoopback("8.8.8.8"))
        assertFalse(JellyfinServer.isRfc1918OrLoopback("1.1.1.1:443"))
        assertFalse(JellyfinServer.isRfc1918OrLoopback("172.32.0.1"))
        assertFalse(JellyfinServer.isRfc1918OrLoopback(""))
        assertFalse(JellyfinServer.isRfc1918OrLoopback("invalid_ip"))
    }
}
