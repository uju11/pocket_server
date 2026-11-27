package com.pocketnode.client.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocketnode.client.R
import com.pocketnode.client.data.PartyExpiry
import com.pocketnode.client.data.WatchPartyErrorType
import com.pocketnode.client.data.WatchPartyUiState
import com.pocketnode.client.data.WatchPartyViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ── Entry point composable ────────────────────────────────────────────────────

/**
 * Phase A3 / A4 — Watch Party host UI.
 * Hosts a bottom sheet (create) that transitions to the full-screen active room UI.
 */
@Composable
fun WatchPartyScreen(
    mediaId: String,
    mediaTitle: String,
    onDismiss: () -> Unit,
    vm: WatchPartyViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    val snackHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (vm.uiState.value is WatchPartyUiState.Idle) {
            vm.openCreateSheet(mediaId, mediaTitle)
        }
    }

    when (val s = state) {
        is WatchPartyUiState.Idle -> {
            LaunchedEffect(Unit) { onDismiss() }
        }

        is WatchPartyUiState.Creating -> {
            CreateRoomSheet(
                state = s,
                vm = vm,
                snackHost = snackHost,
                onDismiss = { vm.dismissSheet(); onDismiss() }
            )
        }

        is WatchPartyUiState.RoomActive -> {
            RoomActiveScreen(
                state = s,
                vm = vm,
                snackHost = snackHost,
                scope = scope,
                onDismiss = onDismiss
            )
        }
    }
}

// ── Create Room bottom sheet ──────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CreateRoomSheet(
    state: WatchPartyUiState.Creating,
    vm: WatchPartyViewModel,
    snackHost: SnackbarHostState,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0D1117),
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                Modifier
                    .padding(vertical = 10.dp)
                    .size(40.dp, 4.dp)
                    .background(Color(0xFF30363D), RoundedCornerShape(2.dp))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                stringResource(R.string.party_start_title),
                color = Color(0xFFE6EDF3),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                state.mediaTitle.uppercase(),
                color = Color(0xFF58A6FF),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )

            HorizontalDivider(color = Color(0xFF21262D))

            // Expiry chips — FlowRow avoids clipping at 200% font scale
            SectionLabel(stringResource(R.string.party_section_expiry))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PartyExpiry.entries.forEach { exp ->
                    FilterChip(
                        selected = state.expiry == exp,
                        onClick = { vm.setExpiry(exp) },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        label = {
                            Text(
                                exp.label,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF1F6FEB),
                            selectedLabelColor = Color.White,
                            containerColor = Color(0xFF161B22),
                            labelColor = Color(0xFF8B949E)
                        )
                    )
                }
            }

            // Max viewers
            SectionLabel(stringResource(R.string.party_section_max_viewers, state.maxViewers))
            Slider(
                value = state.maxViewers.toFloat(),
                onValueChange = { vm.setMaxViewers(it.toInt()) },
                valueRange = 1f..10f,
                steps = 8,
                colors = SliderDefaults.colors(
                    thumbColor = Color(0xFF58A6FF),
                    activeTrackColor = Color(0xFF1F6FEB)
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // Password
            SectionLabel(stringResource(R.string.party_section_password))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .border(1.dp, Color(0xFF30363D), RoundedCornerShape(6.dp))
                        .background(Color(0xFF161B22), RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    BasicTextField(
                        value = state.password,
                        onValueChange = { vm.setPassword(it.take(20)) },
                        textStyle = TextStyle(
                            color = Color(0xFFE6EDF3),
                            fontSize = 15.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp
                        ),
                        cursorBrush = SolidColor(Color(0xFF58A6FF)),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                IconButton(
                    onClick = { vm.regeneratePassword() },
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color(0xFF161B22), RoundedCornerShape(6.dp))
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.cd_refresh_password),
                        tint = Color(0xFF58A6FF)
                    )
                }
            }

            // Plain-language error + retry (no link shown)
            state.error?.let { errType ->
                val msg = when (errType) {
                    WatchPartyErrorType.TUNNEL_UNAVAILABLE -> stringResource(R.string.party_error_tunnel)
                    WatchPartyErrorType.SERVER_ERROR -> stringResource(R.string.party_error_create)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF3D1F00), RoundedCornerShape(6.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.WifiOff,
                            contentDescription = stringResource(R.string.cd_tunnel_offline),
                            tint = Color(0xFFFF7B72),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            msg,
                            color = Color(0xFFFF7B72),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    OutlinedButton(
                        onClick = { vm.createRoom() },
                        enabled = !state.loading && state.password.isNotBlank(),
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFF7B72)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF7B72))
                    ) {
                        Text(
                            stringResource(R.string.party_btn_retry),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Create button
            Button(
                onClick = { vm.createRoom() },
                enabled = !state.loading && state.password.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF238636),
                    disabledContainerColor = Color(0xFF161B22)
                ),
                shape = RoundedCornerShape(6.dp)
            ) {
                if (state.loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = stringResource(R.string.cd_play_button),
                        tint = Color.White
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.party_btn_create),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        SnackbarHost(snackHost)
    }
}

