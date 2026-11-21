package com.pocketnode.client.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocketnode.client.R
import com.pocketnode.client.data.SearchResultDto
import com.pocketnode.client.data.SearchSource
import com.pocketnode.client.data.SearchUiState
import com.pocketnode.client.data.SearchViewModel
import com.pocketnode.client.ui.theme.*
import kotlinx.coroutines.launch

private val QUALITY_CHIPS = listOf("Any", "720p", "1080p", "4K")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(vm: SearchViewModel = viewModel()) {
    val query       by vm.query.collectAsState()
    val uiState     by vm.uiState.collectAsState()
    val filters     by vm.filters.collectAsState()

    // Bottom sheet state
    var sheetItem  by remember { mutableStateOf<SearchResultDto?>(null) }
    val sheetState  = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val snackHost   = remember { SnackbarHostState() }
    val scope       = rememberCoroutineScope()

    Scaffold(
        containerColor = TacticalBg,
        snackbarHost   = { SnackbarHost(snackHost) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(12.dp))

            // ── Search field ─────────────────────────────────────────────────
            OutlinedTextField(
                value           = query,
                onValueChange   = vm::onQueryChanged,
                modifier        = Modifier.fillMaxWidth(),
                placeholder     = { Text(stringResource(R.string.search_hint),
                    color = TacticalSubtle, fontFamily = FontFamily.Monospace, fontSize = 13.sp) },
                leadingIcon     = { Icon(Icons.Default.Search, null, tint = TacticalSubtle) },
                trailingIcon    = {
                    if (query.isNotBlank()) {
                        IconButton(onClick = { vm.onQueryChanged("") }) {
                            Icon(Icons.Default.Close, null, tint = TacticalMuted)
                        }
                    }
                },
                singleLine      = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors          = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor   = NeonCyan,
                    unfocusedBorderColor = JellyfinBorder,
                    focusedTextColor     = TacticalText,
                    unfocusedTextColor   = TacticalText,
                    cursorColor          = NeonCyan,
                    focusedContainerColor   = JellyfinCanvas,
                    unfocusedContainerColor = JellyfinCanvas
                ),
                shape = RoundedCornerShape(8.dp)
            )

            Spacer(Modifier.height(10.dp))

            // ── Quality filter chips ─────────────────────────────────────────
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(QUALITY_CHIPS) { q ->
                    val selected = filters.quality == q
                    FilterChipItem(label = q, selected = selected) { vm.setQualityFilter(q) }
                }
            }

            // ── Source filter chips ──────────────────────────────────────────
            val disabledSources = (uiState as? SearchUiState.Results)?.disabledSources ?: emptyList()
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(SearchSource.entries) { src ->
                    if (src.name in disabledSources) return@items
                    val selected = src in filters.sources
                    FilterChipItem(
                        label    = src.name.lowercase().replaceFirstChar { it.uppercase() },
                        selected = selected,
                        accent   = if (src == SearchSource.TELEGRAM) NeonPurplePill else NeonCyan,
                        onClick  = { vm.toggleSourceFilter(src) }
                    )
                }
                if ("TELEGRAM" in disabledSources) {
                    item {
                        Text(
                            stringResource(R.string.search_telegram_disabled_hint),
                            color    = TacticalSubtle,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // ── Content area ─────────────────────────────────────────────────
            Box(modifier = Modifier.weight(1f)) {
                when (val s = uiState) {
                    is SearchUiState.Idle    -> SearchIdleHint()
                    is SearchUiState.Loading -> SearchLoadingIndicator()
                    is SearchUiState.Error   -> SearchError(s.message, onRetry = vm::retry)
                    is SearchUiState.Results -> {
                        if (s.slowSources.isNotEmpty()) {
                            Column {
                                SlowSourcesBanner(s.slowSources)
                                Spacer(Modifier.height(6.dp))
                                ResultList(s.items) { sheetItem = it }
                            }
                        } else {
                            ResultList(s.items) { sheetItem = it }
                        }
                    }
                }
            }
        }

        // ── Bottom sheet ─────────────────────────────────────────────────────
        sheetItem?.let { item ->
            ModalBottomSheet(
                onDismissRequest = { sheetItem = null },
                sheetState       = sheetState,
                containerColor   = JellyfinCardElevated
            ) {
                DownloadBottomSheet(
                    item = item,
                    onDownload = {
                        vm.download(
                            item,
                            onSuccess = { qId ->
                                sheetItem = null
                                scope.launch { snackHost.showSnackbar("Queued! ID: ${qId.takeLast(8)}") }
                            },
                            onError = { err ->
                                scope.launch { snackHost.showSnackbar("Error: $err") }
                            }
                        )
                    },
                    onDismiss = { sheetItem = null }
                )
            }
        }
    }
}

