'use strict';

const fs = require('node:fs');
const path = require('node:path');

const API_ROOT = 'https://api.github.com/gists';
const STATE_FILE = 'gist.json';
const DEFAULT_FILENAME = 'deepai-remote.json';
const DEFAULT_RAW_HOST = 'gist.githubusercontent.com';

function cleanId(value) {
  const id = String(value || '').trim();
  return /^[A-Za-z0-9]{8,80}$/.test(id) ? id : '';
}

function cleanFilename(value) {
  const name = String(value || DEFAULT_FILENAME).trim();
  return /^[A-Za-z0-9._-]{1,80}\.json$/i.test(name) ? name : DEFAULT_FILENAME;
}

function cleanRawUrl(value) {
  if (!value) return '';
  try {
    const url = new URL(String(value).trim());
    if (url.protocol !== 'https:') return '';
    if (url.username || url.password || url.port) return '';
    if (url.hostname.toLowerCase() !== DEFAULT_RAW_HOST) return '';
    if (!url.pathname.startsWith('/')) return '';
    return url.toString();
  } catch (error) {
    return '';
  }
}

function rawUrlFor(owner, id, filename) {
  if (!owner || !id) return '';
  return 'https://' + DEFAULT_RAW_HOST + '/' + encodeURIComponent(owner) + '/' +
    encodeURIComponent(id) + '/raw/' + encodeURIComponent(filename);
}

function buildRecoveryDocument(input) {
  return {
    protocol: 3,
    version: String(input.version || ''),
    localUrl: String(input.localUrl || ''),
    tailscaleUrl: String(input.tailscaleUrl || ''),
    publicUrl: String(input.publicUrl || ''),
    updatedAt: new Date().toISOString(),
  };
}

class GistPublisher {
  constructor(options) {
    this.gistId = cleanId(options.gistId);
    this.token = String(options.token || '').trim();
    this.filename = cleanFilename(options.filename);
    this.rawUrl = cleanRawUrl(options.rawUrl);
    this.owner = '';
    this.baseDir = options.baseDir;
    this.stateFile = path.join(this.baseDir, '.bridge-data', STATE_FILE);
    this.log = options.log;
    this.timeoutMs = Number(options.timeoutMs) || 9000;
    this.ready = false;
    this.enabled = Boolean(this.token);
    this.pending = null;
    this.lastPayload = null;
    this.lastPublished = '';
    this.retryTimer = null;
    this.retryPayload = '';
    this.retryAttempts = 0;
    this.loadState();
  }

  status() {
    return {
      enabled: this.enabled,
      ready: this.ready,
      hasRawUrl: Boolean(this.rawUrl),
    };
  }

  loadState() {
    try {
      if (!fs.existsSync(this.stateFile)) return;
      const saved = JSON.parse(fs.readFileSync(this.stateFile, 'utf8'));
      const savedId = cleanId(saved.gistId);
      if (this.gistId && savedId !== this.gistId) return;
      if (!this.gistId) this.gistId = savedId;
      if (!this.owner) this.owner = String(saved.owner || '').trim();
      const savedFilename = String(saved.filename || '').trim();
      if (!this.rawUrl && (!savedFilename || savedFilename === this.filename)) {
        this.rawUrl = cleanRawUrl(saved.rawUrl);
      }
    } catch (error) {
      this.log.debug('Could not read the saved Gist recovery state.');
    }
  }

  saveState() {
    try {
      const dir = path.dirname(this.stateFile);
      fs.mkdirSync(dir, { recursive: true, mode: 0o700 });
      const temporary = this.stateFile + '.tmp-' + process.pid;
      fs.writeFileSync(temporary, JSON.stringify({
        gistId: this.gistId,
        owner: this.owner,
        rawUrl: this.rawUrl,
        filename: this.filename,
      }, null, 2), { mode: 0o600 });
      fs.renameSync(temporary, this.stateFile);
    } catch (error) {
      this.log.debug('Could not persist the Gist recovery state.');
    }
  }

