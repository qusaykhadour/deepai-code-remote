package com.deepai.remote.data

import android.net.Uri

enum class BridgeMode(val label: String) {
    LOCAL("Local Wi-Fi"),
    TAILSCALE("Tailscale VPN"),
    CLOUD("Cloud Tunnel"),
}

data class BridgeEndpoint(
    val mode: BridgeMode,
    val url: String,
) {
    val host: String
        get() = runCatching { Uri.parse(url).authority ?: url }.getOrDefault(url)
}

/** Ordered routes to the same bridge: local Wi-Fi first, then VPN, then tunnel. */
fun PairingPayload.bridgeEndpoints(): List<BridgeEndpoint> = buildList {
    localUrl.trim().takeIf { it.isNotEmpty() }?.let {
        add(BridgeEndpoint(BridgeMode.LOCAL, it.trimEnd('/')))
    }
    tailscaleUrl?.trim()?.takeIf { it.isNotEmpty() }?.let {
        add(BridgeEndpoint(BridgeMode.TAILSCALE, it.trimEnd('/')))
    }
    publicUrl?.trim()?.takeIf { it.isNotEmpty() }?.let {
        add(BridgeEndpoint(BridgeMode.CLOUD, it.trimEnd('/')))
    }
}.distinctBy { it.url }