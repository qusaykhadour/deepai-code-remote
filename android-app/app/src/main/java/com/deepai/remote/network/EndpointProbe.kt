package com.deepai.remote.network

import com.deepai.remote.data.BridgeEndpoint
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Probes the bridge health route before the WebView commits to a route. */
object EndpointProbe {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .callTimeout(4, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    suspend fun choose(
        endpoints: List<BridgeEndpoint>,
        avoidUrl: String? = null,
    ): BridgeEndpoint? = coroutineScope {
        if (endpoints.isEmpty()) return@coroutineScope null
        val results = endpoints.map { endpoint ->
            async(Dispatchers.IO) { endpoint to probe(endpoint.url) }
        }.awaitAll()
        val healthy = results.filter { it.second }.map { it.first }
        healthy.firstOrNull { it.url != avoidUrl } ?: healthy.firstOrNull()
    }

    private suspend fun probe(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/__bridge/health")
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use false
                val body = response.body?.string().orEmpty()
                body.contains("\"service\"") && body.contains("deepai-code-remote")
            }
        }.getOrDefault(false)
    }
}