// ── Sub-composables ───────────────────────────────────────────────────────────

@Composable
private fun FilterChipItem(
    label: String,
    selected: Boolean,
    accent: Color = NeonCyan,
    onClick: () -> Unit
) {
    val bg     = if (selected) accent.copy(alpha = 0.15f) else JellyfinCard
    val border = if (selected) accent else JellyfinBorder
    val text   = if (selected) accent else TacticalMuted

    Box(
        modifier = Modifier
            .border(1.dp, border, RoundedCornerShape(50))
            .background(bg, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(label, color = text, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun ResultList(items: List<SearchResultDto>, onTap: (SearchResultDto) -> Unit) {
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.search_no_results), color = TacticalSubtle,
                fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        }
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(items, key = { it.id }) { item ->
            SearchResultCard(item = item, onClick = { onTap(item) })
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun SearchResultCard(item: SearchResultDto, onClick: () -> Unit) {
    val srcColor = if (item.sourceEnum == SearchSource.TELEGRAM) NeonPurplePill else NeonCyan
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(JellyfinCard, RoundedCornerShape(8.dp))
            .border(1.dp, JellyfinBorder, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(item.title, color = TacticalText, fontSize = 13.sp,
                fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // Source badge
                Badge(label = item.source, color = srcColor)
                // Quality badge
                item.quality?.let { Badge(label = it, color = TacticalYellow) }
                // Seeders
                item.seeders?.takeIf { it > 0 }?.let {
                    Text("▲$it", color = StatusGreen, fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace)
                }
            }
            if (item.sizeBytes > 0) {
                Spacer(Modifier.height(2.dp))
                Text(formatBytes(item.sizeBytes), color = TacticalSubtle, fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace)
            }
        }
        Icon(Icons.Default.Download, null, tint = TacticalMuted,
            modifier = Modifier.size(20.dp).align(Alignment.CenterVertically))
    }
}

@Composable
private fun Badge(label: String, color: Color) {
    Box(
        modifier = Modifier
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(label, color = color, fontSize = 10.sp, fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SlowSourcesBanner(sources: List<String>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(TacticalYellow.copy(alpha = 0.08f), RoundedCornerShape(6.dp))
            .border(1.dp, TacticalYellow.copy(alpha = 0.3f), RoundedCornerShape(6.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(R.string.search_slow_sources, sources.joinToString(", ")),
            color = TacticalYellow, fontSize = 11.sp, fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun DownloadBottomSheet(
    item: SearchResultDto,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Text(item.title, color = TacticalText, fontSize = 14.sp,
            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, maxLines = 3)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Badge(item.source, if (item.sourceEnum == SearchSource.TELEGRAM) NeonPurplePill else NeonCyan)
            item.quality?.let { Badge(it, TacticalYellow) }
            item.seeders?.takeIf { it > 0 }?.let {
                Text("▲$it seeders", color = StatusGreen, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }
        if (item.sizeBytes > 0) {
            Spacer(Modifier.height(4.dp))
            Text(formatBytes(item.sizeBytes), color = TacticalSubtle, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick  = onDownload,
            modifier = Modifier.fillMaxWidth(),
            colors   = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = TacticalBg)
        ) {
            Icon(Icons.Default.Download, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.search_download_btn), fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.search_cancel), color = TacticalMuted, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable private fun SearchIdleHint() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(stringResource(R.string.search_idle_hint), color = TacticalSubtle,
            fontFamily = FontFamily.Monospace, fontSize = 13.sp)
    }
}

@Composable private fun SearchLoadingIndicator() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = NeonCyan, strokeWidth = 2.dp)
    }
}

@Composable private fun SearchError(message: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message, color = TacticalRed, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.search_retry), color = NeonCyan, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

private fun formatBytes(b: Long): String = when {
    b >= 1_073_741_824L -> "%.1f GB".format(b / 1_073_741_824.0)
    b >= 1_048_576L     -> "%.0f MB".format(b / 1_048_576.0)
    else                -> "%.0f KB".format(b / 1_024.0)
}
