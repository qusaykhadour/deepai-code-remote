package com.deepai.remote.network

import com.deepai.remote.data.NetworkPolicy
import com.deepai.remote.data.model.BridgeInfo
import com.deepai.remote.data.model.Message
import com.deepai.remote.data.model.SocketData
import com.deepai.remote.data.model.SocketMessage
import com.deepai.remote.data.model.StatusPayload
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

sealed interface BridgeEvent {
    data class Hello(
        val status: StatusPayload,
        val messages: List<Message>,
        val server: BridgeInfo?,
    ) : BridgeEvent

    data class Snapshot(
        val status: StatusPayload,
        val messages: List<Message>,
    ) : BridgeEvent

    data class Status(val status: StatusPayload) : BridgeEvent
    data class Ack(val command: String?, val status: StatusPayload?) : BridgeEvent
    data class Failure(val code: String?, val message: String?) : BridgeEvent
    data class Disconnected(val reason: String) : BridgeEvent
}

/**
 * Authenticated WebSocket to /ws?token=...
 *
 * Server frames are decoded into [BridgeEvent] values. Only one connection is
 * live at a time; callbacks from an older socket are ignored.
 */
class BridgeSocket {
    private val json: Json = NetworkJson.instance
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            if (!NetworkPolicy.allows(chain.request().url)) {
                throw java.io.IOException("Refusing cleartext traffic to a public host.")
            }
            chain.proceed(chain.request())
        }
        .build()

    private val _events = MutableSharedFlow<BridgeEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<BridgeEvent> = _events.asSharedFlow()

    @Volatile
    private var socket: WebSocket? = null

    @Volatile
    private var generation = 0

    fun connect(baseUrl: String, token: String) {
        val currentGeneration = ++generation
        runCatching { socket?.close(1000, "Reconnecting") }
        socket = null

        val url = buildWebSocketUrl(baseUrl) ?: run {
            _events.tryEmit(BridgeEvent.Disconnected("The bridge URL is not valid."))
            return
        }
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .build()
        socket = client.newWebSocket(request, Listener(currentGeneration))
    }

    fun disconnect() {
        generation += 1
        runCatching { socket?.close(1000, "Client closing") }
        socket = null
    }

    private fun buildWebSocketUrl(baseUrl: String): String? {
        val httpUrl = baseUrl.toHttpUrlOrNull() ?: return null
        // OkHttp performs the WebSocket upgrade from an http/https URL and
        // rejects a literal ws/wss scheme here. Keep the URL http(s) so the
        // same cleartext policy also applies to the handshake.
        return httpUrl.newBuilder()
            .addPathSegment("ws")
            .build()
            .toString()
    }

    private inner class Listener(private val listenerGeneration: Int) : WebSocketListener() {
        private val finished = AtomicBoolean(false)

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (listenerGeneration != generation) return
            val message = runCatching { json.decodeFromString<SocketMessage>(text) }.getOrNull()
                ?: return
            when (message.type) {
                "hello" -> {
                    val data = decodeData(message.data) ?: return
                    val status = data.status ?: return
                    _events.tryEmit(
                        BridgeEvent.Hello(status, data.messages, message.server),
                    )
                }

                "snapshot" -> {
                    val data = decodeData(message.data) ?: return
                    val status = data.status ?: return
                    _events.tryEmit(BridgeEvent.Snapshot(status, data.messages))
                }

                "status" -> {
                    val status = decodeStatus(message.data) ?: return
                    _events.tryEmit(BridgeEvent.Status(status))
                }

                "ack" -> {
                    val data = decodeData(message.data)
                    _events.tryEmit(BridgeEvent.Ack(message.command, data?.status))
                }

                "error" -> {
                    _events.tryEmit(
                        BridgeEvent.Failure(message.error?.code, message.error?.message),
                    )
                }

                // "clients" and "pong" do not change what the UI renders.
                else -> Unit
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (!finished.compareAndSet(false, true)) return
            if (listenerGeneration != generation) return
            _events.tryEmit(
                BridgeEvent.Disconnected(t.message?.takeIf { it.isNotBlank() }
                    ?: "The live connection failed."),
            )
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (!finished.compareAndSet(false, true)) return
            if (listenerGeneration != generation) return
            _events.tryEmit(BridgeEvent.Disconnected("The live connection closed."))
        }
    }

    private fun decodeData(element: JsonElement?): SocketData? = element?.let {
        runCatching { json.decodeFromJsonElement(SocketData.serializer(), it) }.getOrNull()
    }

    private fun decodeStatus(element: JsonElement?): StatusPayload? = element?.let {
        runCatching { json.decodeFromJsonElement(StatusPayload.serializer(), it) }.getOrNull()
    }
}
