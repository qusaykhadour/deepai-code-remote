package com.deepai.remote.network

import com.deepai.remote.data.PairingPayload
import com.deepai.remote.data.model.Chat
import com.deepai.remote.data.model.ChatsData
import com.deepai.remote.data.model.MessagesData
import com.deepai.remote.data.model.StatusPayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Owns the hybrid connection lifecycle:
 *
 * 1. probe localUrl with a two second deadline;
 * 2. fall back to publicUrl through the Cloudflare tunnel;
 * 3. open the authenticated WebSocket for live snapshots;
 * 4. reconnect (and re-probe both URLs) whenever the socket drops.
 *
 * Commands are serialized by the bridge, so the app only needs to prevent
 * duplicate taps while a command is in flight.
 */
class RemoteRepository(
    private val api: ApiClient = ApiClient(),
    private val socket: BridgeSocket = BridgeSocket(),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(RemoteState())
    val state: StateFlow<RemoteState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    @Volatile
    private var pairing: PairingPayload? = null

    @Volatile
    private var target: Target? = null

    @Volatile
    private var sessionId = 0

    private var session: Job? = null

    private val commandMutex = Mutex()

    fun start(pairing: PairingPayload) {
        startSession(pairing, resetUi = true)
    }

    fun stop() {
        sessionId += 1
        session?.cancel()
        session = null
        socket.disconnect()
        pairing = null
        target = null
        _state.value = RemoteState()
    }

    /** Called by the Offline banner and the refresh action. */
    fun retryNow() {
        val current = pairing ?: return
        startSession(current, resetUi = false)
    }

    private fun startSession(pairing: PairingPayload, resetUi: Boolean) {
        sessionId += 1
        val currentSession = sessionId
        val previousSession = session
        previousSession?.cancel()
        socket.disconnect()
        this.pairing = pairing
        target = null
        if (resetUi) {
            _state.value = RemoteState(connection = ConnectionState.Connecting("Starting…"))
        } else {
            _state.update { it.copy(connection = ConnectionState.Connecting("Retrying…")) }
        }
        session = scope.launch {
            // Let the previous session finish its WebSocket cleanup before the
            // new one opens a socket, otherwise the old finally block could
            // disconnect the fresh connection.
            previousSession?.join()
            if (currentSession != sessionId) return@launch
            runSession(pairing, currentSession)
        }
    }

    private suspend fun runSession(pairing: PairingPayload, id: Int) {
        var attempt = 0
        var skipLocal = false
        while (currentCoroutineContext().isActive && id == sessionId) {
            val outcome = probe(pairing, skipLocal)
            if (id != sessionId) return

            val connectedTarget = outcome.target
            if (connectedTarget == null) {
                attempt += 1
                skipLocal = false
                _state.update {
                    it.copy(
                        connection = ConnectionState.Offline(
                            reason = outcome.error ?: "The desktop bridge is unreachable.",
                        ),
                        appConnected = false,
                        stale = true,
                    )
                }
                delay(retryDelay(attempt))
                continue
            }

            attempt = 0
            target = connectedTarget
            _state.update {
                it.copy(
                    connection = ConnectionState.Connected(
                        mode = connectedTarget.mode,
                        latencyMs = connectedTarget.latencyMs,
                    ),
                    stale = false,
                )
            }
            applyStatus(connectedTarget.status)

            skipLocal = connectedTarget.mode == ConnectionMode.LOCAL
            val closed = CompletableDeferred<String>()
            val reason = try {
                coroutineScope {
                    val collector = launch(start = CoroutineStart.UNDISPATCHED) {
                        socket.events.collect { event ->
                            if (id != sessionId) return@collect
                            when (event) {
                                is BridgeEvent.Hello -> {
                                    applyStatus(event.status)
                                    if (event.server != null) {
                                        _state.update { it.copy(bridge = event.server) }
                                    }
                                    _state.update {
                                        it.copy(
                                            messages = event.messages,
                                            lastUpdatedAt = System.currentTimeMillis(),
                                        )
                                    }
                                }

                                is BridgeEvent.Snapshot -> {
                                    applyStatus(event.status)
                                    _state.update {
                                        it.copy(
                                            messages = event.messages,
                                            lastUpdatedAt = System.currentTimeMillis(),
                                        )
                                    }
                                }

                                is BridgeEvent.Status -> applyStatus(event.status)
                                is BridgeEvent.Ack -> event.status?.let(::applyStatus)
                                is BridgeEvent.Failure -> {
                                    _events.tryEmit(
                                        UiEvent.Error(
                                            event.message?.takeIf { it.isNotBlank() }
                                                ?: "The bridge reported an error.",
                                        ),
                                    )
                                }

                                is BridgeEvent.Disconnected -> closed.complete(event.reason)
                            }
                        }
                    }

                    socket.connect(connectedTarget.baseUrl, pairing.token)
                    val loader = launch { loadInitialData(pairing, connectedTarget, id) }
                    val closedReason = closed.await()
                    loader.cancel()
                    collector.cancel()
                    closedReason
                }
            } finally {
                socket.disconnect()
            }

            if (id != sessionId) return
            _state.update {
                it.copy(
                    connection = ConnectionState.Offline(
                        reason = reason.takeIf { text -> text.isNotBlank() }
                            ?: "The live connection closed.",
                    ),
                    appConnected = false,
                    stale = true,
                )
            }
            delay(1_200)
        }
    }

    private suspend fun probe(pairing: PairingPayload, skipLocal: Boolean): ProbeOutcome {
        val publicUrl = pairing.publicUrl
        val local = if (skipLocal && !publicUrl.isNullOrBlank()) {
            null
        } else {
            api.probe(pairing.localUrl, pairing.token, LOCAL_PROBE_MS)
        }
        if (local is ProbeResult.Success) {
            return ProbeOutcome(
                target = Target(
                    mode = ConnectionMode.LOCAL,
                    baseUrl = pairing.localUrl,
                    latencyMs = local.latencyMs,
                    status = local.status,
                ),
            )
        }

        if (!publicUrl.isNullOrBlank()) {
            val cloud = api.probe(publicUrl, pairing.token, CLOUD_PROBE_MS)
            if (cloud is ProbeResult.Success) {
                return ProbeOutcome(
                    target = Target(
                        mode = ConnectionMode.CLOUD,
                        baseUrl = publicUrl,
                        latencyMs = cloud.latencyMs,
                        status = cloud.status,
                    ),
                )
            }
            if (local is ProbeResult.Unauthorized || cloud is ProbeResult.Unauthorized) {
                return ProbeOutcome(error = TOKEN_REJECTED)
            }
            return ProbeOutcome(
                error = "The desktop bridge is unreachable on Wi-Fi and through the cloud tunnel.",
            )
        }

        if (local is ProbeResult.Unauthorized) {
            return ProbeOutcome(error = TOKEN_REJECTED)
        }
        return ProbeOutcome(
            error = "The desktop bridge is unreachable on your local network. " +
                "Check that the bridge is running and that this phone is on the same Wi-Fi.",
        )
    }

    private suspend fun loadInitialData(
        pairing: PairingPayload,
        target: Target,
        id: Int,
    ) {
        supervisorScope {
            launch {
                try {
                    val chats = api.chats(target.baseUrl, pairing.token)
                    if (id == sessionId) applyChats(chats)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // The WebSocket hello already carries the chat list.
                }
            }
            launch {
                try {
                    val messages = api.messages(target.baseUrl, pairing.token)
                    if (id == sessionId) applyMessages(messages)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // The WebSocket hello already carries the message window.
                }
            }
        }
    }

    suspend fun refresh(): Result<Unit> {
        val connectedTarget = target
        if (connectedTarget == null) {
            retryNow()
            return Result.success(Unit)
        }
        return runCommand(PendingCommand.REFRESH) { currentTarget, currentPairing ->
            val status = api.status(currentTarget.baseUrl, currentPairing.token)
            applyStatus(status)
            applyChats(api.chats(currentTarget.baseUrl, currentPairing.token))
        }
    }

    suspend fun switchChat(chat: Chat): Result<Unit> = runCommand(PendingCommand.SWITCH) { currentTarget, currentPairing ->
        val key = chat.key?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Refresh the chat list and try again.")
        val result = try {
            api.switchChat(currentTarget.baseUrl, currentPairing.token, key)
        } catch (error: ApiException) {
            if (error.code != "STALE_SELECTION") throw error
            val fresh = api.chats(currentTarget.baseUrl, currentPairing.token)
            applyChats(fresh)
            val chatId = chat.id
            val next = (if (chatId != null) {
                fresh.chats.firstOrNull { it.id == chatId && !it.key.isNullOrBlank() }
            } else {
                null
            })
                ?: fresh.chats.firstOrNull { it.title == chat.title && !it.key.isNullOrBlank() }
                ?: throw error
            api.switchChat(currentTarget.baseUrl, currentPairing.token, next.key!!)
        }
        result.status?.let(::applyStatus)
    }

    suspend fun sendMessage(text: String): Result<Unit> {
        val message = text.trim()
        if (message.isEmpty()) return Result.success(Unit)
        if (message.length > MAX_MESSAGE_LENGTH) {
            return Result.failure(
                IllegalArgumentException("Commands are limited to $MAX_MESSAGE_LENGTH characters."),
            )
        }
        return runCommand(PendingCommand.SEND) { currentTarget, currentPairing ->
            api.send(currentTarget.baseUrl, currentPairing.token, message)
                .status
                ?.let(::applyStatus)
        }
    }

    suspend fun performAction(action: String): Result<Unit> {
        val pending = when (action) {
            "accept" -> PendingCommand.ACCEPT
            "reject" -> PendingCommand.REJECT
            "stop" -> PendingCommand.STOP
            else -> return Result.failure(IllegalArgumentException("Unknown action."))
        }
        return runCommand(pending) { currentTarget, currentPairing ->
            api.action(currentTarget.baseUrl, currentPairing.token, action)
                .status
                ?.let(::applyStatus)
        }
    }

    private suspend fun runCommand(
        pending: PendingCommand,
        block: suspend (Target, PairingPayload) -> Unit,
    ): Result<Unit> {
        val currentPairing = pairing
            ?: return Result.failure(IllegalStateException("Pair with the desktop bridge first."))
        val currentTarget = target
            ?: return Result.failure(IllegalStateException("Not connected to the desktop bridge."))

        return commandMutex.withLock {
            if (_state.value.pendingCommand != null) {
                return@withLock Result.failure(
                    IllegalStateException("Wait for the current command to finish."),
                )
            }
            _state.update { it.copy(pendingCommand = pending) }
            try {
                withContext(Dispatchers.IO) { block(currentTarget, currentPairing) }
                Result.success(Unit)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            } finally {
                _state.update { it.copy(pendingCommand = null) }
            }
        }
    }

    private fun applyStatus(status: StatusPayload) {
        _state.update { current ->
            val appConnected = status.app?.connected == true
            current.copy(
                bridge = status.bridge ?: current.bridge,
                appConnected = appConnected,
                appError = status.app?.error,
                chats = if (status.chats.isNotEmpty() || !status.stale) {
                    status.chats
                } else {
                    current.chats
                },
                projects = if (status.projects.isNotEmpty() || !status.stale) {
                    status.projects
                } else {
                    current.projects
                },
                activeChat = status.chat
                    ?: status.chats.firstOrNull { it.active }
                    ?: current.activeChat,
                agent = status.agent,
                actions = status.actions,
                approvalDetail = status.approvalDetail,
                composer = status.composer,
                stale = status.stale || !appConnected,
                lastUpdatedAt = System.currentTimeMillis(),
            )
        }
    }

    private fun applyChats(chats: ChatsData) {
        _state.update { current ->
            current.copy(
                chats = chats.chats,
                projects = chats.projects,
                activeChat = chats.activeChat
                    ?: chats.chats.firstOrNull { it.active }
                    ?: current.activeChat,
                lastUpdatedAt = System.currentTimeMillis(),
            )
        }
    }

    private fun applyMessages(messages: MessagesData) {
        _state.update { current ->
            current.copy(
                messages = messages.messages,
                agent = messages.agent,
                activeChat = messages.chat ?: current.activeChat,
                lastUpdatedAt = System.currentTimeMillis(),
            )
        }
    }

    private fun retryDelay(attempt: Int): Long =
        (1_500L * attempt.coerceAtMost(5)).coerceAtLeast(1_500L)

    private data class Target(
        val mode: ConnectionMode,
        val baseUrl: String,
        val latencyMs: Long,
        val status: StatusPayload,
    )

    private data class ProbeOutcome(
        val target: Target? = null,
        val error: String? = null,
    )

    private companion object {
        const val LOCAL_PROBE_MS = 2_000L
        const val CLOUD_PROBE_MS = 8_000L
        const val MAX_MESSAGE_LENGTH = 32_000
        const val TOKEN_REJECTED =
            "The pairing token was rejected. Scan the current QR code to pair again."
    }
}
