#!/usr/bin/env node
'use strict';

/**
 * DeepAI Code Remote Control - Desktop Bridge
 * -------------------------------------------
 * Runs on the PC that hosts the DeepAI Code desktop app. It attaches to the
 * app through the Chrome DevTools Protocol (CDP), exposes a small authenticated
 * REST + WebSocket API on the local network, and (optionally) publishes the
 * same API through a Cloudflare Quick Tunnel so the Android app can control the
 * desktop from anywhere without router configuration.
 *
 * Safety rules used throughout this file:
 *   - Every HTTP request and every WebSocket upgrade requires the session token.
 *   - Only whitelisted UI actions (accept / reject / stop) can be triggered.
 *   - User supplied strings are validated before they touch the page.
 *   - The token is never written to logs except in the pairing block.
 */

const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const http = require('node:http');
const crypto = require('node:crypto');
const { spawnSync } = require('node:child_process');
const https = require('node:https');
const { pipeline } = require('node:stream/promises');
const express = require('express');
const cors = require('cors');
const qrcode = require('qrcode-terminal');
const { WebSocketServer, WebSocket } = require('ws');
const { chromium } = require('playwright-core');

const VERSION = '1.0.0';
const ROOT = __dirname;
const ENV_FILE = path.join(ROOT, '.env');

const DEFAULTS = {
  host: '0.0.0.0',
  port: 8080,
  cdpUrl: 'http://127.0.0.1:9222',
  pollMs: 1000,
  tunnel: true,
  tunnelWaitMs: 120000,
  sendSettleMs: 450,
  actionSettleMs: 500,
};

const MAX_MESSAGE_LENGTH = 32000;
const MAX_MESSAGES = 40;
const MAX_MESSAGE_CHARS = 4000;
const MAX_BODY_BYTES = '256kb';
const TOKEN_MIN_LENGTH = 16;

const COLOR = Boolean(process.stdout.isTTY) && !process.env.NO_COLOR;
const C = {
  reset: COLOR ? '\u001b[0m' : '',
  bold: COLOR ? '\u001b[1m' : '',
  dim: COLOR ? '\u001b[2m' : '',
  red: COLOR ? '\u001b[31m' : '',
  green: COLOR ? '\u001b[32m' : '',
  yellow: COLOR ? '\u001b[33m' : '',
  cyan: COLOR ? '\u001b[36m' : '',
};

function paint(color, text) {
  return color + text + C.reset;
}

function timestamp() {
  return new Date().toISOString().slice(11, 19);
}

function info(message) {
  console.log(paint(C.dim, '[' + timestamp() + ']') + ' ' + paint(C.cyan, 'info') + '  ' + message);
}

function success(message) {
  console.log(paint(C.dim, '[' + timestamp() + ']') + ' ' + paint(C.green, 'ok') + '    ' + message);
}

function warn(message) {
  console.log(paint(C.dim, '[' + timestamp() + ']') + ' ' + paint(C.yellow, 'warn') + '  ' + message);
}

function failure(message) {
  console.log(paint(C.dim, '[' + timestamp() + ']') + ' ' + paint(C.red, 'error') + ' ' + message);
}

function debug(message) {
  if (process.env.DEBUG || process.env.RC_DEBUG) {
    console.log(paint(C.dim, '[' + timestamp() + '] debug ' + message));
  }
}

function sleep(ms) {
  return new Promise(function (resolve) { setTimeout(resolve, ms); });
}

function isoNow() {
  return new Date().toISOString();
}

function clampText(value, max) {
  const text = String(value === undefined || value === null ? '' : value);
  return text.length > max ? text.slice(0, max) : text;
}

/* -------------------------------------------------------------------------- */
/* Errors                                                                     */
/* -------------------------------------------------------------------------- */

class BridgeError extends Error {
  constructor(code, message, status) {
    super(message);
    this.name = 'BridgeError';
    this.code = code;
    this.status = status || 503;
  }
}

function errorBody(code, message) {
  return { ok: false, error: { code: code, message: message } };
}

/* -------------------------------------------------------------------------- */
/* CLI and environment                                                        */
/* -------------------------------------------------------------------------- */

function parseCli(argv) {
  const out = {};
  for (let index = 0; index < argv.length; index += 1) {
    const arg = argv[index];
    if (arg === '--help' || arg === '-h') { out.help = true; continue; }
    if (arg === '--version' || arg === '-v') { out.version = true; continue; }
    if (arg === '--no-tunnel') { out.tunnel = false; continue; }
    if (arg === '--tunnel') { out.tunnel = true; continue; }
    if (arg.charAt(0) !== '-' ) throw new Error('Unexpected argument: ' + arg);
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
      case 'cdp': out.cdpUrl = takeValue(); break;
      case 'token': out.token = takeValue(); break;
      case 'tunnel-wait': out.tunnelWaitMs = takeValue(); break;
      case 'poll': out.pollMs = takeValue(); break;
      default: throw new Error('Unknown option: --' + name);
    }
  }
  return out;
}

function printHelp() {
  console.log('');
  console.log(paint(C.bold, 'DeepAI Code Remote Control - Desktop Bridge v' + VERSION));
  console.log('');
  console.log('Usage: node server.js [options]');
  console.log('');
  console.log('Options:');
  console.log('  --port <number>        HTTP/WebSocket port (default 8080)');
  console.log('  --host <address>       Bind address (default 0.0.0.0)');
  console.log('  --cdp <url>            DeepAI Code CDP endpoint (default http://127.0.0.1:9222)');
  console.log('  --token <token>        Use a specific security token and save it to .env');
  console.log('  --no-tunnel            Disable the Cloudflare Quick Tunnel');
  console.log('  --tunnel-wait <ms>     Max time to wait for the public URL (default 120000)');
  console.log('  --poll <ms>            UI polling interval (default 1000)');
  console.log('  --help                 Show this help');
  console.log('  --version              Show the version');
  console.log('');
  console.log('Environment variables: PORT, HOST, CDP_URL, SECRET_TOKEN, ENABLE_TUNNEL,');
  console.log('TUNNEL_WAIT_MS, POLL_INTERVAL_MS, LAN_HOST, TOKEN_ROTATE, DEBUG');
  console.log('');
}

function envBool(name, fallback) {
  const raw = process.env[name];
  if (raw === undefined || raw === '') return fallback;
  return /^(1|true|yes|on)$/i.test(String(raw).trim());
}

function envInt(name, fallback) {
  const raw = process.env[name];
  if (raw === undefined || raw === '') return fallback;
  const value = Number(raw);
  if (!Number.isInteger(value)) return fallback;
  return value;
}

function loadEnvFile(file) {
  const applied = new Set();
  if (!fs.existsSync(file)) return applied;
  let raw = '';
  try {
    raw = fs.readFileSync(file, 'utf8');
  } catch (error) {
    warn('Could not read .env: ' + error.message);
    return applied;
  }
  for (const line of raw.split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.charAt(0) === '#') continue;
    const separator = trimmed.indexOf('=');
    if (separator <= 0) continue;
    const key = trimmed.slice(0, separator).trim();
    if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(key)) continue;
    if (process.env[key] !== undefined && process.env[key] !== '') continue;
    let value = trimmed.slice(separator + 1).trim();
    const first = value.charAt(0);
    const last = value.charAt(value.length - 1);
    if (value.length >= 2 && (first === '"' || first === "'") && last === first) {
      value = value.slice(1, -1);
    }
    process.env[key] = value;
    applied.add(key);
  }
  return applied;
}

function persistToken(token, resetRotation) {
  let lines = [];
  if (fs.existsSync(ENV_FILE)) {
    try {
      lines = fs.readFileSync(ENV_FILE, 'utf8').split(/\r?\n/);
    } catch (error) {
      warn('Could not read existing .env: ' + error.message);
      lines = [];
    }
  }

  const output = [];
  let replaced = false;
  let rotationReset = false;
  for (const line of lines) {
    if (/^\s*SECRET_TOKEN\s*=/.test(line)) {
      if (!replaced) {
        output.push('SECRET_TOKEN=' + token);
        replaced = true;
      }
      continue;
    }
    if (resetRotation && /^\s*TOKEN_ROTATE\s*=/.test(line)) {
      if (!rotationReset) {
        output.push('TOKEN_ROTATE=0');
        rotationReset = true;
      }
      continue;
    }
    output.push(line);
  }
  while (output.length && output[output.length - 1] === '') output.pop();
  if (!replaced) {
    if (output.length) output.push('');
    output.push('SECRET_TOKEN=' + token);
  }

  const temporary = ENV_FILE + '.' + process.pid + '.tmp';
  try {
    fs.writeFileSync(temporary, output.join('\n') + '\n', { mode: 0o600 });
    fs.renameSync(temporary, ENV_FILE);
    try { fs.chmodSync(ENV_FILE, 0o600); } catch (error) { /* best effort on Windows */ }
  } catch (error) {
    try { if (fs.existsSync(temporary)) fs.unlinkSync(temporary); } catch (cleanupError) { /* ignore */ }
    warn('Could not save the token to .env: ' + error.message);
  }
}

function resolveToken(cli, shellHadToken, fileHadToken) {
  if (cli.token) {
    if (cli.token.length < TOKEN_MIN_LENGTH) {
      throw new Error('--token must be at least ' + TOKEN_MIN_LENGTH + ' characters long.');
    }
    persistToken(cli.token, true);
    return { token: cli.token, source: 'command line' };
  }

  const rotate = envBool('TOKEN_ROTATE', false);
  const configured = (process.env.SECRET_TOKEN || '').trim();
  if (!rotate && configured.length >= TOKEN_MIN_LENGTH) {
    return {
      token: configured,
      source: shellHadToken ? 'environment' : fileHadToken ? 'saved .env' : 'environment',
    };
  }

  const token = crypto.randomBytes(32).toString('base64url');
  persistToken(token, rotate);
  process.env.SECRET_TOKEN = token;
  if (rotate) process.env.TOKEN_ROTATE = '0';
  return {
    token: token,
    source: fileHadToken || shellHadToken ? 'rotated' : 'generated',
  };
}

