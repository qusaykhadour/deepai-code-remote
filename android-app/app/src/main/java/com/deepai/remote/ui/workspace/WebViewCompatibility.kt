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

private const val WORKSPACE_UI_STYLE_ID = "deepai-workspace-mobile-repair"

/**
 * The desktop workspace is usable on a phone, but a few of its overlays assume
 * a mouse-sized viewport: the thread menu opens past the right edge, the
 * details card floats partly off screen, and the compact composer hides the
 * model name. Repair those cases from the WebView without forking the desktop
 * application.
 */
internal fun workspaceUiRepairScript(): String = """
(function () {
  var styleId = '$WORKSPACE_UI_STYLE_ID';
  var mobileQuery = '(max-width: 700px)';
  var style = document.getElementById(styleId);
  if (!style) {
    style = document.createElement('style');
    style.id = styleId;
    (document.head || document.documentElement).appendChild(style);
  }
  style.textContent = [
    '@media (max-width: 700px) {',
    'html,body{max-width:100vw!important;overflow-x:hidden!important}',
    'header[data-chat-header]{width:100%!important;max-width:100vw!important}',
    '[data-workspace-tab-strip]{--workspace-tabs-width:100%!important;flex:1 1 auto!important;min-width:0!important;max-width:100%!important;overflow:hidden!important}',
    '[data-workspace-tab-strip] [role="tablist"]{min-width:0!important;max-width:100%!important;overflow-x:auto!important;overflow-y:hidden!important;scrollbar-width:none!important}',
    '[data-workspace-tab-strip] [role="tablist"]::-webkit-scrollbar{display:none!important}',
    '[data-workspace-tab]{flex:0 1 auto!important;min-width:88px!important;max-width:min(180px,calc(100vw - 156px))!important}',
    '[data-workspace-tab-member]{display:flex!important;align-items:center!important;gap:0!important;min-width:0!important;overflow:hidden!important}',
    '[class*="workspace-tab-select"]{flex:1 1 auto!important;width:auto!important;min-width:0!important;padding-right:0!important;overflow:hidden!important}',
    '[class*="workspace-tab-title"]{display:block!important;min-width:0!important;max-width:100%!important;overflow:hidden!important;text-overflow:ellipsis!important;white-space:nowrap!important}',
    '[class*="workspace-tab-running"]{display:none!important}',
    '[class*="workspace-tab-close"]{position:static!important;display:grid!important;flex:0 0 20px!important;width:20px!important;height:20px!important;margin-left:2px!important;opacity:1!important}',
    '[data-workspace-titlebar-controls]{position:fixed!important;top:calc(env(safe-area-inset-top,0px) + 4px)!important;right:4px!important;left:auto!important;z-index:120!important;max-width:44px!important;pointer-events:auto!important}',
    '[data-workspace-titlebar-controls] button{width:32px!important;height:32px!important;min-width:32px!important}',
    '[aria-label^="Thread actions for"]{margin-right:40px!important}',
    '[role="menu"],[role="dialog"],.dropdown-glass.fixed,[data-slot="popover-popup"]{max-width:92vw!important;z-index:2147483000!important}',
    '[data-slot="popover-positioner"]{max-width:92vw!important}',
    '[data-thread-details-card]{max-width:92vw!important}',
    '[data-chat-composer-footer]{flex-wrap:wrap!important;gap:6px 8px!important;row-gap:6px!important;padding-left:10px!important;padding-right:10px!important;overflow:visible!important}',
    '[data-composer-attach]{order:0!important;flex:0 0 32px!important}',
    '[data-chat-composer-controls="left"]{order:2!important;flex:1 1 100%!important;width:100%!important;min-width:0!important;gap:4px!important;margin:0!important;padding:0!important;overflow:visible!important}',
    '[data-chat-composer-actions="right"]{order:1!important;flex:0 0 auto!important;margin-left:auto!important}',
    '[data-chat-resting-composer-controls-host]{order:3!important;flex:1 1 100%!important;width:100%!important;max-width:100%!important;overflow:visible!important}',
    '[data-chat-composer-resting-controls]{width:100%!important;max-width:100%!important}',
    '[data-slot="composer-context-strip"]{flex-wrap:wrap!important;align-items:center!important;gap:4px!important;width:calc(100% - 16px)!important;max-width:100%!important;padding-left:4px!important;padding-right:4px!important;overflow:visible!important}',
    '[data-slot="composer-context-strip"] [data-composer-label]{max-width:160px!important}',
    '[data-slot="composer-context-strip"] [data-composer-label-motion]{max-width:160px!important;opacity:1!important}',
    '[data-slot="composer-context-strip"]>div:last-child{order:2!important;margin-left:auto!important}',
    '[data-composer-model-group]{flex:1 1 auto!important;width:auto!important;min-width:0!important}',
    '[data-chat-provider-model-picker]{width:100%!important;flex:1 1 auto!important;min-width:0!important;max-width:100%!important;justify-content:flex-start!important;margin-left:0!important;padding-left:4px!important;padding-right:4px!important}',
    '[data-chat-provider-model-picker]>span:first-child{flex:1 1 auto!important;min-width:0!important}',
    '[data-chat-provider-model-picker-label]{display:inline-block!important;flex:1 1 0%!important;width:auto!important;min-width:0!important;max-width:100%!important;overflow:hidden!important;text-overflow:ellipsis!important;white-space:nowrap!important}',
    '[data-composer-model-trait-label]{display:inline-block!important;flex:0 0 auto!important;min-width:auto!important}',
    '[data-composer-model-rate]{display:none!important}',
    '[data-composer-runtime-mode]{flex:0 0 32px!important;width:32px!important;min-width:32px!important;padding:0!important}',
    '[data-composer-runtime-mode] [data-composer-control-label]{display:none!important}',
    '[data-chat-composer-body]{padding-left:10px!important;padding-right:10px!important}',
    '[data-chat-composer-surface] [contenteditable="true"]{width:100%!important;min-width:0!important}',
    '.deepai-mobile-attach{display:inline-flex!important;align-items:center!important;justify-content:center!important;width:28px!important;height:28px!important;min-width:28px!important;padding:0!important;margin:0 2px 0 0!important;border:1px solid transparent!important;border-radius:999px!important;background:transparent!important;color:inherit!important;font-size:20px!important;line-height:1!important;-webkit-tap-highlight-color:transparent!important}',
    '.deepai-mobile-attach:active{background:rgba(127,127,127,.18)!important}',
    '.chat-markdown p,.chat-markdown li,.chat-markdown blockquote{unicode-bidi:plaintext!important;text-align:start!important}',
    '.chat-markdown pre,.chat-markdown pre *,.chat-markdown [data-inline-code]{direction:ltr!important;unicode-bidi:isolate!important;text-align:left!important}',
    '}'
  ].join('');

  function isMobile() {
    return window.matchMedia(mobileQuery).matches || window.innerWidth <= 700;
  }

  function applyDirection() {
    if (!isMobile()) return;
    var nodes = document.querySelectorAll('.chat-markdown p,.chat-markdown li,.chat-markdown blockquote,.chat-markdown h1,.chat-markdown h2,.chat-markdown h3,.chat-markdown h4,.chat-markdown td,.chat-markdown th');
    var i;
    for (i = 0; i < nodes.length; i++) {
      if (nodes[i].getAttribute('dir') !== 'auto') nodes[i].setAttribute('dir', 'auto');
    }
    var bodies = document.querySelectorAll('.chat-markdown');
    for (i = 0; i < bodies.length; i++) {
      if (bodies[i].getAttribute('dir') !== 'auto') bodies[i].setAttribute('dir', 'auto');
    }
  }

  function ensureAttachButton() {
    if (!isMobile()) return;
    var strip = document.querySelector('[data-slot="composer-context-strip"]');
    if (!strip) return;
    var custom = strip.querySelector('[data-deepai-mobile-attach]');
    var existing = document.querySelector('[data-composer-attach]');
    if (existing) {
      var box = existing.getBoundingClientRect();
      if (box.width > 2 && box.height > 2) {
        if (custom) custom.remove();
        return;
      }
    }
    if (custom) return;
    var input = document.querySelector('input[type="file"][multiple]') || document.querySelector('input[type="file"]');
    if (!input) return;
    var button = document.createElement('button');
    button.type = 'button';
    button.className = 'deepai-mobile-attach';
    button.setAttribute('data-deepai-mobile-attach', 'true');
    button.setAttribute('aria-label', 'Attach files');
    button.title = 'Attach files';
    button.textContent = '+';
    button.addEventListener('click', function (event) {
      event.preventDefault();
      var current = document.querySelector('input[type="file"][multiple]') || document.querySelector('input[type="file"]');
      if (current) current.click();
    });
    strip.insertBefore(button, strip.firstElementChild);
  }

  function isVisible(element) {
    var box = element.getBoundingClientRect();
    var computed = window.getComputedStyle(element);
    return box.width > 2 && box.height > 2 && computed.display !== 'none' && computed.visibility !== 'hidden';
  }

  function clampPopup(element, move) {
    if (!isVisible(element)) return;
    var box = element.getBoundingClientRect();
    var width = window.innerWidth;
    var height = window.innerHeight;
    var maxWidth = Math.round(width * 0.92);
    if (box.width > maxWidth) {
      element.style.setProperty('max-width', maxWidth + 'px', 'important');
      box = element.getBoundingClientRect();
    }
    if (move && (window.getComputedStyle(element).position === 'fixed' || window.getComputedStyle(element).position === 'absolute')) {
      var left = box.left;
      if (box.right > width - 8) left = width - 8 - box.width;
      if (left < 8) left = 8;
      if (Math.abs(left - box.left) > 1) {
        element.style.setProperty('left', left + 'px', 'important');
        element.style.setProperty('right', 'auto', 'important');
      }
    }
    if (box.bottom > height - 8) {
      var top = Math.max(0, box.top);
      element.style.setProperty('max-height', Math.max(120, height - top - 8) + 'px', 'important');
      element.style.setProperty('overflow-y', 'auto', 'important');
    }
  }

  function clampPopovers() {
    if (!isMobile()) return;
    var menus = document.querySelectorAll('.dropdown-glass.fixed,[role="menu"],[role="dialog"]');
    var i;
    for (i = 0; i < menus.length; i++) {
      clampPopup(menus[i], menus[i].matches('.dropdown-glass.fixed,[role="menu"]'));
    }
    var positioners = document.querySelectorAll('[data-slot="popover-positioner"]');
    for (i = 0; i < positioners.length; i++) clampPopup(positioners[i], true);
    var popups = document.querySelectorAll('[data-slot="popover-popup"]');
    for (i = 0; i < popups.length; i++) clampPopup(popups[i], false);
  }

  var scheduled = false;
  function schedule() {
    if (scheduled) return;
    scheduled = true;
    window.requestAnimationFrame(function () {
      scheduled = false;
      applyDirection();
      ensureAttachButton();
      clampPopovers();
    });
  }

  function install() {
    if (!document.documentElement) return;
    if (window.__deepaiWorkspaceUiRepairInstalled) {
      schedule();
      return;
    }
    window.__deepaiWorkspaceUiRepairInstalled = true;
    window.addEventListener('resize', schedule, { passive: true });
    window.addEventListener('orientationchange', schedule, { passive: true });
    window.addEventListener('scroll', schedule, true);
    if (window.visualViewport) window.visualViewport.addEventListener('resize', schedule, { passive: true });
    new MutationObserver(schedule).observe(document.documentElement, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ['class', 'style', 'data-open', 'data-side', 'dir']
    });
    if (document.readyState === 'loading') {
      document.addEventListener('DOMContentLoaded', schedule, { once: true });
    }
    schedule();
  }

  install();
})();
""".trimIndent()
