package com.pocketnode.client.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.pocketnode.client.R
import com.pocketnode.client.data.ConnectionResolver
import com.pocketnode.client.data.ConnectionState
import com.pocketnode.client.data.TailnetClientDetector
import com.pocketnode.client.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectFromAnywhereModal(
    onDismiss: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var isInstalled by remember { mutableStateOf(TailnetClientDetector.isInstalled(context)) }
    var isConnected by remember { mutableStateOf(TailnetClientDetector.isConnected(context)) }
    var hostInput by remember { mutableStateOf(ConnectionResolver.getSavedTailscaleHost(context)) }
    val connectionState by ConnectionResolver.defaultInstance.connectionState.collectAsState()

    fun refreshDetection() {
        isInstalled = TailnetClientDetector.isInstalled(context)
        isConnected = TailnetClientDetector.isConnected(context)
    }

    LaunchedEffect(Unit) { refreshDetection() }

    // Re-check Tailscale status when user returns from Tailscale app / Play Store
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshDetection()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp)),
            color = ObsidianCard
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1E243D)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VpnKey,
                                contentDescription = stringResource(R.string.cd_vpn_key),
                                tint = TacticalCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.onboarding_title),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = stringResource(R.string.onboarding_subtitle),
                                fontSize = 11.sp,
                                color = TextMuted
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = TextMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Connection status & offline retry card (A4.2)
                ConnectionStatusBanner(
                    state = connectionState,
                    onRetry = {
                        refreshDetection()
                        coroutineScope.launch { ConnectionResolver.resolveFromContext(context) }
                    }
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Checklist Item 1: Tailscale installed
                ChecklistStepCard(
                    title = stringResource(R.string.step_installed_title),
                    description = stringResource(R.string.step_installed_desc),
                    isComplete = isInstalled,
                    actionButton = {
                        Button(
                            onClick = {
                                if (isInstalled) {
                                    TailnetClientDetector.openTailscaleApp(context)
                                } else {
                                    TailnetClientDetector.openPlayStore(context)
                                }
                            },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isInstalled) Color(0xFF2A2E44) else TacticalCyan
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (isInstalled) stringResource(R.string.btn_open_tailscale) else stringResource(R.string.btn_install_tailscale),
                                color = if (isInstalled) TextPrimary else Color.Black,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Checklist Item 2: Signed in and connected
                ChecklistStepCard(
                    title = stringResource(R.string.step_connected_title),
                    description = stringResource(R.string.step_connected_desc),
                    isComplete = isConnected,
                    actionButton = {
                        if (!isConnected) {
                            Button(
                                onClick = { TailnetClientDetector.openTailscaleApp(context) },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = TacticalCyan),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.btn_open_tailscale),
                                    color = Color.Black,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Checklist Item 3: Host address saved
                val isHostSaved = hostInput.isNotBlank()
                ChecklistStepCard(
                    title = stringResource(R.string.step_host_saved_title),
                    description = stringResource(R.string.step_host_saved_desc),
                    isComplete = isHostSaved,
                    actionButton = null
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Host Input & Actions Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF141724))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                        .padding(14.dp)
                ) {
                    Text(
                        text = stringResource(R.string.label_host_address),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    OutlinedTextField(
                        value = hostInput,
                        onValueChange = { hostInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(stringResource(R.string.hint_host_address), color = TextMuted, fontSize = 12.sp)
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TacticalCyan,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clip = cm?.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
                                if (!clip.isNullOrBlank()) {
                                    val cleaned = clip.removePrefix("http://").removePrefix("https://").substringBefore(":")
                                    hostInput = cleaned
                                    onToast(context.getString(R.string.toast_pasted))
                                } else {
                                    onToast(context.getString(R.string.toast_clipboard_empty))
                                }
                            },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentPaste,
                                contentDescription = stringResource(R.string.cd_paste_icon),
                                modifier = Modifier.size(16.dp),
                                tint = TextPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.btn_paste_clipboard),
                                fontSize = 11.sp,
                                color = TextPrimary
                            )
                        }

                        Button(
                            onClick = {
                                coroutineScope.launch {
                                    ConnectionResolver.saveTailscaleHostDataStore(context, hostInput)
                                    onToast(context.getString(R.string.toast_host_saved))
                                    ConnectionResolver.resolveFromContext(context)
                                }
                            },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = TacticalCyan),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.btn_save_host),
                                color = Color.Black,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262A3D)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.btn_close),
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectionStatusBanner(
    state: ConnectionState,
    onRetry: () -> Unit
) {
    when (state) {
        is ConnectionState.Resolving -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF141724))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = TacticalCyan
                )
                Text(
                    text = stringResource(R.string.conn_status_resolving),
                    fontSize = 11.sp,
                    color = TextSecondary,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        is ConnectionState.Connected -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0F2027))
                    .border(1.dp, Color(0xFF1B4D3E), RoundedCornerShape(10.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = stringResource(R.string.first_run_connected_icon_desc),
                    tint = Color(0xFF00E676),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.conn_status_connected, state.url),
                    fontSize = 11.sp,
                    color = Color(0xFF00E676),
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        is ConnectionState.Offline -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF3D1F00))
                    .border(1.dp, Color(0xFFFF7B72), RoundedCornerShape(10.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.WifiOff,
                        contentDescription = stringResource(R.string.first_run_offline_icon_desc),
                        tint = Color(0xFFFF7B72),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.conn_status_offline),
                        fontSize = 11.sp,
                        color = Color(0xFFFF7B72),
                        fontFamily = FontFamily.Monospace
                    )
                }
                OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFF7B72)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF7B72))
                ) {
                    Text(
                        text = stringResource(R.string.btn_retry_connection),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ChecklistStepCard(
    title: String,
    description: String,
    isComplete: Boolean,
    actionButton: (@Composable () -> Unit)?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF141724))
            .border(1.dp, if (isComplete) Color(0xFF1B4D3E) else BorderSubtle, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (isComplete) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = if (isComplete) stringResource(R.string.cd_step_complete) else stringResource(R.string.cd_step_pending),
                tint = if (isComplete) Color(0xFF00E676) else Color.Gray,
                modifier = Modifier.size(22.dp)
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = description,
                    fontSize = 11.sp,
                    color = TextMuted,
                    lineHeight = 15.sp
                )
            }
        }

        if (actionButton != null) {
            actionButton()
        }
    }
}