function intOption(value, fallback, min, max, label) {
  if (value === undefined || value === null || value === '') return fallback;
  const number = Number(value);
  if (!Number.isInteger(number) || number < min || number > max) {
    throw new Error('Invalid ' + label + ': ' + value);
  }
  return number;
}

function normalizeCdpUrl(value) {
  let url = String(value || DEFAULTS.cdpUrl).trim();
  if (!/^[a-z]+:\/\//i.test(url)) url = 'http://' + url;
  let parsed;
  try {
    parsed = new URL(url);
  } catch (error) {
    throw new Error('Invalid CDP URL: ' + value);
  }
  if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
    throw new Error('CDP URL must use http or https.');
  }
  return parsed.toString().replace(/\/$/, '');
}

/* -------------------------------------------------------------------------- */
/* Network helpers                                                            */
/* -------------------------------------------------------------------------- */

function listLanAddresses() {
  const result = [];
  const interfaces = os.networkInterfaces();
  for (const name of Object.keys(interfaces)) {
    for (const entry of interfaces[name] || []) {
      if (entry.family !== 'IPv4' || entry.internal) continue;
      result.push({ name: name, address: entry.address });
    }
  }
  return result;
}

function isPrivateAddress(address) {
  return /^10\./.test(address) ||
    /^192\.168\./.test(address) ||
    /^172\.(1[6-9]|2[0-9]|3[01])\./.test(address) ||
    /^169\.254\./.test(address);
}

function pickLanAddress(override) {
  if (override) return override;
  const addresses = listLanAddresses();
  const scored = addresses.map(function (entry) {
    let score = 0;
    if (isPrivateAddress(entry.address)) score += 10;
    if (/(wi-?fi|wlan|wireless|ethernet|eth|en0|en1)/i.test(entry.name)) score += 5;
    if (/(virtual|vmware|vbox|hyper-v|vethernet|tap|tun|loopback|docker|wsl|bluetooth)/i.test(entry.name)) score -= 8;
    return { name: entry.name, address: entry.address, score: score };
  }).sort(function (a, b) { return b.score - a.score; });
  return scored.length ? scored[0].address : '127.0.0.1';
}

function findOnPath(executable) {
  const extensions = process.platform === 'win32' ? ['', '.exe', '.cmd', '.bat'] : [''];
  const directories = String(process.env.PATH || '').split(path.delimiter);
  for (const directory of directories) {
    if (!directory) continue;
    for (const extension of extensions) {
      const candidate = path.join(directory, executable + extension);
      try {
        if (fs.existsSync(candidate) && fs.statSync(candidate).isFile()) return candidate;
      } catch (error) { /* ignore unreadable PATH entries */ }
    }
  }
  return null;
}

/* -------------------------------------------------------------------------- */
/* Authentication and throttling                                              */
/* -------------------------------------------------------------------------- */

function safeTokenEquals(provided, expected) {
  if (typeof provided !== 'string' || provided.length === 0 || provided.length > 256) return false;
  const left = Buffer.from(provided, 'utf8');
  const right = Buffer.from(expected, 'utf8');
  if (left.length !== right.length) return false;
  try {
    return crypto.timingSafeEqual(left, right);
  } catch (error) {
    return false;
  }
}

function clientIp(req) {
  const socketAddress = req.socket && req.socket.remoteAddress;
  const fromLoopback = socketAddress === '127.0.0.1' ||
    socketAddress === '::1' ||
    socketAddress === '::ffff:127.0.0.1';
  const forwarded = req.headers['cf-connecting-ip'];
  if (fromLoopback && typeof forwarded === 'string' && forwarded.length <= 64) {
    return forwarded.trim();
  }
  return socketAddress || 'unknown';
}

function bearerToken(req) {
  const header = req.headers.authorization;
  if (typeof header === 'string') {
    const match = /^Bearer\s+(.+)$/i.exec(header.trim());
    if (match) return match[1].trim();
  }
  const custom = req.headers['x-api-token'];
  if (typeof custom === 'string' && custom.trim()) return custom.trim();
  const query = req.query && req.query.token;
  if (typeof query === 'string') return query;
  return '';
}

function createFailedAuthGuard() {
  const entries = new Map();
  const windowMs = 60000;
  const maxFailures = 12;
  const blockMs = 5 * 60000;

  const timer = setInterval(function () {
    const now = Date.now();
    for (const entry of entries) {
      const key = entry[0];
      const value = entry[1];
      if (now - value.last > blockMs && now - value.first > windowMs) entries.delete(key);
    }
  }, 60000);
  if (timer.unref) timer.unref();

  return {
    isBlocked: function (ip) {
      const entry = entries.get(ip);
      return Boolean(entry && entry.blockedUntil && entry.blockedUntil > Date.now());
    },
    recordFailure: function (ip) {
      const now = Date.now();
      let entry = entries.get(ip);
      if (!entry || now - entry.first > windowMs) {
        entry = { first: now, last: now, count: 0, blockedUntil: 0 };
        entries.set(ip, entry);
      }
      entry.last = now;
      entry.count += 1;
      if (entry.count >= maxFailures) entry.blockedUntil = now + blockMs;
    },
    clear: function (ip) {
      entries.delete(ip);
    },
  };
}

function createCommandLimiter() {
  const buckets = new Map();
  const windowMs = 60000;
  const maxCommands = 40;

  const timer = setInterval(function () {
    const now = Date.now();
    for (const entry of buckets) {
      if (now - entry[1].start > windowMs) buckets.delete(entry[0]);
    }
  }, 60000);
  if (timer.unref) timer.unref();

  return function allow(ip) {
    const now = Date.now();
    let bucket = buckets.get(ip);
    if (!bucket || now - bucket.start > windowMs) {
      bucket = { start: now, count: 0 };
      buckets.set(ip, bucket);
    }
    bucket.count += 1;
    return bucket.count <= maxCommands;
  };
}

/* -------------------------------------------------------------------------- */
/* In-page reader                                                             */
/* -------------------------------------------------------------------------- */

/**
 * Runs inside the DeepAI Code renderer. It must stay self contained: every
 * helper it needs is declared here, and all configuration arrives through cfg.
 * The selectors target the real DeepAI Code UI, with generic fallbacks for
 * future UI revisions.
 */
