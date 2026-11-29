package com.deepai.remote.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.deepai.remote.data.PairingPayload
import com.deepai.remote.data.PairingStore
import com.deepai.remote.data.model.Chat
import com.deepai.remote.network.RemoteRepository
import com.deepai.remote.network.RemoteState
import com.deepai.remote.network.UiEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AppUiState(
    val pairingLoaded: Boolean = false,
    val pairing: PairingPayload? = null,
    val remote: RemoteState = RemoteState(),
    val pairingError: String? = null,
)

/**
 * App-level state holder. Pairing is observed from DataStore; the repository
 * is started and stopped as the saved pairing appears or is cleared.
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val store = PairingStore(application.applicationContext)
    private val repository = RemoteRepository(context = application.applicationContext)

    private val pairing = MutableStateFlow<PairingPayload?>(null)
    private val pairingLoaded = MutableStateFlow(false)
    private val pairingError = MutableStateFlow<String?>(null)

    val uiState: StateFlow<AppUiState> = combine(
        pairingLoaded,
        pairing,
        repository.state,
        pairingError,
    ) { loaded, savedPairing, remote, saveError ->
        AppUiState(
            pairingLoaded = loaded,
            pairing = savedPairing,
            remote = remote,
            pairingError = saveError,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppUiState(),
    )

    init {
        repository.onPairingRefreshed = { refreshed ->
            viewModelScope.launch {
                runCatching { store.save(refreshed) }
            }
        }
        viewModelScope.launch {
            store.pairing.collect { saved ->
                val previous = pairing.value
                pairing.value = saved
                pairingLoaded.value = true
                if (saved == null) {
                    repository.stop()
                } else if (saved != previous) {
                    repository.start(saved)
                }
            }
        }
    }

    /** Returns null on success, or a human-readable error. */
    suspend fun savePairing(payload: PairingPayload): String? {
        val normalized = payload.normalized()
            ?: return "Enter a valid local URL, an optional public URL, and the pairing token."
        return try {
            store.save(normalized)
            pairingError.value = null
            null
        } catch (error: Exception) {
            val message = error.message ?: "Could not save the pairing details."
            pairingError.value = message
            message
        }
    }

    fun unpair() {
        viewModelScope.launch {
            repository.stop()
            runCatching { store.clear() }
        }
    }

    fun retryConnection() = repository.retryNow()

    suspend fun refresh() = repository.refresh()

    suspend fun switchChat(chat: Chat) = repository.switchChat(chat)

    suspend fun sendMessage(text: String) = repository.sendMessage(text)

    suspend fun performAction(action: String) = repository.performAction(action)

    suspend fun loadControls() = repository.loadControls()

    suspend fun setModel(model: String) = repository.setModel(model)

    suspend fun setMode(mode: String) = repository.setMode(mode)

    suspend fun newChat() = repository.newChat()

    suspend fun screen() = repository.screen()

    suspend fun tapScreen(x: Float, y: Float) = repository.tapScreen(x, y)

    val uiEvents: kotlinx.coroutines.flow.SharedFlow<UiEvent> = repository.events

    override fun onCleared() {
        repository.close()
        super.onCleared()
    }
}
