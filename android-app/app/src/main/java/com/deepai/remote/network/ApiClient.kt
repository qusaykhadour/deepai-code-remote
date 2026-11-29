package com.deepai.remote.network

import com.deepai.remote.data.NetworkPolicy
import com.deepai.remote.data.model.ActionBody
import com.deepai.remote.data.model.ApiEnvelope
import com.deepai.remote.data.model.ApiError
import com.deepai.remote.data.model.ChatsData
import com.deepai.remote.data.model.CommandData
import com.deepai.remote.data.model.ControlsData
import com.deepai.remote.data.model.GistPairing
import com.deepai.remote.data.model.MessagesData
import com.deepai.remote.data.model.ScreenFrame
import com.deepai.remote.data.model.SendBody
import com.deepai.remote.data.model.SetModeBody
import com.deepai.remote.data.model.SetModelBody
import com.deepai.remote.data.model.ScreenTapBody
import com.deepai.remote.data.model.StatusPayload
import com.deepai.remote.data.model.SwitchChatBody
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class ApiException(
    val code: String,
    message: String,
    val httpStatus: Int,
) : IOException(message)

sealed interface ProbeResult {
    data class Success(val status: StatusPayload, val latencyMs: Long) : ProbeResult
    data class Unauthorized(val message: String) : ProbeResult
    data class Unreachable(val message: String) : ProbeResult
}

/**
 * Thin, authenticated client for the desktop-bridge REST API.
 *
 * Every call uses the same { ok, data, error } envelope. Commands are sent over
 * HTTP (not WebSocket) so retries and errors stay easy to reason about; the
 * WebSocket is used for server-pushed snapshots.
 */
class ApiClient {
    private val json: Json = NetworkJson.instance

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor { chain ->
            if (!NetworkPolicy.allows(chain.request().url)) {
                throw IOException("Refusing cleartext traffic to a public host.")
            }
            chain.proceed(chain.request())
        }
        .build()

    private val historyClient: OkHttpClient = client.newBuilder()
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(100, TimeUnit.SECONDS)
        .build()

