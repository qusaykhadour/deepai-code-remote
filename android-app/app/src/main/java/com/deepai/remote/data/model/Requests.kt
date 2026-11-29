package com.deepai.remote.data.model

import kotlinx.serialization.Serializable

@Serializable
data class SwitchChatBody(val key: String)

@Serializable
data class SendBody(val message: String)

@Serializable
data class ActionBody(val action: String)
