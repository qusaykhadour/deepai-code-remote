package com.deepai.remote.data

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The JSON object printed below the pairing QR code by desktop-bridge.
 *
 * Example:
 * {
 *   "localUrl": "http://192.0.2.10:8080",
 *   "publicUrl": "https://random-words.trycloudflare.com",
 *   "token": "43-character-base64url-token"
 * }
 */
@Serializable
data class PairingPayload(
    val localUrl: String = "",
    val publicUrl: String? = null,
    val token: String = "",
) {
    /**
     * Returns a trimmed, validated copy. Returns null when any required field
     * is missing or malformed. A public URL is optional because the bridge can
     * be started with --no-tunnel, or the tunnel may not be ready yet.
     */
    fun normalized(): PairingPayload? {
        val cleanLocal = normalizeBaseUrl(localUrl) ?: return null
        val cleanPublic = publicUrl
            ?.takeIf { it.isNotBlank() }
            ?.let { normalizeBaseUrl(it) ?: return null }
        val cleanToken = token.trim()
        if (cleanToken.length < MIN_TOKEN_LENGTH) return null
        return copy(
            localUrl = cleanLocal,
            publicUrl = cleanPublic,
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
        fun normalizeBaseUrl(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val withScheme = if ("://" in trimmed) {
                trimmed
            } else {
                val authority = trimmed.substringBefore('/')
                val host = if (authority.startsWith("[")) {
                    authority.substringBefore(']') + "]"
                } else {
                    authority.substringBefore(':')
                }
                val lowerHost = host.lowercase()
                val localLooking = host.startsWith("[") ||
                    lowerHost == "localhost" ||
                    host.firstOrNull()?.isDigit() == true ||
                    lowerHost.endsWith(".local")
                (if (localLooking) "http://" else "https://") + trimmed
            }
            val url = withScheme.toHttpUrlOrNull() ?: return null
            if (url.scheme != "http" && url.scheme != "https") return null
            if (url.host.isBlank()) return null
            return url.newBuilder()
                .query(null)
                .fragment(null)
                .build()
                .toString()
                .trimEnd('/')
        }
    }
}
