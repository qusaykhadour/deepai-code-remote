package com.deepai.remote.ui.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

fun formatMessageTime(isoTimestamp: String?): String? {
    if (isoTimestamp.isNullOrBlank()) return null
    return runCatching { timeFormatter.format(Instant.parse(isoTimestamp)) }.getOrNull()
}
