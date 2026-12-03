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
    fun workspaceLayoutRepairsTargetOnlyWorkspaceSurfaces() {
        val script = workspaceLayoutScript()
        assertTrue(script.contains("deepai-workspace-layout"))
        assertTrue(script.contains("[data-workspace-tab-strip]"))
        assertTrue(script.contains("[data-message-id] p"))
        assertTrue(script.contains("unicode-bidi: plaintext"))
        assertTrue(script.contains("MutationObserver"))
        assertTrue(script.contains("childList: true"))
        assertFalse(script.contains("attributes: true"))
    }

    @Test
    fun workspaceLayoutKeepsTheTabTitleAwayFromTheCloseButton() {
        val script = workspaceLayoutScript()
        assertTrue(script.contains("text-overflow: ellipsis"))
        assertTrue(script.contains("padding-inline: 8px 32px"))
        assertTrue(script.contains("right: 4px"))
        assertTrue(script.contains("translate: 0 0"))
        assertTrue(script.contains("setAttribute('dir', 'ltr')"))
    }

    @Test
    fun workspaceLayoutCompactsTheLandscapeComposer() {
        val script = workspaceLayoutScript()
        assertTrue(script.contains("@media (max-height: 450px)"))
        assertTrue(script.contains("min-height: 36px"))
        assertTrue(script.contains("max-height: 64px"))
        assertTrue(script.contains("padding: 4px 12px 2px"))
        assertTrue(script.contains("[data-slot=\"composer-context-strip\"]"))
        assertTrue(script.contains("display: none"))
    }

    @Test
    fun workspaceLayoutWrapsThePortraitComposerInsteadOfClippingIt() {
        val script = workspaceLayoutScript()
        assertTrue(script.contains("@media (max-width: 420px) and (orientation: portrait)"))
        assertTrue(script.contains("flex-wrap: wrap"))
        assertTrue(script.contains("max-width: 137px"))
        assertTrue(script.contains("[data-chat-provider-model-picker-label]"))
    }

    @Test
    fun workspaceLayoutMarksOnlyConversationProseAsAutoDirection() {
        val script = workspaceLayoutScript()
        assertTrue(script.contains("setAttribute('dir', 'auto')"))
        assertTrue(script.contains("[data-message-id] blockquote"))
        assertTrue(script.contains("[data-message-id] h1"))
        assertTrue(script.contains("[data-message-id] h6"))
    }

    @Test
    fun workspaceLayoutNeverTouchesPortalDialogOrPopoverContainers() {
        val script = workspaceLayoutScript()
        assertFalse(script.contains("[role=\"dialog\"]"))
        assertFalse(script.contains("data-slot=\"dialog\""))
        assertFalse(script.contains("data-slot=\"popover\""))
        assertFalse(script.contains("#root"))
        assertFalse(script.contains("position: fixed"))
        assertFalse(script.contains("body {"))
    }
}