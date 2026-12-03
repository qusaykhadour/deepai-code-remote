#!/usr/bin/env node
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const crypto = require('node:crypto');
const qrcode = require('qrcode-terminal');
const { BackendAuth, parseCredentialValue } = require('./lib/backend-auth');
const { createBridgeProxy } = require('./lib/proxy');
const { GistPublisher, buildRecoveryDocument } = require('./lib/gist');
const { loadStableTailscale, saveStableTailscale } = require('./lib/endpoints');
const { createPairingTracker } = require('./lib/pairing-state');
const { startTunnel } = require('./lib/tunnel');
const { landingPage, connectPage, setupPage, pairingPage } = require('./lib/pages');
const { paint, C, info, success, warn, failure, debug } = require('./lib/log');
const {
  loadEnvFile, envBool, envInt, intOption, normalizeHttpUrl,
  pickLanAddress, detectTailscaleAddress, baseUrlFor, isHttpsRequest,
} = require('./lib/net');

const VERSION = '2.2.2';
const PROTOCOL = 3;
const ROOT = __dirname;
const ENV_FILE = path.join(ROOT, '.env');
const DEFAULT_PORT = 3774;
const COOKIE_NAME = 'deepai_bridge';
const COOKIE_MAX_AGE = 30 * 24 * 60 * 60;
const TOKEN_MIN_LENGTH = 16;

function parseCli(argv) {
  const out = {};
  for (let index = 0; index < argv.length; index += 1) {
    const arg = argv[index];
    if (arg === '--help' || arg === '-h') { out.help = true; continue; }
    if (arg === '--version' || arg === '-v') { out.version = true; continue; }
    if (arg === '--no-tunnel') { out.tunnel = false; continue; }
    if (arg === '--tunnel') { out.tunnel = true; continue; }
    if (arg === '--no-autodiscover') { out.autoDiscover = false; continue; }
    if (arg === '--no-qr') { out.noQr = true; continue; }
    if (arg.charAt(0) !== '-') throw new Error('Unexpected argument: ' + arg);
    if (arg.slice(0, 2) !== '--') throw new Error('Unknown option: ' + arg);
    const withoutDashes = arg.slice(2);
    const equalIndex = withoutDashes.indexOf('=');
    const name = equalIndex === -1 ? withoutDashes : withoutDashes.slice(0, equalIndex);
    let value = equalIndex === -1 ? null : withoutDashes.slice(equalIndex + 1);
    function takeValue() {
      if (value !== null && value !== '') return value;
      if (index + 1 >= argv.length) throw new Error('Missing value for --' + name);
      index += 1;
      return argv[index];
    }
    switch (name) {
      case 'port': out.port = takeValue(); break;
      case 'host': out.host = takeValue(); break;
      case 'backend-url': out.backendUrl = takeValue(); break;
      case 'cdp': out.cdpUrl = takeValue(); break;
      case 'token': out.token = takeValue(); break;
      case 'backend-token': out.backendToken = takeValue(); break;
      case 'pair-link': out.pairingLink = takeValue(); break;
      case 'lan-host': out.lanHost = takeValue(); break;
      case 'tailscale-url': out.tailscaleUrl = takeValue(); break;
      case 'tunnel-wait': out.tunnelWaitMs = takeValue(); break;
      default: throw new Error('Unknown option: --' + name);
    }
  }
  return out;
}

