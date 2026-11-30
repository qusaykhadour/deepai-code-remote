'use strict';

const httpProxy = require('http-proxy');

const CHROME_VERSION = /Chrome\/([0-9.]+)/;
const ANDROID_VERSION = /Android\s+([^;)]+)/;
const UNSAFE_VERSION = /[^0-9A-Za-z._-]/g;

function normalizeUserAgent(value) {
  const userAgent = String(value || '');
  if (!userAgent) return userAgent;
  if (!/\bwv\b/i.test(userAgent) && !/Version\/4\.0/i.test(userAgent)) return userAgent;
  const chrome = CHROME_VERSION.exec(userAgent);
  const android = ANDROID_VERSION.exec(userAgent);
  const chromeVersion = chrome ? chrome[1] : '131.0.0.0';
  const androidVersion = android ? android[1].trim().replace(UNSAFE_VERSION, '') : '';
  return 'Mozilla/5.0 (Linux; Android ' + (androidVersion || '10') + '; K) ' +
    'AppleWebKit/537.36 (KHTML, like Gecko) Chrome/' + chromeVersion + ' Mobile Safari/537.36';
}

function cookieName(value) {
  const index = String(value).indexOf('=');
  return index === -1 ? '' : String(value).slice(0, index).trim();
}

function mergeCookies(browserCookie, backendCookie, bridgeCookieName) {
  const kept = [];
  for (const item of String(browserCookie || '').split(';')) {
    const trimmed = item.trim();
    if (!trimmed) continue;
    const name = cookieName(trimmed);
    if (!name || name === bridgeCookieName || name.startsWith('t3_session_')) continue;
    kept.push(trimmed);
  }
  if (backendCookie) kept.push(backendCookie);
  return kept.join('; ');
}

function rewriteLocation(value, backendOrigin) {
  if (!value) return value;
  try {
    const parsed = new URL(String(value), backendOrigin);
    if (parsed.origin === backendOrigin) return parsed.pathname + parsed.search + parsed.hash;
  } catch (error) {
    return value;
  }
  return value;
}

function createBridgeProxy(options) {
  const backendUrl = options.backendUrl;
  const backendOrigin = new URL(backendUrl).origin;
  const backendHost = new URL(backendUrl).host;
  const auth = options.auth;
  const bridgeCookieName = options.bridgeCookieName;
  const log = options.log;

  const proxy = httpProxy.createProxyServer({
    target: backendUrl,
    changeOrigin: true,
    ws: true,
    secure: false,
    xfwd: false,
    prependPath: false,
    proxyTimeout: 300000,
    timeout: 300000,
  });

  function prepare(proxyRequest, request) {
    proxyRequest.setHeader('cookie', mergeCookies(request.headers.cookie, auth.cookie, bridgeCookieName));
    const incomingUserAgent = request.headers['user-agent'];
    const browserUserAgent = normalizeUserAgent(incomingUserAgent);
    if (browserUserAgent) proxyRequest.setHeader('user-agent', browserUserAgent);
    else proxyRequest.removeHeader('user-agent');
    const webViewHints = /Android WebView/i.test(String(request.headers['sec-ch-ua'] || ''));
    if (browserUserAgent !== incomingUserAgent || webViewHints) {
      for (const header of ['sec-ch-ua', 'sec-ch-ua-mobile', 'sec-ch-ua-platform', 'sec-ch-ua-full-version-list']) {
        proxyRequest.removeHeader(header);
      }
    }
    proxyRequest.setHeader('origin', backendOrigin);
    proxyRequest.setHeader('host', backendHost);
    const referer = request.headers.referer;
    if (referer) {
      try {
        const parsed = new URL(referer);
        proxyRequest.setHeader('referer', backendOrigin + parsed.pathname + parsed.search);
      } catch (error) {
        proxyRequest.removeHeader('referer');
      }
    }
    proxyRequest.setHeader('x-forwarded-proto', options.isHttps(request) ? 'https' : 'http');
    proxyRequest.setHeader('x-forwarded-host', request.headers.host || '');
  }

  proxy.on('proxyReq', function (proxyRequest, request) {
    prepare(proxyRequest, request);
  });

  proxy.on('proxyReqWs', function (proxyRequest, request) {
    prepare(proxyRequest, request);
  });

  proxy.on('proxyRes', function (proxyResponse) {
    const kept = auth.observeSetCookies(proxyResponse.headers['set-cookie']);
    if (kept.length) proxyResponse.headers['set-cookie'] = kept;
    else delete proxyResponse.headers['set-cookie'];
    if (proxyResponse.headers.location) {
      proxyResponse.headers.location = rewriteLocation(proxyResponse.headers.location, backendOrigin);
    }
    if (proxyResponse.statusCode === 401) {
      auth.clearSession();
      log.warn('The desktop session expired; a new session will be requested.');
    }
  });

  proxy.on('error', function (error, request, response) {
    log.warn('Upstream proxy error: ' + error.message);
    if (response && typeof response.writeHead === 'function' && !response.headersSent) {
      response.writeHead(502, { 'content-type': 'text/html; charset=utf-8', 'cache-control': 'no-store' });
      response.end('<!doctype html><meta charset="utf-8"><title>Desktop unavailable</title><body style="font:16px system-ui;background:#111;color:#eee;padding:2rem"><h1>Desktop unavailable</h1><p>The DeepAI Code desktop server is not responding. Keep it open and retry.</p></body>');
      return;
    }
    if (response && typeof response.destroy === 'function') response.destroy();
  });

  return {
    web: function (request, response) { proxy.web(request, response); },
    ws: function (request, socket, head) { proxy.ws(request, socket, head); },
    close: function () { proxy.close(); },
  };
}

module.exports = { createBridgeProxy, mergeCookies, normalizeUserAgent };