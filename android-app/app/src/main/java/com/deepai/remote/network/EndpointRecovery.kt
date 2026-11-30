package com.deepai.remote.network

import com.deepai.remote.data.NetworkPolicy
import com.deepai.remote.data.PairingPayload
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches the optional private-Gist recovery document. It carries only
 * endpoint URLs, never the bridge token; the encrypted local token is kept.
 */
object EndpointRecovery {
    private const val MAX_DOCUMENT_BYTES = 131_072L

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    suspend fun recover(pairing: PairingPayload): PairingPayload? = withContext(Dispatchers.IO) {
        val gistUrl = pairing.gistRawUrl
            ?.trim()
            ?.takeIf { NetworkPolicy.isGistUrl(it) }
            ?: return@withContext null
        val document = runCatching { fetchDocument(gistUrl) }.getOrNull()
            ?: return@withContext null
        merge(pairing, document)
    }

    private fun fetchDocument(url: String): RecoveryDocument? {
        val requestUrl = url.toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("_bridge_ts", System.currentTimeMillis().toString())
            ?.build()
            ?: return null
        val request = Request.Builder()
            .url(requestUrl)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            val length = body.contentLength()
            if (length > MAX_DOCUMENT_BYTES) return null
            val text = body.string()
            if (text.length.toLong() > MAX_DOCUMENT_BYTES) return null
            return json.decodeFromString<RecoveryDocument>(text)
        }
    }

    private fun merge(original: PairingPayload, document: RecoveryDocument): PairingPayload? {
        if (document.protocol < 2 || document.protocol > 3) return null
        fun clean(value: String?): String? = value
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { PairingPayload.normalizeBaseUrl(it) }

        val local = clean(document.localUrl)
        val tailscale = clean(document.tailscaleUrl)
        val public = clean(document.publicUrl)
        if (local == null && tailscale == null && public == null) return null

        val recovered = original.copy(
            localUrl = local ?: original.localUrl,
            tailscaleUrl = tailscale ?: original.tailscaleUrl,
            publicUrl = public ?: original.publicUrl,
        ).normalized() ?: return null
        return recovered.takeIf { it != original }
    }

    @Serializable
    private data class RecoveryDocument(
        val protocol: Int = 3,
        val localUrl: String? = null,
        val tailscaleUrl: String? = null,
        val publicUrl: String? = null,
    )
}