package com.pocketnode.client.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase A4 — Unit tests for DiagnosticsExporter masking and 200-line cap.
 */
class DiagnosticsExporterTest {

    @Test
    fun `maskSensitive strips bearer tokens, kv secrets, IPs, and tailscale hostnames`() {
        val raw = listOf(
            "GET http://192.168.1.50:8080/api/party/invite?token=secret123&pwd=MYPASS",
            "Authorization: Bearer abc.def.ghi",
            "Connected to https://mybox.tail1234.ts.net:8096 with apiKey=\"supersecret\"",
            "Peer 100.64.12.34 resolved pocketnode.local"
        )

        val masked = raw.map { DiagnosticsExporter.maskSensitive(it) }.joinToString("\n")

        assertFalse(masked.contains("secret123"))
        assertFalse(masked.contains("MYPASS"))
        assertFalse(masked.contains("abc.def.ghi"))
        assertFalse(masked.contains("supersecret"))
        assertFalse(masked.contains("192.168.1.50"))
        assertFalse(masked.contains("100.64.12.34"))
        assertFalse(masked.contains("mybox.tail1234.ts.net"))
        assertFalse(masked.contains("pocketnode.local"))
        assertTrue(masked.contains("x.x.x.x"))
        assertTrue(masked.contains("100.x.x.x"))
        assertTrue(masked.contains("***.ts.net"))
        assertTrue(masked.contains("***.local"))
        assertTrue(masked.contains("***"))
    }

    @Test
    fun `formatReport includes version, masked connection state, and caps logs to last 200 lines`() {
        val logs = (1..250).map { "log line $it token=tok$it" }
        val report = DiagnosticsExporter.formatReport(
            versionName = "1.0.0",
            versionCode = 1L,
            androidRelease = "15",
            sdkInt = 35,
            device = "Pixel 9",
            connectionState = ConnectionState.Connected("http://100.77.1.2:8096", ConnectionVia.TAILNET),
            lastGoodVia = ConnectionVia.TAILNET,
            savedLan = "192.168.1.20",
            savedTailscale = "node.tailnet.ts.net",
            logLines = logs
        )

        assertTrue(report.contains("App       : 1.0.0 (1)"))
        assertTrue(report.contains("Connected via TAILNET"))
        assertFalse(report.contains("100.77.1.2"))
        assertFalse(report.contains("192.168.1.20"))
        assertFalse(report.contains("node.tailnet.ts.net"))
        assertTrue(report.contains("Last 200 Log Lines"))
        assertFalse(report.contains("log line 50 "))
        assertTrue(report.contains("log line 51 "))
        assertTrue(report.contains("log line 250 "))
        assertFalse(report.contains("tok250"))
    }
}