  async request(method, suffix, body) {
    const controller = new AbortController();
    const timer = setTimeout(function () { controller.abort(); }, this.timeoutMs);
    try {
      const response = await fetch(API_ROOT + (suffix || ''), {
        method: method,
        headers: {
          accept: 'application/vnd.github+json',
          authorization: 'Bearer ' + this.token,
          'content-type': 'application/json',
          'x-github-api-version': '2022-11-28',
          'user-agent': 'deepai-code-remote-bridge',
        },
        body: body ? JSON.stringify(body) : undefined,
        signal: controller.signal,
        redirect: 'error',
      });
      const data = await response.json().catch(function () { return null; });
      if (!response.ok) {
        const detail = data && typeof data.message === 'string' ? data.message : '';
        const error = new Error('GitHub Gist HTTP ' + response.status + (detail ? ': ' + detail : ''));
        error.status = response.status;
        throw error;
      }
      return data;
    } finally {
      clearTimeout(timer);
    }
  }

  async initialize(document) {
    if (!this.enabled) return false;
    const safeDocument = buildRecoveryDocument(document || {});
    let created = false;
    try {
      if (this.gistId) {
        const gist = await this.request('GET', '/' + encodeURIComponent(this.gistId));
        if (gist && gist.public !== false) {
          throw new Error('GIST_ID must refer to a private gist.');
        }
        const owner = gist && gist.owner && gist.owner.login;
        if (owner) this.owner = String(owner);
        this.rawUrl = this.rawUrl || rawUrlFor(this.owner, this.gistId, this.filename);
      } else {
        this.rawUrl = '';
        const gist = await this.request('POST', '', {
          description: 'DeepAI Code Remote endpoint recovery',
          public: false,
          files: {
            [this.filename]: {
              content: JSON.stringify(safeDocument, null, 2),
            },
          },
        });
        this.gistId = cleanId(gist && gist.id);
        this.owner = String(gist && gist.owner && gist.owner.login || '');
        this.rawUrl = rawUrlFor(this.owner, this.gistId, this.filename);
        if (!this.gistId || !this.rawUrl) throw new Error('GitHub did not return a usable private gist.');
        this.lastPublished = JSON.stringify(safeDocument, null, 2);
        created = true;
        this.log.success('Created a private Gist for endpoint recovery.');
      }
      if (!this.rawUrl) throw new Error('The private Gist raw URL is unavailable.');
      this.saveState();
      this.ready = true;
      if (!created) {
        const published = await this.publish(safeDocument);
        if (!published) {
          this.ready = false;
          return false;
        }
      }
      return true;
    } catch (error) {
      this.ready = false;
      this.log.warn('Gist endpoint recovery is unavailable: ' + error.message);
      return false;
    }
  }

  publish(payload) {
    const safePayload = buildRecoveryDocument(payload || {});
    this.lastPayload = safePayload;
    if (!this.enabled || !this.ready) return Promise.resolve(false);
    const content = JSON.stringify(safePayload, null, 2);
    if (content === this.lastPublished) return Promise.resolve(true);
    return this.enqueue(content);
  }

  enqueue(content) {
    const self = this;
    const task = (this.pending || Promise.resolve())
      .catch(function () { return false; })
      .then(function () { return self.push(content); });
    this.pending = task.catch(function () { return false; });
    return task;
  }

  async push(content) {
    try {
      const gist = await this.request('PATCH', '/' + encodeURIComponent(this.gistId), {
        files: { [this.filename]: { content: content } },
      });
      if (gist && gist.owner && gist.owner.login) this.owner = String(gist.owner.login);
      if (!this.rawUrl) this.rawUrl = rawUrlFor(this.owner, this.gistId, this.filename);
      if (this.rawUrl) this.saveState();
      this.lastPublished = content;
      this.retryAttempts = 0;
      this.log.debug('Gist endpoint recovery was updated.');
      return true;
    } catch (error) {
      if (this.retryAttempts === 0) {
        this.log.warn('Could not update the Gist recovery document: ' + error.message);
      }
      this.retryAttempts += 1;
      this.scheduleRetry(content);
      return false;
    }
  }

  scheduleRetry(content) {
    this.retryPayload = content;
    if (this.retryTimer) return;
    const self = this;
    this.retryTimer = setTimeout(function () {
      self.retryTimer = null;
      if (!self.ready || !self.retryPayload) return;
      self.enqueue(self.retryPayload).catch(function () { /* retry is rescheduled */ });
    }, 30000);
    this.retryTimer.unref();
  }

  close() {
    if (this.retryTimer) clearTimeout(this.retryTimer);
    this.retryTimer = null;
  }
}

module.exports = { GistPublisher, buildRecoveryDocument, rawUrlFor, cleanRawUrl };