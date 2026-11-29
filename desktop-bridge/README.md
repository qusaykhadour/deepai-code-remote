# DeepAI Code Remote Control - Desktop Bridge

Control a DeepAI Code desktop session from your phone, either on the same Wi-Fi
or from anywhere through a Cloudflare Quick Tunnel.

The bridge attaches to the running desktop app through the Chrome DevTools
Protocol, then exposes a small token-protected REST and WebSocket API. The
Android app in this repository is the client. Any HTTP client can be used
during development.

## Why this exists

Coding agents are most useful on the machine that has the repository, the
toolchain, and the credentials. The phone is the best device for quick
decisions: reading a diff summary, approving a command, rejecting a risky
action, or stopping a runaway run.

This project keeps that split:

- The desktop app remains the only place where code executes.
- The bridge only reads the UI and performs a small, fixed set of interactions.
- Nothing is uploaded to a third-party service except the tunnel traffic, which
  is encrypted and gated by the session token.

## How it works

~~~text
+------------------+        CDP :9222        +----------------------+
|  DeepAI Code     | <---------------------> |  Desktop Bridge      |
|  desktop app     |                         |  Node.js + Express   |
+------------------+                         |  Playwright (CDP)    |
                                             +----------+-----------+
                                                        |
                                   +--------------------+--------------------+
                                   |                                         |
                        http://bridge.local:8080                 https://xxx.trycloudflare.com
                                   |                                         |
                                   +-------------------+---------------------+
                                                       |
                                              +--------+---------+
                                              |  Android app     |
                                              |  REST + WS       |
                                              +------------------+
~~~

The bridge polls the renderer about once per second, sends a snapshot over
WebSocket only when something changed, and serializes all page interactions so
two taps cannot fight over the composer or a dialog.

## Features

- Attaches to a running DeepAI Code app over CDP, with automatic retry when the
  app is not open yet.
- Session token generated on first run and persisted in `.env`.
- REST API for status, chat list, chat switching, sending messages, and
  approve / reject / stop actions.
- Full open-chat history: the bridge scrolls the transcript to the top and
  returns up to 4000 messages, not only the visible window.
- Live tool activity: collapsible cards for tool calls, file edits, and terminal
  output, read from the same UI surface the desktop shows.
- Model and permission controls: list models, change the active model, switch
  between Full access / Ask / Auto, and start a new chat.
- Live screen: JPEG frames plus normalized tap-to-click, with a 1.2 second
  polling cadence.
- WebSocket stream for messages, tool cards, controls, and agent state, with
  heartbeats and change-only broadcasts.
- One pairing QR code containing local, Tailscale, public, and optional Gist
  URLs plus the token, refreshed automatically when a URL arrives late.
- Cloudflare Quick Tunnel for access outside the home network, with no router
  port forwarding.
- Tailscale address detection, so the phone can reach the PC over a VPN even
  when client isolation blocks plain LAN traffic.
- Optional private-Gist fallback with the latest URLs and no token.
- One-click Windows launcher, silent boot autostart, and a desktop shortcut
  that enables the debug port.
- Graceful shutdown. The bridge never closes the desktop app.

## What it deliberately does not do

- It does not execute shell commands from the API.
- It does not read or write files.
- It does not evaluate arbitrary JavaScript in the app.
- It does not click arbitrary buttons; only accept, reject, and stop labels are
  whitelisted.
- It does not replace the desktop UI or sync chats to a cloud account.

## Repository layout

~~~text
deepai-code-remote/
  desktop-bridge/      Node.js bridge, REST + WebSocket, tunnel, QR pairing
    server.js
    start.bat
    install-autostart.bat
    install-autostart.ps1
    run-bridge-hidden.vbs
    uninstall-autostart.bat
    package.json
    .env.example
  android-app/         Android client (Compose, REST + WebSocket)
  .gitignore
  README.md
~~~

## Requirements

- Windows 10 or Windows 11 for `start.bat`. The bridge itself also runs on
  macOS and Linux with `node server.js`.
- DeepAI Code desktop app installed and signed in.
- Node.js 18 or newer (Node 20+ recommended).
- Internet access on first run so `cloudflared` can be downloaded
  (about 55 MB). After that the binary is cached by the `cloudflared`
  package. A slow connection only delays the public URL; LAN control starts
  immediately.
