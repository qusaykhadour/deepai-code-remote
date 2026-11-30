package com.deepai.remote.data

import android.net.Uri
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/**
 * The unified pairing document produced by desktop-bridge v2.2.1.
 *
 * New QR codes contain the bridge token and up to three routes to the same
 * authenticated workspace. The parser also accepts a deep link and keeps the
 * optional Gist recovery URL so pairings saved by older versions remain readable.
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
    fun normalized(): PairingPayload? {
        if (protocol < 2) return null

        val cleanLocal = localUrl.trim().takeIf { it.isNotEmpty() }
            ?.let { normalizeBaseUrl(it) ?: return null }
        val cleanTailscale = tailscaleUrl
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { normalizeBaseUrl(it) ?: return null }
        val cleanPublic = publicUrl
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { normalizeBaseUrl(it) ?: return null }
        val cleanGist = gistRawUrl
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.takeIf { NetworkPolicy.isGistUrl(it) }
        val cleanToken = token.trim()
        if (cleanToken.length < MIN_TOKEN_LENGTH) return null

        if (cleanLocal == null && cleanTailscale == null && cleanPublic == null) {
            return null
        }
        return copy(
            protocol = 3,
            localUrl = cleanLocal.orEmpty(),
            tailscaleUrl = cleanTailscale,
            publicUrl = cleanPublic,
            gistRawUrl = cleanGist,
            token = cleanToken,
        )
    }

    companion object {
        const val MIN_TOKEN_LENGTH = 16

        @OptIn(ExperimentalSerializationApi::class)
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
        }

        /** Parses a QR JSON document, a deep link, or a bridge URL with fields. */
        fun parse(raw: String): PairingPayload? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.startsWith("{")) {
                return runCatching {
                    json.decodeFromString<PairingPayload>(trimmed).normalized()
                }.getOrNull()
            }
            return parseLink(trimmed)?.normalized()
        }

        private fun parseLink(raw: String): PairingPayload? {
            val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase() ?: return null

            if (scheme == "deepai-remote" || scheme == "deepai-code") {
                val fragmentParams = uri.fragment
                    ?.let { runCatching { Uri.parse("?$it") }.getOrNull() }
                fun param(vararg names: String): String? = names.firstNotNullOfOrNull { name ->
                    uri.getQueryParameter(name)?.takeIf { it.isNotBlank() }
                        ?: fragmentParams?.getQueryParameter(name)?.takeIf { it.isNotBlank() }
                }
                val token = param("token", "pairingToken", "pairing_token", "credential")
                    ?: return null
                return PairingPayload(
                    protocol = 3,
                    localUrl = param("localUrl", "local") ?: "",
                    tailscaleUrl = param("tailscaleUrl", "tailscale"),
                    publicUrl = param("publicUrl", "public"),
                    token = token,
                )
            }

            if (scheme != "http" && scheme != "https") return null
            // The official desktop pairing page is not a remote-bridge link.
            if (uri.path?.startsWith("/pair") == true) return null
            if (uri.path?.endsWith("/__bridge/connect") == true) {
                val fragment = uri.fragment.orEmpty()
                val token = Uri.parse("?$fragment").getQueryParameter("token")
                    ?: fragment.takeIf { it.isNotBlank() }
                    ?: return null
                return PairingPayload(
                    protocol = 3,
                    localUrl = if (scheme == "http") "${uri.scheme}://${uri.authority}" else "",
                    publicUrl = if (scheme == "https") "${uri.scheme}://${uri.authority}" else null,
                    token = token,
                )
            }

            val token = uri.getQueryParameter("token")
                ?.takeIf { it.isNotBlank() }
                ?: return null
            val base = "${uri.scheme}://${uri.authority}"
            val local = uri.getQueryParameter("localUrl") ?: uri.getQueryParameter("local")
            val tail = uri.getQueryParameter("tailscaleUrl") ?: uri.getQueryParameter("tailscale")
            val public = uri.getQueryParameter("publicUrl") ?: uri.getQueryParameter("public")
            return PairingPayload(
                protocol = 3,
                localUrl = local ?: if (scheme == "http") base else "",
                tailscaleUrl = tail,
                publicUrl = public ?: if (scheme == "https") base else null,
                token = token,
            )
        }

        fun normalizeBaseUrl(raw: String): String? = NetworkPolicy.normalizeBaseUrl(raw)
    }
}
