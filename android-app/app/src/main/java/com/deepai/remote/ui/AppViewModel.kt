package com.deepai.remote.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.deepai.remote.data.PairingPayload
import com.deepai.remote.data.PairingStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AppUiState(
    val pairingLoaded: Boolean = false,
    val pairing: PairingPayload? = null,
    val pairingError: String? = null,
)

/**
 * Holds the encrypted pairing document. The actual workspace is the official
 * DeepAI Code web application rendered by the bridge in a WebView.
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val store = PairingStore(application.applicationContext)
    private val pairing = MutableStateFlow<PairingPayload?>(null)
    private val pairingLoaded = MutableStateFlow(false)
    private val pairingError = MutableStateFlow<String?>(null)

    val uiState: StateFlow<AppUiState> = combine(
        pairingLoaded,
        pairing,
        pairingError,
    ) { loaded, savedPairing, error ->
        AppUiState(
            pairingLoaded = loaded,
            pairing = savedPairing,
            pairingError = error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppUiState(),
    )

    init {
        viewModelScope.launch {
            store.pairing
                .catch { error ->
                    pairingError.value = error.message ?: "Could not read the saved pairing."
                    pairingLoaded.value = true
                }
                .collect { saved ->
                    pairing.value = saved
                    pairingLoaded.value = true
                }
        }
    }

    /** Returns null on success, or a human-readable error. */
    suspend fun savePairing(payload: PairingPayload): String? {
        val normalized = payload.normalized()
            ?: return "This pairing document is incomplete or uses an unsafe URL."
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
            runCatching { store.clear() }
                .onFailure { pairingError.value = it.message ?: "Could not remove the pairing." }
        }
    }
}