- Phone and PC on the same Wi-Fi for local access. Mobile data or any network
  for the public tunnel.

## Quick start on Windows

1. Install Node.js 18 or newer.
2. Double-click `start.bat` inside `desktop-bridge`.
3. The script locates DeepAI Code, starts it with
   `--remote-debugging-port=9222`, installs npm dependencies on first run,
   and launches the bridge.
4. If DeepAI Code is already open without the debug port, the script asks
   whether to restart it. Choose `Y`. Unsaved work in the app should be
   saved first.
5. Allow Node.js through Windows Firewall on private networks when prompted.
6. Scan the QR code with the Android app. The same JSON is printed below the
   QR for manual entry.

The first launch prints the QR within a few seconds. If `cloudflared` is
still downloading, the QR has a `null` public URL and the bridge prints an
updated QR as soon as the tunnel is ready. Later launches include every URL in
the first QR.

## Start silently on Windows boot

Run install-autostart.bat once, from the desktop-bridge folder. It creates:

- a Startup shortcut that runs run-bridge-hidden.vbs at sign-in, so the
  bridge starts without a console window and writes to logs/bridge.log;
- a desktop shortcut named **DeepAI Code Remote** that launches DeepAI Code
  with --remote-debugging-port=9222 --remote-allow-origins=*.

No administrator rights are required. To remove both shortcuts, run
uninstall-autostart.bat. The bridge itself is not stopped by the uninstaller.

## Manual start

Start the desktop app with the debug port:

~~~powershell
& "$env:LOCALAPPDATA\Programs\deepai-code-desktop\DeepAI Code.exe" --remote-debugging-port=9222 --remote-allow-origins=*
~~~

Start the bridge:

~~~powershell
cd desktop-bridge
npm install
node server.js
~~~

Dependency lifecycle scripts are disabled in `.npmrc`; the bridge downloads
and validates `cloudflared` itself on the first tunnel start. This keeps
`npm install` fast and avoids a failed postinstall on slow connections.

Useful flags:

~~~text
node server.js --no-tunnel
node server.js --port 9090
node server.js --cdp http://127.0.0.1:9222
node server.js --token "my-fixed-token-at-least-16-chars"
node server.js --tunnel-wait 180000
node server.js --help
~~~

## Pairing

The QR code contains a single JSON object:

~~~json
{
  "protocol": 2,
  "version": "2.0.0",
  "localUrl": "http://bridge.local:8080",
  "tailscaleUrl": "http://<tailscale-ip>:8080",
  "publicUrl": "https://random-words-here.trycloudflare.com",
  "gistRawUrl": "https://gist.githubusercontent.com/user/id/raw/deepai-bridge.json",
  "token": "43-character-base64url-token"
}
~~~

The token is generated with 32 random bytes and saved to `desktop-bridge/.env`
(git-ignored, owner-only permissions where the platform supports it). Delete
`SECRET_TOKEN` from `.env` or set `TOKEN_ROTATE=1` to rotate it. A rotated
token invalidates every paired client.

`publicUrl` can be `null` when the tunnel is disabled, when the first download
is still in progress, or when the tunnel could not start. The bridge prints an
updated QR when the URL arrives late. `GET /api/status` always reports the
current value.

## Configuration

Environment variables are read from `desktop-bridge/.env`. Command-line flags
override environment variables.

| Variable | Default | Purpose |
| --- | --- | --- |
| `PORT` | `8080` | HTTP and WebSocket port |
| `HOST` | `0.0.0.0` | Bind address; `0.0.0.0` exposes the LAN |
| `CDP_URL` | `http://127.0.0.1:9222` | Desktop app debugging endpoint |
| `SECRET_TOKEN` | generated | Shared secret for every request |
| `ENABLE_TUNNEL` | `true` | Start the Cloudflare Quick Tunnel |
| `TUNNEL_WAIT_MS` | `120000` | How long the tunnel starter waits for a URL before backing off; a late URL is still accepted |
| `POLL_INTERVAL_MS` | `1000` | UI polling interval |
| `LAN_HOST` | auto | Force the IP used in `localUrl` |
| `TAILSCALE_IP` | auto | Force the `100.64.0.0/10` address used in `tailscaleUrl` |
| `SCREEN_QUALITY` | `55` | JPEG quality for `/api/screen` (25-85) |
| `GIST_TOKEN` | unset | Classic GitHub token with only the `gist` scope |
| `GIST_ID` | auto | Existing private Gist id; written back to `.env` |
| `GIST_CREATE` | `false` | Create a new private Gist on startup when `GIST_ID` is unset |
| `GIST_FILENAME` | `deepai-bridge.json` | File name inside the Gist |
| `GIST_RAW_URL` | auto | Pinned raw URL; normally derived from the Gist id |
| `TOKEN_ROTATE` | `0` | One-shot: generate a new token on the next startup, then reset to `0` |
| `DEBUG` | `0` | Verbose CDP and tunnel logging |

