package com.deepai.remote.data

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/**
 * The JSON object printed below the pairing QR code by desktop-bridge.
 *
 * Example:
 * {
 *   "localUrl": "http://bridge.local:8080",
 *   "tailscaleUrl": "http://<tailscale-ip>:8080",
 *   "publicUrl": "https://random-words.trycloudflare.com",
 *   "gistRawUrl": "https://gist.githubusercontent.com/.../raw/pairing.json",
 *   "token": "43-character-base64url-token"
 * }
 */
@Serializable
data class PairingPayload(
    val protocol: Int = 2,
    val localUrl: String = "",
    val tailscaleUrl: String? = null,
    val publicUrl: String? = null,
    val gistRawUrl: String? = null,
    val token: String = "",
) {
    /**
     * Returns a trimmed, validated copy. Returns null when any required field
     * is missing or malformed. A public URL is optional because the bridge can
     * be started with --no-tunnel, or the tunnel may not be ready yet.
     */
    fun normalized(): PairingPayload? {
        if (protocol < 2) return null
        val cleanLocal = normalizeBaseUrl(localUrl) ?: return null
        val cleanTailscale = tailscaleUrl
            ?.takeIf { it.isNotBlank() }
            ?.let { normalizeBaseUrl(it) ?: return null }
        val cleanPublic = publicUrl
            ?.takeIf { it.isNotBlank() }
            ?.let { normalizeBaseUrl(it) ?: return null }
        val cleanGist = gistRawUrl
            ?.takeIf { it.isNotBlank() }
            ?.takeIf { NetworkPolicy.isGistUrl(it) }
        val cleanToken = token.trim()
        if (cleanToken.length < MIN_TOKEN_LENGTH) return null
        return copy(
            localUrl = cleanLocal,
            tailscaleUrl = cleanTailscale,
            publicUrl = cleanPublic,
            gistRawUrl = cleanGist,
            token = cleanToken,
        )
    }

    companion object {
        /** desktop-bridge rejects tokens shorter than this. */
        const val MIN_TOKEN_LENGTH = 16

        @OptIn(ExperimentalSerializationApi::class)
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
        }

        /** Parses a QR payload, including a payload pasted by hand. */
        fun parse(raw: String): PairingPayload? {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("{")) return null
            return runCatching {
                json.decodeFromString<PairingPayload>(trimmed).normalized()
            }.getOrNull()
        }

        /**
         * Accepts full URLs and bare hosts. Bare hosts that look like IPv4
         * addresses, localhost or .local names default to http; other hosts
         * default to https. Query strings and fragments are removed so a token
         * pasted into a URL can never be stored twice.
         */
        fun normalizeBaseUrl(raw: String): String? = NetworkPolicy.normalizeBaseUrl(raw)
    }
}