function printHelp() {
  console.log('');
  console.log(paint(C.bold, 'DeepAI Code Remote Bridge v' + VERSION));
  console.log('A secure reverse proxy and tunnel for the local DeepAI Code server.');
  console.log('');
  console.log('Usage: node server.js [options]');
  console.log('');
  console.log('Options:');
  console.log('  --port <number>         Bridge HTTP/WebSocket port (default 3774)');
  console.log('  --host <address>        Bind address (default 0.0.0.0)');
  console.log('  --backend-url <url>     Local DeepAI server (default http://127.0.0.1:3773)');
  console.log('  --token <token>         Bridge security token; generated and saved when empty');
  console.log('  --pair-link <url>       Official desktop pairing link or one-time token');
  console.log('  --backend-token <token> Desktop access token used to mint a pairing credential');
  console.log('  --no-autodiscover       Disable reading the desktop bearer through local CDP');
  console.log('  --no-tunnel             Disable the Cloudflare Quick Tunnel');
  console.log('  --no-qr                 Suppress the pairing QR (for hidden logs)');
  console.log('  --tunnel-wait <ms>      Maximum wait for a public URL (default 120000)');
  console.log('  --lan-host <ipv4>       Override the LAN address shown in the QR');
  console.log('  --tailscale-url <url>   Override the Tailscale URL shown in the QR');
  console.log('  --cdp <url>             Desktop CDP endpoint (default http://127.0.0.1:9222)');
  console.log('  --help                  Show this help');
  console.log('  --version               Show the version');
  console.log('');
  console.log('Environment: PORT, HOST, BACKEND_URL, SECRET_TOKEN, DEEPAI_BACKEND_TOKEN,');
  console.log('DEEPAI_PAIRING_LINK, AUTO_DISCOVER_BACKEND, ENABLE_TUNNEL, LAN_HOST,');
  console.log('TAILSCALE_URL, TAILSCALE_IP, CDP_URL, GIST_ID, GIST_TOKEN, GIST_FILENAME,');
  console.log('GIST_RAW_URL, DEBUG.');
  console.log('');
}

function ensureToken(cliToken) {
  let token = String(cliToken || process.env.SECRET_TOKEN || '').trim();
  if (!token) {
    token = crypto.randomBytes(32).toString('base64url');
    info('Generated a new bridge token and saved it in .env.');
  }
  if (token.length < TOKEN_MIN_LENGTH || token.length > 256) {
    throw new Error('SECRET_TOKEN must be between ' + TOKEN_MIN_LENGTH + ' and 256 characters.');
  }
  if (!process.env.SECRET_TOKEN || cliToken) persistToken(token);
  return token;
}

function persistToken(token) {
  let content = '';
  try {
    if (fs.existsSync(ENV_FILE)) content = fs.readFileSync(ENV_FILE, 'utf8');
  } catch (error) {
    content = '';
  }
  if (/^SECRET_TOKEN=.*$/m.test(content)) {
    content = content.replace(/^SECRET_TOKEN=.*$/m, 'SECRET_TOKEN=' + token);
  } else {
    if (content && !content.endsWith('\n')) content += '\n';
    content += 'SECRET_TOKEN=' + token + '\n';
  }
  fs.writeFileSync(ENV_FILE, content, { mode: 0o600 });
  try { fs.chmodSync(ENV_FILE, 0o600); } catch (error) { /* Windows may ignore this. */ }
}

function parseCookies(header) {
  const result = {};
  for (const part of String(header || '').split(';')) {
    const trimmed = part.trim();
    if (!trimmed) continue;
    const equal = trimmed.indexOf('=');
    if (equal <= 0) continue;
    const name = trimmed.slice(0, equal).trim();
    let value = trimmed.slice(equal + 1).trim();
    try { value = decodeURIComponent(value); } catch (error) { /* keep raw value */ }
    result[name] = value;
  }
  return result;
}

function safeEquals(left, right) {
  if (typeof left !== 'string' || typeof right !== 'string') return false;
  const a = Buffer.from(left);
  const b = Buffer.from(right);
  if (a.length !== b.length) return false;
  return crypto.timingSafeEqual(a, b);
}

function readBody(request, limit) {
  return new Promise(function (resolve, reject) {
    const chunks = [];
    let size = 0;
    let done = false;
    request.on('data', function (chunk) {
      if (done) return;
      size += chunk.length;
      if (size > limit) {
        done = true;
        reject(new Error('Request body is too large.'));
        request.destroy();
        return;
      }
      chunks.push(chunk);
    });
    request.on('end', function () {
      if (done) return;
      done = true;
      resolve(Buffer.concat(chunks).toString('utf8'));
    });
    request.on('error', function (error) {
      if (done) return;
      done = true;
      reject(error);
    });
  });
}