Flags: `--port`, `--host`, `--cdp`, `--token`, `--no-tunnel`,
`--tunnel-wait`, `--poll`, `--help`, `--version`.

## REST API

Every request needs the token, in one of these forms:

~~~http
Authorization: Bearer <token>
X-Api-Token: <token>
~~~

REST requests accept only those headers. The WebSocket upgrade also accepts
`?token=<token>` because browser clients cannot set an Authorization header.

Responses use a consistent envelope:

~~~json
{ "ok": true, "data": { } }
~~~

~~~json
{ "ok": false, "error": { "code": "APP_NOT_CONNECTED", "message": "..." } }
~~~

### GET /api/status

Current bridge and app state. Always returns `200` when the bridge is alive,
even if the desktop app is closed (`app.connected` is `false`).

~~~json
{
  "ok": true,
  "data": {
    "bridge": {
      "version": "2.0.0",
      "protocol": 2,
      "localUrl": "http://bridge.local:8080",
      "tailscaleUrl": "http://<tailscale-ip>:8080",
      "publicUrl": "https://example.trycloudflare.com",
      "gistRawUrl": "https://gist.githubusercontent.com/user/id/raw/deepai-bridge.json",
      "clients": 1
    },
    "app": {
      "connected": true,
      "title": "DeepAI Code",
      "error": null,
      "lastSeenAt": "2025-01-01T12:00:00.000Z"
    },
    "chat": {
      "id": "thread-123",
      "title": "Fix the failing tests",
      "project": "my-app",
      "active": true
    },
    "agent": {
      "state": "working",
      "writing": true,
      "awaitingApproval": false,
      "statusLine": "Running tests"
    },
    "actions": [],
    "lastMessage": { "id": "msg-abc", "role": "assistant", "text": "..." },
    "messageCount": 12,
    "stale": false
  }
}
~~~

### GET /api/chats

Returns the visible sidebar chats and their projects:

~~~json
{
  "ok": true,
  "data": {
    "chats": [
      { "id": "thread-123", "title": "Fix the failing tests", "project": "my-app", "active": true, "key": "chat-ab12cd34" }
    ],
    "projects": [{ "name": "my-app", "chats": 4 }],
    "activeChat": { "id": "thread-123", "title": "Fix the failing tests", "project": "my-app", "active": true }
  }
}
~~~

`key` is a short-lived handle used for clicking. Fetch the list again if a
switch returns `STALE_SELECTION`.

### POST /api/switch-chat

Opens a chat from the sidebar. Provide one selector:

~~~json
{ "key": "chat-ab12cd34" }
~~~

~~~json
{ "id": "thread-123" }
~~~

~~~json
{ "title": "Fix the failing tests" }
~~~

~~~json
{ "index": 0 }
~~~

Returns `{ "switched": true, "chat": { }, "status": { } }`.

### GET /api/controls

Reads the model list and the permission modes from the live UI. It opens the
menus briefly and closes them again, so call it when the user asks for the
picker, not on every poll.

~~~json
{
  "ok": true,
  "data": {
    "controls": {
      "model": { "current": "GPT-5", "options": ["GPT-5", "Claude Sonnet"] },
      "mode": { "current": "Ask", "options": ["Full access", "Ask", "Auto"] },
      "context": { "used": 42000, "total": 200000, "percent": 21, "label": "21%", "raw": "" }
    },
    "status": { }
  }
}
~~~

### POST /api/set-model

