package com.deepai.remote.data

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.pairingDataStore by preferencesDataStore(name = "deepai_pairing")

/**
 * Persists the pairing fields in DataStore. The token is encrypted first by
 * [TokenCipher], so the preferences file never contains the raw secret.
 */
class PairingStore(
    context: Context,
    private val cipher: TokenCipher = TokenCipher(),
) {
    private val appContext = context.applicationContext

    val pairing: Flow<PairingPayload?> = appContext.pairingDataStore.data
        .catch { error ->
            if (error is IOException || error is CorruptionException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { preferences -> readPayload(preferences) }
        .distinctUntilChanged()

    suspend fun save(payload: PairingPayload) {
        val normalized = requireNotNull(payload.normalized()) {
            "The pairing details are not valid."
        }
        appContext.pairingDataStore.edit { preferences ->
            normalized.localUrl.takeIf { it.isNotBlank() }
                ?.let { preferences[LOCAL_URL] = it }
                ?: preferences.remove(LOCAL_URL)
            normalized.tailscaleUrl?.let { preferences[TAILSCALE_URL] = it }
                ?: preferences.remove(TAILSCALE_URL)
            normalized.publicUrl?.let { preferences[PUBLIC_URL] = it }
                ?: preferences.remove(PUBLIC_URL)
            normalized.gistRawUrl?.let { preferences[GIST_RAW_URL] = it }
                ?: preferences.remove(GIST_RAW_URL)
            preferences[TOKEN] = cipher.encrypt(normalized.token)
        }
    }

    suspend fun clear() {
        appContext.pairingDataStore.edit { preferences -> preferences.clear() }
    }

    private fun readPayload(preferences: Preferences): PairingPayload? {
        val localUrl = preferences[LOCAL_URL]?.takeIf { it.isNotBlank() }.orEmpty()
        val tailscaleUrl = preferences[TAILSCALE_URL]?.takeIf { it.isNotBlank() }
        val publicUrl = preferences[PUBLIC_URL]?.takeIf { it.isNotBlank() }
        if (localUrl.isBlank() && tailscaleUrl == null && publicUrl == null) return null
        val storedToken = preferences[TOKEN]?.takeIf { it.isNotBlank() } ?: return null
        val token = cipher.decrypt(storedToken)?.takeIf { it.isNotBlank() } ?: return null
        return PairingPayload(
            protocol = 3,
            localUrl = localUrl,
            tailscaleUrl = tailscaleUrl,
            publicUrl = publicUrl,
            gistRawUrl = preferences[GIST_RAW_URL]?.takeIf { it.isNotBlank() },
            token = token,
        )
    }

    private companion object {
        val LOCAL_URL = stringPreferencesKey("local_url")
        val TAILSCALE_URL = stringPreferencesKey("tailscale_url")
        val PUBLIC_URL = stringPreferencesKey("public_url")
        val GIST_RAW_URL = stringPreferencesKey("gist_raw_url")
        val TOKEN = stringPreferencesKey("token_ciphertext")
    }
}