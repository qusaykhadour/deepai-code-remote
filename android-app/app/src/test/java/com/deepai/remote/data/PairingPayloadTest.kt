package com.deepai.remote.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingPayloadTest {
    private val testValue = "unit-test-value-placeholder"

    @Test
    fun parsesQrPayloadAndNormalizesTrailingSlashes() {
        val payload = PairingPayload.parse(
            """
            {
              "localUrl": "http://deepai.local:8080/",
              "publicUrl": "https://example.trycloudflare.com/",
              "token": "$testValue"
            }
            """.trimIndent(),
        )

        assertNotNull(payload)
        assertEquals("http://deepai.local:8080", payload!!.localUrl)
        assertEquals("https://example.trycloudflare.com", payload.publicUrl)
        assertEquals(testValue, payload.token)
    }

    @Test
    fun bareLanHostDefaultsToHttp() {
        assertEquals("http://deepai.local:8080", PairingPayload.normalizeBaseUrl("deepai.local:8080"))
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
            "http://deepai.local:8080",
            PairingPayload.normalizeBaseUrl("http://deepai.local:8080/?token=secret#frag"),
        )
    }

    @Test
    fun acceptsPayloadWithoutPublicUrl() {
        val payload = PairingPayload.parse(
            """{"localUrl":"http://deepai.local:8080","token":"$testValue"}""",
        )
        assertNotNull(payload)
        assertNull(payload!!.publicUrl)
    }

    @Test
    fun cloudOnlyPayloadKeepsCloudMode() {
        val payload = PairingPayload.parse(
            """{"protocol":3,"publicUrl":"https://bridge.example.com","token":"$testValue"}""",
        )
        assertNotNull(payload)
        assertEquals("", payload!!.localUrl)
        assertEquals("https://bridge.example.com", payload.publicUrl)
        assertEquals(BridgeMode.CLOUD, payload.bridgeEndpoints().single().mode)
    }

    @Test
    fun rejectsOldPairingProtocol() {
        assertNull(
            PairingPayload.parse(
                """{"protocol":1,"localUrl":"http://deepai.local:8080","token":"$testValue"}""",
            ),
        )
    }

    @Test
    fun rejectsMissingOrShortToken() {
        assertNull(PairingPayload.parse("""{"localUrl":"http://deepai.local:8080","token":""}"""))
        assertNull(PairingPayload.parse("""{"localUrl":"http://deepai.local:8080","token":"short"}"""))
        assertTrue(PairingPayload.MIN_TOKEN_LENGTH >= 16)
    }

    @Test
    fun rejectsPublicHttpAndAcceptsPrivateHosts() {
        assertNull(PairingPayload.normalizeBaseUrl("http://198.51.100.5:8080"))
        assertEquals(
            "http://127.0.0.1:8080",
            PairingPayload.normalizeBaseUrl("http://127.0.0.1:8080"),
        )
        assertEquals(
            "https://bridge.example.com",
            PairingPayload.normalizeBaseUrl("https://bridge.example.com"),
        )
    }

    @Test
    fun keepsOnlyAValidHttpsGistUrl() {
        val valid = PairingPayload(
            localUrl = "http://deepai.local:8080",
            gistRawUrl = "https://gist.githubusercontent.com/user/id/raw/pairing.json",
            token = testValue,
        ).normalized()
        assertNotNull(valid)
        assertEquals("https://gist.githubusercontent.com/user/id/raw/pairing.json", valid!!.gistRawUrl)

        val invalid = PairingPayload(
            localUrl = "http://deepai.local:8080",
            gistRawUrl = "https://example.com/pairing.json",
            token = testValue,
        ).normalized()
        assertNotNull(invalid)
        assertNull(invalid!!.gistRawUrl)

        val credentialed = PairingPayload(
            localUrl = "http://deepai.local:8080",
            gistRawUrl = "https://user:pass@gist.githubusercontent.com/user/id/raw/pairing.json",
            token = testValue,
        ).normalized()
        assertNotNull(credentialed)
        assertNull(credentialed!!.gistRawUrl)
    }

    @Test
    fun rejectsMalformedAndNonJsonPayloads() {
        assertNull(PairingPayload.parse("not a qr payload"))
        assertNull(PairingPayload.parse("""{"localUrl":"","token":"$testValue"}"""))
        assertNull(PairingPayload.parse("""{"localUrl":"ftp://example.com","token":"$testValue"}"""))
    }
}