function readUi(cfg) {
  const queryAll = function (selector, root) {
    try {
      return Array.from((root || document).querySelectorAll(selector));
    } catch (error) {
      return [];
    }
  };

  const isVisible = function (element) {
    if (!element || !element.isConnected) return false;
    const rect = element.getBoundingClientRect();
    if (rect.width < 2 || rect.height < 2) return false;
    if (!element.getClientRects().length) return false;
    const style = window.getComputedStyle(element);
    return style.display !== 'none' && style.visibility !== 'hidden' && style.opacity !== '0';
  };

  const textOf = function (element) {
    const raw = (element.innerText || element.textContent || '') + '';
    return raw.replace(/\u00a0/g, ' ').replace(/\r/g, '').trim();
  };

  const attr = function (element, name) {
    return (element.getAttribute(name) || '').trim();
  };

  const clamp = function (value, max) {
    const text = String(value || '');
    return text.length > max ? text.slice(0, max) : text;
  };

  const stripNoise = function (node) {
    const clone = node.cloneNode(true);
    const noise = clone.querySelectorAll('button, [role="button"], svg, style, script, [aria-hidden="true"], [data-thread-find-ignore], [data-user-message-footer]');
    for (let index = 0; index < noise.length; index += 1) noise[index].remove();
    return textOf(clone);
  };

  const newKey = function (prefix) {
    return prefix + Math.random().toString(36).slice(2, 10);
  };

  const actionDefs = cfg.actions.map(function (definition) {
    return { action: definition.action, pattern: new RegExp(definition.source, definition.flags) };
  });
  const labelOf = function (element) {
    return (attr(element, 'aria-label') || textOf(element)).replace(/\s+/g, ' ').trim();
  };
  const actionFor = function (label) {
    for (const definition of actionDefs) {
      if (definition.pattern.test(label)) return definition.action;
    }
    return '';
  };
  const actionScore = function (action, label) {
    if (action === 'accept') {
      if (/^approve$/i.test(label)) return 100;
      if (/^accept$/i.test(label)) return 95;
      if (/^allow once$/i.test(label)) return 90;
      if (/^allow for this thread$/i.test(label)) return 85;
      return 70;
    }
    if (action === 'reject') {
      if (/^(decline|deny|reject)$/i.test(label)) return 100;
      if (/^reject once$/i.test(label)) return 95;
      return 80;
    }
    return 100;
  };
  const isApprovalControl = function (button) {
    const action = actionFor(labelOf(button));
    return action === 'accept' || action === 'reject';
  };

  let composer = null;
  for (const selector of cfg.composer) {
    composer = queryAll(selector).find(isVisible) || null;
    if (composer) break;
  }

  let composerState = { found: false, empty: true, disabled: true, tag: null };
  if (composer) {
    const content = composer.isContentEditable ? textOf(composer) : String(composer.value || '');
    composerState = {
      found: true,
      empty: content.length === 0,
      disabled: composer.disabled === true ||
        attr(composer, 'aria-readonly') === 'true' ||
        attr(composer, 'aria-disabled') === 'true' ||
        composer.getAttribute('contenteditable') === 'false',
      tag: composer.tagName ? composer.tagName.toLowerCase() : null,
    };
  }

  let messageRows = [];
  for (const selector of cfg.messages) {
    const found = queryAll(selector).filter(isVisible);
    if (found.length) {
      messageRows = found;
      break;
    }
  }
  messageRows = messageRows.filter(function (element) {
    return !messageRows.some(function (other) { return other !== element && other.contains(element); });
  });

  let messages = [];
  for (const row of messageRows) {
    const roleAttribute = (attr(row, 'data-message-role') || attr(row, 'data-message-author-role') || attr(row, 'data-role')).toLowerCase();
    const structured = row.hasAttribute('data-message-role') || row.hasAttribute('data-message-author-role') || row.hasAttribute('data-message-id');
    if (structured && !roleAttribute) continue;

    let role = 'unknown';
    if (/user|human/.test(roleAttribute)) role = 'user';
    else if (/assistant|agent|bot|ai/.test(roleAttribute)) role = 'assistant';
    else if (structured) continue;

    let text = '';
    const userBody = row.querySelector('[data-user-message-body]');
    if (userBody) {
      text = stripNoise(userBody);
    }
    if (!text) {
      const bodies = Array.from(row.querySelectorAll('.chat-markdown, [data-message-content]')).filter(isVisible);
      if (bodies.length) {
        text = bodies.map(function (body) { return stripNoise(body); }).filter(Boolean).join('\n\n');
      }
    }
    if (!text) text = stripNoise(row);
    text = clamp(text, cfg.maxMessageChars);
    if (!text) continue;

    const timeElement = row.querySelector('time[datetime]');
    messages.push({
      id: attr(row, 'data-message-id') || '',
      role: role,
      text: text,
      at: timeElement ? attr(timeElement, 'datetime') : '',
    });
  }
  messages = messages.slice(-cfg.maxMessages);

  const chats = [];
  const threadRows = queryAll(cfg.threadItems).filter(isVisible);
  for (const item of threadRows) {
    const row = item.querySelector('[data-testid^="thread-row-"]') || item;
    if (!isVisible(row)) continue;
    let title = attr(row, 'aria-label');
    if (!title) title = textOf(row).split('\n')[0].trim();
    if (!title || title.length > 220) continue;

    let key = attr(row, 'data-deepai-remote-key');
    if (!key) {
      key = newKey('chat-');
      row.setAttribute('data-deepai-remote-key', key);
    }
    const testId = attr(row, 'data-testid');
    const id = testId.indexOf('thread-row-') === 0 ? testId.slice('thread-row-'.length) : (attr(row, 'data-thread-key') || key);
    const active = attr(row, 'data-active') === 'true' ||
      attr(row, 'aria-current') === 'page' ||
      attr(item, 'data-active') === 'true';

    chats.push({ key: key, id: id, title: title, active: active, element: row, project: '' });
  }

  const projectHeaders = queryAll(cfg.projectHeaders).filter(function (element) {
    return isVisible(element) && !element.querySelector(cfg.threadItems);
  });
  const headers = [];
  for (const element of projectHeaders) {
    const text = textOf(element).replace(/\s+/g, ' ').trim();
    if (!text || text.length > 120) continue;
    headers.push({ element: element, text: text });
  }
  for (const chat of chats) {
    let project = '';
    for (const header of headers) {
      if (header.element === chat.element || header.element.contains(chat.element)) continue;
      if (chat.element.compareDocumentPosition(header.element) & Node.DOCUMENT_POSITION_PRECEDING) {
        project = header.text;
      }
    }
    chat.project = project;
    delete chat.element;
  }

  const detailElement = queryAll('[data-approval-detail]').find(isVisible) || null;

  // Approval buttons live next to the detail text, inside the composer's
  // approval drawer. Climb to a bounded container so unrelated page buttons
  // that happen to say "Yes" or "Cancel" are never exposed as actions.
  let approvalRoot = null;
  if (detailElement) {
    for (const selector of cfg.approvalContainers) {
      const candidate = detailElement.closest(selector);
      if (!candidate || candidate === document.body) continue;
      const hasControl = queryAll(cfg.buttons, candidate).some(function (button) {
        return isVisible(button) && isApprovalControl(button);
      });
      if (hasControl) {
        approvalRoot = candidate;
        break;
      }
    }
  }
  if (detailElement && !approvalRoot) {
    let node = detailElement.parentElement;
    for (let depth = 0; depth < 8 && node && node !== document.body; depth += 1) {
      const buttons = queryAll(cfg.buttons, node).filter(isVisible);
      const hasAccept = buttons.some(function (button) { return actionFor(labelOf(button)) === 'accept'; });
      const hasReject = buttons.some(function (button) { return actionFor(labelOf(button)) === 'reject'; });
      if (hasAccept && hasReject && buttons.length <= 8) {
        approvalRoot = node;
        break;
      }
      node = node.parentElement;
    }
  }

  const actionButtons = queryAll(cfg.buttons).filter(isVisible);
  const best = new Map();
  for (const button of actionButtons) {
    if (composer && (button === composer || composer.contains(button))) continue;
    const label = labelOf(button);
    if (!label || label.length > 90) continue;

    const action = actionFor(label);
    if (!action) continue;

    const insideApproval = Boolean(approvalRoot && approvalRoot.contains(button));
    const stopControl = action === 'stop' && /^stop (generation|response)$/i.test(label);
    if (!insideApproval && !stopControl) continue;

    const disabled = button.disabled === true || attr(button, 'aria-disabled') === 'true';
    const score = actionScore(action, label) + (disabled ? 0 : 10);
    const current = best.get(action);
    if (!current || score > current.score) {
      best.set(action, { button: button, label: label, action: action, disabled: disabled, score: score });
    }
  }

  const actionOrder = actionDefs.map(function (definition) { return definition.action; });
  const actions = [];
  for (const action of actionOrder) {
    const candidate = best.get(action);
    if (!candidate) continue;
    let key = attr(candidate.button, 'data-deepai-remote-action');
    if (!key) {
      key = newKey('act-');
      candidate.button.setAttribute('data-deepai-remote-action', key);
    }
    actions.push({
      action: action,
      label: clamp(candidate.label, 90),
      key: key,
      disabled: candidate.disabled,
    });
  }

  let approvalDetail = '';
  if (detailElement) approvalDetail = clamp(textOf(detailElement), 800);

  let statusLine = '';
  const statusElement = queryAll(cfg.statusLine).find(isVisible);
  if (statusElement) statusLine = clamp(textOf(statusElement).replace(/\s+/g, ' '), 300);

  const streaming = cfg.streaming.some(function (selector) {
    return queryAll(selector).some(isVisible);
  });

  let title = '';
  const activeChat = chats.find(function (chat) { return chat.active; });
  if (activeChat) title = activeChat.title;
  if (!title) {
    for (const selector of cfg.title) {
      const element = queryAll(selector).find(isVisible);
      if (!element) continue;
      const candidate = textOf(element).split('\n')[0].trim();
      if (candidate) { title = candidate; break; }
    }
  }
  if (!title) {
    title = String(document.title || '').replace(/\s*[-|]\s*DeepAI Code.*$/i, '').trim();
  }

  return {
    title: title,
    url: String(location.href || ''),
    chats: chats,
    messages: messages,
    actions: actions,
    streaming: streaming,
    composer: composerState,
    approvalDetail: approvalDetail,
    statusLine: statusLine,
    at: Date.now(),
  };
}

const COMPOSER_SELECTORS = [
  '[data-testid="composer-editor"]:visible',
  '[data-testid="composer-editor"]',
  '[contenteditable="true"]:visible',
  'textarea:visible',
];

const SUBMIT_SELECTORS = [
  '[aria-label="Submit message"]:visible',
  '[aria-label="Queue message"]:visible',
  '[aria-label="Steer message"]:visible',
  '[data-testid="send-button"]:visible',
  'button[type="submit"]:visible',
];

const READ_CONFIG = {
  composer: [
    '[data-testid="composer-editor"]',
    '[contenteditable="true"]',
  ],
  messages: [
    '[data-message-role][data-message-id]',
    '[data-message-role]',
    '[data-message-author-role]',
    '[data-testid^="message-"]',
  ],
  threadItems: '[data-thread-item]',
  projectHeaders: '[class*="project-header"]',
  statusLine: '[data-chat-thread-status-line]',
  streaming: [
    '[data-streaming]',
    '[data-timeline-row-kind="working"]',
    '[aria-label="Stop generation"]',
  ],
  title: [
    '[data-chat-header] h1',
    '[data-chat-header] [data-thread-title]',
    '[data-chat-header]',
  ],
  buttons: 'button, [role="button"]',
  maxMessageChars: MAX_MESSAGE_CHARS,
  maxMessages: 60,
  approvalContainers: [
    '[data-chat-composer-top-drawer]',
    '[data-chat-composer-collapsed-controls]',
  ],
  actions: [
    {
      action: 'accept',
      source: '^(approve|accept|allow once|allow for this thread|yes|confirm|run)$',
      flags: 'i',
    },
    {
      action: 'reject',
      source: '^(reject( once)?|deny|decline|no)$',
      flags: 'i',
    },
    {
      action: 'stop',
      source: '^(stop generation|stop response)$',
      flags: 'i',
    },
  ],
};

/* -------------------------------------------------------------------------- */
/* CDP bridge                                                                 */
/* -------------------------------------------------------------------------- */

class SerialQueue {
  constructor() {
    this.tail = Promise.resolve();
  }

  run(task) {
    const next = this.tail.then(task, task);
    this.tail = next.then(function () {}, function () {});
    return next;
  }
}

class AppBridge {
  constructor(options) {
    this.cdpUrl = options.cdpUrl;
    this.page = null;
    this.browser = null;
    this.connecting = null;
    this.retryAt = 0;
    this.retryDelay = 1000;
    this.lastError = null;
    this.connectedAt = null;
    this.queue = new SerialQueue();
  }

  get ready() {
    return Boolean(this.page && !this.page.isClosed());
  }

  async ensureConnected() {
    if (this.ready) return true;
    if (this.connecting) return this.connecting;
    if (Date.now() < this.retryAt) return false;

    this.connecting = this.connectOnce()
      .catch((error) => {
        this.lastError = error.message;
        this.retryDelay = Math.min(Math.round(this.retryDelay * 1.6), 5000);
        this.retryAt = Date.now() + this.retryDelay;
        debug('CDP connection failed: ' + error.message);
        return false;
      })
      .finally(() => {
        this.connecting = null;
      });

    return this.connecting;
  }

