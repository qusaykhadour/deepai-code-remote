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
  var mobileQuery = '(max-width: 700px), (max-height: 450px)';
  var style = document.getElementById(styleId);
  if (!style) {
    style = document.createElement('style');
    style.id = styleId;
    (document.head || document.documentElement).appendChild(style);
  }
  style.textContent = [
    '@media (max-width: 700px), (max-height: 450px) {',
    'html,body{max-width:100vw!important;overflow-x:hidden!important}',
    'header[data-chat-header]{width:100%!important;max-width:100vw!important}',
    '[data-workspace-tab-strip],[data-workspace-tab-strip] *{direction:ltr!important;unicode-bidi:isolate!important}',
    '[data-workspace-tab-strip]{--workspace-tabs-width:100%!important;flex:1 1 auto!important;min-width:0!important;max-width:100%!important;height:36px!important;max-height:36px!important;padding:0!important;overflow:hidden!important;isolation:isolate!important}',
    '[data-workspace-tab-strip] [role="tablist"]{flex:1 1 auto!important;width:100%!important;min-width:0!important;max-width:none!important;height:32px!important;margin:0!important;padding:0!important;gap:4px!important;overflow-x:auto!important;overflow-y:hidden!important;scrollbar-width:none!important;scroll-snap-type:x mandatory!important}',
    '[data-workspace-tab-strip] [role="tablist"]::-webkit-scrollbar{display:none!important}',
    '[data-workspace-tab-strip] > button{flex:0 0 24px!important;width:24px!important;min-width:24px!important;padding:0!important}',
    '[data-workspace-tab]{flex:0 0 100%!important;width:100%!important;min-width:0!important;max-width:100%!important;height:32px!important;min-height:32px!important;max-height:32px!important;overflow:hidden!important;scroll-snap-align:start!important}',
    '[data-workspace-tab-member]{display:flex!important;align-items:center!important;width:100%!important;height:32px!important;gap:0!important;min-width:0!important;overflow:hidden!important}',
    '[class*="workspace-tab-select"]{display:flex!important;align-items:center!important;flex:1 1 auto!important;width:auto!important;min-width:0!important;padding-right:0!important;overflow:hidden!important}',
    '[class*="workspace-tab-title"]{display:block!important;flex:1 1 auto!important;min-width:0!important;max-width:100%!important;overflow:hidden!important;text-overflow:ellipsis!important;white-space:nowrap!important;text-align:left!important}',
    '[class*="workspace-tab-running"]{display:none!important}',
    '[class*="workspace-tab-close"]{position:static!important;display:grid!important;flex:0 0 18px!important;width:18px!important;height:18px!important;margin-left:1px!important;opacity:1!important}',
    '[class*="workspace-tab-title"]{direction:rtl!important;text-align:right!important;unicode-bidi:plaintext!important}',
    'header[data-chat-header]{height:40px!important;min-height:40px!important;max-height:40px!important;-webkit-app-region:no-drag!important}',
    '[data-chat-header] > div[class*="pr-12"]{pointer-events:none!important}',
    '[data-chat-header] > div[class*="pr-12"] [data-workspace-tab-strip],[data-chat-header] > div[class*="pr-12"] [data-workspace-tab],[data-chat-header] > div[class*="pr-12"] button{pointer-events:auto!important}',
    '[data-workspace-titlebar-controls]{position:fixed!important;top:calc(env(safe-area-inset-top,0px) + 4px)!important;right:4px!important;left:auto!important;z-index:120!important;width:36px!important;max-width:36px!important;height:36px!important;max-height:36px!important;pointer-events:auto!important}',
    '[data-workspace-titlebar-controls] button{width:32px!important;height:32px!important;min-width:32px!important;min-height:32px!important}',
    '[aria-label^="Thread actions for"]{margin-right:40px!important;position:relative!important;z-index:40!important}',
    '[data-workspace-titlebar-controls],[data-workspace-titlebar-controls] button,[data-workspace-tab-strip] button,.dropdown-glass.fixed{-webkit-app-region:no-drag!important}',
    '.dropdown-glass.fixed{width:96vw!important;min-width:0!important;max-width:96vw!important}',
    '[role="dialog"]:not([data-slot="sidebar"]):not([data-slot="popover-popup"]),[role="menu"],[data-slot="sheet-content"],[data-slot="drawer-content"],.dropdown-glass.fixed{position:fixed!important;z-index:10000!important;max-width:96vw!important;max-height:85vh!important;overflow:auto!important;overscroll-behavior:contain!important}',
    '[data-slot="popover-positioner"]{position:fixed!important;z-index:10000!important;max-width:96vw!important;max-height:85vh!important;height:auto!important;min-height:0!important}',
    '[data-slot="popover-popup"]{width:100%!important;max-width:100%!important;max-height:85vh!important;height:auto!important;overflow:auto!important;overscroll-behavior:contain!important}',
    '[data-thread-details-card]{width:100%!important;max-height:85vh!important;overflow:auto!important}',
    '[data-slot="sidebar"]{z-index:10000!important;max-width:96vw!important;max-height:100dvh!important;overflow:hidden!important}',
    '[data-slot="sidebar"] [data-slot="scroll-area-viewport"]{overflow-y:auto!important;overflow-x:hidden!important;overscroll-behavior:contain!important}',
    '[data-slot="sidebar"] [data-slot="sidebar-menu-sub-button"]{max-width:100%!important;overflow:hidden!important}',
    '[data-slot="sidebar"] [data-slot="sidebar-menu-sub-button"] span{min-width:0!important;overflow:hidden!important;text-overflow:ellipsis!important;white-space:nowrap!important}',
    '[data-slot="sidebar"] [role="status"]{pointer-events:none!important}',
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
    '[data-chat-composer-surface] [contenteditable="true"]{width:100%!important;min-width:0!important;min-height:24px!important;max-height:96px!important;font-size:14px!important;line-height:1.35!important}',
    '.deepai-mobile-attach{display:inline-flex!important;align-items:center!important;justify-content:center!important;width:28px!important;height:28px!important;min-width:28px!important;padding:0!important;margin:0 2px 0 0!important;border:1px solid transparent!important;border-radius:999px!important;background:transparent!important;color:inherit!important;font-size:20px!important;line-height:1!important;-webkit-tap-highlight-color:transparent!important}',
    '.deepai-mobile-attach:active{background:rgba(127,127,127,.18)!important}',
    '[data-message-id] :is(p,li,blockquote),[data-message] :is(p,li,blockquote),article :is(p,li,blockquote){unicode-bidi:plaintext!important;text-align:start!important}',
    '[data-message-id] .chat-markdown,[data-message] .chat-markdown{unicode-bidi:isolate!important}',
    '.chat-markdown pre,.chat-markdown pre *,.chat-markdown [data-inline-code]{direction:ltr!important;unicode-bidi:isolate!important;text-align:left!important}',
    '}',
    '@media (max-height: 450px) {',
    '[data-slot="sidebar"]{width:224px!important;max-width:40vw!important;height:100dvh!important}',
    '[data-slot="sidebar"] [data-slot="sidebar-inner"]{height:100dvh!important;min-height:0!important}',
    '[data-slot="sidebar"] [data-slot="sidebar-inner"]>div:first-child{height:32px!important;min-height:32px!important}',
    '[data-slot="sidebar"] [data-slot="sidebar-inner"]>div:nth-child(2){height:32px!important;min-height:32px!important;padding-left:8px!important;padding-right:8px!important}',
    '[data-slot="sidebar"] [data-slot="sidebar-group"]{padding:2px 6px!important}',
    '[data-slot="sidebar"] [data-slot="sidebar-footer"]{padding:2px 6px!important;gap:2px!important;max-height:42px!important;overflow:hidden!important}',
    '[data-slot="sidebar"] [data-slot="scroll-area-viewport"]{flex:1 1 auto!important;min-height:0!important;overflow-y:auto!important;scrollbar-width:thin!important}',
    '[data-chat-composer-surface]{border-radius:14px!important}',
    '[data-chat-composer-body]{padding:4px 8px 2px!important}',
    '[data-chat-composer-body] [contenteditable="true"]{min-height:24px!important;max-height:72px!important;font-size:13px!important;line-height:1.3!important}',
    '[data-chat-composer-footer]{flex-wrap:nowrap!important;align-items:center!important;gap:4px!important;padding:2px 8px 4px!important;min-height:34px!important;overflow:hidden!important}',
    '[data-chat-composer-controls="left"]{order:0!important;flex:0 1 auto!important;width:auto!important;min-width:0!important;gap:2px!important;overflow:hidden!important}',
    '[data-chat-composer-actions="right"]{order:2!important;flex:0 0 auto!important;margin-left:auto!important}',
    '[data-chat-composer-controls="left"] [data-composer-control-label]{max-width:72px!important;overflow:hidden!important;text-overflow:ellipsis!important;white-space:nowrap!important}',
    '[data-chat-resting-composer-controls-host]{order:1!important;flex:1 1 auto!important;width:auto!important;max-width:none!important;min-width:0!important}',
    '[data-chat-composer-resting-controls]{min-width:0!important}',
    '[data-slot="composer-context-strip"]{margin-top:-2px!important;min-height:26px!important;height:26px!important;flex-wrap:nowrap!important;padding:0 6px!important;overflow:hidden!important;width:calc(100% - 12px)!important}',
    '[data-slot="composer-context-strip"] [data-composer-label]{max-width:110px!important}',
    '[data-composer-model-trait-label]{display:none!important}',
    '[data-composer-model-rate]{display:none!important}',
    '[data-workspace-tab]{flex:1 1 0!important;width:auto!important;min-width:0!important;max-width:180px!important}',
    '}',
  ].join('');

  function isMobile() {
    return window.matchMedia(mobileQuery).matches || window.innerWidth <= 700 || window.innerHeight <= 450;
  }

  function applyDirection() {
    if (!isMobile()) return;
    var shell = document.querySelectorAll('[data-workspace-tab-strip],[data-workspace-titlebar-controls],[data-chat-header]');
    var i;
    for (i = 0; i < shell.length; i++) {
      if (shell[i].getAttribute('dir') !== 'ltr') shell[i].setAttribute('dir', 'ltr');
      shell[i].style.setProperty('direction', 'ltr', 'important');
    }
    var stale = document.querySelectorAll('[data-workspace-tab-strip] [dir="auto"],[data-workspace-titlebar-controls] [dir="auto"]');
    for (i = 0; i < stale.length; i++) stale[i].removeAttribute('dir');
    var roots = document.querySelectorAll('.chat-markdown[dir="auto"]');
    for (i = 0; i < roots.length; i++) roots[i].removeAttribute('dir');
    var nodes = document.querySelectorAll('[data-message-id] p,[data-message-id] li,[data-message-id] blockquote,[data-message] p,[data-message] li,[data-message] blockquote,article p,article li');
    for (i = 0; i < nodes.length; i++) {
      if (nodes[i].getAttribute('dir') !== 'auto') nodes[i].setAttribute('dir', 'auto');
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

  function setImportant(element, property, value) {
    if (element.style.getPropertyValue(property) !== value) {
      element.style.setProperty(property, value, 'important');
    }
  }

  function isInsideSidebar(element) {
    return !!(element.closest && element.closest('[data-slot="sidebar"]'));
  }

  function prepareOverlay(element) {
    if (!isVisible(element) || isInsideSidebar(element)) return;
    if (element.matches('[data-slot="popover-popup"],[data-thread-details-card]')) return;
    setImportant(element, 'position', 'fixed');
    setImportant(element, 'z-index', '10000');
    setImportant(element, 'max-width', '96vw');
    setImportant(element, 'max-height', '85vh');
    setImportant(element, 'overflow', 'auto');
    if (element.matches('[data-slot="popover-positioner"]')) {
      setImportant(element, 'left', '2vw');
      setImportant(element, 'right', 'auto');
      setImportant(element, 'width', '96vw');
      setImportant(element, 'overflow', 'visible');
      if (element.getAttribute('data-side') === 'top') {
        setImportant(element, 'top', 'auto');
        setImportant(element, 'bottom', 'calc(env(safe-area-inset-bottom, 0px) + 12px)');
      } else {
        setImportant(element, 'top', 'calc(env(safe-area-inset-top, 0px) + 48px)');
        setImportant(element, 'bottom', 'auto');
      }
    }
  }

  function clampPopup(element, move) {
    if (!isVisible(element) || isInsideSidebar(element)) return;
    var box = element.getBoundingClientRect();
    var width = window.innerWidth;
    var height = window.innerHeight;
    var maxWidth = Math.round(width * 0.96);
    if (box.width > maxWidth) {
      setImportant(element, 'max-width', maxWidth + 'px');
      box = element.getBoundingClientRect();
    }
    if (move && (window.getComputedStyle(element).position === 'fixed' || window.getComputedStyle(element).position === 'absolute')) {
      var left = box.left;
      if (box.right > width - 8) left = width - 8 - box.width;
      if (left < 8) left = 8;
      if (Math.abs(left - box.left) > 1) {
        setImportant(element, 'left', left + 'px');
        setImportant(element, 'right', 'auto');
      }
      if (box.top < 8) setImportant(element, 'top', '8px');
      if (box.bottom > height - 8) {
        var available = Math.max(160, height - Math.max(8, box.top) - 8);
        setImportant(element, 'max-height', available + 'px');
        setImportant(element, 'overflow', 'auto');
      }
    }
  }

  function clampPopovers() {
    if (!isMobile()) return;
    var overlays = document.querySelectorAll('[data-slot="popover-positioner"],[role="menu"],[role="dialog"]:not([data-slot="popover-popup"]):not([data-slot="sidebar"]),[data-slot="sheet-content"],[data-slot="drawer-content"],.dropdown-glass.fixed');
    var i;
    for (i = 0; i < overlays.length; i++) {
      prepareOverlay(overlays[i]);
      clampPopup(overlays[i], overlays[i].matches('[data-slot="popover-positioner"],[role="menu"],.dropdown-glass.fixed,[data-thread-details-card]'));
    }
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
