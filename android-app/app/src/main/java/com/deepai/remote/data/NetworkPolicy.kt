package com.deepai.remote.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Cleartext HTTP is only acceptable on a local network or a private VPN such as
 * Tailscale. Everything reachable over the public internet must use HTTPS, so a
 * stolen pairing payload cannot downgrade the session to plaintext.
 */
object NetworkPolicy {
    fun isPrivateHost(host: String): Boolean {
        val clean = host.trim().trim('[', ']').lowercase()
        if (clean == "localhost" || clean.endsWith(".local") || clean.endsWith(".localhost")) return true
        if (clean == "::1" || clean == "0:0:0:0:0:0:0:1") return true
        if (clean.contains(':')) {
            return clean.startsWith("fc") ||
                clean.startsWith("fd") ||
                clean.startsWith("fe80:") ||
                clean.startsWith("fec0:")
        }
        val octets = clean.split('.').mapNotNull { it.toIntOrNull() }
        if (octets.size != 4 || octets.any { it !in 0..255 }) return false
        val first = octets[0]
        val second = octets[1]
        return first == 10 ||
            first == 127 ||
            (first == 172 && second in 16..31) ||
            (first == 192 && second == 168) ||
            (first == 169 && second == 254) ||
            (first == 100 && second in 64..127)
    }

    fun allows(url: HttpUrl): Boolean {
        if (url.scheme == "https" || url.scheme == "wss") return true
        return (url.scheme == "http" || url.scheme == "ws") && isPrivateHost(url.host)
    }

    /**
     * Normalizes a full URL or a bare host. Bare hosts get HTTPS unless they
     * are a private address, and an explicit cleartext public URL is rejected.
     */
    fun normalizeBaseUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val candidate = if ("://" in trimmed) {
            trimmed
        } else {
            val authority = trimmed.substringBefore('/')
            val host = if (authority.startsWith("[")) {
                authority.substringBefore(']') + "]"
            } else {
                authority.substringBefore(':')
            }
            (if (isPrivateHost(host)) "http://" else "https://") + trimmed
        }
        var url = candidate.toHttpUrlOrNull() ?: return null
        if (url.scheme != "http" && url.scheme != "https") return null
        if (url.host.isBlank()) return null
        if (url.scheme == "http" && !isPrivateHost(url.host)) {
            if ("://" in trimmed) return null
            url = url.newBuilder().scheme("https").build()
        }
        return url.newBuilder()
            .query(null)
            .fragment(null)
            .build()
            .toString()
            .trimEnd('/')
    }

    fun isGistUrl(raw: String): Boolean {
        val url = raw.trim().toHttpUrlOrNull() ?: return false
        return url.scheme == "https" &&
            url.host.equals("gist.githubusercontent.com", ignoreCase = true) &&
            url.port == 443 &&
            url.username.isEmpty() &&
            url.password.isEmpty() &&
            url.encodedPath.startsWith("/")
    }
}