  async connectOnce() {
    if (this.browser && this.browser.isConnected()) {
      const page = await this.findPage(this.browser);
      if (!page) {
        throw new BridgeError(
          'APP_NOT_READY',
          'DeepAI Code is running but its chat composer is not available yet. Open a project or chat window and try again.',
          503
        );
      }
      this.attachPage(page);
      return true;
    }

    let browser;
    try {
      browser = await chromium.connectOverCDP(this.cdpUrl, { timeout: 10000 });
    } catch (error) {
      throw new BridgeError(
        'CDP_UNREACHABLE',
        'Cannot reach DeepAI Code at ' + this.cdpUrl + '. Start it with start.bat or with --remote-debugging-port=9222.',
        503
      );
    }

    this.browser = browser;
    browser.on('disconnected', () => {
      if (this.browser !== browser) return;
      this.browser = null;
      this.page = null;
      this.lastError = 'The CDP connection was closed.';
      this.retryAt = Date.now() + 1000;
      debug('CDP disconnected');
    });

    const page = await this.findPage(browser);
    if (!page) {
      throw new BridgeError(
        'APP_NOT_READY',
        'Connected to the DeepAI Code debug port, but no chat window with a composer was found.',
        503
      );
    }
    this.attachPage(page);
    success('Connected to DeepAI Code via CDP.');
    return true;
  }

  attachPage(page) {
    this.page = page;
    this.lastError = null;
    this.connectedAt = Date.now();
    this.retryDelay = 1000;
    this.retryAt = 0;
    try { page.setDefaultTimeout(8000); } catch (error) { /* older playwright builds */ }

    if (page.__rcCloseBound) return;
    page.__rcCloseBound = true;
    page.on('close', () => {
      if (this.page === page) {
        this.page = null;
        this.lastError = 'The DeepAI Code window was closed.';
        this.retryAt = Date.now() + 1000;
      }
    });
  }

  async findPage(browser) {
    const pages = [];
    for (const context of browser.contexts()) {
      for (const page of context.pages()) {
        if (!page.isClosed()) pages.push(page);
      }
    }

    let bestPage = null;
    let bestScore = -1;
    for (const page of pages) {
      let score = 0;
      try {
        const url = page.url();
        const title = await page.title();
        if (/deepai/i.test(url)) score += 20;
        if (/deepai code/i.test(title)) score += 20;
        const composerCount = await page.locator('[data-testid="composer-editor"]').count();
        if (composerCount > 0) score += 100;
        else if (await page.locator('[contenteditable="true"]').count() > 0) score += 20;
        else if (await page.locator('main').count() > 0) score += 5;
      } catch (error) {
        continue;
      }
      if (score > bestScore) {
        bestScore = score;
        bestPage = page;
      }
    }
    return bestScore > 0 ? bestPage : null;
  }

  requirePage() {
    if (!this.ready) {
      throw new BridgeError(
        'APP_NOT_CONNECTED',
        'DeepAI Code is not connected. Open the app and make sure it started with --remote-debugging-port=9222.',
        503
      );
    }
    return this.page;
  }

  reportFailure(error) {
    this.lastError = error.message;
    const message = String(error && error.message ? error.message : error);
    if (/closed|Target page|Session closed|Connection closed|detached|Target crashed/i.test(message)) {
      this.page = null;
      this.retryAt = Date.now() + 1200;
    }
  }

  async captureUi() {
    const page = this.requirePage();
    return this.queue.run(async () => {
      try {
        return await page.evaluate(readUi, READ_CONFIG);
      } catch (error) {
        this.reportFailure(error);
        throw new BridgeError('APP_UNAVAILABLE', 'Could not read the DeepAI Code interface: ' + error.message, 503);
      }
    });
  }

  async firstVisible(selectors) {
    const page = this.requirePage();
    for (const selector of selectors) {
      try {
        const locator = page.locator(selector).first();
        if (await locator.count() === 0) continue;
        if (!(await locator.isVisible())) continue;
        return locator;
      } catch (error) {
        continue;
      }
    }
    return null;
  }

  async firstVisibleEnabled(selectors) {
    const page = this.requirePage();
    for (const selector of selectors) {
      try {
        const locator = page.locator(selector).first();
        if (await locator.count() === 0) continue;
        if (!(await locator.isVisible())) continue;
        if (!(await locator.isEnabled())) continue;
        return locator;
      } catch (error) {
        continue;
      }
    }
    return null;
  }

  async clickByAttribute(attribute, key, label) {
    if (!/^[A-Za-z0-9_-]{4,90}$/.test(key)) {
      throw new BridgeError('INVALID_SELECTION', 'Invalid selection key.', 400);
    }
    const page = this.requirePage();
    const locator = page.locator('[' + attribute + '="' + key + '"]').first();
    if (await locator.count() === 0) {
      throw new BridgeError('STALE_SELECTION', 'That ' + label + ' is no longer on screen. Refresh and try again.', 409);
    }
    try {
      await locator.scrollIntoViewIfNeeded({ timeout: 4000 });
    } catch (error) { /* it may already be in view */ }
    await locator.click({ timeout: 8000 });
  }

  async switchChat(chat) {
    if (!this.ready) this.requirePage();
    if (chat.active) return;
    await this.queue.run(async () => {
      await this.clickByAttribute('data-deepai-remote-key', chat.key, 'chat');
      await this.page.waitForTimeout(500);
    });
  }

  async sendMessage(message) {
    const page = this.requirePage();
    await this.queue.run(async () => {
      const composer = await this.firstVisible(COMPOSER_SELECTORS);
      if (!composer) {
        throw new BridgeError(
          'COMPOSER_NOT_FOUND',
          'The chat composer is not visible. Open a chat or a new thread in DeepAI Code and try again.',
          409
        );
      }

      await composer.click({ timeout: 6000 });
      try {
        await composer.fill(message, { timeout: 6000 });
      } catch (error) {
        await page.keyboard.press('Control+A');
        await page.keyboard.insertText(message);
      }
      await page.waitForTimeout(180);

      let submit = null;
      for (let attempt = 0; attempt < 6; attempt += 1) {
        submit = await this.firstVisibleEnabled(SUBMIT_SELECTORS);
        if (submit) break;
        await page.waitForTimeout(120);
      }

      if (submit) {
        await submit.click({ timeout: 6000 });
      } else {
        await composer.press('Enter', { timeout: 6000 });
      }
      await page.waitForTimeout(DEFAULTS.sendSettleMs);
    });
  }

  async performAction(action) {
    const ui = await this.captureUi();
    const snapshot = composeSnapshot(ui, this, null);
    const candidate = snapshot.actions.find(function (entry) {
      return entry.action === action && !entry.disabled;
    });

    if (!candidate) {
      if (action === 'stop') {
        const fallback = await this.firstVisible(['[aria-label="Stop generation"]:visible', '[aria-label="Stop generation"]']);
        if (fallback) {
          await this.queue.run(async () => {
            await fallback.click({ timeout: 6000 });
            await this.page.waitForTimeout(DEFAULTS.actionSettleMs);
          });
          return;
        }
      }
      throw new BridgeError(
        'ACTION_UNAVAILABLE',
        'No visible "' + action + '" control is available right now.',
        409
      );
    }

    if (action === 'reject' && !/deny|decline|reject|no\b/i.test(candidate.label)) {
      const hasAccept = snapshot.actions.some(function (entry) {
        return entry.action === 'accept' && !entry.disabled;
      });
      if (!hasAccept) {
        throw new BridgeError('ACTION_UNAVAILABLE', 'No approval prompt is waiting for a decision.', 409);
      }
    }

    await this.queue.run(async () => {
      await this.clickByAttribute('data-deepai-remote-action', candidate.key, action + ' button');
      await this.page.waitForTimeout(DEFAULTS.actionSettleMs);
    });
  }
}

/* -------------------------------------------------------------------------- */
/* Snapshot composition                                                       */
/* -------------------------------------------------------------------------- */

function normalizeMessages(rawMessages) {
  const output = [];
  for (const raw of rawMessages || []) {
    const text = String(raw.text || '').replace(/\u0000/g, '').trim();
    if (!text) continue;
    const previous = output[output.length - 1];
    if (previous && previous.role === raw.role && previous.text === text) continue;
    const role = raw.role === 'user' ? 'user' : raw.role === 'assistant' ? 'assistant' : 'unknown';
    const id = raw.id || 'msg-' + crypto.createHash('sha1').update(role + ':' + text).digest('hex').slice(0, 12);
    output.push({
      id: id,
      role: role,
      text: text,
      at: raw.at || null,
    });
  }
  return output.slice(-MAX_MESSAGES);
}

function composeSnapshot(ui, bridge, previous) {
  const chats = (ui.chats || []).map(function (chat) {
    return {
      id: String(chat.id || chat.key),
      title: String(chat.title),
      project: chat.project ? String(chat.project) : null,
      active: Boolean(chat.active),
      key: String(chat.key),
    };
  });

  const activeChat = chats.find(function (chat) { return chat.active; }) || null;
  const projects = [];
  for (const chat of chats) {
    if (!chat.project) continue;
    let project = projects.find(function (entry) { return entry.name === chat.project; });
    if (!project) {
      project = { name: chat.project, chats: 0 };
      projects.push(project);
    }
    project.chats += 1;
  }

  const messages = normalizeMessages(ui.messages);
  const allActions = (ui.actions || []).map(function (action) {
    return {
      action: action.action,
      label: action.label,
      key: action.key,
      disabled: Boolean(action.disabled),
    };
  });
  const actions = allActions.filter(function (action) { return !action.disabled; });
  const hasApproval = actions.some(function (action) {
    return action.action === 'accept' || action.action === 'reject';
  });
  const hasStop = actions.some(function (action) { return action.action === 'stop'; });
  const statusLine = clampText(ui.statusLine || '', 300);
  const writing = !hasApproval && (Boolean(ui.streaming) || hasStop || /working|running|thinking|generating|waiting/i.test(statusLine));
  const state = hasApproval ? 'waiting_for_approval' : writing ? 'working' : 'idle';

  return {
    at: Date.now(),
    app: {
      connected: true,
      cdpUrl: bridge.cdpUrl,
      pageUrl: ui.url || null,
      title: ui.title || null,
      error: null,
      lastSeenAt: isoNow(),
    },
    chat: {
      id: activeChat ? activeChat.id : null,
      title: activeChat ? activeChat.title : (ui.title || null),
      project: activeChat ? activeChat.project : null,
      active: Boolean(activeChat),
    },
    chats: chats,
    projects: projects,
    agent: {
      state: state,
      writing: state === 'working',
      awaitingApproval: hasApproval,
      statusLine: statusLine,
    },
    actions: allActions,
    approvalDetail: clampText(ui.approvalDetail || '', 800),
    composer: ui.composer || { found: false, empty: true, disabled: true },
    messages: messages,
    lastMessage: messages.length ? messages[messages.length - 1] : null,
    messageCount: messages.length,
    stale: false,
  };
}

