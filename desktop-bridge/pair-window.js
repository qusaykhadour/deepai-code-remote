#!/usr/bin/env node
'use strict';

/**
 * Temporary pairing window used by start.bat.
 *
 * It shows the current pairing QR, the route addresses, and the loopback
 * pairing page, then waits for the first authenticated connection from the
 * Android app. As soon as that connection arrives the window closes itself; the
 * bridge keeps running in the background, started by run-bridge-hidden.vbs.
 *
 * The window never writes the token anywhere: it only renders the QR on screen.
 */

const http = require('node:http');
const qrcode = require('qrcode-terminal');
const { paint, C } = require('./lib/log');

const PORT = Number(process.env.BRIDGE_PORT || process.env.PORT || 3774);
const HOST = '127.0.0.1';
const START = Date.now();
const WAIT_LIMIT_MS = 15 * 60 * 1000;
const STABLE_MS = 1200;
const STABLE_MAX_MS = 20000;
const POLL_MS = 1500;

let lastPayloadKey = '';
let lastStableAt = 0;
let renderedKey = '';
let closing = false;
let timer = null;

function getJson(pathname) {
  return new Promise(function (resolve, reject) {
    const request = http.get({
      host: HOST,
      port: PORT,
      path: pathname,
      timeout: 4000,
      agent: false,
      headers: { accept: 'application/json' },
    }, function (response) {
      const chunks = [];
      response.on('data', function (chunk) { chunks.push(chunk); });
      response.on('end', function () {
        if (response.statusCode !== 200) {
          reject(new Error('HTTP ' + response.statusCode));
          return;
        }
        try {
          resolve(JSON.parse(Buffer.concat(chunks).toString('utf8')));
        } catch (error) {
          reject(new Error('Invalid JSON from the bridge.'));
        }
      });
    });
    request.on('timeout', function () {
      request.destroy(new Error('The bridge did not answer in time.'));
    });
    request.on('error', reject);
  });
}

function clearScreen() {
  if (!process.stdout.isTTY) return;
  process.stdout.write('\u001b[2J\u001b[3J\u001b[H');
}

function printHeader() {
  console.log('');
  console.log(paint(C.bold, '  DeepAI Code Remote - pair a phone'));
  console.log('  Scan the QR with the Android app.');
  console.log('');
}

function printPayload(data) {
  qrcode.generate(JSON.stringify({
    protocol: data.protocol,
    version: data.version,
    localUrl: data.localUrl,
    tailscaleUrl: data.tailscaleUrl,
    publicUrl: data.publicUrl,
    gistRawUrl: data.gistRawUrl,
    token: data.token,
  }), { small: true }, function (code) {
    if (closing) return;
    clearScreen();
    printHeader();
    console.log(code);
    console.log('  ' + paint(C.dim, 'Local Wi-Fi') + '      ' + (data.localUrl || 'not detected'));
    console.log('  ' + paint(C.dim, 'Tailscale VPN') + '    ' + (data.tailscaleUrl || 'not detected'));
    console.log('  ' + paint(C.dim, 'Cloud Tunnel') + '     ' + (data.publicUrl || 'starting...'));
    console.log('');
    console.log('  Pairing page on this computer (no phone needed):');
    console.log('  ' + paint(C.bold, 'http://' + HOST + ':' + PORT + '/__bridge/pairing'));
    console.log('');
    console.log('  Waiting for the first authenticated connection...');
    console.log('  ' + paint(C.dim, 'This window closes by itself once the phone is paired.'));
    console.log('  ' + paint(C.dim, 'The bridge keeps running in the background.'));
    console.log('');
  });
}

function finish(reason) {
  if (closing) return;
  closing = true;
  if (timer) clearTimeout(timer);
  clearScreen();
  printHeader();
  if (reason === 'paired') {
    console.log('  ' + paint(C.green, 'Phone paired successfully.'));
    console.log('');
    console.log('  The bridge keeps running in the background on port ' + PORT + '.');
    console.log('  This window closes now. Re-run start.bat only when you want to pair another phone.');
  } else if (reason === 'timeout') {
    console.log('  No phone connected yet. The bridge is still running in the background.');
    console.log('  Re-run start.bat when you are ready to pair.');
  } else {
    console.log('  ' + reason);
    console.log('');
    console.log('  Press Enter to close this window...');
    process.stdin.resume();
    process.stdin.once('data', function () { process.exit(0); });
    return;
  }
  console.log('');
  setTimeout(function () { process.exit(0); }, 1800);
}

function tick() {
  if (closing) return;
  getJson('/__bridge/pairing-status').then(function (status) {
    if (closing) return;
    if (status.paired) {
      finish('paired');
      return;
    }
    return getJson('/__bridge/pairing.json').then(function (data) {
      if (closing) return;
      const key = JSON.stringify([data.localUrl, data.tailscaleUrl, data.publicUrl, data.version]);
      const now = Date.now();
      if (key !== lastPayloadKey) {
        lastPayloadKey = key;
        lastStableAt = now;
      }
      const stable = now - lastStableAt >= STABLE_MS || now - START >= STABLE_MAX_MS;
      if (stable && key !== renderedKey) {
        renderedKey = key;
        printPayload(data);
      }
      if (now - START > WAIT_LIMIT_MS) {
        finish('timeout');
        return;
      }
      schedule();
    });
  }).catch(function () {
    if (closing) return;
    if (Date.now() - START > 90000) {
      finish('The bridge is not answering on port ' + PORT + '. Check logs\\bridge.log, then run start.bat again.');
      return;
    }
    if (!renderedKey) {
      console.log('  Waiting for the bridge on port ' + PORT + '...');
    }
    schedule();
  });
}

function schedule() {
  if (closing) return;
  timer = setTimeout(tick, POLL_MS);
}

process.on('SIGINT', function () { finish('Pairing cancelled. The bridge keeps running in the background.'); });
tick();
