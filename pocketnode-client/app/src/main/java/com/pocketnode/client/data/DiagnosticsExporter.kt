package com.pocketnode.client.data

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Phase A4.4 — Diagnostics exporter.
 * Collects connection state, app version, and the last 200 lines of logcat output.
 * Tokens, passwords, and network addresses are masked before writing.
 * No automatic reporting — user initiates sharing via the Android share sheet.
 */
object DiagnosticsExporter {

    private val BEARER_REGEX = Regex("""(?i)\b(Bearer|Basic)\s+[A-Za-z0-9\-._~+/]+=*""")
    private val KV_SECRET_REGEX = Regex("""(?i)(token|api_?key|access_?key|key|pwd|password|secret|auth)\s*("?\s*[:=]\s*"?)\s*[^\s&",}\]]+""")
    private val TAILSCALE_IP_REGEX = Regex("""\b100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.\d{1,3}\.\d{1,3}\b""")
    private val IPV4_REGEX = Regex("""\b\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}\b""")
    private val TS_HOST_REGEX = Regex("""(?i)\b[a-z0-9-]+(\.[a-z0-9-]+)*\.ts\.net\b""")
    private val LOCAL_HOST_REGEX = Regex("""(?i)\b[a-z0-9-]+\.local\b""")

    suspend fun buildReport(context: Context): File = withContext(Dispatchers.IO) {
        val (versionName, versionCode) = readVersionInfo(context)
        val state = ConnectionResolver.defaultInstance.connectionState.value
        val via = ConnectionResolver.defaultInstance.lastGoodVia
        val savedLan = ConnectionResolver.getSavedLanIp(context)
        val savedTs = ConnectionResolver.getSavedTailscaleHost(context)
        val logLines = readLastLogLines(maxLines = 200)

        val content = formatReport(
            versionName = versionName,
            versionCode = versionCode,
            androidRelease = Build.VERSION.RELEASE ?: "unknown",
            sdkInt = Build.VERSION.SDK_INT,
            device = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            connectionState = state,
            lastGoodVia = via,
            savedLan = savedLan,
            savedTailscale = savedTs,
            logLines = logLines
        )

        val outFile = File(context.cacheDir, "pocketnode_diagnostics_${System.currentTimeMillis()}.txt")
        outFile.writeText(content)
        outFile
    }

    internal fun formatReport(
        versionName: String,
        versionCode: Long,
        androidRelease: String,
        sdkInt: Int,
        device: String,
        connectionState: ConnectionState,
        lastGoodVia: ConnectionVia?,
        savedLan: String,
        savedTailscale: String,
        logLines: List<String>,
        generatedAtMs: Long = System.currentTimeMillis()
    ): String {
        val sb = StringBuilder()
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        sb.appendLine("=== PocketNode Diagnostics ===")
        sb.appendLine("Generated : ${sdf.format(Date(generatedAtMs))}")
        sb.appendLine("App       : $versionName ($versionCode)")
        sb.appendLine("Android   : $androidRelease (SDK $sdkInt)")
        sb.appendLine("Device    : $device")
        sb.appendLine()

        sb.appendLine("--- Connection State ---")
        sb.appendLine("State     : ${describeState(connectionState)}")
        sb.appendLine("Via       : ${lastGoodVia ?: "none"}")
        sb.appendLine("Saved LAN : ${maskSensitive(savedLan.ifBlank { "not set" })}")
        sb.appendLine("Saved TS  : ${maskSensitive(savedTailscale.ifBlank { "not set" })}")
        sb.appendLine()

        val capped = if (logLines.size > 200) logLines.takeLast(200) else logLines
        sb.appendLine("--- Last ${capped.size} Log Lines ---")
        if (capped.isEmpty()) {
            sb.appendLine("(no log lines captured)")
        } else {
            capped.forEach { line -> sb.appendLine(maskSensitive(line)) }
        }
        return sb.toString()
    }

    internal fun maskSensitive(input: String): String =
        input
            .replace(BEARER_REGEX) { m -> "${m.groupValues[1]} ***" }
            .replace(KV_SECRET_REGEX) { m -> "${m.groupValues[1]}${m.groupValues[2]}***" }
            .replace(TAILSCALE_IP_REGEX, "100.x.x.x")
            .replace(IPV4_REGEX, "x.x.x.x")
            .replace(TS_HOST_REGEX, "***.ts.net")
            .replace(LOCAL_HOST_REGEX, "***.local")

    private fun describeState(state: ConnectionState): String = when (state) {
        is ConnectionState.Resolving -> "Resolving"
        is ConnectionState.Connected -> "Connected via ${state.via} to ${maskSensitive(state.url)}"
        is ConnectionState.Offline   -> "Offline"
    }

    @Suppress("DEPRECATION")
    private fun readVersionInfo(context: Context): Pair<String, Long> = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val name = info.versionName ?: "1.0.0"
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
        name to code
    } catch (_: Exception) {
        "1.0.0" to 1L
    }

    private fun readLastLogLines(maxLines: Int): List<String> = try {
        val proc = Runtime.getRuntime().exec(
            arrayOf("logcat", "-d", "-t", maxLines.toString(), "-v", "time")
        )
        val lines = proc.inputStream.bufferedReader().use { it.readLines() }
        runCatching { proc.destroy() }
        lines.takeLast(maxLines)
    } catch (_: Exception) {
        listOf("(logcat unavailable)")
    }
}