function disconnectedSnapshot(errorMessage, previous) {
  const previousMessages = previous && previous.messages ? previous.messages : [];
  return {
    at: Date.now(),
    app: {
      connected: false,
      cdpUrl: CONFIG.cdpUrl,
      pageUrl: null,
      title: null,
      error: errorMessage || 'DeepAI Code is not connected.',
      lastSeenAt: previous && previous.app ? previous.app.lastSeenAt : null,
    },
    chat: previous ? previous.chat : { id: null, title: null, project: null, active: false },
    chats: previous ? previous.chats : [],
    projects: previous ? previous.projects : [],
    agent: { state: 'offline', writing: false, awaitingApproval: false, statusLine: '' },
    actions: [],
    approvalDetail: '',
    composer: { found: false, empty: true, disabled: true },
    messages: previousMessages,
    lastMessage: previousMessages.length ? previousMessages[previousMessages.length - 1] : null,
    messageCount: previousMessages.length,
    stale: true,
  };
}

function statusPayload(snapshot) {
  return {
    bridge: bridgeInfo(),
    app: snapshot.app,
    chat: snapshot.chat,
    chats: snapshot.chats,
    projects: snapshot.projects,
    agent: snapshot.agent,
    actions: snapshot.actions,
    composer: snapshot.composer,
    approvalDetail: snapshot.approvalDetail,
    lastMessage: snapshot.lastMessage,
    messageCount: snapshot.messageCount,
    stale: Boolean(snapshot.stale),
    at: new Date(snapshot.at).toISOString(),
  };
}

/* -------------------------------------------------------------------------- */
/* Cloudflare Quick Tunnel                                                    */
/* -------------------------------------------------------------------------- */

function cloudflaredDownloadUrl() {
  const base = 'https://github.com/cloudflare/cloudflared/releases/latest/download/';
  const arch = process.arch;
  if (process.platform === 'win32') {
    if (arch === 'x64') return base + 'cloudflared-windows-amd64.exe';
    if (arch === 'ia32') return base + 'cloudflared-windows-386.exe';
    if (arch === 'arm64') return base + 'cloudflared-windows-arm64.exe';
  }
  if (process.platform === 'linux') {
    if (arch === 'x64') return base + 'cloudflared-linux-amd64';
    if (arch === 'arm64') return base + 'cloudflared-linux-arm64';
    if (arch === 'arm') return base + 'cloudflared-linux-arm';
    if (arch === 'ia32') return base + 'cloudflared-linux-386';
  }
  return null;
}

function withTimeout(promise, ms, label) {
  return new Promise(function (resolve, reject) {
    const timer = setTimeout(function () {
      reject(new Error(label + ' timed out after ' + Math.round(ms / 1000) + ' seconds'));
    }, ms);
    promise.then(function (value) {
      clearTimeout(timer);
      resolve(value);
    }, function (error) {
      clearTimeout(timer);
      reject(error);
    });
  });
}

function openDownload(url, redirects) {
  return new Promise(function (resolve, reject) {
    const request = https.get(url, {
      timeout: 30000,
      signal: AbortSignal.timeout(600000),
      headers: {
        'user-agent': 'deepai-code-remote-control/' + VERSION,
        accept: 'application/octet-stream',
      },
    }, function (response) {
      const status = response.statusCode || 0;
      const location = response.headers.location;
      if ([301, 302, 303, 307, 308].indexOf(status) !== -1 && location) {
        response.resume();
        if (redirects >= 5) {
          reject(new Error('too many redirects'));
          return;
        }
        openDownload(new URL(location, url).toString(), redirects + 1).then(resolve, reject);
        return;
      }
      if (status !== 200) {
        response.resume();
        reject(new Error('download failed with HTTP ' + status));
        return;
      }
      resolve(response);
    });
    request.on('timeout', function () { request.destroy(new Error('download stalled')); });
    request.on('error', reject);
  });
}

async function downloadCloudflared(destination) {
  const url = cloudflaredDownloadUrl();
  if (!url) throw new Error('no direct download is available for this platform');
  const response = await openDownload(url, 0);
  const expected = Number(response.headers['content-length'] || 0);
  let received = 0;
  let reported = 0;
  response.on('data', function (chunk) {
    received += chunk.length;
    if (received - reported >= 10 * 1024 * 1024) {
      reported = received;
      info('cloudflared download: ' + Math.round(received / (1024 * 1024)) + ' MB');
    }
  });
  await pipeline(response, fs.createWriteStream(destination, { mode: 0o755 }));
  const size = fs.statSync(destination).size;
  if (size < 5 * 1024 * 1024) throw new Error('the downloaded file is too small');
  if (expected && size !== expected) throw new Error('the download is incomplete');
}

function cloudflaredWorks(file) {
  if (!file || !fs.existsSync(file)) return false;
  try {
    const stat = fs.statSync(file);
    if (!stat.isFile() || stat.size < 5 * 1024 * 1024) return false;
    const result = spawnSync(file, ['--version'], {
      timeout: 10000,
      windowsHide: true,
      encoding: 'utf8',
    });
    if (result.error) return false;
    const output = String(result.stdout || '') + String(result.stderr || '');
    return result.status === 0 && /cloudflared version/i.test(output);
  } catch (error) {
    return false;
  }
}

async function ensureCloudflaredBinary() {
  const cloudflared = require('cloudflared');
  const target = cloudflared.bin;

  if (cloudflaredWorks(target)) return target;

  const systemBinary = findOnPath('cloudflared');
  if (systemBinary && cloudflaredWorks(systemBinary)) {
    cloudflared.use(systemBinary);
    success('Using the system cloudflared binary: ' + systemBinary);
    return systemBinary;
  }
  if (fs.existsSync(target)) {
    warn('The cached cloudflared binary is invalid; replacing it.');
    try { fs.unlinkSync(target); } catch (error) { /* the download below will report it */ }
  }

  info('Downloading cloudflared (first run only, about 40 MB)...');
  let lastError = null;
  for (let attempt = 1; attempt <= 3; attempt += 1) {
    const temporary = target + '.download-' + process.pid + '-' + attempt;
    try {
      if (cloudflaredDownloadUrl()) {
        await downloadCloudflared(temporary);
      } else {
        await withTimeout(cloudflared.install(temporary), 180000, 'cloudflared download');
      }
      if (!cloudflaredWorks(temporary)) {
        throw new Error('the downloaded file is not a runnable cloudflared binary');
      }
      try { if (fs.existsSync(target)) fs.unlinkSync(target); } catch (error) { /* ignore */ }
      fs.renameSync(temporary, target);
      success('cloudflared is ready.');
      return target;
    } catch (error) {
      lastError = error;
      try { if (fs.existsSync(temporary)) fs.unlinkSync(temporary); } catch (cleanupError) { /* ignore */ }
      warn('cloudflared download failed (attempt ' + attempt + '/3): ' + error.message);
      await sleep(1500 * attempt);
    }
  }

  throw new Error(
    'cloudflared is not installed and the automatic download failed' +
    (lastError ? ' (' + lastError.message + ')' : '') +
    '. Install cloudflared manually or run with --no-tunnel.'
  );
}

async function startTunnel() {
  if (!CONFIG.tunnel) return null;

  let cloudflaredModule;
  try {
    cloudflaredModule = require('cloudflared');
    await ensureCloudflaredBinary();
  } catch (error) {
    warn('Cloud tunnel disabled: ' + error.message);
    return null;
  }

  info('Starting Cloudflare Quick Tunnel...');
  let tunnelProcess;
  try {
    tunnelProcess = cloudflaredModule.Tunnel.quick('http://127.0.0.1:' + CONFIG.port);
  } catch (error) {
    warn('Could not start cloudflared: ' + error.message);
    return null;
  }

  tunnel = tunnelProcess;
  tunnelProcess.on('stderr', function (line) { debug('cloudflared: ' + String(line).trim()); });
  tunnelProcess.on('error', function (error) { warn('cloudflared error: ' + error.message); });

  tunnelProcess.on('exit', function (code) {
    if (tunnel === tunnelProcess) tunnel = null;
    if (shuttingDown) return;
    if (publicUrl) {
      publicUrl = null;
      warn('The public tunnel closed unexpectedly (exit code ' + code + ').');
      broadcastCurrentStatus();
    }
    if (tunnelRestarts < 3) {
      tunnelRestarts += 1;
      setTimeout(function () {
        startTunnel().catch(function (error) { warn('Tunnel restart failed: ' + error.message); });
      }, 5000);
    } else {
      warn('Tunnel restarts exhausted. Local access on port ' + CONFIG.port + ' still works.');
    }
  });

  const url = await new Promise(function (resolve) {
    let settled = false;
    const finish = function (value) {
      if (settled) return;
      settled = true;
      resolve(value);
    };

    tunnelProcess.once('url', function (value) {
      publicUrl = value;
      tunnelRestarts = 0;
      success('Public tunnel is ready: ' + value);
      finish(value);
      broadcastCurrentStatus();
      if (pairingPrinted && !pairingHadPublicUrl) {
        printUpdatedPairing().catch(function (error) { debug('Updated QR failed: ' + error.message); });
      }
    });
    tunnelProcess.once('error', function () { finish(null); });
    tunnelProcess.once('exit', function () { finish(null); });
    setTimeout(function () { finish(publicUrl); }, CONFIG.tunnelWaitMs);
  });

  return url;
}