    private val gistClient: OkHttpClient = client.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    /**
     * Tries GET /api/status with a short timeout. The local URL gets two
     * seconds so the app can fall back to the cloud tunnel quickly.
     */
    suspend fun probe(baseUrl: String, token: String, timeoutMs: Long): ProbeResult {
        val startedAt = System.nanoTime()
        val request = request("$baseUrl/api/status", token).get().build()
        val probeClient = client.newBuilder()
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()
        return try {
            val (httpStatus, body) = execute(probeClient, request)
            val envelope = decodeEnvelope<StatusPayload>(body)
            val error = envelope.error
            when {
                httpStatus == 401 || error?.code == "UNAUTHORIZED" ->
                    ProbeResult.Unauthorized(error?.message ?: "The pairing token was rejected.")

                !envelope.ok || envelope.data == null ->
                    ProbeResult.Unreachable(error?.message ?: "The bridge returned HTTP $httpStatus.")

                else -> {
                    val elapsed = (System.nanoTime() - startedAt) / 1_000_000
                    ProbeResult.Success(envelope.data, elapsed.coerceAtLeast(0))
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            ProbeResult.Unreachable(error.friendlyNetworkMessage())
        }
    }

    suspend fun status(baseUrl: String, token: String): StatusPayload =
        callForData(request("$baseUrl/api/status", token).get().build())

    suspend fun chats(baseUrl: String, token: String): ChatsData =
        callForData(request("$baseUrl/api/chats", token).get().build())

    suspend fun messages(
        baseUrl: String,
        token: String,
        limit: Int = 40,
        full: Boolean = false,
    ): MessagesData {
        val safeLimit = limit.coerceIn(1, 4000)
        val query = if (full) "?full=1&limit=$safeLimit" else "?limit=$safeLimit"
        return callForData(
            request("$baseUrl/api/messages$query", token).get().build(),
            if (full) historyClient else client,
        )
    }

    suspend fun controls(baseUrl: String, token: String): ControlsData =
        callForData(request("$baseUrl/api/controls", token).get().build())

    suspend fun setModel(baseUrl: String, token: String, model: String): CommandData {
        val body = json.encodeToString(SetModelBody.serializer(), SetModelBody(model))
        return callForData(post("$baseUrl/api/set-model", token, body))
    }

    suspend fun setMode(baseUrl: String, token: String, mode: String): CommandData {
        val body = json.encodeToString(SetModeBody.serializer(), SetModeBody(mode))
        return callForData(post("$baseUrl/api/set-mode", token, body))
    }

    suspend fun newChat(baseUrl: String, token: String): CommandData =
        callForData(post("$baseUrl/api/new-chat", token, "{}"))

    suspend fun screen(baseUrl: String, token: String): ScreenFrame =
        callForData(
            request("$baseUrl/api/screen", token).get().build(),
            client.newBuilder().callTimeout(25, TimeUnit.SECONDS).build(),
        )

    suspend fun screenTap(baseUrl: String, token: String, x: Float, y: Float): CommandData {
        val body = json.encodeToString(ScreenTapBody.serializer(), ScreenTapBody(x, y))
        return callForData(post("$baseUrl/api/screen-tap", token, body))
    }

    /**
     * Reads the optional public Gist mirror. It deliberately carries no token;
     * the pairing secret stays only in the encrypted local store.
     */
    suspend fun gistPairing(rawUrl: String): GistPairing? {
        if (!NetworkPolicy.isGistUrl(rawUrl)) return null
        val (status, body) = execute(gistClient, Request.Builder().url(rawUrl).get().build())
        if (status !in 200..299) return null
        return runCatching { json.decodeFromString<GistPairing>(body) }.getOrNull()
    }

    suspend fun switchChat(baseUrl: String, token: String, key: String): CommandData {
        val body = json.encodeToString(SwitchChatBody.serializer(), SwitchChatBody(key))
        return callForData(post("$baseUrl/api/switch-chat", token, body))
    }

    suspend fun send(baseUrl: String, token: String, message: String): CommandData {
        val body = json.encodeToString(SendBody.serializer(), SendBody(message))
        return callForData(post("$baseUrl/api/send", token, body))
    }

    suspend fun action(baseUrl: String, token: String, action: String): CommandData {
        val body = json.encodeToString(ActionBody.serializer(), ActionBody(action))
        return callForData(post("$baseUrl/api/action", token, body))
    }

    suspend fun refresh(baseUrl: String, token: String): StatusPayload =
        callForData(post("$baseUrl/api/refresh", token, "{}"))

    private fun post(url: String, token: String, body: String): Request =
        request(url, token)
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()

    private fun request(url: String, token: String): Request.Builder =
        Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")

    private suspend inline fun <reified T : Any> callForData(
        request: Request,
        httpClient: OkHttpClient = client,
    ): T {
        val (httpStatus, body) = execute(httpClient, request)
        val envelope = try {
            json.decodeFromString<ApiEnvelope<T>>(body)
        } catch (error: Exception) {
            throw ApiException(
                code = "BAD_RESPONSE",
                message = "The bridge returned an unexpected response (HTTP $httpStatus).",
                httpStatus = httpStatus,
            )
        }
        val data = envelope.data
        if (httpStatus in 200..299 && envelope.ok && data != null) return data
        val apiError = envelope.error
        throw ApiException(
            code = apiError?.code?.takeIf { it.isNotBlank() } ?: "HTTP_$httpStatus",
            message = apiError?.message?.takeIf { it.isNotBlank() }
                ?: "The bridge rejected the request (HTTP $httpStatus).",
            httpStatus = httpStatus,
        )
    }

    private suspend fun execute(
        httpClient: OkHttpClient,
        request: Request,
    ): Pair<Int, String> = suspendCancellableCoroutine { continuation ->
        val call = httpClient.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    val body = it.body?.string().orEmpty()
                    if (continuation.isActive) continuation.resume(it.code to body)
                }
            }
        })
    }

    private inline fun <reified T : Any> decodeEnvelope(body: String): ApiEnvelope<T> =
        runCatching { json.decodeFromString<ApiEnvelope<T>>(body) }
            .getOrElse {
                ApiEnvelope(
                    ok = false,
                    error = ApiError("BAD_RESPONSE", "The bridge returned an unexpected response."),
                )
            }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

private fun Throwable.friendlyNetworkMessage(): String = when (this) {
    is SocketTimeoutException -> "Timed out while contacting the bridge."
    is UnknownHostException -> "The bridge address could not be resolved."
    is ConnectException -> "The bridge refused the connection."
    is SSLException -> "The secure connection to the bridge failed."
    else -> message?.takeIf { it.isNotBlank() } ?: "The bridge is unreachable."
}
