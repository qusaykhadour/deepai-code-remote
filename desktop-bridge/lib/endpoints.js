'use strict';

const fs = require('node:fs');
const path = require('node:path');

const FILE = 'endpoints.json';

function statePath(baseDir) {
  return path.join(baseDir, '.bridge-data', FILE);
}

function validHttpUrl(value) {
  try {
    const url = new URL(String(value).trim());
    if (url.protocol !== 'http:' && url.protocol !== 'https:') return '';
    if (!url.hostname || url.pathname !== '/' || url.search || url.hash) return '';
    return url.origin;
  } catch (error) {
    return '';
  }
}

function loadStableTailscale(baseDir, port) {
  try {
    const saved = JSON.parse(fs.readFileSync(statePath(baseDir), 'utf8'));
    if (Number(saved.port) !== Number(port)) return '';
    return validHttpUrl(saved.tailscaleUrl);
  } catch (error) {
    return '';
  }
}

function saveStableTailscale(baseDir, port, tailscaleUrl) {
  const url = validHttpUrl(tailscaleUrl);
  if (!url) return;
  try {
    const file = statePath(baseDir);
    fs.mkdirSync(path.dirname(file), { recursive: true, mode: 0o700 });
    const temporary = file + '.tmp-' + process.pid;
    fs.writeFileSync(temporary, JSON.stringify({
      port: Number(port),
      tailscaleUrl: url,
      updatedAt: new Date().toISOString(),
    }, null, 2), { mode: 0o600 });
    fs.renameSync(temporary, file);
  } catch (error) {
    /* A read-only install can still use the URL supplied by Tailscale. */
  }
}

module.exports = { loadStableTailscale, saveStableTailscale };