/* -------------------------------------------------------------------------- */
/* Runtime state                                                              */
/* -------------------------------------------------------------------------- */

let CONFIG = {
  host: DEFAULTS.host,
  port: DEFAULTS.port,
  cdpUrl: DEFAULTS.cdpUrl,
  pollMs: DEFAULTS.pollMs,
  tunnel: DEFAULTS.tunnel,
  tunnelWaitMs: DEFAULTS.tunnelWaitMs,
};

let API_TOKEN = '';
let bridge = null;
let localUrl = '';
let publicUrl = null;
let tunnel = null;
let tunnelRestarts = 0;
let shuttingDown = false;
let startedAt = isoNow();
let server = null;
let wss = null;
let pollTimer = null;
let heartbeatTimer = null;
let pairingPrinted = false;
let pairingHadPublicUrl = false;

const runtime = {
  snapshot: null,
  hash: '',
  lastConnected: null,
  lastError: null,

  async capture(force) {
    if (!force && this.snapshot && Date.now() - this.snapshot.at < 900) return this.snapshot;

    if (!bridge || !bridge.ready) {
      const snapshot = disconnectedSnapshot(this.lastError || (bridge && bridge.lastError), this.snapshot);
      this.snapshot = snapshot;
      return snapshot;
    }

    try {
      const ui = await bridge.captureUi();
      const snapshot = composeSnapshot(ui, bridge, this.snapshot);
      this.snapshot = snapshot;
      this.lastError = null;
      return snapshot;
    } catch (error) {
      this.lastError = error.message;
      const snapshot = disconnectedSnapshot(error.message, this.snapshot);
      this.snapshot = snapshot;
      return snapshot;
    }
  },

  async getSnapshot(force) {
    return this.capture(Boolean(force));
  },
};

function bridgeInfo() {
  return {
    name: 'DeepAI Code Remote Control - Desktop Bridge',
    version: VERSION,
    protocol: 1,
    startedAt: startedAt,
    host: CONFIG.host,
    port: CONFIG.port,
    localUrl: localUrl,
    publicUrl: publicUrl,
    tunnelEnabled: Boolean(CONFIG.tunnel),
    cdpUrl: CONFIG.cdpUrl,
    clients: wss ? wss.clients.size : 0,
  };
}

function snapshotHash(snapshot) {
  const material = {
    connected: snapshot.app.connected,
    error: snapshot.app.error,
    chat: snapshot.chat,
    chats: snapshot.chats,
    agent: snapshot.agent,
    actions: snapshot.actions.map(function (action) {
      return action.action + ':' + action.label + ':' + action.disabled;
    }),
    messages: snapshot.messages,
    composer: snapshot.composer,
    approvalDetail: snapshot.approvalDetail,
    stale: snapshot.stale,
  };
  return crypto.createHash('sha1').update(JSON.stringify(material)).digest('hex');
}

function broadcast(payload) {
  if (!wss) return;
  const data = JSON.stringify(payload);
  for (const client of wss.clients) {
    if (client.readyState !== WebSocket.OPEN) continue;
    try {
      client.send(data);
    } catch (error) {
      debug('WebSocket send failed: ' + error.message);
    }
  }
}

function publishSnapshot(snapshot, force) {
  runtime.snapshot = snapshot;
  const hash = snapshotHash(snapshot);

  if (runtime.lastConnected !== snapshot.app.connected) {
    runtime.lastConnected = snapshot.app.connected;
    if (snapshot.app.connected) {
      const title = snapshot.chat && snapshot.chat.title ? ' - ' + snapshot.chat.title : '';
      success('DeepAI Code connected' + title + '.');
    } else {
      warn('DeepAI Code unavailable: ' + (snapshot.app.error || 'not connected'));
    }
  }

  if (!force && hash === runtime.hash) return;
  runtime.hash = hash;
  broadcast({
    type: 'snapshot',
    at: isoNow(),
    data: {
      status: statusPayload(snapshot),
      messages: snapshot.messages,
    },
  });
}

function broadcastCurrentStatus() {
  if (!runtime.snapshot || !wss) return;
  broadcast({ type: 'status', at: isoNow(), data: statusPayload(runtime.snapshot) });
}

async function tick() {
  if (shuttingDown) return;
  let snapshot;
  try {
    if (!bridge.ready) await bridge.ensureConnected();
    snapshot = await runtime.capture(true);
  } catch (error) {
    snapshot = disconnectedSnapshot(error.message, runtime.snapshot);
  }
  publishSnapshot(snapshot, false);
}

/* -------------------------------------------------------------------------- */
/* Validation helpers                                                         */
/* -------------------------------------------------------------------------- */

function validateMessage(value) {
  if (typeof value !== 'string') {
    throw new BridgeError('INVALID_MESSAGE', 'A "message" string is required.', 400);
  }
  const text = value.replace(/\r\n/g, '\n').trim();
  if (!text) {
    throw new BridgeError('INVALID_MESSAGE', 'The message cannot be empty.', 400);
  }
  if (text.length > MAX_MESSAGE_LENGTH) {
    throw new BridgeError('MESSAGE_TOO_LONG', 'The message is longer than ' + MAX_MESSAGE_LENGTH + ' characters.', 413);
  }
  if (/[\u0000-\u0008\u000b\u000c\u000e-\u001f]/.test(text)) {
    throw new BridgeError('INVALID_MESSAGE', 'The message contains unsupported control characters.', 400);
  }
  return text;
}

function validateChatSelection(body) {
  if (!body || typeof body !== 'object' || Array.isArray(body)) {
    throw new BridgeError('INVALID_REQUEST', 'A JSON object is required.', 400);
  }
  const selection = {};

  if (body.key !== undefined) {
    if (typeof body.key !== 'string' || !/^[A-Za-z0-9_-]{4,90}$/.test(body.key)) {
      throw new BridgeError('INVALID_SELECTION', 'Invalid "key" value.', 400);
    }
    selection.key = body.key;
  }
  if (body.id !== undefined) {
    if (typeof body.id !== 'string' || !body.id.trim() || body.id.length > 220) {
      throw new BridgeError('INVALID_SELECTION', 'Invalid "id" value.', 400);
    }
    selection.id = body.id.trim();
  }
  if (body.title !== undefined) {
    if (typeof body.title !== 'string' || !body.title.trim() || body.title.length > 220) {
      throw new BridgeError('INVALID_SELECTION', 'Invalid "title" value.', 400);
    }
    selection.title = body.title.trim();
  }
  if (body.index !== undefined) {
    if (!Number.isInteger(body.index) || body.index < 0 || body.index > 1000) {
      throw new BridgeError('INVALID_SELECTION', 'Invalid "index" value.', 400);
    }
    selection.index = body.index;
  }

  if (!selection.key && !selection.id && !selection.title && selection.index === undefined) {
    throw new BridgeError('INVALID_SELECTION', 'Provide a chat key, id, title or index.', 400);
  }
  return selection;
}

function resolveChat(chats, selection) {
  if (selection.key) {
    const byKey = chats.find(function (chat) { return chat.key === selection.key; });
    if (byKey) return byKey;
  }
  if (selection.id) {
    const byId = chats.find(function (chat) { return chat.id === selection.id; });
    if (byId) return byId;
  }
  if (selection.title) {
    const byTitle = chats.find(function (chat) { return chat.title === selection.title; });
    if (byTitle) return byTitle;
  }
  if (Number.isInteger(selection.index)) return chats[selection.index] || null;
  return null;
}

async function ensureBridgeReady() {
  if (bridge.ready) return;
  const connected = await Promise.race([
    bridge.ensureConnected(),
    sleep(6000).then(function () { return false; }),
  ]);
  if (!connected || !bridge.ready) {
    throw new BridgeError(
      'APP_NOT_CONNECTED',
      'DeepAI Code is not reachable over CDP. Start it with remote debugging enabled, then retry.',
      503
    );
  }
}

async function captureAfterCommand() {
  const snapshot = await runtime.capture(true);
  publishSnapshot(snapshot, true);
  return snapshot;
}

/* -------------------------------------------------------------------------- */
/* HTTP API                                                                   */
/* -------------------------------------------------------------------------- */

