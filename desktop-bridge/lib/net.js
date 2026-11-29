'use strict';

const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawnSync } = require('node:child_process');

function loadEnvFile(file) {
  const applied = new Set();
  if (!fs.existsSync(file)) return applied;
  let raw = '';
  try {
    raw = fs.readFileSync(file, 'utf8');
  } catch (error) {
    return applied;
  }
  for (const line of raw.split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith('#')) continue;
    const equal = trimmed.indexOf('=');
    if (equal <= 0) continue;
    const key = trimmed.slice(0, equal).trim();
    if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(key)) continue;
    if (Object.prototype.hasOwnProperty.call(process.env, key)) continue;
    let value = trimmed.slice(equal + 1).trim();
    if ((value.startsWith('\'') && value.endsWith('\'')) || (value.startsWith('"') && value.endsWith('"'))) {
      value = value.slice(1, -1);
    }
    value = value.replace(/\\n/g, '\n');
    process.env[key] = value;
    applied.add(key);
  }
  return applied;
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
  return Number.isInteger(value) ? value : fallback;
}

function intOption(value, fallback, min, max, label) {
  if (value === undefined || value === null || value === '') return fallback;
  const number = Number(value);
  if (!Number.isInteger(number) || number < min || number > max) {
    throw new Error(label + ' must be an integer between ' + min + ' and ' + max + '.');
  }
  return number;
}

function normalizeHttpUrl(value, label) {
  if (!value) throw new Error(label + ' is required.');
  let parsed;
  try {
    parsed = new URL(String(value).trim());
  } catch (error) {
    throw new Error(label + ' must be a valid http or https URL.');
  }
  if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
    throw new Error(label + ' must use http or https.');
  }
  if (parsed.username || parsed.password) throw new Error(label + ' must not contain credentials.');
  if (parsed.pathname !== '/' || parsed.search || parsed.hash) {
    throw new Error(label + ' must be an origin without a path.');
  }
  return parsed.origin;
}

function isPrivateIPv4(address) {
  return /^10\./.test(address) || /^192\.168\./.test(address) || /^172\.(1[6-9]|2\d|3[01])\./.test(address);
}

function isTailscaleIPv4(address) {
  return /^100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\./.test(address);
}

function listLanAddresses() {
  const result = [];
  const interfaces = os.networkInterfaces();
  for (const [name, rows] of Object.entries(interfaces)) {
    for (const row of rows || []) {
      if (row.family !== 'IPv4' || row.internal) continue;
      if (isTailscaleIPv4(row.address)) continue;
      result.push({ name: name, address: row.address, private: isPrivateIPv4(row.address) });
    }
  }
  return result;
}

function pickLanAddress(override) {
  if (override) {
    if (!/^\d{1,3}(\.\d{1,3}){3}$/.test(override)) throw new Error('LAN_HOST must be an IPv4 address.');
    return override;
  }
  const addresses = listLanAddresses();
  const preferred = addresses.find((row) => row.private) || addresses[0];
  return preferred ? preferred.address : '127.0.0.1';
}

function detectTailscaleAddress() {
  if (process.env.TAILSCALE_IP) return process.env.TAILSCALE_IP.trim();
  try {
    const result = spawnSync('tailscale', ['ip', '-4'], { timeout: 3000, windowsHide: true, encoding: 'utf8' });
    if (!result.error && result.status === 0) {
      const address = String(result.stdout || '').trim().split(/\s+/)[0];
      if (/^\d{1,3}(\.\d{1,3}){3}$/.test(address)) return address;
    }
  } catch (error) {
    // Tailscale is optional.
  }
  const interfaces = os.networkInterfaces();
  for (const [name, rows] of Object.entries(interfaces)) {
    if (!/tailscale/i.test(name)) continue;
    for (const row of rows || []) {
      if (row.family === 'IPv4' && !row.internal) return row.address;
    }
  }
  return '';
}

function baseUrlFor(address, port) {
  const host = String(address).includes(':') ? '[' + address + ']' : address;
  return 'http://' + host + ':' + port;
}

function isLoopback(remoteAddress) {
  const value = String(remoteAddress || '').replace(/^::ffff:/, '');
  return value === '127.0.0.1' || value === '::1' || value === 'localhost' || value.startsWith('127.');
}

function isHttpsRequest(req) {
  if (req.socket && req.socket.encrypted) return true;
  const proto = String(req.headers['x-forwarded-proto'] || '').split(',')[0].trim().toLowerCase();
  return proto === 'https';
}

module.exports = {
  loadEnvFile,
  envBool,
  envInt,
  intOption,
  normalizeHttpUrl,
  listLanAddresses,
  pickLanAddress,
  detectTailscaleAddress,
  baseUrlFor,
  isLoopback,
  isHttpsRequest,
};