function generatedHeaders(extra) {
  return Object.assign({
    'cache-control': 'no-store, max-age=0',
    'content-security-policy': "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'",
    'referrer-policy': 'no-referrer',
    'x-content-type-options': 'nosniff',
    'x-frame-options': 'DENY',
  }, extra || {});
}

function sendHtml(response, status, html) {
  const body = Buffer.from(html, 'utf8');
  response.writeHead(status, generatedHeaders({
    'content-type': 'text/html; charset=utf-8',
    'content-length': body.length,
  }));
  response.end(body);
}

function sendJson(response, status, value) {
  const body = Buffer.from(JSON.stringify(value), 'utf8');
  response.writeHead(status, generatedHeaders({
    'content-type': 'application/json; charset=utf-8',
    'content-length': body.length,
  }));
  response.end(body);
}

function isWebSocketOriginAllowed(request) {
  const origin = request.headers.origin;
  if (!origin) return true;
  try {
    const parsed = new URL(origin);
    return (parsed.protocol === 'http:' || parsed.protocol === 'https:') &&
      parsed.host.toLowerCase() === String(request.headers.host || '').toLowerCase();
  } catch (error) {
    return false;
  }
}

function isLocalPairingRequest(request) {
  const forwarded = request.headers['x-forwarded-for'] || request.headers['cf-connecting-ip'];
  if (forwarded) return false;
  const host = String(request.headers.host || '').toLowerCase();
  const hostname = host.startsWith('[')
    ? host.slice(0, host.indexOf(']') + 1)
    : host.split(':')[0];
  if (hostname !== '127.0.0.1' && hostname !== 'localhost' && hostname !== '[::1]') return false;
  const remote = String(request.socket.remoteAddress || '');
  return remote === '127.0.0.1' || remote === '::1' || remote === '::ffff:127.0.0.1';
}

function isBridgeAuthed(request, sessionValue) {
  const cookie = parseCookies(request.headers.cookie)[COOKIE_NAME];
  return safeEquals(cookie, sessionValue);
}

function setBridgeCookie(request, response, sessionValue) {
  let cookie = COOKIE_NAME + '=' + sessionValue + '; Path=/; HttpOnly; SameSite=Lax; Max-Age=' + COOKIE_MAX_AGE;
  if (isHttpsRequest(request)) cookie += '; Secure';
  response.setHeader('set-cookie', cookie);
}

function rejectUpgrade(socket, status, message) {
  try {
    socket.write('HTTP/1.1 ' + status + ' ' + message + '\r\nConnection: close\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: 0\r\n\r\n');
  } catch (error) { /* ignore */ }
  socket.destroy();
}

