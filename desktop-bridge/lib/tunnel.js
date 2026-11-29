'use strict';

const fs = require('node:fs');
const { spawnSync } = require('node:child_process');

const MAX_RESTARTS = 6;

function binaryReady(cloudflared) {
  try {
    if (!cloudflared.bin || !fs.existsSync(cloudflared.bin)) return false;
    const stat = fs.statSync(cloudflared.bin);
    if (!stat.isFile() || stat.size < 5 * 1024 * 1024) return false;
    const result = spawnSync(cloudflared.bin, ['--version'], { timeout: 10000, windowsHide: true, encoding: 'utf8' });
    if (result.error) return false;
    const output = String(result.stdout || '') + String(result.stderr || '');
    return result.status === 0 && /cloudflared version/i.test(output);
  } catch (error) {
    return false;
  }
}

async function ensureBinary(cloudflared, log) {
  if (binaryReady(cloudflared)) return;
  log.info('Downloading cloudflared for the first cloud tunnel (about 40 MB)...');
  await cloudflared.install(cloudflared.bin);
  if (!binaryReady(cloudflared)) throw new Error('the cloudflared binary is not runnable');
}

function startTunnel(options) {
  const log = options.log;
  const port = options.port;
  let instance = null;
  let stopping = false;
  let restarts = 0;
  let timer = null;
  let publicUrl = '';

  function scheduleRestart() {
    if (stopping) return;
    if (restarts >= MAX_RESTARTS) {
      log.warn('The cloud tunnel stopped after several retries. Local and Tailscale access still work.');
      return;
    }
    restarts += 1;
    const delay = Math.min(30000, 3000 * restarts);
    log.warn('Cloud tunnel closed; retrying in ' + Math.round(delay / 1000) + ' seconds.');
    timer = setTimeout(launch, delay);
  }

  async function launch() {
    if (stopping) return;
    try {
      const cloudflared = require('cloudflared');
      await ensureBinary(cloudflared, log);
      if (stopping) return;
      log.info('Starting the Cloudflare Quick Tunnel...');
      const tunnel = cloudflared.Tunnel.quick('http://127.0.0.1:' + port, { '--no-autoupdate': true });
      instance = tunnel;
      tunnel.on('url', function (url) {
        const value = String(url || '').trim();
        if (!/^https:\/\//i.test(value)) return;
        if (value === publicUrl) return;
        publicUrl = value;
        restarts = 0;
        options.onUrl(value);
      });
      tunnel.on('stderr', function (line) { log.debug('cloudflared: ' + String(line).trim().slice(0, 300)); });
      tunnel.on('error', function (error) { log.warn('cloudflared error: ' + error.message); });
      tunnel.on('exit', function (code) {
        if (instance === tunnel) instance = null;
        if (stopping) return;
        publicUrl = '';
        options.onUrl('');
        log.warn('The cloud tunnel closed' + (code === null ? '.' : ' (exit code ' + code + ').'));
        scheduleRestart();
      });
    } catch (error) {
      log.warn('Cloud tunnel disabled for now: ' + error.message);
      scheduleRestart();
    }
  }

  launch();

  return {
    stop: function () {
      stopping = true;
      if (timer) clearTimeout(timer);
      timer = null;
      if (instance) {
        try { instance.stop(); } catch (error) { /* ignore */ }
        instance = null;
      }
    },
    getUrl: function () { return publicUrl; },
  };
}

module.exports = { startTunnel };