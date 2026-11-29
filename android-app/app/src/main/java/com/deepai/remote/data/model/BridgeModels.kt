package com.deepai.remote.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class ApiEnvelope<T>(
    val ok: Boolean = false,
    val data: T? = null,
    val error: ApiError? = null,
)

@Serializable
data class ApiError(
    val code: String = "",
    val message: String = "",
)

@Serializable
data class BridgeInfo(
    val name: String = "",
    val version: String = "",
    val protocol: Int = 1,
    val localUrl: String? = null,
    val publicUrl: String? = null,
    val clients: Int = 0,
)

@Serializable
data class AppInfo(
    val connected: Boolean = false,
    val title: String? = null,
    val error: String? = null,
    val lastSeenAt: String? = null,
)

@Serializable
data class Chat(
    val id: String? = null,
    val title: String = "",
    val project: String? = null,
    val active: Boolean = false,
    val key: String? = null,
)

@Serializable
data class Project(
    val name: String = "",
    val chats: Int = 0,
)

@Serializable
data class Agent(
    val state: String = "idle",
    val writing: Boolean = false,
    val awaitingApproval: Boolean = false,
    val statusLine: String = "",
) {
    val isWorking: Boolean get() = writing || state == "working"
    val isAwaitingApproval: Boolean get() = awaitingApproval || state == "waiting_for_approval"
    val isOffline: Boolean get() = state == "offline"
}

@Serializable
data class ApprovalAction(
    val action: String = "",
    val label: String = "",
    val key: String? = null,
    val disabled: Boolean = false,
)

@Serializable
data class Composer(
    val found: Boolean = false,
    val empty: Boolean = true,
    val disabled: Boolean = false,
)

@Serializable
data class Message(
    val id: String = "",
    val role: String = "unknown",
    val text: String = "",
    val at: String? = null,
) {
    val isUser: Boolean get() = role == "user"
    val isAssistant: Boolean get() = role == "assistant"
}

@Serializable
data class StatusPayload(
    val bridge: BridgeInfo? = null,
    val app: AppInfo? = null,
    val chat: Chat? = null,
    val chats: List<Chat> = emptyList(),
    val projects: List<Project> = emptyList(),
    val agent: Agent = Agent(),
    val actions: List<ApprovalAction> = emptyList(),
    val composer: Composer = Composer(),
    val approvalDetail: String? = null,
    val lastMessage: Message? = null,
    val messageCount: Int = 0,
    val stale: Boolean = false,
    val at: String? = null,
)

@Serializable
data class ChatsData(
    val chats: List<Chat> = emptyList(),
    val projects: List<Project> = emptyList(),
    val activeChat: Chat? = null,
    val capturedAt: String? = null,
)

@Serializable
data class MessagesData(
    val messages: List<Message> = emptyList(),
    val agent: Agent = Agent(),
    val chat: Chat? = null,
    val at: String? = null,
)

@Serializable
data class CommandData(
    val accepted: Boolean? = null,
    val performed: Boolean? = null,
    val switched: Boolean? = null,
    val action: String? = null,
    val chat: Chat? = null,
    val status: StatusPayload? = null,
)

/**
 * One flexible shape for every server-to-client WebSocket frame. The "data"
 * field differs per event type, so it is decoded on demand.
 */
@Serializable
data class SocketMessage(
    val type: String = "",
    val protocol: Int? = null,
    val server: BridgeInfo? = null,
    val data: JsonElement? = null,
    val at: JsonElement? = null,
    val requestId: String? = null,
    val command: String? = null,
    val error: ApiError? = null,
)

@Serializable
data class SocketData(
    val status: StatusPayload? = null,
    val messages: List<Message> = emptyList(),
    val clients: Int? = null,
    val accepted: Boolean? = null,
    val performed: Boolean? = null,
    val switched: Boolean? = null,
    val action: String? = null,
    val chat: Chat? = null,
)