async function main() {
  loadEnvFile(ENV_FILE);
  const cli = parseCli(process.argv.slice(2));
  if (cli.help) { printHelp(); return; }
  if (cli.version) { console.log(VERSION); return; }

  const port = intOption(cli.port !== undefined ? cli.port : process.env.PORT, DEFAULT_PORT, 1, 65535, 'PORT');
  const host = String(cli.host || process.env.HOST || '0.0.0.0').trim();
  const backendUrl = normalizeHttpUrl(cli.backendUrl || process.env.BACKEND_URL || 'http://127.0.0.1:3773', 'BACKEND_URL');
  const cdpUrl = String(cli.cdpUrl || process.env.CDP_URL || 'http://127.0.0.1:9222').trim();
  const tunnelEnabled = cli.tunnel !== undefined ? Boolean(cli.tunnel) : envBool('ENABLE_TUNNEL', true);
  const tunnelWaitMs = intOption(cli.tunnelWaitMs !== undefined ? cli.tunnelWaitMs : process.env.TUNNEL_WAIT_MS, 120000, 1000, 600000, 'TUNNEL_WAIT_MS');
  const autoDiscover = cli.autoDiscover !== undefined ? Boolean(cli.autoDiscover) : envBool('AUTO_DISCOVER_BACKEND', true);
  const token = ensureToken(cli.token);
  const sessionValue = crypto.createHmac('sha256', token).update('deepai-bridge-session-v1').digest('base64url');
  const pairing = createPairingTracker(ROOT);

  const localUrl = baseUrlFor(pickLanAddress(cli.lanHost || process.env.LAN_HOST), port);
  const stableTailscaleUrl = loadStableTailscale(ROOT, port);
  let tailscaleUrl = '';
  const tailscaleOverride = cli.tailscaleUrl || process.env.TAILSCALE_URL || '';
  if (tailscaleOverride) {
    tailscaleUrl = normalizeHttpUrl(tailscaleOverride, 'TAILSCALE_URL');
  } else {
    const tailscaleAddress = detectTailscaleAddress();
    if (tailscaleAddress) tailscaleUrl = baseUrlFor(tailscaleAddress, port);
    else if (stableTailscaleUrl) tailscaleUrl = stableTailscaleUrl;
  }
  if (tailscaleUrl) saveStableTailscale(ROOT, port, tailscaleUrl);
  let publicUrl = '';

  const auth = new BackendAuth({
    backendUrl: backendUrl,
    baseDir: ROOT,
    cdpUrl: cdpUrl,
    autoDiscover: autoDiscover,
    credential: cli.backendToken || process.env.DEEPAI_BACKEND_TOKEN || '',
    pairingLink: cli.pairingLink || process.env.DEEPAI_PAIRING_LINK || '',
    log: { debug, warn, success },
  });
  const proxy = createBridgeProxy({
    backendUrl: backendUrl,
    auth: auth,
    bridgeCookieName: COOKIE_NAME,
    isHttps: isHttpsRequest,
    log: { warn },
  });
  const gist = new GistPublisher({
    gistId: process.env.GIST_ID,
    token: process.env.GIST_TOKEN,
    filename: process.env.GIST_FILENAME,
    rawUrl: process.env.GIST_RAW_URL,
    baseDir: ROOT,
    log: { debug, warn, success },
  });
  if (process.env.GIST_ID && !process.env.GIST_TOKEN) {
    warn('GIST_ID is set without GIST_TOKEN; endpoint recovery is disabled.');
  }

  let lastAuthAttempt = 0;
  async function ensureBackend() {
    if (auth.ready) return true;
    if (Date.now() - lastAuthAttempt < 8000) return false;
    lastAuthAttempt = Date.now();
    try {
      await auth.ensure();
      return Boolean(auth.ready);
    } catch (error) {
      return false;
    }
  }

  const failures = new Map();
  function clientAddress(request) {
    return String(request.socket.remoteAddress || 'unknown');
  }
  function isBlocked(address) {
    const entry = failures.get(address);
    if (!entry) return false;
    if (entry.until) {
      if (entry.until > Date.now()) return true;
      failures.delete(address);
    }
    return false;
  }
  function recordFailure(address) {
    const now = Date.now();
    const entry = failures.get(address);
    if (!entry || now - entry.first > 10 * 60 * 1000) {
      failures.set(address, { count: 1, first: now, until: 0 });
      return;
    }
    entry.count += 1;
    if (entry.count >= 12) entry.until = now + 15 * 60 * 1000;
  }
  function clearFailures(address) { failures.delete(address); }
  const failureCleanup = setInterval(function () {
    const now = Date.now();
    for (const [key, entry] of failures) {
      if (entry.until ? entry.until < now : now - entry.first > 10 * 60 * 1000) failures.delete(key);
    }
  }, 60000);
  failureCleanup.unref();

  function payload() {
    return {
      protocol: PROTOCOL,
      version: VERSION,
      localUrl: localUrl,
      tailscaleUrl: tailscaleUrl || '',
      publicUrl: publicUrl || '',
      gistRawUrl: gist.ready ? (gist.rawUrl || '') : '',
      token: token,
    };
  }

  async function publishEndpoints() {
    if (!gist.enabled) return false;
    if (!gist.ready) return false;
    try {
      return await gist.publish(buildRecoveryDocument({
        version: VERSION,
        localUrl: localUrl,
        tailscaleUrl: tailscaleUrl || '',
        publicUrl: publicUrl || '',
      }));
    } catch (error) {
      warn('Could not publish the endpoint recovery document.');
      return false;
    }
  }

  let pairingTimer = null;
  function printPairing() {
    if (cli.noQr) {
      console.log('');
      console.log('Pairing QR is suppressed in hidden mode.');
      console.log('Open http://127.0.0.1:' + port + '/__bridge/pairing to display it.');
      console.log(paint(C.dim, 'Local Wi-Fi   ') + localUrl);
      console.log(paint(C.dim, 'Tailscale VPN ') + (tailscaleUrl || 'not detected'));
      console.log(paint(C.dim, 'Cloud Tunnel  ') + (publicUrl || (tunnelEnabled ? 'starting...' : 'disabled')));
      console.log(paint(C.dim, 'Route recovery  ') + (gist.ready ? 'ready' : (gist.enabled ? 'starting...' : 'disabled')));
      console.log('');
      return;
    }
    const data = payload();
    qrcode.generate(JSON.stringify(data), { small: true }, function (code) {
      console.log('');
      console.log(paint(C.bold, 'DeepAI Code Remote - pairing QR'));
      console.log(code);
      console.log(paint(C.dim, 'Local Wi-Fi   ') + localUrl);
      console.log(paint(C.dim, 'Tailscale VPN ') + (tailscaleUrl || 'not detected'));
      console.log(paint(C.dim, 'Cloud Tunnel  ') + (publicUrl || (tunnelEnabled ? 'starting...' : 'disabled')));
      console.log(paint(C.dim, 'Route recovery  ') + (gist.ready ? 'ready' : (gist.enabled ? 'starting...' : 'disabled')));
      console.log(paint(C.dim, 'Desktop auth  ') + (auth.ready ? 'ready' : 'not ready - see warnings'));
      console.log(paint(C.dim, 'Security token is embedded in the QR; it is not printed above.'));
      console.log('');
    });
  }
  function schedulePairing() {
    if (pairingTimer) return;
    pairingTimer = setTimeout(function () {
      pairingTimer = null;
      printPairing();
    }, 350);
  }

  function onTunnelUrl(value) {
    const next = String(value || '').trim();
    if (!next) {
      if (publicUrl) warn('The public tunnel is offline; local and Tailscale access remain available.');
      publicUrl = '';
      void publishEndpoints();
      schedulePairing();
      return;
    }
    try {
      const parsed = new URL(next);
      if (parsed.protocol !== 'https:') throw new Error('not https');
      publicUrl = parsed.origin;
      success('Cloud tunnel is ready: ' + publicUrl);
      void publishEndpoints();
      schedulePairing();
    } catch (error) {
      warn('Ignoring an invalid public tunnel URL.');
    }
  }

  async function handleSession(request, response) {
    const address = clientAddress(request);
    if (isBlocked(address)) {
      sendJson(response, 429, { ok: false, error: 'Too many attempts. Try again later.' });
      return;
    }
    if (request.method !== 'POST') {
      response.setHeader('allow', 'POST');
      sendJson(response, 405, { ok: false, error: 'Method not allowed.' });
      return;
    }
    let body;
    try {
      body = await readBody(request, 4096);
    } catch (error) {
      recordFailure(address);
      sendJson(response, 413, { ok: false, error: 'Request body is too large.' });
      return;
    }
    let supplied = '';
    try {
      const parsed = JSON.parse(body);
      supplied = parsed && typeof parsed.token === 'string' ? parsed.token.trim() : '';
    } catch (error) {
      recordFailure(address);
      sendJson(response, 400, { ok: false, error: 'Invalid JSON.' });
      return;
    }
    if (!safeEquals(supplied, token)) {
      recordFailure(address);
      sendJson(response, 401, { ok: false, error: 'The bridge token is not valid.' });
      return;
    }
    clearFailures(address);
    setBridgeCookie(request, response, sessionValue);
    response.writeHead(204, generatedHeaders());
    response.end();
  }

  async function handleRequest(request, response) {
    try {
      const requestUrl = new URL(request.url || '/', 'http://' + (request.headers.host || 'localhost'));
      const pathname = requestUrl.pathname;

      if (pathname === '/__bridge/pairing') {
        if (!isLocalPairingRequest(request)) {
          sendJson(response, 403, { ok: false, error: 'Local access only.' });
          return;
        }
        qrcode.generate(JSON.stringify(payload()), { small: true }, function (code) {
          sendHtml(response, 200, pairingPage(code));
        });
        return;
      }

      if (pathname === '/__bridge/pairing.json') {
        if (!isLocalPairingRequest(request)) {
          sendJson(response, 403, { ok: false, error: 'Local access only.' });
          return;
        }
        sendJson(response, 200, payload());
        return;
      }

      if (pathname === '/__bridge/pairing-status') {
        if (!isLocalPairingRequest(request)) {
          sendJson(response, 403, { ok: false, error: 'Local access only.' });
          return;
        }
        const state = pairing.snapshot();
        sendJson(response, 200, {
          ok: true,
          version: VERSION,
          port: port,
          paired: state.paired,
          pairedAt: state.pairedAt,
          backend: auth.ready ? 'ready' : 'pairing',
        });
        return;
      }

      if (pathname === '/__bridge/health') {
        sendJson(response, 200, {
          ok: true,
          service: 'deepai-code-remote',
          version: VERSION,
          backend: auth.ready ? 'ready' : 'pairing',
          tunnel: Boolean(publicUrl),
          recovery: gist.ready ? 'ready' : (gist.enabled ? 'starting' : 'disabled'),
        });
        return;
      }

      if (pathname === '/__bridge/connect') {
        if (request.method !== 'GET') {
          response.setHeader('allow', 'GET');
          sendJson(response, 405, { ok: false, error: 'Method not allowed.' });
          return;
        }
        sendHtml(response, 200, connectPage());
        return;
      }

      if (pathname === '/__bridge/session') {
        await handleSession(request, response);
        return;
      }

      if (!isBridgeAuthed(request, sessionValue)) {
        if (pathname === '/' && request.method === 'GET') {
          sendHtml(response, 200, landingPage(new URL(backendUrl).host));
          return;
        }
        sendJson(response, 401, { ok: false, error: 'Pair this device with the bridge QR.' });
        return;
      }

      if (pairing.markPaired()) {
        success('A phone completed its first authenticated connection.');
      }

      if (!(await ensureBackend())) {
        sendHtml(response, 503, setupPage(auth.lastError));
        return;
      }

      proxy.web(request, response);
    } catch (error) {
      failure('Request failed: ' + error.message);
      if (!response.headersSent) {
        sendJson(response, 500, { ok: false, error: 'The bridge could not process this request.' });
      } else {
        response.destroy();
      }
    }
  }

  const server = http.createServer(function (request, response) {
    handleRequest(request, response);
  });
  server.headersTimeout = 120000;
  server.requestTimeout = 600000;
  server.on('clientError', function (error, socket) {
    try { socket.end('HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n'); } catch (ignored) { /* ignore */ }
  });
  server.on('upgrade', async function (request, socket, head) {
    try {
      const requestUrl = new URL(request.url || '/', 'http://' + (request.headers.host || 'localhost'));
      if (requestUrl.pathname.startsWith('/__bridge/')) {
        rejectUpgrade(socket, 404, 'Not Found');
        return;
      }
      if (!isWebSocketOriginAllowed(request)) {
        rejectUpgrade(socket, 403, 'Forbidden origin');
        return;
      }
      if (!isBridgeAuthed(request, sessionValue)) {
        rejectUpgrade(socket, 401, 'Unauthorized');
        return;
      }
      if (pairing.markPaired()) {
        success('A phone completed its first authenticated connection.');
      }
      if (!(await ensureBackend())) {
        rejectUpgrade(socket, 503, 'Desktop authentication is not ready');
        return;
      }
      socket.on('error', function () { /* the proxy owns the socket now */ });
      proxy.ws(request, socket, head);
    } catch (error) {
      rejectUpgrade(socket, 500, 'Bridge error');
    }
  });

  let alreadyRunning = false;
  try {
    await new Promise(function (resolve, reject) {
      server.once('error', reject);
      server.listen(port, host, function () {
        server.off('error', reject);
        resolve();
      });
    });
  } catch (error) {
    if (error && error.code === 'EADDRINUSE') {
      // Another bridge already owns the port. Exit quietly so autostart and a
      // manual start.bat never fight over the same listener.
      warn('Port ' + port + ' is already in use by another bridge. This instance will exit.');
      alreadyRunning = true;
    } else {
      throw error;
    }
  }
  if (alreadyRunning) return;

  console.log('');
  success('DeepAI Code Remote Bridge v' + VERSION + ' is listening on ' + host + ':' + port);
  info('Backend: ' + backendUrl);
  if (localUrl.includes('127.0.0.1')) warn('No LAN IPv4 address was detected; use Tailscale or the cloud tunnel.');

  const tunnel = tunnelEnabled ? startTunnel({ port: port, onUrl: onTunnelUrl, log: { info, warn, debug } }) : null;
  if (!tunnelEnabled) info('Cloud tunnel is disabled; local and Tailscale access are still available.');

  const authAttempt = auth.ensure(true).then(function (ready) {
    if (ready) schedulePairing();
  }).catch(function () {
    // The setup page and auto-discovery retries explain the next step.
  });
  await Promise.race([
    authAttempt,
    new Promise(function (resolve) { setTimeout(resolve, Math.min(12000, tunnelWaitMs)); }),
  ]);
  if (gist.enabled) {
    const initialized = await gist.initialize(buildRecoveryDocument({
      version: VERSION,
      localUrl: localUrl,
      tailscaleUrl: tailscaleUrl || '',
      publicUrl: publicUrl || '',
    }));
    if (initialized) await publishEndpoints();
  }
  schedulePairing();

  const retry = setInterval(function () {
    if (auth.ready) return;
    auth.ensure().then(function (ready) {
      if (ready) schedulePairing();
    }).catch(function () { /* rate-limited by warnings */ });
  }, 60000);
  retry.unref();

  // Revalidate before a saved browser session can silently expire. A valid
  // cookie is kept; an expired cookie is minted again through local CDP.
  const refresh = setInterval(function () {
    auth.ensure(true).catch(function () { /* retry interval above handles it */ });
  }, 4 * 60 * 1000);
  refresh.unref();

  let gistRetrying = false;
  const gistRetry = setInterval(async function () {
    if (!gist.enabled || gist.ready || gistRetrying) return;
    gistRetrying = true;
    try {
      if (await gist.initialize(buildRecoveryDocument({
        version: VERSION,
        localUrl: localUrl,
        tailscaleUrl: tailscaleUrl || '',
        publicUrl: publicUrl || '',
      }))) await publishEndpoints();
      if (gist.ready) schedulePairing();
    } finally {
      gistRetrying = false;
    }
  }, 5 * 60 * 1000);
  gistRetry.unref();

  let stopping = false;
  function shutdown(signal) {
    if (stopping) return;
    stopping = true;
    info('Stopping (' + signal + ')...');
    clearInterval(retry);
    clearInterval(refresh);
    clearInterval(gistRetry);
    gist.close();
    if (pairingTimer) clearTimeout(pairingTimer);
    if (tunnel) tunnel.stop();
    proxy.close();
    server.close(function () { process.exit(0); });
    setTimeout(function () { process.exit(0); }, 4000).unref();
  }
  process.on('SIGINT', function () { shutdown('SIGINT'); });
  process.on('SIGTERM', function () { shutdown('SIGTERM'); });
}

process.on('unhandledRejection', function (error) {
  failure('Unhandled promise rejection: ' + (error && error.message ? error.message : String(error)));
});
process.on('uncaughtException', function (error) {
  failure('Uncaught exception: ' + (error && error.stack ? error.stack : String(error)));
  process.exitCode = 1;
});

main().catch(function (error) {
  failure(error.message);
  process.exit(1);
});
