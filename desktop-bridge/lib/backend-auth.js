'use strict';

const fs = require('node:fs');
const path = require('node:path');
const { WebSocket } = require('ws');

const SESSION_FILE = 'session.json';
const SESSION_PREFIX = 't3_session_';

function request(url, options, timeoutMs) {
  const controller = new AbortController();
  const timer = setTimeout(function () { controller.abort(); }, timeoutMs || 7000);
  const merged = Object.assign({ redirect: 'manual' }, options || {});
  merged.signal = controller.signal;
  return fetch(url, merged).finally(function () { clearTimeout(timer); });
}

async function jsonOrNull(response) {
  try {
    return await response.json();
  } catch (error) {
    return null;
  }
}

function parseCredentialValue(value) {
  if (!value) return null;
  const text = String(value).trim();
  if (!text) return null;
  if (/^https?:\/\//i.test(text) || /^deepai-(code|remote):\/\//i.test(text)) {
    try {
      const parsed = new URL(text);
      for (const key of ['token', 'pairing_token', 'credential', 'pairingToken']) {
        const found = parsed.searchParams.get(key);
        if (found) return found.trim();
      }
      const hash = parsed.hash.replace(/^#/, '');
      if (hash) {
        const hashParams = new URLSearchParams(hash);
        for (const key of ['token', 'pairing_token', 'credential']) {
          const found = hashParams.get(key);
          if (found) return found.trim();
        }
        if (/^[A-Za-z0-9._~-]{8,4096}$/.test(hash)) return hash;
      }
    } catch (error) {
      return null;
    }
    return null;
  }
  if (/\s/.test(text)) return null;
  return text.length >= 8 && text.length <= 4096 ? text : null;
}

function looksLikeBearer(token) {
  if (typeof token !== 'string') return false;
  if (token.length > 200) return true;
  return token.split('.').length >= 3 && token.length > 80;
}

function setCookiePairs(response) {
  const headers = response.headers;
  if (typeof headers.getSetCookie === 'function') return headers.getSetCookie();
  const raw = headers.get('set-cookie');
  return raw ? [raw] : [];
}

function sessionCookieFrom(pairs) {
  for (const cookie of pairs || []) {
    const first = String(cookie).split(';')[0];
    if (first.startsWith(SESSION_PREFIX) && first.includes('=')) return first;
  }
  return '';
}

class BackendAuth {
  constructor(options) {
    this.backendUrl = String(options.backendUrl).replace(/\/$/, '');
    this.baseDir = options.baseDir;
    this.cdpUrl = String(options.cdpUrl || 'http://127.0.0.1:9222').replace(/\/$/, '');
    this.autoDiscover = options.autoDiscover !== false;
    this.configuredCredential = parseCredentialValue(options.credential || options.pairingLink || '');
    this.configuredSource = options.credential ? 'configured-token' : (options.pairingLink ? 'pairing-link' : 'none');
    this.log = options.log;
    this.socket = path.join(this.baseDir, '.bridge-data', SESSION_FILE);
    this.cookie = '';
    this.ready = false;
    this.source = 'none';
    this.lastError = null;
    this.lastValidated = 0;
    this.pending = null;
    this.savedLoaded = false;
    this.networkAccess = null;
    this.loadSavedSession();
  }

  status() {
    return {
      ready: this.ready,
      source: this.source,
      error: this.lastError,
      hasSession: Boolean(this.cookie),
      networkAccess: this.networkAccess,
    };
  }

  loadSavedSession() {
    if (this.savedLoaded) return;
    this.savedLoaded = true;
    try {
      if (!fs.existsSync(this.socket)) return;
      const saved = JSON.parse(fs.readFileSync(this.socket, 'utf8'));
      const cookie = String(saved.cookie || '');
      if (cookie.startsWith(SESSION_PREFIX) && cookie.length < 8192) {
        this.cookie = cookie;
        this.source = 'saved-session';
        this.log.debug('Loaded the saved desktop session.');
      }
    } catch (error) {
      this.log.debug('Could not read the saved desktop session.');
    }
  }

  async saveSession() {
    if (!this.cookie) return;
    try {
      const dir = path.dirname(this.socket);
      fs.mkdirSync(dir, { recursive: true, mode: 0o700 });
      const temporary = this.socket + '.tmp-' + process.pid;
      fs.writeFileSync(temporary, JSON.stringify({ cookie: this.cookie, savedAt: new Date().toISOString() }), { mode: 0o600 });
      fs.renameSync(temporary, this.socket);
    } catch (error) {
      this.log.debug('Could not persist the desktop session.');
    }
  }

  observeSetCookies(setCookies) {
    const list = Array.isArray(setCookies) ? setCookies : (setCookies ? [setCookies] : []);
    const cookie = sessionCookieFrom(list);
    if (cookie && cookie !== this.cookie) {
      this.cookie = cookie;
      this.ready = true;
      this.lastValidated = Date.now();
      this.source = 'server-session';
      this.saveSession().catch(function () { /* best effort */ });
    }
    return list.filter(function (item) { return !String(item).startsWith(SESSION_PREFIX); });
  }

  async validateCookie(cookie) {
    if (!cookie) return false;
    try {
      const response = await request(this.backendUrl + '/api/auth/session', {
        headers: { accept: 'application/json', cookie: cookie },
      }, 6000);
      if (response.status !== 200) return false;
      const body = await jsonOrNull(response);
      return Boolean(body && body.authenticated === true);
    } catch (error) {
      return false;
    }
  }

  async mintCredential(bearer) {
    const response = await request(this.backendUrl + '/api/auth/pairing-token', {
      method: 'POST',
      headers: {
        accept: 'application/json',
        'content-type': 'application/json',
        authorization: 'Bearer ' + bearer,
      },
      body: JSON.stringify({ label: 'DeepAI Code Remote Bridge' }),
    }, 8000);
    if (!response.ok) throw new Error('The desktop token was rejected (HTTP ' + response.status + ').');
    const body = await jsonOrNull(response);
    const credential = body && (body.credential || body.token || body.pairingToken);
    if (!credential) throw new Error('The desktop token did not produce a pairing credential.');
    return String(credential);
  }

  async exchangeCredential(input) {
    let credential = parseCredentialValue(input);
    if (!credential) throw new Error('The desktop pairing credential is empty.');
    if (looksLikeBearer(credential)) credential = await this.mintCredential(credential);

    const response = await request(this.backendUrl + '/api/auth/browser-session', {
      method: 'POST',
      headers: { accept: 'application/json', 'content-type': 'application/json' },
      body: JSON.stringify({ credential: credential }),
    }, 8000);
    if (!response.ok) {
      const body = await jsonOrNull(response);
      const detail = body && (body.error || body.message);
      throw new Error('The desktop rejected the pairing credential (HTTP ' + response.status + ')' + (detail ? ': ' + detail : '.'));
    }

    const cookie = sessionCookieFrom(setCookiePairs(response));
    if (!cookie) throw new Error('The desktop did not return a session cookie.');
    if (!(await this.validateCookie(cookie))) throw new Error('The new desktop session cookie is not valid.');
    this.cookie = cookie;
    this.ready = true;
    this.lastError = null;
    this.lastValidated = Date.now();
    await this.saveSession();
    return true;
  }

  async discoverBearer() {
    if (!this.autoDiscover) return null;
    let targets;
    try {
      const response = await request(this.cdpUrl + '/json/list', { headers: { accept: 'application/json' } }, 4000);
      if (!response.ok) throw new Error('HTTP ' + response.status);
      targets = await response.json();
    } catch (error) {
      this.log.debug('The desktop CDP endpoint is unavailable.');
      return null;
    }
    if (!Array.isArray(targets)) return null;
    const pages = targets.filter(function (target) {
      return target && target.type === 'page' && target.webSocketDebuggerUrl;
    });
    pages.sort(function (left, right) {
      const leftScore = /^deepai-code:\/\//i.test(left.url || '') ? 2 : (/deepai/i.test(left.title || '') ? 1 : 0);
      const rightScore = /^deepai-code:\/\//i.test(right.url || '') ? 2 : (/deepai/i.test(right.title || '') ? 1 : 0);
      return rightScore - leftScore;
    });
    for (const target of pages.slice(0, 3)) {
      await this.ensureNetworkAccess(target.webSocketDebuggerUrl);
      const token = await this.evaluateBearer(target.webSocketDebuggerUrl);
      if (token) return token;
    }
    return null;
  }

  /**
   * The desktop exposes a Network access mode. A fresh install can leave it
   * local-only, which makes the reverse proxy unreachable even when CDP and
   * the bearer token are available. Enable it through the desktop bridge.
   */
  async ensureNetworkAccess(webSocketUrl) {
    const expression = [
      '(async () => {',
      '  const bridge = window.desktopBridge;',
      '  if (!bridge) return { error: "desktop-bridge-unavailable" };',
      '  const result = { localEnabled: null, mode: null, changed: false, error: "" };',
      '  try {',
      '    const raw = await bridge.getLocalEnvironmentEnabled();',
      '    result.localEnabled = typeof raw === "boolean" ? raw : Boolean(raw && (raw.enabled !== undefined ? raw.enabled : raw.value));',
      '    if (!result.localEnabled) {',
      '      await bridge.setLocalEnvironmentEnabled(true);',
      '      result.changed = true;',
      '      await new Promise((resolve) => setTimeout(resolve, 400));',
      '      const after = await bridge.getLocalEnvironmentEnabled();',
      '      result.localEnabled = typeof after === "boolean" ? after : Boolean(after && (after.enabled !== undefined ? after.enabled : after.value));',
      '    }',
      '  } catch (error) { result.error = String(error && error.message || error); }',
      '  try {',
      '    let exposure = await bridge.getServerExposureState();',
      '    result.mode = exposure && exposure.mode ? String(exposure.mode) : null;',
      '    if (result.mode !== "network-accessible") {',
      '      await bridge.setServerExposureMode("network-accessible");',
      '      result.changed = true;',
      '      await new Promise((resolve) => setTimeout(resolve, 500));',
      '      exposure = await bridge.getServerExposureState();',
      '      result.mode = exposure && exposure.mode ? String(exposure.mode) : result.mode;',
      '    }',
      '  } catch (error) { result.error = (result.error ? result.error + "; " : "") + String(error && error.message || error); }',
      '  return result;',
      '})()',
    ].join('\n');
    const state = await this.evaluateExpression(webSocketUrl, expression);
    if (!state || typeof state !== 'object') return null;
    this.networkAccess = {
      localEnabled: state.localEnabled === true,
      mode: state.mode ? String(state.mode) : null,
      error: state.error ? String(state.error) : null,
    };
    if (state.changed) {
      this.log.success('Desktop Network access was enabled automatically.');
    }
    if (this.networkAccess.error) {
      this.log.warn('Could not confirm desktop Network access: ' + this.networkAccess.error);
    }
    if (this.networkAccess.mode && this.networkAccess.mode !== 'network-accessible') {
      this.log.warn('Desktop Network access is still set to ' + this.networkAccess.mode + '; the bridge may remain unreachable.');
    }
    return this.networkAccess;
  }

  evaluateExpression(webSocketUrl, expression) {
    return new Promise((resolve) => {
      let settled = false;
      let timer = null;
      let socket = null;
      const finish = function (value) {
        if (settled) return;
        settled = true;
        if (timer) clearTimeout(timer);
        try { if (socket) socket.close(); } catch (error) { /* ignore */ }
        resolve(value === undefined ? null : value);
      };
      try {
        socket = new WebSocket(webSocketUrl, { handshakeTimeout: 5000 });
        timer = setTimeout(function () { finish(null); }, 9000);
        socket.on('open', function () {
          socket.send(JSON.stringify({
            id: 1,
            method: 'Runtime.evaluate',
            params: {
              expression: expression,
              awaitPromise: true,
              returnByValue: true,
            },
          }));
        });
        socket.on('message', function (data) {
          let message;
          try { message = JSON.parse(String(data)); } catch (error) { return; }
          if (!message || message.id !== 1) return;
          if (message.error || (message.result && message.result.exceptionDetails)) return finish(null);
          finish(message.result && message.result.result && message.result.result.value);
        });
        socket.on('error', function () { finish(null); });
        socket.on('close', function () { finish(null); });
      } catch (error) {
        finish(null);
      }
    });
  }

  evaluateBearer(webSocketUrl) {
    return new Promise((resolve) => {
      let settled = false;
      let timer = null;
      let socket = null;
      const finish = function (value) {
        if (settled) return;
        settled = true;
        if (timer) clearTimeout(timer);
        try { if (socket) socket.close(); } catch (error) { /* ignore */ }
        resolve(value || null);
      };
      try {
        socket = new WebSocket(webSocketUrl, { handshakeTimeout: 5000 });
        timer = setTimeout(function () { finish(null); }, 6500);
        socket.on('open', function () {
          socket.send(JSON.stringify({
            id: 1,
            method: 'Runtime.evaluate',
            params: {
              expression: 'window.desktopBridge && window.desktopBridge.getLocalEnvironmentBearerToken()',
              awaitPromise: true,
              returnByValue: true,
            },
          }));
        });
        socket.on('message', function (data) {
          let message;
          try { message = JSON.parse(String(data)); } catch (error) { return; }
          if (!message || message.id !== 1) return;
          if (message.error || (message.result && message.result.exceptionDetails)) return finish(null);
          const value = message.result && message.result.result && message.result.result.value;
          finish(typeof value === 'string' && value.length >= 24 ? value : null);
        });
        socket.on('error', function () { finish(null); });
        socket.on('close', function () { finish(null); });
      } catch (error) {
        finish(null);
      }
    });
  }

  async _ensure(force) {
    if (!force && this.ready && this.cookie && Date.now() - this.lastValidated < 300000) return true;
    this.loadSavedSession();

    if (this.cookie && await this.validateCookie(this.cookie)) {
      this.ready = true;
      this.lastValidated = Date.now();
      this.lastError = null;
      this.source = 'saved-session';
      return true;
    }
    this.cookie = '';
    this.ready = false;

    try {
      let credential = this.configuredCredential;
      let source = this.configuredSource;
      if (!credential) {
        credential = await this.discoverBearer();
        source = 'desktop-discovery';
      }
      if (!credential) {
        throw new Error('No desktop pairing credential is configured and the desktop CDP endpoint could not provide one.');
      }
      await this.exchangeCredential(credential);
      this.source = source;
      this.lastError = null;
      this.log.success('Desktop authentication is ready (' + source + ').');
      return true;
    } catch (error) {
      this.ready = false;
      this.lastError = error.message;
      this.log.warn('Desktop authentication is not ready: ' + error.message);
      throw error;
    }
  }

  ensure(force) {
    if (this.pending) return this.pending;
    const self = this;
    this.pending = this._ensure(Boolean(force)).finally(function () { self.pending = null; });
    return this.pending;
  }

  clearSession() {
    this.cookie = '';
    this.ready = false;
    this.lastValidated = 0;
    this.source = 'none';
    try { if (fs.existsSync(this.socket)) fs.unlinkSync(this.socket); } catch (error) { /* ignore */ }
  }
}

module.exports = { BackendAuth, parseCredentialValue, looksLikeBearer };