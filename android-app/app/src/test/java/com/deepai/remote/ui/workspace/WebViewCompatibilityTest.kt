package com.deepai.remote.ui.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewCompatibilityTest {
    @Test
    fun presentsAStandardAndroidChromeUserAgent() {
        val webView = "Mozilla/5.0 (Linux; Android 16; 23090RA98C Build/BP2A.250605.031.A3; wv) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/157.0.8103.52 " +
            "Mobile Safari/537.36"

        val userAgent = standardChromeUserAgent(webView, "16")

        assertEquals(
            "Mozilla/5.0 (Linux; Android 16; K) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/157.0.8103.52 Mobile Safari/537.36",
            userAgent,
        )
        assertFalse(userAgent.contains("; wv"))
        assertFalse(userAgent.contains("Version/4.0"))
    }

    @Test
    fun fallsBackWhenTheWebViewOmitsAChromeVersion() {
        val userAgent = standardChromeUserAgent("unknown", "")
        assertTrue(userAgent.contains("Chrome/131.0.0.0"))
        assertTrue(userAgent.contains("Android 10"))
    }

    @Test
    fun removesUnsafeCharactersFromTheAndroidVersion() {
        val userAgent = standardChromeUserAgent("Chrome/120.0.0.0", "16; evil")
        assertTrue(userAgent.contains("Android 16evil; K"))
    }

    @Test
    fun viewportRepairTargetsTheCollapsedDvhShell() {
        val script = viewportRepairScript()
        assertTrue(script.contains("deepai-viewport-repair"))
        assertTrue(script.contains("--deepai-viewport-height"))
        assertTrue(script.contains("window.innerHeight"))
        assertTrue(script.contains("h-dvh"))
    }

    @Test
    fun workspaceRepairTargetsPhoneOverlaysAndComposer() {
        val script = workspaceUiRepairScript()
        assertTrue(script.contains("deepai-workspace-mobile-repair"))
        assertTrue(script.contains("96vw"))
        assertTrue(script.contains("max-height:85vh"))
        assertTrue(script.contains("max-height: 450px"))
        assertTrue(script.contains("data-slot=\"popover-positioner\""))
        assertTrue(script.contains("text-overflow:ellipsis"))
        assertTrue(script.contains("composer-context-strip"))
        assertTrue(script.contains("window.innerHeight <= 450"))
    }

    @Test
    fun workspaceRepairKeepsBidiScopeOnMessageContent() {
        val script = workspaceUiRepairScript()
        assertTrue(script.contains("[data-message-id] p"))
        assertTrue(script.contains("article p"))
        assertTrue(script.contains("removeAttribute('dir')"))
        assertTrue(script.contains("data-workspace-tab-strip"))
    }
}
