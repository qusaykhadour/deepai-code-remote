'use strict';

/**
 * Remembers whether a phone has ever completed an authenticated connection to
 * this bridge run. The state lives in `.bridge-data/` (already git-ignored) and
 * holds no secret: only the flag and a timestamp.
 *
 * `start.bat` deletes the file before it launches a fresh bridge so the pairing
 * window can wait for the first authenticated phone instead of a stale flag.
 */

const fs = require('node:fs');
const path = require('node:path');

const STATE_FILE = 'pairing.json';

function createPairingTracker(baseDir) {
  const dir = path.join(baseDir, '.bridge-data');
  const file = path.join(dir, STATE_FILE);
  let state = { paired: false, pairedAt: null };

  try {
    const parsed = JSON.parse(fs.readFileSync(file, 'utf8'));
    if (parsed && parsed.paired === true) {
      const at = Number(parsed.pairedAt);
      state = { paired: true, pairedAt: Number.isFinite(at) && at > 0 ? at : null };
    }
  } catch (error) {
    // A missing or unreadable file simply means "not paired yet".
  }

  function save() {
    try {
      fs.mkdirSync(dir, { recursive: true });
      fs.writeFileSync(file, JSON.stringify(state) + '\n', { mode: 0o600 });
    } catch (error) {
      // The flag is a convenience for the pairing window, never a requirement.
    }
  }

  return {
    isPaired() {
      return state.paired === true;
    },
    pairedAt() {
      return state.pairedAt;
    },
    /** Returns true only for the first authenticated connection of this run. */
    markPaired() {
      if (state.paired) return false;
      state = { paired: true, pairedAt: Date.now() };
      save();
      return true;
    },
    reset() {
      state = { paired: false, pairedAt: null };
      save();
    },
    snapshot() {
      return { paired: state.paired === true, pairedAt: state.pairedAt };
    },
  };
}

module.exports = { createPairingTracker, STATE_FILE };
