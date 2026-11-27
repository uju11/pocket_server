package com.pocketnode.client.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.pocketnode.client.R
import com.pocketnode.client.data.ConnectionResolver
import com.pocketnode.client.data.ConnectionState
import com.pocketnode.client.data.connectionDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val KEY_FIRST_RUN_DONE = booleanPreferencesKey("first_run_done")
private val KEY_FIRST_RUN_PAGE = intPreferencesKey("first_run_page")

data class FirstRunProgress(
    val done: Boolean = false,
    val page: Int = 0
)

/** Emits persisted first-run completion and last visited page so flow is resumable. */
fun firstRunProgressFlow(context: Context): Flow<FirstRunProgress> =
    context.connectionDataStore.data.map { prefs ->
        FirstRunProgress(
            done = prefs[KEY_FIRST_RUN_DONE] == true,
            page = (prefs[KEY_FIRST_RUN_PAGE] ?: 0).coerceIn(0, 3)
        )
    }

/** Convenience boolean flow used by simple callers. */
fun firstRunDoneFlow(context: Context): Flow<Boolean> =
    firstRunProgressFlow(context).map { it.done }

suspend fun saveFirstRunPage(context: Context, page: Int) {
    try {
        context.connectionDataStore.edit { it[KEY_FIRST_RUN_PAGE] = page.coerceIn(0, 3) }
    } catch (_: Throwable) {}
}

suspend fun markFirstRunDone(context: Context) {
    try {
        context.connectionDataStore.edit {
            it[KEY_FIRST_RUN_DONE] = true
            it[KEY_FIRST_RUN_PAGE] = 0
        }
    } catch (_: Throwable) {}
}

// ── Entry composable ─────────────────────────────────────────────────────────