~~~json
{ "model": "Claude Sonnet" }
~~~

The name must match an option returned by /api/controls. Returns the new control
state and a fresh status.

### POST /api/set-mode

~~~json
{ "mode": "Ask" }
~~~

Accepts Full access, Ask, or Auto, case-insensitively. The aliases full and
fullaccess map to Full access.

### POST /api/new-chat

Clicks the app's New chat control, clears the cached history, and starts a
background full-history scan for the new thread.

~~~json
{ "created": true, "status": { } }
~~~

### GET /api/screen

Returns a JPEG frame as base64:

~~~json
{
  "image": "/9j/4AAQ...",
  "mimeType": "image/jpeg",
  "width": 1280,
  "height": 800,
  "quality": 55,
  "at": "2025-01-01T12:00:00.000Z"
}
~~~

### POST /api/screen-tap

Coordinates are normalized to 0..1, so the phone does not need to know the
desktop's pixel size:

~~~json
{ "x": 0.42, "y": 0.73 }
~~~

Returns `{ "tapped": true, "x": 538, "y": 584, "width": 1280, "height": 800 }`.

### POST /api/send

Types into `[data-testid="composer-editor"]` and clicks
`[aria-label="Submit message"]`. If the app is showing another submit label
(`Queue message`, `Steer message`, `Compact and send`), the visible one is
used. Enter is the fallback when no button is enabled.

~~~json
{ "message": "Run the test suite and fix the failures." }
~~~

Limits: 1 to 32000 characters, no control characters. Returns
`{ "accepted": true, "message": { "text": "...", "length": 42 }, "status": { } }`.

### POST /api/action

Clicks a visible approval or stop control. Only three actions are allowed:

~~~json
{ "action": "accept" }
~~~

~~~json
{ "action": "reject" }
~~~

~~~json
{ "action": "stop" }
~~~

Accepted labels include `Approve`, `Allow once`, `Allow for this thread`,
`Always allow`, `Accept`, `Deny`, `Decline`, `Reject`, and
`Stop generation`. The bridge never clicks arbitrary buttons. Reject is
refused when no approval prompt is visible, so a generic `Cancel` cannot be
triggered by mistake.

### GET /api/messages?limit=30

The most recent messages plus the current agent state. `limit` is clamped to
1 through 40 for the light window.

Add `full=1` to return the whole open-chat history, up to 4000 messages,
together with `operations`, `controls`, and a `history` block:

~~~http
GET /api/messages?full=1&limit=4000
~~~

The first full request scrolls the transcript to the top and can take several
seconds. Later calls reuse the cached scan; pass `refresh=1` to force a new
scan.

### POST /api/refresh

Forces an immediate UI read and broadcasts the new snapshot over WebSocket.
Useful after the phone reconnects.

## WebSocket API

Connect to `ws://bridge.local:8080/ws` or
`wss://example.trycloudflare.com/ws` and send:

~~~text
Authorization: Bearer <token>
~~~

A `?token=` query parameter is still accepted for older clients, but the
header keeps the secret out of proxy logs. Unauthenticated upgrades are
rejected before the handshake completes.

### Server events

`hello` is sent once after connecting and contains the full status and the
latest messages:

~~~json
{
  "type": "hello",
  "protocol": 2,
  "server": {
    "version": "2.0.0",
    "localUrl": "...",
    "tailscaleUrl": "...",
    "publicUrl": "...",
    "gistRawUrl": "..."
  },
  "data": { "status": { }, "messages": [ ] }
}
~~~

`snapshot` is sent when messages, chat, agent state, actions, or connection
state change. It includes the full message window, not a delta, so a client can
render from any snapshot without tracking revisions.

`status` carries only the status object. It is sent when the public URL or
client count changes.

`clients` reports the number of connected WebSocket clients.

`ack` confirms a command:

~~~json
{ "type": "ack", "requestId": "42", "command": "send", "data": { "accepted": true } }
~~~

`error` reports a rejected command without closing the socket:

~~~json
{ "type": "error", "requestId": "42", "error": { "code": "INVALID_MESSAGE", "message": "..." } }
~~~

`pong` answers `ping`. The bridge also sends protocol-level ping frames every
30 seconds and drops dead sockets.

### Client commands

