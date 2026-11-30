package com.deepai.remote.ui.workspace

internal const val VIEWPORT_REPAIR_STYLE_ID = "deepai-viewport-repair"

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