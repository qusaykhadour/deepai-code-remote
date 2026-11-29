'use strict';

const COLOR = Boolean(process.stdout.isTTY) && String(process.env.NO_COLOR || '') === '';
const C = {
  reset: '\u001b[0m',
  bold: '\u001b[1m',
  dim: '\u001b[2m',
  cyan: '\u001b[36m',
  green: '\u001b[32m',
  yellow: '\u001b[33m',
  red: '\u001b[31m',
};

function paint(color, text) {
  return COLOR ? color + text + C.reset : String(text);
}

function write(stream, level, message) {
  const stamp = new Date().toISOString().slice(11, 19);
  stream.write(paint(C.dim, '[' + stamp + ']') + ' ' + level + ' ' + String(message) + '\n');
}

function info(message) { write(process.stdout, paint(C.cyan, '[bridge]'), message); }
function success(message) { write(process.stdout, paint(C.green, '[ready ]'), message); }
function warn(message) { write(process.stderr, paint(C.yellow, '[warn  ]'), message); }
function failure(message) { write(process.stderr, paint(C.red, '[error ]'), message); }
function debug(message) {
  if (/^(1|true|yes|on)$/i.test(String(process.env.DEBUG || ''))) {
    write(process.stderr, paint(C.dim, '[debug ]'), message);
  }
}

module.exports = { paint, C, info, success, warn, failure, debug };