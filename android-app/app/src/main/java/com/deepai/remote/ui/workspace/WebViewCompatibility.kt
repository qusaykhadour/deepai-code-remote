package com.deepai.remote.ui.workspace

internal const val VIEWPORT_REPAIR_STYLE_ID = "deepai-viewport-repair"
internal const val WORKSPACE_LAYOUT_STYLE_ID = "deepai-workspace-layout"

private val CHROME_VERSION = Regex("Chrome/([0-9.]+)")
private val ANDROID_VERSION_SAFE = Regex("[^0-9A-Za-z._-]")

/**
 * Android WebView exposes a `wv` product token and a `Version/4.0` prefix in its
 * default user agent. Some desktop shells key their layout or feature detection
 * on that difference, so present a regular Android Chrome user agent instead.
 */
internal fun standardChromeUserAgent(defaultUserAgent: String, androidVersion: String): String {
    val chromeVersion = CHROME_VERSION.find(defaultUserAgent)
        ?.groupValues
        ?.getOrNull(1)
        ?.takeIf { it.isNotBlank() }
        ?: "131.0.0.0"
    val android = androidVersion
        .trim()
        .replace(ANDROID_VERSION_SAFE, "")
        .ifBlank { "10" }
    return "Mozilla/5.0 (Linux; Android " + android + "; K) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/" + chromeVersion + " Mobile Safari/537.36"
}

/**
 * Some Android WebView builds report every CSS viewport unit (`vh`, `dvh` and
 * `svh`) as zero while `window.innerHeight` still has the real height. A shell
 * that sizes itself with `h-dvh` then collapses to zero and looks black. Set an
 * explicit pixel height and keep it in sync with the actual viewport.
 */
internal fun viewportRepairScript(): String = """
(function () {
  var style = document.getElementById('$VIEWPORT_REPAIR_STYLE_ID');
  if (!style) {
    style = document.createElement('style');
    style.id = '$VIEWPORT_REPAIR_STYLE_ID';
    (document.head || document.documentElement).appendChild(style);
  }
  style.textContent = 'html,body,#root{height:var(--deepai-viewport-height)!important;min-height:var(--deepai-viewport-height)!important}' +
    '[class*="h-dvh"]{height:var(--deepai-viewport-height)!important}' +
    '[class*="min-h-svh"]{min-height:var(--deepai-viewport-height)!important}';
  var scheduled = false;
  function apply() {
    scheduled = false;
    var height = Math.round(window.innerHeight || 0);
    if (!height || height < 200) height = Math.round(document.documentElement.clientHeight || 0);
    if (!height || height < 200) return;
    var value = height + 'px';
    var root = document.documentElement;
    root.style.setProperty('--deepai-viewport-height', value);
    var roots = [root, document.body, document.getElementById('root')];
    var full = document.querySelectorAll('[class*="h-dvh"]');
    var minimums = document.querySelectorAll('[class*="min-h-svh"]');
    var i;
    for (i = 0; i < roots.length; i++) {
      if (roots[i]) roots[i].style.setProperty('height', value, 'important');
    }
    for (i = 0; i < full.length; i++) {
      full[i].style.setProperty('height', value, 'important');
    }
    for (i = 0; i < minimums.length; i++) {
      minimums[i].style.setProperty('min-height', value, 'important');
    }
  }
  function schedule() {
    if (scheduled) return;
    scheduled = true;
    window.requestAnimationFrame(apply);
  }
  function install() {
    if (window.__deepaiViewportRepairInstalled) {
      apply();
      return;
    }
    window.__deepaiViewportRepairInstalled = true;
    window.addEventListener('resize', schedule, { passive: true });
    window.addEventListener('orientationchange', schedule, { passive: true });
    if (window.visualViewport) {
      window.visualViewport.addEventListener('resize', schedule, { passive: true });
    }
    new MutationObserver(schedule).observe(document.documentElement, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ['class']
    });
    apply();
  }
  install();
})();
""".trimIndent()

/**
 * Workspace-only layout repairs. Keep every selector inside the chat workspace:
 * global dialog, popover and portal containers must not be touched because the
 * desktop shell renders full-screen covers there.
 */