/**
 * Phase A4.1 — First-run flow.
 * Page 0: host-finder (Phase A1 ConnectionResolver + Retry scan + manual IP/Tailscale entry).
 * Pages 1-3: 3-card intro slides.
 * Skippable via Skip button; resumable at [initialPage] via DataStore.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FirstRunScreen(
    initialPage: Int = 0,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = initialPage.coerceIn(0, 3), pageCount = { 4 })
    val connectionState by ConnectionResolver.defaultInstance.connectionState.collectAsState()

    // Persist active page whenever the user moves so force-close resumes where they left off
    LaunchedEffect(pagerState.currentPage) {
        saveFirstRunPage(context, pagerState.currentPage)
    }

    fun finish() {
        scope.launch {
            markFirstRunDone(context)
            onDone()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0D1117))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {

            // Skip button always at top-right (>= 48dp touch target)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = { finish() },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Text(
                        stringResource(R.string.first_run_skip),
                        color = Color(0xFF8B949E),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp
                    )
                }
            }

            // Pager
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f)
            ) { page ->
                when (page) {
                    0 -> HostFinderPage(
                        connectionState = connectionState,
                        allowAutoAdvance = (initialPage == 0),
                        onConnected = {
                            scope.launch { pagerState.animateScrollToPage(1) }
                        }
                    )
                    1 -> IntroCardPage(
                        icon = Icons.Default.Hub,
                        iconDesc = stringResource(R.string.first_run_card1_icon_desc),
                        title = stringResource(R.string.first_run_card1_title),
                        body = stringResource(R.string.first_run_card1_body)
                    )
                    2 -> IntroCardPage(
                        icon = Icons.Default.Search,
                        iconDesc = stringResource(R.string.first_run_card2_icon_desc),
                        title = stringResource(R.string.first_run_card2_title),
                        body = stringResource(R.string.first_run_card2_body)
                    )
                    3 -> IntroCardPage(
                        icon = Icons.Default.People,
                        iconDesc = stringResource(R.string.first_run_card3_icon_desc),
                        title = stringResource(R.string.first_run_card3_title),
                        body = stringResource(R.string.first_run_card3_body)
                    )
                }
            }

            // Dots + Next/Done
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(4) { idx ->
                        val pageDesc = stringResource(R.string.cd_page_indicator, idx + 1, 4)
                        Box(
                            modifier = Modifier
                                .size(if (pagerState.currentPage == idx) 10.dp else 6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (pagerState.currentPage == idx) Color(0xFF58A6FF)
                                    else Color(0xFF30363D)
                                )
                                .semantics {
                                    contentDescription = pageDesc
                                }
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        if (pagerState.currentPage < 3) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        } else {
                            finish()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F6FEB)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Text(
                        if (pagerState.currentPage < 3) stringResource(R.string.first_run_next)
                        else stringResource(R.string.first_run_done),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

// ── Page 0: Host Finder ───────────────────────────────────────────────────────

@Composable
private fun HostFinderPage(
    connectionState: ConnectionState,
    allowAutoAdvance: Boolean,
    onConnected: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var manualIp by remember { mutableStateOf("") }
    var hasAutoAdvanced by remember { mutableStateOf(false) }

    // Kick off a scan when entering host finder if offline
    LaunchedEffect(Unit) {
        if (connectionState is ConnectionState.Offline) {
            ConnectionResolver.resolveFromContext(context)
        }
    }

    // Auto-advance once when host is discovered from page 0
    LaunchedEffect(connectionState) {
        if (allowAutoAdvance && !hasAutoAdvanced && connectionState is ConnectionState.Connected) {
            hasAutoAdvanced = true
            onConnected()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val minH = maxHeight
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minH)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Default.WifiFind,
                contentDescription = stringResource(R.string.first_run_host_finder_icon_desc),
                tint = Color(0xFF58A6FF),
                modifier = Modifier.size(56.dp)
            )
            Spacer(Modifier.height(20.dp))
            Text(
                stringResource(R.string.first_run_host_title),
                color = Color(0xFFE6EDF3),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.first_run_host_subtitle),
                color = Color(0xFF8B949E),
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.height(28.dp))

            when (connectionState) {
                is ConnectionState.Resolving -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF58A6FF)
                        )
                        Text(
                            stringResource(R.string.first_run_resolving),
                            color = Color(0xFF8B949E),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp
                        )
                    }
                }
                is ConnectionState.Connected -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0F2027), RoundedCornerShape(8.dp))
                            .padding(12.dp)
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = stringResource(R.string.first_run_connected_icon_desc),
                            tint = Color(0xFF3FB950),
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            stringResource(R.string.first_run_connected, connectionState.url),
                            color = Color(0xFF3FB950),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                    }
                }
                is ConnectionState.Offline -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF3D1F00), RoundedCornerShape(8.dp))
                                .padding(12.dp)
                        ) {
                            Icon(
                                Icons.Default.WifiOff,
                                contentDescription = stringResource(R.string.first_run_offline_icon_desc),
                                tint = Color(0xFFFF7B72),
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                stringResource(R.string.first_run_offline),
                                color = Color(0xFFFF7B72),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch { ConnectionResolver.resolveFromContext(context) }
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF58A6FF)),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF30363D)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(
                                stringResource(R.string.first_run_retry_scan),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedTextField(
                            value = manualIp,
                            onValueChange = { manualIp = it },
                            label = { Text(stringResource(R.string.first_run_manual_ip_label), fontFamily = FontFamily.Monospace) },
                            placeholder = { Text(stringResource(R.string.first_run_manual_ip_hint), fontFamily = FontFamily.Monospace) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color(0xFFE6EDF3),
                                unfocusedTextColor = Color(0xFFE6EDF3),
                                focusedBorderColor = Color(0xFF1F6FEB),
                                unfocusedBorderColor = Color(0xFF30363D),
                                focusedLabelColor = Color(0xFF58A6FF),
                                unfocusedLabelColor = Color(0xFF8B949E)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val ip = manualIp.trim()
                                    .removePrefix("http://")
                                    .removePrefix("https://")
                                if (ip.isNotBlank()) {
                                    scope.launch {
                                        val isTailscale = ip.startsWith("100.") || ip.contains(".ts.net", ignoreCase = true)
                                        if (isTailscale) {
                                            ConnectionResolver.saveTailscaleHostDataStore(context, ip)
                                        } else {
                                            ConnectionResolver.saveLanIp(context, ip)
                                        }
                                        ConnectionResolver.resolveFromContext(context)
                                    }
                                }
                            },
                            enabled = manualIp.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F6FEB)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(
                                stringResource(R.string.first_run_try_connect),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

// ── Intro card page ───────────────────────────────────────────────────────────

@Composable
private fun IntroCardPage(
    icon: ImageVector,
    iconDesc: String,
    title: String,
    body: String
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val minH = maxHeight
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minH)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .background(Color(0xFF161B22), CircleShape)
                    .border(1.dp, Color(0xFF30363D), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = iconDesc,
                    tint = Color(0xFF58A6FF),
                    modifier = Modifier.size(40.dp)
                )
            }
            Spacer(Modifier.height(24.dp))
            Text(
                title,
                color = Color(0xFFE6EDF3),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.height(12.dp))
            Text(
                body,
                color = Color(0xFF8B949E),
                fontSize = 14.sp,
                fontFamily = FontFamily.Monospace,
                lineHeight = 22.sp
            )
        }
    }
}