// ── Room Active screen ────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomActiveScreen(
    state: WatchPartyUiState.RoomActive,
    vm: WatchPartyViewModel,
    snackHost: SnackbarHostState,
    scope: kotlinx.coroutines.CoroutineScope,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.partyId, state.expiresAtMs) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1_000)
        }
    }

    val expiryFormatted = remember(state.expiresAtMs) {
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        sdf.format(Date(state.expiresAtMs))
    }
    val remainingText = formatRemaining(state.expiresAtMs - nowMs)
    val shareText = stringResource(R.string.party_share_text, state.publicUrl, state.password)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF0D1117)
    ) {
        Scaffold(
            containerColor = Color(0xFF0D1117),
            snackbarHost = { SnackbarHost(snackHost) }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header with close/minimize button so user can return to Home
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.People,
                        contentDescription = stringResource(R.string.cd_live_indicator),
                        tint = Color(0xFF3FB950),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.party_room_active),
                        color = Color(0xFF3FB950),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        if (state.viewerCount == 1) stringResource(R.string.party_viewer_singular)
                        else stringResource(R.string.party_viewer_plural, state.viewerCount),
                        color = Color(0xFF8B949E),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.cd_minimize_room),
                            tint = Color(0xFF8B949E)
                        )
                    }
                }

                Text(
                    "${stringResource(R.string.party_time_remaining, remainingText)} • ${stringResource(R.string.party_expires_at, expiryFormatted)}",
                    color = Color(0xFF8B949E),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )

                HorizontalDivider(color = Color(0xFF21262D))

                // If public tunnel is unavailable: show message + Retry and DO NOT show link!
                if (state.tunnelUnavailable) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF3D1F00), RoundedCornerShape(8.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.WifiOff,
                                contentDescription = stringResource(R.string.cd_tunnel_offline),
                                tint = Color(0xFFFF7B72),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                stringResource(R.string.party_tunnel_unavailable_room),
                                color = Color(0xFFFF7B72),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        OutlinedButton(
                            onClick = { vm.retryStatus() },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFF7B72)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF7B72))
                        ) {
                            Text(
                                stringResource(R.string.party_btn_retry),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    // Shareable link field (only visible when tunnel is healthy)
                    SectionLabel(stringResource(R.string.party_section_link))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF1F6FEB), RoundedCornerShape(6.dp))
                            .background(Color(0xFF161B22), RoundedCornerShape(6.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            state.publicUrl,
                            color = Color(0xFF58A6FF),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    // Password display
                    SectionLabel(stringResource(R.string.party_section_password_display))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF30363D), RoundedCornerShape(6.dp))
                            .background(Color(0xFF161B22), RoundedCornerShape(6.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            state.password,
                            color = Color(0xFFE6EDF3),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 4.sp
                        )
                    }

                    // Copy + Share buttons (FlowRow avoids text clipping at 200% scale)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val copiedMsg = stringResource(R.string.party_copied_snack)
                        val shareChooserTitle = stringResource(R.string.party_share_chooser)
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(shareText))
                                scope.launch { snackHost.showSnackbar(copiedMsg) }
                            },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF58A6FF)),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF30363D)),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Icon(
                                Icons.Default.ContentCopy,
                                contentDescription = stringResource(R.string.cd_copy_link),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(R.string.party_btn_copy),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp
                            )
                        }

                        Button(
                            onClick = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                context.startActivity(Intent.createChooser(intent, shareChooserTitle))
                            },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F6FEB)),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Icon(
                                Icons.Default.Share,
                                contentDescription = stringResource(R.string.cd_share_link),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(R.string.party_btn_share),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // End party button (minHeight 48dp, wraps gracefully)
                Button(
                    onClick = { vm.showEndConfirm() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDA3633)),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Icon(
                        Icons.Default.Stop,
                        contentDescription = stringResource(R.string.cd_end_party),
                        tint = Color.White
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.party_btn_end),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    }

    if (state.endConfirmVisible) {
        AlertDialog(
            onDismissRequest = { vm.dismissEndConfirm() },
            containerColor = Color(0xFF161B22),
            title = {
                Text(
                    stringResource(R.string.party_end_dialog_title),
                    color = Color(0xFFE6EDF3),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    stringResource(R.string.party_end_dialog_body),
                    color = Color(0xFF8B949E),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = { vm.confirmEnd() },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDA3633))
                ) {
                    Text(
                        stringResource(R.string.party_end_dialog_confirm),
                        fontFamily = FontFamily.Monospace,
                        color = Color.White
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { vm.dismissEndConfirm() },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Text(
                        stringResource(R.string.party_end_dialog_cancel),
                        color = Color(0xFF8B949E),
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        )
    }
}

// ── Active party banner (home screen) ────────────────────────────────────────

/**
 * Shown at the top of WatchTabScreen while a party room is live.
 * [onTap] opens the [WatchPartyScreen].
 */
@Composable
fun ActivePartyBanner(
    publicUrl: String,
    viewerCount: Int,
    tunnelUnavailable: Boolean = false,
    onTap: () -> Unit
) {
    val pluralSuffix = if (viewerCount != 1) "S" else ""
    val bannerText = if (tunnelUnavailable) {
        stringResource(R.string.party_banner_tunnel_down)
    } else {
        stringResource(R.string.party_banner_active, viewerCount, pluralSuffix)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .background(Color(0xFF0F2027))
            .border(
                width = 1.dp,
                color = if (tunnelUnavailable) Color(0xFFFF7B72) else Color(0xFF3FB950),
                shape = RoundedCornerShape(0.dp)
            )
            .clickable { onTap() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            Icons.Default.FiberManualRecord,
            contentDescription = stringResource(R.string.cd_live_indicator),
            tint = if (tunnelUnavailable) Color(0xFFFF7B72) else Color(0xFF3FB950),
            modifier = Modifier.size(10.dp)
        )
        Text(
            bannerText,
            color = if (tunnelUnavailable) Color(0xFFFF7B72) else Color(0xFF3FB950),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f)
        )
        Icon(
            Icons.Default.ChevronRight,
            contentDescription = stringResource(R.string.cd_next_room_arrow),
            tint = if (tunnelUnavailable) Color(0xFFFF7B72) else Color(0xFF3FB950),
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun formatRemaining(remainingMs: Long): String {
    if (remainingMs <= 0L) return "0m"
    val totalMinutes = remainingMs / 60_000L
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return if (hours > 0L) "${hours}h ${mins}m" else "${mins}m"
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        color = Color(0xFF8B949E),
        fontSize = 10.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp
    )
}