~~~json
{ "type": "ping" }
~~~

~~~json
{ "type": "refresh", "requestId": "1" }
~~~

~~~json
{ "type": "send", "message": "Summarize the last change.", "requestId": "2" }
~~~

~~~json
{ "type": "switch-chat", "key": "chat-ab12cd34", "requestId": "3" }
~~~

~~~json
{ "type": "action", "action": "accept", "requestId": "4" }
~~~

Connections are limited to 50 commands per 10 seconds per socket, and HTTP
mutations to 40 per minute per IP.

## Agent states

- `idle`: connected, no streaming output and no pending approval.
- `working`: the agent is streaming, the stop control is visible, or the
  status line reports an active run.
- `waiting_for_approval`: an approval prompt with accept and reject controls
  is visible. This takes priority over `working`.
- `offline`: the desktop app is not reachable; the last known messages are
  returned with `stale: true`.

## Security model

- A 256-bit random token is required for every HTTP route and every WebSocket
  upgrade. Comparisons use `crypto.timingSafeEqual`.
- Twelve failed attempts from one IP block authentication for five minutes.
- The token is stored in `.env` with mode `0600` where supported.
  `.env` is git-ignored. The only time the token is printed is the pairing
  block, which is intentional.
- Cloudflare terminates TLS for the public URL. The token is still required, so
  the tunnel URL alone is not enough to control the app.
- CORS is open because authentication is token-based and no cookies are used.
  An attacker still needs the token.
- The API cannot run shell commands, read files, or evaluate arbitrary code. It
  can send prompts, which the desktop agent may act on with your user
  permissions. Treat the token exactly like a password for the desktop session.
- Rotate the token if a phone is lost: set `TOKEN_ROTATE=1` once, or remove
  `SECRET_TOKEN` from `.env` and restart.
- Do not expose port `8080` directly to the internet. Use the Quick Tunnel or
  a VPN. The tunnel exists precisely so that no inbound port is opened.

## Troubleshooting

**"Cannot reach DeepAI Code at http://127.0.0.1:9222"**

The app is not running with the debug port. Close it, run `start.bat`, and
choose `Y` when asked to restart. To verify:

~~~powershell
Get-NetTCPConnection -State Listen -LocalPort 9222
~~~

**Port 8080 is already in use**

Use `node server.js --port 9090` and scan the new QR. The local URL updates
automatically.

**The QR has no public URL**

The first `cloudflared` download may still be running. Wait for the
"Public tunnel is ready" line and scan the updated QR, or check
`GET /api/status`. If the download keeps failing, install `cloudflared`
manually and put it on `PATH`, or start with `--no-tunnel` for LAN-only
access.

**The phone cannot open the local URL**

Confirm both devices are on the same Wi-Fi, disable client isolation or guest
network isolation on the router, and allow Node.js on private networks in
Windows Firewall.

**The app updated and buttons are not detected**

The UI selectors live in `READ_CONFIG` inside `server.js`.
Fork the project, update the selectors, and open a pull request with a snippet
of the new markup. The `data-*` attributes used here are part of the app's
own test surface and have been stable across recent builds.

**A chat switch returns STALE_SELECTION**

The sidebar re-rendered between listing and clicking. Call `GET /api/chats`
again and use the new `key`.

## Development

~~~powershell
cd desktop-bridge
npm install
node --watch server.js --no-tunnel
~~~

The bridge is a single CommonJS file on purpose: it is easy to audit, copy to a
home server, and run without a build step. The in-page reader is the only code
that runs inside the desktop app, and it only reads text and tags elements with
short-lived keys.

To test without the desktop app, launch any Chromium browser with
`--remote-debugging-port=9222` and open a page that contains a
`[data-testid="composer-editor"]` element, a
`[aria-label="Submit message"]` button, and a sidebar built from
`[data-thread-item]` rows. Point `CDP_URL` at that browser. This is how the
maintainers exercise the API and WebSocket paths.

## Roadmap

- Optional HTTPS with a user-provided certificate for fully local TLS.
- Configurable action label maps for other DeepAI Code builds.
- Optional push notifications when an approval is waiting.

## License

MIT. See LICENSE in the repository root.

DeepAI Code is a separate product. This project is an independent remote
control and is not affiliated with its vendor.