function createApp() {
  const app = express();
  app.disable('x-powered-by');
  app.set('json escape', true);
  app.set('trust proxy', false);

  const authGuard = createFailedAuthGuard();
  const commandLimiter = createCommandLimiter();

  app.use(cors({
    origin: '*',
    methods: ['GET', 'POST', 'OPTIONS'],
    allowedHeaders: ['Content-Type', 'Authorization', 'X-Api-Token'],
    maxAge: 86400,
  }));

  app.use(function (req, res, next) {
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Referrer-Policy', 'no-referrer');
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('Cross-Origin-Resource-Policy', 'same-site');
    next();
  });

  app.use(function (req, res, next) {
    if (req.method === 'OPTIONS') return next();
    const ip = clientIp(req);
    if (authGuard.isBlocked(ip)) {
      return res.status(429).json(errorBody('TOO_MANY_ATTEMPTS', 'Too many failed authentication attempts. Try again later.'));
    }
    if (!safeTokenEquals(bearerToken(req), API_TOKEN)) {
      authGuard.recordFailure(ip);
      return res.status(401).json(errorBody('UNAUTHORIZED', 'A valid token is required.'));
    }
    authGuard.clear(ip);
    next();
  });

  app.use(express.json({ limit: MAX_BODY_BYTES, strict: true }));

  function commandGuard(req, res, next) {
    if (!commandLimiter(clientIp(req))) {
      return res.status(429).json(errorBody('RATE_LIMITED', 'Too many commands. Wait a minute and try again.'));
    }
    next();
  }

  function route(handler) {
    return function (req, res, next) {
      Promise.resolve(handler(req, res, next)).catch(next);
    };
  }

  app.get('/', function (req, res) {
    res.json({
      ok: true,
      data: {
        name: 'DeepAI Code Remote Control - Desktop Bridge',
        version: VERSION,
        protocol: 1,
        endpoints: {
          status: 'GET /api/status',
          chats: 'GET /api/chats',
          messages: 'GET /api/messages',
          switchChat: 'POST /api/switch-chat',
          send: 'POST /api/send',
          action: 'POST /api/action',
          refresh: 'POST /api/refresh',
          websocket: 'WS /ws?token=...',
        },
      },
    });
  });

  app.get('/api/status', route(async function (req, res) {
    const snapshot = await runtime.getSnapshot(false);
    res.json({ ok: true, data: statusPayload(snapshot) });
  }));

  app.get('/api/chats', route(async function (req, res) {
    await ensureBridgeReady();
    const snapshot = await runtime.capture(true);
    publishSnapshot(snapshot, false);
    res.json({
      ok: true,
      data: {
        chats: snapshot.chats,
        projects: snapshot.projects,
        activeChat: snapshot.chat,
        capturedAt: new Date(snapshot.at).toISOString(),
      },
    });
  }));

  app.get('/api/messages', route(async function (req, res) {
    await ensureBridgeReady();
    const snapshot = await runtime.capture(false);
    const requestedLimit = Number(req.query.limit);
    const limit = Number.isInteger(requestedLimit) ? Math.max(1, Math.min(requestedLimit, MAX_MESSAGES)) : 30;
    res.json({
      ok: true,
      data: {
        messages: snapshot.messages.slice(-limit),
        agent: snapshot.agent,
        chat: snapshot.chat,
        at: new Date(snapshot.at).toISOString(),
      },
    });
  }));

  app.post('/api/switch-chat', commandGuard, route(async function (req, res) {
    const selection = validateChatSelection(req.body);
    await ensureBridgeReady();

    const snapshot = await runtime.capture(true);
    if (!snapshot.app.connected) {
      throw new BridgeError('APP_NOT_CONNECTED', 'DeepAI Code is not connected.', 503);
    }
    const chat = resolveChat(snapshot.chats, selection);
    if (!chat) {
      throw new BridgeError('CHAT_NOT_FOUND', 'No visible chat matched the request. Refresh the chat list and try again.', 404);
    }

    if (!chat.active) await bridge.switchChat(chat);
    const updated = await captureAfterCommand();

    res.json({
      ok: true,
      data: {
        switched: true,
        chat: updated.chat,
        status: statusPayload(updated),
      },
    });
  }));

  app.post('/api/send', commandGuard, route(async function (req, res) {
    const message = validateMessage(req.body && (req.body.message !== undefined ? req.body.message : req.body.text));
    await ensureBridgeReady();
    await bridge.sendMessage(message);
    const snapshot = await captureAfterCommand();

    res.json({
      ok: true,
      data: {
        accepted: true,
        message: { text: message, length: message.length },
        status: statusPayload(snapshot),
      },
    });
  }));

  app.post('/api/action', commandGuard, route(async function (req, res) {
    const rawAction = req.body && (req.body.action !== undefined ? req.body.action : req.body.type);
    const action = String(rawAction || '').trim().toLowerCase();
    if (['accept', 'reject', 'stop'].indexOf(action) === -1) {
      throw new BridgeError('INVALID_ACTION', 'Action must be one of: accept, reject, stop.', 400);
    }
    await ensureBridgeReady();
    await bridge.performAction(action);
    const snapshot = await captureAfterCommand();

    res.json({
      ok: true,
      data: {
        performed: true,
        action: action,
        status: statusPayload(snapshot),
      },
    });
  }));

  app.post('/api/refresh', commandGuard, route(async function (req, res) {
    await ensureBridgeReady();
    const snapshot = await captureAfterCommand();
    res.json({ ok: true, data: statusPayload(snapshot) });
  }));

  app.use(function (req, res) {
    res.status(404).json(errorBody('NOT_FOUND', 'Unknown endpoint.'));
  });

  app.use(function (error, req, res, next) {
    if (res.headersSent) return next(error);

    if (error && error.type === 'entity.too.large') {
      return res.status(413).json(errorBody('PAYLOAD_TOO_LARGE', 'Request body is too large.'));
    }
    if (error instanceof SyntaxError && error.status === 400 && 'body' in error) {
      return res.status(400).json(errorBody('INVALID_JSON', 'Request body must be valid JSON.'));
    }

    const status = error instanceof BridgeError ? error.status : (error.status && error.status >= 400 ? error.status : 500);
    const code = error instanceof BridgeError ? error.code : status === 500 ? 'INTERNAL_ERROR' : 'REQUEST_FAILED';
    const message = status >= 500 && !(error instanceof BridgeError)
      ? 'Internal server error.'
      : String(error.message || 'Request failed.');

    if (status >= 500) failure('Request failed: ' + (error.stack || error.message));
    res.status(status).json(errorBody(code, message));
  });

  return app;
}

/* -------------------------------------------------------------------------- */
/* WebSocket API                                                              */
/* -------------------------------------------------------------------------- */

function tokenFromUpgrade(req, parsedUrl) {
  const queryToken = parsedUrl.searchParams.get('token');
  if (queryToken) return queryToken;
  const header = req.headers.authorization;
  if (typeof header === 'string') {
    const match = /^Bearer\s+(.+)$/i.exec(header.trim());
    if (match) return match[1].trim();
  }
  const custom = req.headers['x-api-token'];
  if (typeof custom === 'string' && custom.trim()) return custom.trim();
  return '';
}

function setupWebSocket(httpServer) {
  wss = new WebSocketServer({ noServer: true, maxPayload: 128 * 1024 });
  const wsAuthGuard = createFailedAuthGuard();

  function rejectUpgrade(socket, status, code, message) {
    const body = JSON.stringify(errorBody(code, message));
    socket.write(
      'HTTP/1.1 ' + status + ' ' + (status === 429 ? 'Too Many Requests' : 'Unauthorized') + '\r\n' +
      'Connection: close\r\n' +
      'Content-Type: application/json\r\n' +
      'Content-Length: ' + Buffer.byteLength(body) + '\r\n' +
      '\r\n' +
      body
    );
    socket.destroy();
  }

  httpServer.on('upgrade', function (req, socket, head) {
    let parsedUrl;
    try {
      parsedUrl = new URL(req.url || '/', 'http://localhost');
    } catch (error) {
      socket.write('HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n');
      socket.destroy();
      return;
    }

    if (parsedUrl.pathname !== '/ws' && parsedUrl.pathname !== '/') {
      socket.write('HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n');
      socket.destroy();
      return;
    }

    const ip = clientIp(req);
    if (wsAuthGuard.isBlocked(ip)) {
      rejectUpgrade(socket, 429, 'TOO_MANY_ATTEMPTS', 'Too many failed authentication attempts. Try again later.');
      return;
    }
    if (!safeTokenEquals(tokenFromUpgrade(req, parsedUrl), API_TOKEN)) {
      wsAuthGuard.recordFailure(ip);
      rejectUpgrade(socket, 401, 'UNAUTHORIZED', 'A valid token is required.');
      return;
    }
    wsAuthGuard.clear(ip);

    wss.handleUpgrade(req, socket, head, function (ws) {
      wss.emit('connection', ws, req);
    });
  });

  wss.on('connection', function (ws) {
    ws.isAlive = true;
    ws.commandWindowStart = Date.now();
    ws.commandCount = 0;

    ws.on('pong', function () { ws.isAlive = true; });
    ws.on('error', function (error) { debug('WebSocket error: ' + error.message); });

    function send(payload) {
      if (ws.readyState !== WebSocket.OPEN) return;
      try { ws.send(JSON.stringify(payload)); } catch (error) { debug('WebSocket send failed: ' + error.message); }
    }

    function sendError(error, requestId) {
      const status = error instanceof BridgeError ? error.status : 500;
      send({
        type: 'error',
        requestId: requestId || null,
        error: {
          code: error instanceof BridgeError ? error.code : 'INTERNAL_ERROR',
          message: status >= 500 && !(error instanceof BridgeError) ? 'Internal server error.' : error.message,
        },
      });
    }

    function sendAck(requestId, command, data) {
      send({ type: 'ack', requestId: requestId || null, command: command, data: data || null, at: isoNow() });
    }

    info('WebSocket client connected (' + wss.clients.size + ' total).');
    broadcast({ type: 'clients', data: { clients: wss.clients.size } });

    runtime.getSnapshot(true).then(function (snapshot) {
      send({
        type: 'hello',
        protocol: 1,
        server: bridgeInfo(),
        data: {
          status: statusPayload(snapshot),
          messages: snapshot.messages,
        },
      });
    }).catch(function (error) {
      sendError(error, null);
    });

    ws.on('message', async function (raw) {
      const now = Date.now();
      if (now - ws.commandWindowStart > 10000) {
        ws.commandWindowStart = now;
        ws.commandCount = 0;
      }
      ws.commandCount += 1;
      if (ws.commandCount > 50) {
        sendError(new BridgeError('RATE_LIMITED', 'Too many WebSocket commands.', 429), null);
        return;
      }

      let payload;
      try {
        payload = JSON.parse(raw.toString('utf8'));
      } catch (error) {
        sendError(new BridgeError('INVALID_JSON', 'Messages must be valid JSON.', 400), null);
        return;
      }
      if (!payload || typeof payload !== 'object') {
        sendError(new BridgeError('INVALID_MESSAGE', 'A JSON object is required.', 400), null);
        return;
      }

      const type = String(payload.type || '');
      const requestId = typeof payload.requestId === 'string' ? payload.requestId.slice(0, 100) : null;

      try {
        if (type === 'ping') {
          send({ type: 'pong', at: Date.now() });
          return;
        }

        if (type === 'refresh') {
          await ensureBridgeReady();
          const snapshot = await captureAfterCommand();
          sendAck(requestId, 'refresh', { status: statusPayload(snapshot) });
          return;
        }

        if (type === 'switch-chat') {
          const selection = validateChatSelection(payload);
          await ensureBridgeReady();
          const snapshot = await runtime.capture(true);
          const chat = resolveChat(snapshot.chats, selection);
          if (!chat) {
            throw new BridgeError('CHAT_NOT_FOUND', 'No visible chat matched the request.', 404);
          }
          if (!chat.active) await bridge.switchChat(chat);
          const updated = await captureAfterCommand();
          sendAck(requestId, 'switch-chat', { switched: true, chat: updated.chat, status: statusPayload(updated) });
          return;
        }

        if (type === 'send') {
          const message = validateMessage(payload.message);
          await ensureBridgeReady();
          await bridge.sendMessage(message);
          const snapshot = await captureAfterCommand();
          sendAck(requestId, 'send', { accepted: true, status: statusPayload(snapshot) });
          return;
        }

        if (type === 'action') {
          const action = String(payload.action || '').trim().toLowerCase();
          if (['accept', 'reject', 'stop'].indexOf(action) === -1) {
            throw new BridgeError('INVALID_ACTION', 'Action must be one of: accept, reject, stop.', 400);
          }
          await ensureBridgeReady();
          await bridge.performAction(action);
          const snapshot = await captureAfterCommand();
          sendAck(requestId, 'action', { performed: true, action: action, status: statusPayload(snapshot) });
          return;
        }

        throw new BridgeError('UNKNOWN_COMMAND', 'Unknown command type: ' + type, 400);
      } catch (error) {
        sendError(error, requestId);
      }
    });

    ws.on('close', function () {
      info('WebSocket client disconnected (' + wss.clients.size + ' remaining).');
      broadcast({ type: 'clients', data: { clients: wss.clients.size } });
    });
  });

  heartbeatTimer = setInterval(function () {
    for (const ws of wss.clients) {
      if (ws.isAlive === false) {
        ws.terminate();
        continue;
      }
      ws.isAlive = false;
      try { ws.ping(); } catch (error) { /* ignore */ }
    }
  }, 30000);
  if (heartbeatTimer.unref) heartbeatTimer.unref();
}

