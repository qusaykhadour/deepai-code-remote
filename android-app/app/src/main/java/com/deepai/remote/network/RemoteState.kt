package com.deepai.remote.network

import com.deepai.remote.data.model.Agent
import com.deepai.remote.data.model.ApprovalAction
import com.deepai.remote.data.model.BridgeInfo
import com.deepai.remote.data.model.Chat
import com.deepai.remote.data.model.Composer
import com.deepai.remote.data.model.Message
import com.deepai.remote.data.model.Project

enum class ConnectionMode { LOCAL, CLOUD }

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Connecting(val stage: String = "Connecting…") : ConnectionState
    data class Connected(
        val mode: ConnectionMode,
        val latencyMs: Long,
        val since: Long = System.currentTimeMillis(),
    ) : ConnectionState

    data class Offline(
        val reason: String,
        val retrying: Boolean = true,
    ) : ConnectionState
}

enum class PendingCommand { SEND, STOP, ACCEPT, REJECT, SWITCH, REFRESH }

data class RemoteState(
    val connection: ConnectionState = ConnectionState.Disconnected,
    val bridge: BridgeInfo? = null,
    val appConnected: Boolean = false,
    val appError: String? = null,
    val chats: List<Chat> = emptyList(),
    val projects: List<Project> = emptyList(),
    val activeChat: Chat? = null,
    val messages: List<Message> = emptyList(),
    val agent: Agent = Agent(),
    val actions: List<ApprovalAction> = emptyList(),
    val approvalDetail: String? = null,
    val composer: Composer = Composer(),
    val stale: Boolean = false,
    val pendingCommand: PendingCommand? = null,
    val lastUpdatedAt: Long = 0L,
) {
    val isConnected: Boolean get() = connection is ConnectionState.Connected
    val canSend: Boolean
        get() = isConnected && appConnected && !stale && composer.found && !composer.disabled

    val isAwaitingApproval: Boolean
        get() = agent.isAwaitingApproval || actions.any { it.action == "accept" || it.action == "reject" }

    val isAgentWorking: Boolean
        get() = !isAwaitingApproval && (agent.isWorking || actions.any { it.action == "stop" })
}

sealed interface UiEvent {
    data class Info(val message: String) : UiEvent
    data class Error(val message: String) : UiEvent
}
