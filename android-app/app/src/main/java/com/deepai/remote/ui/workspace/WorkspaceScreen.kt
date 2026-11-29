package com.deepai.remote.ui.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.deepai.remote.data.model.Chat
import com.deepai.remote.network.ConnectionState
import com.deepai.remote.network.PendingCommand
import com.deepai.remote.network.RemoteState
import com.deepai.remote.ui.components.AgentBar
import com.deepai.remote.ui.components.ChatDrawer
import com.deepai.remote.ui.components.ComposerBar
import com.deepai.remote.ui.components.ConnectionBadge
import com.deepai.remote.ui.components.ControlBar
import com.deepai.remote.ui.components.MessageFeed
import com.deepai.remote.ui.components.OperationsPanel
import com.deepai.remote.ui.components.ScreenViewerDialog
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceScreen(
    state: RemoteState,
    snackbarHostState: SnackbarHostState,
    onRetry: () -> Unit,
    onRefresh: suspend () -> Result<Unit>,
    onSwitchChat: suspend (Chat) -> Result<Unit>,
    onSend: suspend (String) -> Result<Unit>,
    onAction: suspend (String) -> Result<Unit>,
    onLoadControls: suspend () -> Result<Unit>,
    onSetModel: suspend (String) -> Result<Unit>,
    onSetMode: suspend (String) -> Result<Unit>,
    onNewChat: suspend () -> Result<Unit>,
    onScreen: suspend () -> Result<com.deepai.remote.data.model.ScreenFrame>,
    onTapScreen: suspend (Float, Float) -> Result<Unit>,
    onUnpair: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var showUnpairDialog by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var showScreen by remember { mutableStateOf(false) }

    fun reportFailure(result: Result<Unit>) {
        val message = result.exceptionOrNull()?.message ?: return
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChatDrawer(
                state = state,
                onClose = { scope.launch { drawerState.close() } },
                onChatSelected = { chat ->
                    scope.launch {
                        drawerState.close()
                        reportFailure(onSwitchChat(chat))
                    }
                },
                onRefresh = {
                    scope.launch { reportFailure(onRefresh()) }
                },
                onChangePairing = { showUnpairDialog = true },
            )
        },
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(
                                imageVector = Icons.Outlined.Menu,
                                contentDescription = "Open projects and chats",
                            )
                        }
                    },
                    title = {
                        Column(modifier = Modifier.padding(vertical = 3.dp)) {
                            Text(
                                text = state.activeChat?.title
                                    ?.takeIf { it.isNotBlank() }
                                    ?: "DeepAI Code",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.size(3.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                ConnectionBadge(
                                    connection = state.connection,
                                    compact = true,
                                )
                                Text(
                                    text = state.modelName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 84.dp),
                                )
                                state.contextPercent?.let { percent ->
                                    Text(
                                        text = "${percent.roundToInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (percent >= 85) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        if (state.pendingCommand == PendingCommand.REFRESH) {
                            Box(
                                modifier = Modifier.size(48.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                )
                            }
                        } else {
                            IconButton(
                                onClick = { scope.launch { reportFailure(onRefresh()) } },
                                enabled = state.isConnected,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Refresh",
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { showOverflow = true }) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = "More options",
                                )
                            }
                            DropdownMenu(
                                expanded = showOverflow,
                                onDismissRequest = { showOverflow = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Change pairing") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.LinkOff, contentDescription = null)
                                    },
                                    onClick = {
                                        showOverflow = false
                                        showUnpairDialog = true
                                    },
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding(),
                ) {
                    AgentBar(
                        state = state,
                        onAction = { action ->
                            scope.launch { reportFailure(onAction(action)) }
                        },
                    )
                    ControlBar(
                        state = state,
                        onLoadControls = onLoadControls,
                        onSetModel = onSetModel,
                        onSetMode = onSetMode,
                        onNewChat = onNewChat,
                        onLiveScreen = { showScreen = true },
                        onError = { message -> scope.launch { snackbarHostState.showSnackbar(message) } },
                    )
                    ComposerBar(
                        enabled = state.canSend,
                        hint = composerHint(state),
                        pending = state.pendingCommand != null,
                        onSend = onSend,
                    )
                }
            },
            containerColor = MaterialTheme.colorScheme.background,
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                ConnectionBanner(state = state, onRetry = onRetry)
                OperationsPanel(operations = state.operations)
                MessageFeed(
                    messages = state.messages,
                    activeChat = state.activeChat,
                    modifier = Modifier.weight(1f),
                    historyTotal = state.history.total,
                )
            }
        }
    }

    if (showUnpairDialog) {
        AlertDialog(
            onDismissRequest = { showUnpairDialog = false },
            icon = { Icon(Icons.Outlined.LinkOff, contentDescription = null) },
            title = { Text("Change pairing?") },
            text = {
                Text(
                    "This removes the saved bridge URLs and the encrypted token from this " +
                        "phone. You will need the QR code to pair again.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnpairDialog = false
                        onUnpair()
                    },
                ) {
                    Text("Re-pair")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnpairDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showScreen) {
        ScreenViewerDialog(
            onScreen = onScreen,
            onTap = onTapScreen,
            onDismiss = { showScreen = false },
        )
    }
}

@Composable
private fun ConnectionBanner(
    state: RemoteState,
    onRetry: () -> Unit,
) {
    when (val connection = state.connection) {
        is ConnectionState.Connecting -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = connection.stage,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        is ConnectionState.Offline -> BannerSurface(
            container = MaterialTheme.colorScheme.errorContainer,
            content = MaterialTheme.colorScheme.onErrorContainer,
            icon = Icons.Outlined.CloudOff,
            title = "Offline",
            message = connection.reason,
            action = "Retry",
            onAction = onRetry,
        )

        is ConnectionState.Connected -> {
            if (!state.appConnected) {
                BannerSurface(
                    container = MaterialTheme.colorScheme.tertiaryContainer,
                    content = MaterialTheme.colorScheme.onTertiaryContainer,
                    icon = Icons.Outlined.Computer,
                    title = "Desktop app not connected",
                    message = state.appError
                        ?: "Open DeepAI Code on your desktop and keep the bridge running.",
                    action = "Check",
                    onAction = onRetry,
                )
            }
        }

        ConnectionState.Disconnected -> Unit
    }
}

@Composable
private fun BannerSurface(
    container: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color,
    icon: ImageVector,
    title: String,
    message: String,
    action: String,
    onAction: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = container,
        contentColor = content,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                onClick = onAction,
                colors = ButtonDefaults.textButtonColors(contentColor = content),
            ) {
                Text(action)
            }
        }
    }
}

private fun composerHint(state: RemoteState): String = when {
    state.connection is ConnectionState.Offline ->
        "Offline. Reconnect to send a command."

    state.connection is ConnectionState.Connecting ->
        "Connecting to the desktop bridge…"

    !state.appConnected ->
        "Open DeepAI Code on the desktop to send commands."

    !state.composer.found ->
        "The desktop composer is not available."

    state.composer.disabled ->
        "The desktop composer is busy."

    state.isAwaitingApproval ->
        "Answer the approval request, or send a follow-up."

    else -> "Message the agent…"
}
