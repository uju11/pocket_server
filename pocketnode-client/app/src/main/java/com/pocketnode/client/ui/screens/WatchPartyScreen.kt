package com.pocketnode.client.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocketnode.client.data.PartyExpiry
import com.pocketnode.client.data.WatchPartyUiState
import com.pocketnode.client.data.WatchPartyViewModel
import com.pocketnode.client.ui.theme.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

// ── Entry point composable ────────────────────────────────────────────────────

/**
 * Phase A3 — Watch Party host UI.
 * Call from a media item detail action with mediaId + mediaTitle.
 * Hosts a bottom sheet (create) that transitions to the room screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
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

    // Open create sheet when first composed (if idle)
    LaunchedEffect(Unit) {
        if (vm.uiState.value is WatchPartyUiState.Idle) {
            vm.openCreateSheet(mediaId, mediaTitle)
        }
    }

    when (val s = state) {
        is WatchPartyUiState.Idle -> {
            // Dismissed — notify parent
            LaunchedEffect(Unit) { onDismiss() }
        }

        is WatchPartyUiState.Creating -> {
            CreateRoomSheet(
                state = s,
                vm = vm,
                snackHost = snackHost,
                scope = scope,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateRoomSheet(
    state: WatchPartyUiState.Creating,
    vm: WatchPartyViewModel,
    snackHost: SnackbarHostState,
    scope: kotlinx.coroutines.CoroutineScope,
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Title
            Text(
                "Start Watch Party",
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

            // Expiry chips
            SectionLabel("EXPIRY")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PartyExpiry.entries.forEach { exp ->
                    FilterChip(
                        selected = state.expiry == exp,
                        onClick = { vm.setExpiry(exp) },
                        label = {
                            Text(
                                exp.label,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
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
            SectionLabel("MAX VIEWERS  (${state.maxViewers})")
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
            SectionLabel("ROOM PASSWORD")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, Color(0xFF30363D), RoundedCornerShape(6.dp))
                        .background(Color(0xFF161B22), RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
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
                        .size(40.dp)
                        .background(Color(0xFF161B22), RoundedCornerShape(6.dp))
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Regenerate", tint = Color(0xFF58A6FF))
                }
            }

            // Error
            state.error?.let { err ->
                Text(
                    err,
                    color = Color(0xFFFF7B72),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            // Create button
            Button(
                onClick = { vm.createRoom() },
                enabled = !state.loading && state.password.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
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
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "CREATE ROOM",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        // Snackbar host
        SnackbarHost(snackHost)
    }
}

// ── Room Active screen ────────────────────────────────────────────────────────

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

    val expiryFormatted = remember(state.expiresAtMs) {
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        "Expires at ${sdf.format(Date(state.expiresAtMs))}"
    }

    val shareText = "Join my PocketNode Watch Party!\nLink: ${state.publicUrl}\nPassword: ${state.password}"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0D1117))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.People, contentDescription = null, tint = Color(0xFF3FB950), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "ROOM ACTIVE",
                color = Color(0xFF3FB950),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.weight(1f))
            Text(
                "${state.viewerCount} viewer${if (state.viewerCount != 1) "s" else ""}",
                color = Color(0xFF8B949E),
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        Text(
            expiryFormatted,
            color = Color(0xFF8B949E),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace
        )

        HorizontalDivider(color = Color(0xFF21262D))

        // Tunnel error
        if (state.tunnelUnavailable) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF3D1F00), RoundedCornerShape(6.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.WifiOff, contentDescription = null, tint = Color(0xFFFF7B72), modifier = Modifier.size(16.dp))
                Text(
                    "Public tunnel unavailable — viewer count may be stale. Check your Tailscale or LAN connection.",
                    color = Color(0xFFFF7B72),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // Public link field
        SectionLabel("SHAREABLE LINK")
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
        SectionLabel("PASSWORD")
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

        // Copy + Share row
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    clipboard.setText(AnnotatedString(shareText))
                    scope.launch { snackHost.showSnackbar("Copied link and password") }
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF58A6FF)),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF30363D)),
                shape = RoundedCornerShape(6.dp)
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy", fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            }

            Button(
                onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share party invite"))
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F6FEB)),
                shape = RoundedCornerShape(6.dp)
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share", fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.weight(1f))

        // End party button
        Button(
            onClick = { vm.showEndConfirm() },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDA3633)),
            shape = RoundedCornerShape(6.dp)
        ) {
            Icon(Icons.Default.Stop, contentDescription = null, tint = Color.White)
            Spacer(Modifier.width(8.dp))
            Text(
                "END PARTY",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        SnackbarHost(snackHost)
    }

    // End confirm dialog
    if (state.endConfirmVisible) {
        AlertDialog(
            onDismissRequest = { vm.dismissEndConfirm() },
            containerColor = Color(0xFF161B22),
            title = {
                Text(
                    "End Watch Party?",
                    color = Color(0xFFE6EDF3),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "All viewers will be disconnected and the link will stop working.",
                    color = Color(0xFF8B949E),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = { vm.confirmEnd() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDA3633))
                ) {
                    Text("End Party", fontFamily = FontFamily.Monospace, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissEndConfirm() }) {
                    Text("Cancel", color = Color(0xFF8B949E), fontFamily = FontFamily.Monospace)
                }
            }
        )
    }
}

// ── Active party banner (home screen) ────────────────────────────────────────

/**
 * Shown at the top of WatchTabScreen while a party room is live.
 * [onTap] navigates the user to the [WatchPartyScreen].
 */
@Composable
fun ActivePartyBanner(
    publicUrl: String,
    viewerCount: Int,
    onTap: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0F2027))
            .border(
                width = 1.dp,
                color = Color(0xFF3FB950),
                shape = RoundedCornerShape(0.dp)
            )
            .clickable { onTap() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            Icons.Default.FiberManualRecord,
            contentDescription = null,
            tint = Color(0xFF3FB950),
            modifier = Modifier.size(10.dp)
        )
        Text(
            "ACTIVE PARTY · PUBLIC LINK OPEN · $viewerCount VIEWER${if (viewerCount != 1) "S" else ""}",
            color = Color(0xFF3FB950),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f)
        )
        Icon(
            Icons.Default.ChevronRight,
            contentDescription = null,
            tint = Color(0xFF3FB950),
            modifier = Modifier.size(16.dp)
        )
    }
}

// ── Helper ────────────────────────────────────────────────────────────────────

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
