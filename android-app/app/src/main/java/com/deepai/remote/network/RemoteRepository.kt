package com.deepai.remote.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.deepai.remote.data.NetworkPolicy
import com.deepai.remote.data.PairingPayload
import com.deepai.remote.data.model.Chat
import com.deepai.remote.data.model.ChatsData
import com.deepai.remote.data.model.Controls
import com.deepai.remote.data.model.Message
import com.deepai.remote.data.model.MessagesData
import com.deepai.remote.data.model.ScreenFrame
import com.deepai.remote.data.model.StatusPayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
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
 * 2. try tailscaleUrl with a three second deadline;
 * 3. fall back to publicUrl through the Cloudflare tunnel;
 * 4. open the authenticated WebSocket for live snapshots;
 * 5. reconnect and re-probe every URL whenever the socket drops.
 *
 * Commands are serialized by the bridge, so the app only needs to prevent
 * duplicate taps while a command is in flight.
 */
class RemoteRepository(
    private val api: ApiClient = ApiClient(),
    private val socket: BridgeSocket = BridgeSocket(),
    context: Context? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val connectivity: ConnectivityManager? = context
        ?.applicationContext
        ?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private var networkRetry: Job? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) {
            // The next onAvailable probe decides which route works now.
        }

        override fun onAvailable(network: Network) {
            if (pairing == null) return
            // Wi-Fi, mobile data, and a VPN can each appear as a new network.
            // Debounce briefly so a handover restarts the probe only once.
            networkRetry?.cancel()
            networkRetry = scope.launch {
                delay(900)
                if (pairing != null) retryNow()
            }
        }
    }

    /** Persists refreshed Gist URLs without letting the app observe a loop. */
    @Volatile
    var onPairingRefreshed: ((PairingPayload) -> Unit)? = null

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

    private var loadedChatKey: String? = null

    @Volatile
    private var lastGistFetchMs = 0L

    init {
        runCatching {
            connectivity?.registerDefaultNetworkCallback(networkCallback)
        }
    }

    fun close() {
        runCatching { connectivity?.unregisterNetworkCallback(networkCallback) }
        stop()
        scope.coroutineContext.cancel()
    }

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
        loadedChatKey = null
        lastGistFetchMs = 0L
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
        while (currentCoroutineContext().isActive && id == sessionId) {
            val effectivePairing = refreshPairingFromGist(pairing)
            val outcome = probe(effectivePairing)
            if (id != sessionId) return

            val connectedTarget = outcome.target
            if (connectedTarget == null) {
                attempt += 1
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
                                    mergeSocketMessages(
                                        messages = event.messages,
                                        chat = event.status.chat,
                                        agent = event.status.agent,
                                    )
                                }

                                is BridgeEvent.Snapshot -> {
                                    applyStatus(event.status)
                                    mergeSocketMessages(
                                        messages = event.messages,
                                        chat = event.status.chat,
                                        agent = event.status.agent,
                                    )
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

                    socket.connect(connectedTarget.baseUrl, effectivePairing.token)
                    val loader = launch { loadInitialData(effectivePairing, connectedTarget, id) }
                    val closedReason = closed.await()
                    loader.cancel()
                    collector.cancel()
                    closedReason
                }
            } finally {
                socket.disconnect()
            }

            if (id != sessionId) return
            target = null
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

    private suspend fun probe(pairing: PairingPayload): ProbeOutcome {
        val knownUrls: List<Triple<ConnectionMode, String?, Long>> = listOf(
            Triple(ConnectionMode.LOCAL, pairing.localUrl, LOCAL_PROBE_MS),
            Triple(ConnectionMode.TAILSCALE, pairing.tailscaleUrl, TAILSCALE_PROBE_MS),
            Triple(ConnectionMode.CLOUD, pairing.publicUrl, CLOUD_PROBE_MS),
        )

        var unauthorized = false
        for ((mode, url, timeout) in knownUrls) {
            val targetUrl = url?.takeIf { it.isNotBlank() } ?: continue
            val result = api.probe(targetUrl, pairing.token, timeout)
            when (result) {
                is ProbeResult.Success -> return ProbeOutcome(
                    target = Target(
                        mode = mode,
                        baseUrl = targetUrl,
                        latencyMs = result.latencyMs,
                        status = result.status,
                    ),
                )

                is ProbeResult.Unauthorized -> unauthorized = true
                is ProbeResult.Unreachable -> Unit
            }
        }

        if (unauthorized) return ProbeOutcome(error = TOKEN_REJECTED)
        return ProbeOutcome(
            error = "The desktop bridge is unreachable on Wi-Fi, Tailscale, and the cloud tunnel. " +
                "Check that the bridge is running and that this phone has network access.",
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
                    val messages = api.messages(
                        baseUrl = target.baseUrl,
                        token = pairing.token,
                        limit = MAX_HISTORY_MESSAGES,
                        full = true,
                    )
                    if (id == sessionId) applyMessages(messages, full = true)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // The live WebSocket snapshots still contain recent messages.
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
        loadFullHistory(currentTarget, currentPairing)
    }

    suspend fun loadControls(): Result<Unit> = runCommand(PendingCommand.CONTROLS) {
            currentTarget, currentPairing ->
        val result = api.controls(currentTarget.baseUrl, currentPairing.token)
        result.status?.let(::applyStatus)
        _state.update {
            it.copy(
                controls = result.controls,
                lastUpdatedAt = System.currentTimeMillis(),
            )
        }
    }

    suspend fun setModel(model: String): Result<Unit> = runCommand(PendingCommand.MODEL) {
            currentTarget, currentPairing ->
        val result = api.setModel(currentTarget.baseUrl, currentPairing.token, model)
        result.status?.let(::applyStatus)
        _state.update {
            it.copy(
                controls = result.status?.controls ?: it.controls,
                lastUpdatedAt = System.currentTimeMillis(),
            )
        }
    }

    suspend fun setMode(mode: String): Result<Unit> = runCommand(PendingCommand.MODE) {
            currentTarget, currentPairing ->
        val result = api.setMode(currentTarget.baseUrl, currentPairing.token, mode)
        result.status?.let(::applyStatus)
        _state.update {
            it.copy(
                controls = result.status?.controls ?: it.controls,
                lastUpdatedAt = System.currentTimeMillis(),
            )
        }
    }

    suspend fun newChat(): Result<Unit> = runCommand(PendingCommand.NEW_CHAT) {
            currentTarget, currentPairing ->
        val result = api.newChat(currentTarget.baseUrl, currentPairing.token)
        loadedChatKey = null
        _state.update {
            it.copy(
                messages = emptyList(),
                controls = result.status?.controls ?: it.controls,
                lastUpdatedAt = System.currentTimeMillis(),
            )
        }
        result.status?.let(::applyStatus)
        loadFullHistory(currentTarget, currentPairing)
    }

    suspend fun screen(): Result<ScreenFrame> {
        val currentPairing = pairing
            ?: return Result.failure(IllegalStateException("Pair with the desktop bridge first."))
        val currentTarget = target
            ?: return Result.failure(IllegalStateException("Not connected to the desktop bridge."))
        return try {
            Result.success(withContext(Dispatchers.IO) {
                api.screen(currentTarget.baseUrl, currentPairing.token)
            })
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    suspend fun tapScreen(x: Float, y: Float): Result<Unit> {
        val currentPairing = pairing
            ?: return Result.failure(IllegalStateException("Pair with the desktop bridge first."))
        val currentTarget = target
            ?: return Result.failure(IllegalStateException("Not connected to the desktop bridge."))
        return try {
            withContext(Dispatchers.IO) {
                api.screenTap(currentTarget.baseUrl, currentPairing.token, x, y)
            }
            Result.success(Unit)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(error)
        }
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
        val incomingChat = status.chat ?: status.chats.firstOrNull { it.active }
        val incomingKey = chatKey(incomingChat)
        val chatChanged = incomingKey != null &&
            loadedChatKey != null &&
            incomingKey != loadedChatKey
        if (chatChanged) loadedChatKey = null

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
                activeChat = incomingChat ?: current.activeChat,
                messages = if (chatChanged) emptyList() else current.messages,
                agent = status.agent,
                actions = status.actions,
                approvalDetail = status.approvalDetail,
                composer = status.composer,
                controls = status.controls ?: current.controls,
                operations = status.operations,
                history = status.history,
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

    private fun applyMessages(messages: MessagesData, full: Boolean) {
        val key = chatKey(messages.chat)
        if (full && key != null) loadedChatKey = key
        _state.update { current ->
            current.copy(
                messages = if (full) {
                    messages.messages.takeLast(MAX_HISTORY_MESSAGES)
                } else {
                    mergeMessages(current.messages, messages.messages)
                },
                agent = messages.agent,
                activeChat = messages.chat ?: current.activeChat,
                controls = messages.controls ?: current.controls,
                operations = messages.operations.ifEmpty { current.operations },
                history = messages.history,
                lastUpdatedAt = System.currentTimeMillis(),
            )
        }
    }

    private fun mergeSocketMessages(
        messages: List<Message>,
        chat: Chat?,
        agent: com.deepai.remote.data.model.Agent,
    ) {
        if (messages.isEmpty()) {
            _state.update { it.copy(agent = agent) }
            return
        }
        val key = chatKey(chat)
        if (key != null && loadedChatKey != null && key != loadedChatKey) {
            loadedChatKey = null
        }
        _state.update { current ->
            current.copy(
                messages = mergeMessages(current.messages, messages),
                agent = agent,
                activeChat = chat ?: current.activeChat,
                lastUpdatedAt = System.currentTimeMillis(),
            )
        }
    }

    private fun mergeMessages(existing: List<Message>, incoming: List<Message>): List<Message> {
        if (existing.isEmpty()) return incoming.takeLast(MAX_HISTORY_MESSAGES)
        val byId = HashMap<String, Int>(existing.size * 2)
        val byContent = HashMap<String, Int>(existing.size * 2)
        val merged = ArrayList<Message>(existing.size + incoming.size)
        existing.forEach { message ->
            byId[message.id] = merged.size
            byContent[messageContentKey(message)] = merged.size
            merged += message
        }
        incoming.forEach { message ->
            val index = byId[message.id]
            if (index != null) {
                val previous = merged[index]
                if (previous != message) {
                    byContent.remove(messageContentKey(previous))
                    merged[index] = message
                    byContent[messageContentKey(message)] = index
                }
                return@forEach
            }
            // The REST history fallback and the live DOM snapshot can assign
            // different ids to the same message. Match by role/text/time before
            // appending so the first full-history load never duplicates the
            // recent live window.
            if (byContent.containsKey(messageContentKey(message))) return@forEach
            byId[message.id] = merged.size
            byContent[messageContentKey(message)] = merged.size
            merged += message
        }
        return merged.takeLast(MAX_HISTORY_MESSAGES)
    }

    private fun messageContentKey(message: Message): String =
        message.role + '\u0001' + message.text + '\u0001' + message.at.orEmpty()

    private fun chatKey(chat: Chat?): String? {
        if (chat == null) return null
        return chat.id?.takeIf { it.isNotBlank() }
            ?: chat.title.takeIf { it.isNotBlank() }?.let { "title:$it" }
    }

    private suspend fun loadFullHistory(target: Target, pairing: PairingPayload) {
        try {
            val messages = api.messages(
                baseUrl = target.baseUrl,
                token = pairing.token,
                limit = MAX_HISTORY_MESSAGES,
                full = true,
            )
            applyMessages(messages, full = true)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Keep the already loaded window; a later reconnect retries.
        }
    }

    private suspend fun refreshPairingFromGist(base: PairingPayload): PairingPayload {
        val gistUrl = base.gistRawUrl ?: return base
        val now = System.currentTimeMillis()
        if (now - lastGistFetchMs < GIST_REFRESH_MS) {
            return pairing ?: base
        }
        lastGistFetchMs = now
        val remote = try {
            api.gistPairing(gistUrl)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        } ?: return base
        if (remote.protocol != 2) return base

        val local = remote.localUrl
            ?.takeIf { it.isNotBlank() }
            ?.let(NetworkPolicy::normalizeBaseUrl)
            ?: base.localUrl
        val tailscale = remote.tailscaleUrl
            ?.takeIf { it.isNotBlank() }
            ?.let(NetworkPolicy::normalizeBaseUrl)
            ?: base.tailscaleUrl
        val public = remote.publicUrl
            ?.takeIf { it.isNotBlank() }
            ?.let(NetworkPolicy::normalizeBaseUrl)
            ?: base.publicUrl
        val updated = base.copy(
            localUrl = local,
            tailscaleUrl = tailscale,
            publicUrl = public,
        ).normalized() ?: return base
        if (updated == base) return base
        pairing = updated
        onPairingRefreshed?.invoke(updated)
        return updated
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
        const val TAILSCALE_PROBE_MS = 3_000L
        const val CLOUD_PROBE_MS = 10_000L
        const val MAX_MESSAGE_LENGTH = 32_000
        const val MAX_HISTORY_MESSAGES = 4_000
        const val GIST_REFRESH_MS = 30_000L
        const val TOKEN_REJECTED =
            "The pairing token was rejected. Scan the current QR code to pair again."
    }
}