/* -------------------------------------------------------------------------- */
/* Startup                                                                    */
/* -------------------------------------------------------------------------- */

async function printPairingBlock() {
  const token = API_TOKEN;
  const pairing = { localUrl: localUrl, publicUrl: publicUrl, token: token };

  console.log('');
  console.log(paint(C.bold, '======================================================================'));
  console.log(paint(C.bold, '  DeepAI Code Remote Control - Desktop Bridge  v' + VERSION));
  console.log(paint(C.bold, '======================================================================'));
  console.log('  Local network : ' + paint(C.cyan, localUrl));
  console.log('  Public tunnel : ' + (pairing.publicUrl ? paint(C.green, pairing.publicUrl) : paint(C.yellow, 'starting or disabled')));
  console.log('  Security token: ' + paint(C.yellow, token));
  console.log('  CDP endpoint  : ' + CONFIG.cdpUrl);
  console.log('  Tunnel        : ' + (CONFIG.tunnel ? 'Cloudflare Quick Tunnel' : 'disabled'));
  console.log('----------------------------------------------------------------------');
  console.log('  Every request needs this token. The Android app gets it from the QR.');
  console.log('  Keep this window open while you use the remote control.');
  console.log(paint(C.bold, '======================================================================'));
  console.log('');
  console.log(paint(C.bold, '  Scan this QR code with the Android app:'));
  console.log('');

  const qrText = await new Promise(function (resolve) {
    qrcode.generate(JSON.stringify(pairing), { small: true }, function (output) { resolve(output); });
  });
  console.log(qrText);

  console.log('  Pairing payload (same as the QR):');
  console.log('  ' + paint(C.dim, JSON.stringify(pairing)));
  console.log('');

  const addresses = listLanAddresses();
  if (addresses.length > 1) {
    console.log('  Detected LAN addresses:');
    for (const entry of addresses) {
      console.log('    - ' + entry.address + '  (' + entry.name + ')');
    }
    console.log('');
  }

  if (!pairing.publicUrl) {
    console.log('  Remote access: ' + paint(C.yellow, 'public URL is not ready yet.'));
    console.log('  The bridge keeps retrying in the background; /api/status will show it.');
    console.log('  Local Wi-Fi control already works.');
    console.log('');
  }

  console.log('  Waiting for DeepAI Code at ' + CONFIG.cdpUrl + ' (automatic retry)...');
  console.log('  Press Ctrl+C to stop the bridge.');
  console.log('');

  pairingPrinted = true;
  pairingHadPublicUrl = Boolean(pairing.publicUrl);
}

async function printUpdatedPairing() {
  if (!pairingPrinted || !publicUrl) return;
  const pairing = { localUrl: localUrl, publicUrl: publicUrl, token: API_TOKEN };
  console.log('');
  console.log(paint(C.bold, '  Public tunnel is now ready. Updated QR code:'));
  console.log('');
  const qrText = await new Promise(function (resolve) {
    qrcode.generate(JSON.stringify(pairing), { small: true }, function (output) { resolve(output); });
  });
  console.log(qrText);
  console.log('  ' + paint(C.dim, JSON.stringify(pairing)));
  console.log('');
  pairingHadPublicUrl = true;
}

function listen(httpServer) {
  return new Promise(function (resolve, reject) {
    function onError(error) {
      httpServer.removeListener('listening', onListening);
      reject(error);
    }
    function onListening() {
      httpServer.removeListener('error', onError);
      resolve();
    }
    httpServer.once('error', onError);
    httpServer.once('listening', onListening);
    httpServer.listen(CONFIG.port, CONFIG.host);
  });
}

function shutdown(signal) {
  if (shuttingDown) return;
  shuttingDown = true;
  info('Shutting down (' + signal + ')...');
  if (pollTimer) clearInterval(pollTimer);
  if (heartbeatTimer) clearInterval(heartbeatTimer);
  if (wss) {
    for (const client of wss.clients) {
      try { client.close(1001, 'Server shutting down'); } catch (error) { /* ignore */ }
    }
  }
  if (tunnel) {
    try { tunnel.stop(); } catch (error) { /* ignore */ }
  }
  if (server) {
    server.close(function () { process.exit(0); });
    setTimeout(function () { process.exit(0); }, 1500).unref();
  } else {
    process.exit(0);
  }
}

async function main() {
  const cli = parseCli(process.argv.slice(2));
  if (cli.help) {
    printHelp();
    return;
  }
  if (cli.version) {
    console.log(VERSION);
    return;
  }

  const shellHadToken = Boolean((process.env.SECRET_TOKEN || '').trim());
  const envKeys = loadEnvFile(ENV_FILE);

  const tokenInfo = resolveToken(cli, shellHadToken, envKeys.has('SECRET_TOKEN'));
  API_TOKEN = tokenInfo.token;

  const rawHost = cli.host || process.env.HOST || DEFAULTS.host;
  if (!/^[A-Za-z0-9.:_-]+$/.test(rawHost)) throw new Error('Invalid host: ' + rawHost);

  CONFIG = {
    host: rawHost,
    port: intOption(cli.port !== undefined ? cli.port : process.env.PORT, DEFAULTS.port, 1, 65535, 'port'),
    cdpUrl: normalizeCdpUrl(cli.cdpUrl || process.env.CDP_URL || DEFAULTS.cdpUrl),
    pollMs: intOption(cli.pollMs !== undefined ? cli.pollMs : process.env.POLL_INTERVAL_MS, DEFAULTS.pollMs, 300, 10000, 'poll interval'),
    tunnel: cli.tunnel !== undefined ? cli.tunnel : envBool('ENABLE_TUNNEL', DEFAULTS.tunnel),
    tunnelWaitMs: intOption(cli.tunnelWaitMs !== undefined ? cli.tunnelWaitMs : process.env.TUNNEL_WAIT_MS, DEFAULTS.tunnelWaitMs, 5000, 600000, 'tunnel wait time'),
  };

  process.on('SIGINT', function () { shutdown('SIGINT'); });
  process.on('SIGTERM', function () { shutdown('SIGTERM'); });

  startedAt = isoNow();
  const lanAddress = pickLanAddress(process.env.LAN_HOST);
  localUrl = 'http://' + lanAddress + ':' + CONFIG.port;

  bridge = new AppBridge({ cdpUrl: CONFIG.cdpUrl });

  const app = createApp();
  server = http.createServer(app);
  setupWebSocket(server);

  try {
    await listen(server);
  } catch (error) {
    if (error.code === 'EADDRINUSE') {
      failure('Port ' + CONFIG.port + ' is already in use. Stop the other process or pass --port <number>.');
    } else {
      failure('Could not start the bridge: ' + error.message);
    }
    process.exitCode = 1;
    return;
  }

  success('Bridge listening on ' + CONFIG.host + ':' + CONFIG.port + ' (local URL: ' + localUrl + ').');
  if (tokenInfo.source === 'generated') {
    success('Security token generated and saved to .env.');
  } else if (tokenInfo.source === 'rotated') {
    success('Security token rotated and saved to .env.');
  } else {
    info('Security token loaded from ' + tokenInfo.source + '.');
  }

  pollTimer = setInterval(function () {
    tick().catch(function (error) { debug('Poll failed: ' + error.message); });
  }, CONFIG.pollMs);
  tick().catch(function (error) { debug('Initial poll failed: ' + error.message); });

  const tunnelStart = startTunnel().catch(function (error) {
    warn('Cloud tunnel failed: ' + error.message);
    return null;
  });
  await Promise.race([tunnelStart, sleep(10000).then(function () { return null; })]);
  await printPairingBlock();
  if (CONFIG.tunnel && !publicUrl) {
    info('The public tunnel is still starting; an updated QR will appear when it is ready.');
  }
}

process.on('unhandledRejection', function (error) {
  failure('Unhandled promise rejection: ' + (error && error.stack ? error.stack : error));
});
process.on('uncaughtException', function (error) {
  failure('Uncaught exception: ' + (error && error.stack ? error.stack : error));
});

main().catch(function (error) {
  failure(error.message);
  if (process.env.DEBUG) console.error(error.stack);
  process.exitCode = 1;
});
