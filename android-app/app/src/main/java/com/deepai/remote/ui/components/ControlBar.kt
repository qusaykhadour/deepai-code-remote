package com.deepai.remote.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.ScreenshotMonitor
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.deepai.remote.network.PendingCommand
import com.deepai.remote.network.PermissionMode
import com.deepai.remote.network.RemoteState
import kotlinx.coroutines.launch

/**
 * Thumb-reachable controls for the live session: model, permission mode,
 * starting a fresh chat, and the desktop screen viewer.
 */
@Composable
fun ControlBar(
    state: RemoteState,
    onLoadControls: suspend () -> Result<Unit>,
    onSetModel: suspend (String) -> Result<Unit>,
    onSetMode: suspend (String) -> Result<Unit>,
    onNewChat: suspend () -> Result<Unit>,
    onLiveScreen: () -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var showModels by remember { mutableStateOf(false) }
    var showModes by remember { mutableStateOf(false) }
    var showNewChat by remember { mutableStateOf(false) }
    var loadingControls by remember { mutableStateOf(false) }

    val controls = state.controls
    val modelOptions = controls?.model?.options.orEmpty()
    val modeOptions = controls?.mode?.options.orEmpty()
        .ifEmpty { PermissionMode.entries.map { it.wire } }
    val busy = state.pendingCommand != null || !state.isConnected

    fun refreshControls(openModels: Boolean, openModes: Boolean) {
        if (openModels) showModels = true
        if (openModes) showModes = true
        if (loadingControls) return
        if (modelOptions.isNotEmpty() && controls?.mode?.options?.isNotEmpty() == true) return
        scope.launch {
            loadingControls = true
            onLoadControls().onFailure { onError(it.message ?: "Could not load the app controls.") }
            loadingControls = false
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) {
                    androidx.compose.foundation.layout.Box {
                        TextButton(
                            onClick = { refreshControls(openModels = true, openModes = false) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            ControlLabel(
                                icon = { Icon(Icons.Outlined.SmartToy, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                text = state.modelName,
                                loading = loadingControls && showModels,
                            )
                        }
                        DropdownMenu(
                            expanded = showModels,
                            onDismissRequest = { showModels = false },
                        ) {
                            if (loadingControls && modelOptions.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Reading models…") },
                                    onClick = {},
                                    enabled = false,
                                )
                            }
                            if (!loadingControls && modelOptions.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("No model list was exposed") },
                                    onClick = { showModels = false },
                                    enabled = false,
                                )
                            }
                            modelOptions.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option, maxLines = 2) },
                                    onClick = {
                                        showModels = false
                                        scope.launch {
                                            onSetModel(option).onFailure {
                                                onError(it.message ?: "Could not change the model.")
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) {
                    androidx.compose.foundation.layout.Box {
                        TextButton(
                            onClick = { refreshControls(openModels = false, openModes = true) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            ControlLabel(
                                icon = { Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                text = state.permissionMode?.wire ?: "Mode",
                                loading = loadingControls && showModes,
                            )
                        }
                        DropdownMenu(
                            expanded = showModes,
                            onDismissRequest = { showModes = false },
                        ) {
                            modeOptions.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option) },
                                    onClick = {
                                        showModes = false
                                        scope.launch {
                                            onSetMode(option).onFailure {
                                                onError(it.message ?: "Could not change the permission mode.")
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                TextButton(
                    onClick = { showNewChat = true },
                    enabled = !busy && state.pendingCommand != PendingCommand.NEW_CHAT,
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) {
                    ControlLabel(
                        icon = {
                            if (state.pendingCommand == PendingCommand.NEW_CHAT) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Outlined.AddComment, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        },
                        text = "New chat",
                    )
                }

                TextButton(
                    onClick = onLiveScreen,
                    enabled = state.isConnected,
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) {
                    ControlLabel(
                        icon = { Icon(Icons.Outlined.ScreenshotMonitor, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        text = "Live screen",
                    )
                }
            }
        }
    }

    if (showNewChat) {
        AlertDialog(
            onDismissRequest = { showNewChat = false },
            title = { Text("Start a new chat?") },
            text = { Text("The current chat stays saved on the desktop. The app will open the new thread.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showNewChat = false
                        scope.launch {
                            onNewChat().onFailure {
                                onError(it.message ?: "Could not start a new chat.")
                            }
                        }
                    },
                ) { Text("Start") }
            },
            dismissButton = {
                TextButton(onClick = { showNewChat = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ControlLabel(
    icon: @Composable () -> Unit,
    text: String,
    loading: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        } else {
            icon()
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}
