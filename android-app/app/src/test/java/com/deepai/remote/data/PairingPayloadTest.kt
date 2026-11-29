package com.deepai.remote.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingPayloadTest {
    private val token = "unit-test-token-placeholder"

    @Test
    fun parsesQrPayloadAndNormalizesTrailingSlashes() {
        val payload = PairingPayload.parse(
            """
            {
              "localUrl": "http://192.0.2.10:8080/",
              "publicUrl": "https://example.trycloudflare.com/",
              "token": "$token"
            }
            """.trimIndent(),
        )

        assertNotNull(payload)
        assertEquals("http://192.0.2.10:8080", payload!!.localUrl)
        assertEquals("https://example.trycloudflare.com", payload.publicUrl)
        assertEquals(token, payload.token)
    }

    @Test
    fun bareLanHostDefaultsToHttp() {
        assertEquals("http://192.0.2.10:8080", PairingPayload.normalizeBaseUrl("192.0.2.10:8080"))
        assertEquals("http://localhost:8080", PairingPayload.normalizeBaseUrl("localhost:8080"))
        assertEquals("http://deepai.local:8080", PairingPayload.normalizeBaseUrl("deepai.local:8080"))
    }

    @Test
    fun publicHostDefaultsToHttps() {
        assertEquals("https://bridge.example.com", PairingPayload.normalizeBaseUrl("bridge.example.com"))
    }

    @Test
    fun stripsQueryAndFragment() {
        assertEquals(
            "http://192.0.2.10:8080",
            PairingPayload.normalizeBaseUrl("http://192.0.2.10:8080/?token=secret#frag"),
        )
    }

    @Test
    fun acceptsPayloadWithoutPublicUrl() {
        val payload = PairingPayload.parse(
            """{"localUrl":"http://198.51.100.5:8080","token":"$token"}""",
        )
        assertNotNull(payload)
        assertNull(payload!!.publicUrl)
    }

    @Test
    fun rejectsMissingOrShortToken() {
        assertNull(PairingPayload.parse("""{"localUrl":"http://198.51.100.5:8080","token":""}"""))
        assertNull(PairingPayload.parse("""{"localUrl":"http://198.51.100.5:8080","token":"short"}"""))
        assertTrue(PairingPayload.MIN_TOKEN_LENGTH >= 16)
    }

    @Test
    fun rejectsMalformedAndNonJsonPayloads() {
        assertNull(PairingPayload.parse("not a qr payload"))
        assertNull(PairingPayload.parse("""{"localUrl":"","token":"$token"}"""))
        assertNull(PairingPayload.parse("""{"localUrl":"ftp://example.com","token":"$token"}"""))
    }
}
