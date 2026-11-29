package com.deepai.remote.data.model

import kotlinx.serialization.Serializable

@Serializable
data class SwitchChatBody(val key: String)

@Serializable
data class SendBody(val message: String)

@Serializable
data class ActionBody(val action: String)

@Serializable
data class SetModelBody(val model: String)

@Serializable
data class SetModeBody(val mode: String)

@Serializable
data class ScreenTapBody(val x: Float, val y: Float)