internal fun workspaceLayoutScript(): String = """
(function () {
  var style = document.getElementById('$WORKSPACE_LAYOUT_STYLE_ID');
  if (!style) {
    style = document.createElement('style');
    style.id = '$WORKSPACE_LAYOUT_STYLE_ID';
    (document.head || document.documentElement).appendChild(style);
  }
  style.textContent = `
/* Scoped workspace repairs only. */
[data-workspace-tab-strip],
[data-workspace-tab-strip] [role="tablist"],
[data-workspace-tab-strip] [data-workspace-tab],
[data-workspace-tab-strip] [data-workspace-tab-member],
[data-workspace-tab-strip] button[role="tab"] {
  direction: ltr !important;
  min-width: 0 !important;
}

[data-workspace-tab-strip] button[role="tab"] {
  overflow: hidden !important;
  padding-inline: 6px 28px !important;
  box-sizing: border-box !important;
}

[data-workspace-tab-strip] [class*="workspace-tab-title"] {
  display: block !important;
  min-width: 0 !important;
  max-width: 100% !important;
  overflow: hidden !important;
  text-overflow: ellipsis !important;
  white-space: nowrap !important;
}

[data-workspace-tab-strip] [class*="workspace-tab-close"] {
  position: absolute !important;
  left: auto !important;
  right: 4px !important;
  inset-inline-start: auto !important;
  inset-inline-end: 4px !important;
  top: 50% !important;
  translate: 0 0 !important;
  transform: translateY(-50%) !important;
  z-index: 3 !important;
}

@media (max-width: 480px) {
  [data-workspace-tab-strip] [class*="workspace-tab-icon"] {
    display: none !important;
  }
  [data-workspace-tab-strip] button[role="tab"] {
    padding-inline: 8px 32px !important;
  }
}

/* Conversation prose only. */
[data-message-id] p,
[data-message-id] li,
[data-message-id] blockquote,
[data-message-id] h1,
[data-message-id] h2,
[data-message-id] h3,
[data-message-id] h4,
[data-message-id] h5,
[data-message-id] h6 {
  unicode-bidi: plaintext !important;
}

/* Landscape: one-line editor and a compact footer, no activity/context bands. */
@media (max-height: 450px) {
  [data-slot="composer-shell"] [data-slot="composer-banner-attachment"],
  [data-slot="composer-shell"] [data-slot="composer-context-strip"] {
    display: none !important;
  }

  [data-slot="composer-shell"] [data-chat-composer-main-surface] > div > div.relative {
    padding: 4px 12px 2px !important;
  }

  [data-slot="composer-shell"] [data-testid="composer-editor"],
  [data-slot="composer-shell"] textarea {
    min-height: 36px !important;
    max-height: 64px !important;
    margin: 0 !important;
    padding: 2px 4px !important;
    line-height: 20px !important;
    overflow-y: auto !important;
  }

  [data-slot="composer-shell"] [data-chat-composer-main-surface] > div > div.flex {
    padding: 4px 8px !important;
    min-height: 36px !important;
  }
}

/* Narrow portrait: put the model row on its own line instead of collapsing the name. */
@media (max-width: 420px) and (orientation: portrait) {
  [data-slot="composer-context-strip"] {
    flex-wrap: wrap !important;
    overflow: visible !important;
    padding: 16px 4px 3px !important;
    row-gap: 1px !important;
  }

  [data-slot="composer-context-strip"] > div:nth-child(3) {
    order: 3;
    flex: 1 1 100% !important;
    max-width: 100% !important;
    overflow: visible !important;
    gap: 0 !important;
  }

  [data-slot="composer-context-strip"] > div:nth-child(4) {
    order: 2;
  }

  [data-slot="composer-context-strip"] [data-chat-provider-model-picker-label] {
    width: auto !important;
    min-width: 0 !important;
    max-width: 137px !important;
  }
}
`;
  function applyDirections() {
    var strip = document.querySelector('[data-workspace-tab-strip]');
    if (strip && strip.getAttribute('dir') !== 'ltr') {
      strip.setAttribute('dir', 'ltr');
    }
    var nodes = document.querySelectorAll('[data-message-id] p, [data-message-id] li, [data-message-id] blockquote, [data-message-id] h1, [data-message-id] h2, [data-message-id] h3, [data-message-id] h4, [data-message-id] h5, [data-message-id] h6');
    for (var i = 0; i < nodes.length; i++) {
      if (nodes[i].getAttribute('dir') !== 'auto') {
        nodes[i].setAttribute('dir', 'auto');
      }
    }
  }
  var scheduled = false;
  function schedule() {
    if (scheduled) return;
    scheduled = true;
    window.requestAnimationFrame(function () {
      scheduled = false;
      applyDirections();
    });
  }
  function install() {
    if (!window.__deepaiWorkspaceLayoutInstalled) {
      window.__deepaiWorkspaceLayoutInstalled = true;
      new MutationObserver(schedule).observe(document.documentElement, {
        childList: true,
        subtree: true
      });
      window.addEventListener('resize', schedule, { passive: true });
      window.addEventListener('orientationchange', schedule, { passive: true });
    }
    applyDirections();
  }
  install();
})();
""".trimIndent()
