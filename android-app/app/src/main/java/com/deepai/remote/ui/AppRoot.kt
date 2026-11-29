package com.deepai.remote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deepai.remote.network.UiEvent
import com.deepai.remote.ui.pairing.PairingScreen
import com.deepai.remote.ui.workspace.WorkspaceScreen

@Composable
fun AppRoot(viewModel: AppViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val savedPairing = state.pairing
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(savedPairing, viewModel) {
        if (savedPairing == null) return@LaunchedEffect
        viewModel.uiEvents.collect { event ->
            snackbarHostState.showSnackbar(
                when (event) {
                    is UiEvent.Error -> event.message
                    is UiEvent.Info -> event.message
                },
            )
        }
    }

    when {
        !state.pairingLoaded -> LoadingScreen()
        savedPairing == null -> PairingScreen(
            savedError = state.pairingError,
            onSave = viewModel::savePairing,
        )
        else -> WorkspaceScreen(
            state = state.remote,
            snackbarHostState = snackbarHostState,
            onRetry = viewModel::retryConnection,
            onRefresh = viewModel::refresh,
            onSwitchChat = viewModel::switchChat,
            onSend = viewModel::sendMessage,
            onAction = viewModel::performAction,
            onLoadControls = viewModel::loadControls,
            onSetModel = viewModel::setModel,
            onSetMode = viewModel::setMode,
            onNewChat = viewModel::newChat,
            onScreen = viewModel::screen,
            onTapScreen = viewModel::tapScreen,
            onUnpair = viewModel::unpair,
        )
    }
}

@Composable
private fun LoadingScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Terminal,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "DeepAI Code Remote",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            CircularProgressIndicator(modifier = Modifier.padding(top = 8.dp))
        }
    }
}
