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
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pocketnode.client.R
import com.pocketnode.client.data.ConnectionResolver
import com.pocketnode.client.data.TailnetClientDetector
import com.pocketnode.client.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun ConnectFromAnywhereModal(
    onDismiss: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var isInstalled by remember { mutableStateOf(TailnetClientDetector.isInstalled(context)) }
    var isConnected by remember { mutableStateOf(TailnetClientDetector.isConnected(context)) }
    var hostInput by remember { mutableStateOf(ConnectionResolver.getSavedTailscaleHost(context)) }

    // Periodically refresh detection while modal is open
    LaunchedEffect(Unit) {
        isInstalled = TailnetClientDetector.isInstalled(context)
        isConnected = TailnetClientDetector.isConnected(context)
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
                                contentDescription = null,
                                tint = TacticalCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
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

                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.btn_close),
                            tint = TextMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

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
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isInstalled) Color(0xFF2A2E44) else TacticalCyan
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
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
                                colors = ButtonDefaults.buttonColors(containerColor = TacticalCyan),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Paste from clipboard button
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
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentPaste,
                                contentDescription = null,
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

                        // Save button (saves in DataStore)
                        Button(
                            onClick = {
                                coroutineScope.launch {
                                    ConnectionResolver.saveTailscaleHostDataStore(context, hostInput)
                                    onToast(context.getString(R.string.toast_host_saved))
                                    ConnectionResolver.resolveFromContext(context)
                                }
                            },
                            modifier = Modifier.weight(1f),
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

                Spacer(modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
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
private fun ChecklistStepCard(
    title: String,
    description: String,
    isComplete: Boolean,
    actionButton: (@Composable () -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF141724))
            .border(1.dp, if (isComplete) Color(0xFF1B4D3E) else BorderSubtle, RoundedCornerShape(10.dp))
            .padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (isComplete) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (isComplete) Color(0xFF00E676) else Color.Gray,
                modifier = Modifier.size(22.dp)
            )

            Column {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = description,
                    fontSize = 10.sp,
                    color = TextMuted,
                    lineHeight = 13.sp
                )
            }
        }

        if (actionButton != null) {
            Spacer(modifier = Modifier.width(8.dp))
            actionButton()
        }
    }
}
