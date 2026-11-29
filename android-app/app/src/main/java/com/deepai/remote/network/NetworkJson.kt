package com.deepai.remote.network

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json

/** Tolerant JSON settings shared by REST and WebSocket parsing. */
@OptIn(ExperimentalSerializationApi::class)
object NetworkJson {
    val instance: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        coerceInputValues = true
    }
}
