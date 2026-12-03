# DeepAI Code Remote - Desktop Bridge

Secure reverse proxy and tunnel for the local DeepAI Code server.

The bridge listens on port `3774` and proxies the complete DeepAI Code web workspace at `http://127.0.0.1:3773`, including HTTP and WebSocket traffic.

The Android app connects to the bridge, scans one pairing QR, and opens the real workspace in a hardened WebView.

Repository documentation: [architecture](../docs/ARCHITECTURE.md), [security](../SECURITY.md), [signing](../docs/SIGNING.md), and [troubleshooting](../docs/TROUBLESHOOTING.md).

## Requirements

- Windows 10 or 11 for the included helpers; Node.js 18 or newer works on macOS and Linux too.
- DeepAI Code desktop installed and signed in.
- Optional: Tailscale for a private address outside the LAN.
- Internet access for the first Cloudflare Quick Tunnel download; `cloudflared` is cached in `node_modules`.

## Quick start

```bat
start.bat
```

The Windows launcher:

1. checks Node.js, stops only the `node.exe` process that owns port `3774`, and installs dependencies when needed;
2. finds DeepAI Code and opens it with `--remote-debugging-port=9222` when necessary;
3. starts the bridge hidden through `wscript.exe` (`run-bridge-hidden.vbs`);
4. opens one temporary pairing window with the QR, the route addresses, and the loopback pairing page link;
5. closes that window by itself on the first authenticated connection from the phone and leaves the bridge running in the background.

Manual start:

```bash
npm install
node server.js
```

Useful options:

```text
node server.js --port 3774
node server.js --no-tunnel
node server.js --token <at-least-16-characters>
node server.js --backend-url http://127.0.0.1:3773
node server.js --pair-link <official-pairing-link>
node server.js --version
node server.js --help
```

## Pairing

The QR contains JSON in this shape:

```json
{
  "protocol": 3,
  "version": "2.2.2",
  "localUrl": "http://192.168.1.20:3774",
  "tailscaleUrl": "http://100.x.y.z:3774",
  "publicUrl": "https://example.trycloudflare.com",
  "gistRawUrl": "https://gist.githubusercontent.com/user/id/raw/deepai-remote.json",
  "token": "<bridge token>"
}
```

`tailscaleUrl` and `publicUrl` may be empty when those routes are unavailable.
`gistRawUrl` is present only when private-Gist recovery is configured and ready.

In the Android app, scan the QR or paste the whole payload into the manual field.

The app probes `/__bridge/health` on each candidate and opens the first reachable route.

### WebView compatibility

The bridge normalizes legacy Android WebView user agents before proxying them to the desktop. It removes the `; wv` product token and `Version/4.0` prefix, and removes contradictory `sec-ch-ua` client hints when normalization is required. Requests already using a regular Chrome identity pass through unchanged.

The Android 2.2.2 client also sets a standard Chrome user agent directly. The bridge normalization is defense in depth for older clients.

The 2.2.2 client injects a workspace-scoped layout repair after the workspace loads: tab titles, conversation direction, and the short-screen and portrait composer. It leaves portals, dialogs, popovers, sheets, drawers, and the sidebar to the desktop shell. The bridge proxy, authentication, and tunnel behavior are unchanged in this release.

### Browser pairing

The bridge also serves a small pairing page at `/`.

A scanned link uses `/__bridge/connect#<token>`; the fragment is not sent to the server in the initial request.

The page posts the token to `/__bridge/session`, receives an HttpOnly bridge cookie, then redirects to `/`.

## How authentication works

The bridge token is generated with 32 random bytes and saved as `SECRET_TOKEN` in `.env`.

It is never printed in the QR summary or logs.

After a valid token exchange, the browser gets:

```text
deepai_bridge=<HMAC-SHA256(SECRET_TOKEN, "deepai-bridge-session-v1")>
```

The cookie is `HttpOnly`, `SameSite=Lax`, valid for 30 days, and marked `Secure` when the request arrived over HTTPS.

Every proxied HTTP request and WebSocket upgrade requires this cookie.

Failed token exchanges are rate-limited per remote address.

### Desktop backend session

The bridge needs the DeepAI Code backend session cookie before it can proxy the workspace.

It discovers a backend credential in this order:

1. `DEEPAI_PAIRING_LINK` or `DEEPAI_BACKEND_TOKEN` from `.env`;
2. the local CDP target at `CDP_URL`, normally `http://127.0.0.1:9222`;
3. an existing backend session in `.bridge-data/session.json`.

The backend cookie is held by the bridge and is never sent to the phone.

Before reading the bearer token, the bridge asks the desktop to enable Network
access and sets the server exposure mode to `network-accessible` when needed.
This makes the integrated setup reachable without manual toggles.

If the desktop app is closed or refuses CDP, the bridge shows a setup page instead of the workspace.

Keep DeepAI Code open, and start it with the debug port when automatic discovery is needed.

## HTTP routes

**`GET /__bridge/health`** is public and returns bridge status without secrets.

```json
{"ok":true,"service":"deepai-code-remote","version":"2.2.2","backend":"ready","tunnel":false,"recovery":"disabled"}
```

**`GET /__bridge/connect`** serves the fragment-token pairing page.

**`GET /__bridge/pairing`** renders the current QR for a browser on the
computer itself. It is rejected for LAN and tunnel requests, and it is the
pairing path when the bridge runs hidden at sign-in.

**`GET /__bridge/pairing.json`** returns the raw pairing payload for
`pair-window.js`. Loopback only; it contains the bridge token, so it is never
served to a LAN, Tailscale, or tunnel request.

**`GET /__bridge/pairing-status`** returns `{paired, pairedAt, version, port}`
for the pairing window. Loopback only. `paired` turns `true` on the first
authenticated request from a phone and is persisted in
`.bridge-data/pairing.json` as a flag and a timestamp, never a token.

**`POST /__bridge/session`** accepts `{"token":"..."}` and sets the bridge cookie.

Every other path is proxied to `BACKEND_URL` after authentication.

## WebSocket

WebSocket upgrades on any path except `/__bridge/*` require the bridge cookie.

The bridge forwards the upgrade and the backend session cookie to DeepAI Code.

The workspace obtains a short-lived backend WebSocket ticket through its normal API calls; the bridge does not invent or expose that ticket.

Cloudflare Quick Tunnel supports both WSS and HTTPS.

## Reachability modes

**Local Wi-Fi** uses the first private IPv4 address, or `LAN_HOST` when set.

**Tailscale VPN** uses `tailscale ip -4`, the Tailscale network interface, or `TAILSCALE_URL`.

**Cloud Tunnel** starts a Cloudflare Quick Tunnel unless `ENABLE_TUNNEL=false`.

The tunnel binary is downloaded on first use and restarted a limited number of times if it exits.

A new tunnel URL is printed in a new QR code when it becomes available.

The last detected Tailscale URL and bridge port are kept in
`.bridge-data/endpoints.json`. If Tailscale detection fails during a restart,
the saved address is reused instead of dropping the route from the QR.

## Endpoint recovery through a private Gist

Set `GIST_TOKEN` to a GitHub token with the `gist` scope. If `GIST_ID` is
empty, the bridge creates a private Gist on first start; otherwise it validates
that the configured Gist is private and updates it.

The recovery document contains only `protocol`, `version`, `localUrl`,
`tailscaleUrl`, `publicUrl`, and `updatedAt`. It never contains the bridge
token or a backend cookie.

The QR then includes `gistRawUrl`. The Android app keeps using the saved
routes first and fetches the Gist only after all of them fail. It validates
the GitHub host, applies only valid URLs, and saves the updated route.

Treat the raw Gist URL as a secret capability. It is stored under
`.bridge-data/` and is never printed in logs. Revoke the GitHub token and
re-pair if either the token or the Gist URL is exposed.

## Configuration

Copy `.env.example` to `.env` to override defaults.

| Variable | Default | Purpose |
| --- | --- | --- |
| `PORT` | `3774` | Bridge HTTP and WebSocket port. |
| `HOST` | `0.0.0.0` | Bind address. Use `127.0.0.1` for local-only access. |
| `BACKEND_URL` | `http://127.0.0.1:3773` | Local DeepAI Code server. |
| `CDP_URL` | `http://127.0.0.1:9222` | Desktop debug endpoint for automatic auth. |
| `AUTO_DISCOVER_BACKEND` | `true` | Allow CDP discovery. |
| `DEEPAI_PAIRING_LINK` | empty | Official desktop pairing link or token. |
| `DEEPAI_BACKEND_TOKEN` | empty | One-time backend credential. |
| `ENABLE_TUNNEL` | `true` | Enable the Cloudflare Quick Tunnel. |
| `TUNNEL_WAIT_MS` | `120000` | Maximum wait for a public URL. |
| `LAN_HOST` | auto | Override the LAN IPv4 address in the QR. |
| `TAILSCALE_URL` | auto | Override the Tailscale URL in the QR. |
| `TAILSCALE_IP` | auto | Tailscale IPv4 address override. |
| `GIST_TOKEN` | empty | GitHub token with `gist` scope; enables recovery. |
| `GIST_ID` | created | Private Gist ID; created automatically when empty. |
| `GIST_FILENAME` | `deepai-remote.json` | Recovery document file name. |
| `GIST_RAW_URL` | derived | Raw URL override for an existing private Gist. |
| `SECRET_TOKEN` | generated | Bridge token, minimum 16 characters. |
| `DEBUG` | off | Verbose diagnostic logs. Secrets are never logged. |

## Security

- Bind to `0.0.0.0` only on a trusted network, and use the tunnel for public access.
- Do not forward port `3774` on your router.
- Treat the QR and token like a password for the desktop session.
- The private Gist contains routes only, but its raw URL still reveals the
  tunnel and Tailscale addresses; keep it out of screenshots and issues.
- Rotate by stopping the bridge, deleting `SECRET_TOKEN` from `.env`, and starting again; then re-pair every phone.
- `.env`, `.bridge-data/`, logs, and `node_modules/` are ignored by Git.
- Hidden autostart suppresses the QR; the token is not written to its log. The pairing window renders the QR on screen only.
- `.bridge-data/pairing.json` holds a paired flag and a timestamp, never a token or an address.
- The bridge does not provide a shell or arbitrary file system API; it only proxies the DeepAI Code server you already run.
- Cloudflare Quick Tunnel URLs are unlisted but not secret; the bridge cookie still gates every request.
- Never paste a QR code, token, private Gist raw URL, or backend cookie into an issue or log.

## Run at sign-in

```bat
install-autostart.bat
```

This registers the per-user Scheduled Task `DeepAI Code Remote Bridge`. At Windows sign-in the task runs `run-bridge-hidden.vbs` through `wscript.exe` with no console window, no visible task, and one instance only. It also installs a desktop shortcut that opens DeepAI Code with the debug port, and removes the older Startup-folder shortcut when it is present.

The bridge refuses to bind port `3774` twice: a second copy logs one warning and exits, so autostart and `start.bat` never fight over the listener.

Logs are written to `logs/bridge.log`. No administrator rights are required.

The hidden launcher passes `--no-qr`, so the token never appears in the log.
To pair a phone, run `start.bat`: it restarts the bridge, shows the QR in a
temporary window, and closes that window once the phone connects. You can also
open this address on the same computer and scan the QR:

```text
http://127.0.0.1:3774/__bridge/pairing
```

The page is served only to loopback requests. It is blocked through LAN and
the Cloudflare tunnel.

Remove the task and the shortcuts with:

```bat
uninstall-autostart.bat
```

The autostart entry starts at Windows sign-in, not as a service.

## Troubleshooting

**Desktop authentication needed**

Keep DeepAI Code open. If CDP discovery is blocked, set `DEEPAI_PAIRING_LINK` in `.env` and restart the bridge.

**The QR shows only a localhost address**

No LAN IPv4 was detected. Connect Wi-Fi, set `LAN_HOST`, or use Tailscale.

**The public URL does not appear**

The first tunnel download can take a minute. Check `logs/bridge.log`, then try `ENABLE_TUNNEL=false` to confirm LAN access.

**The phone opens the bridge page but not the workspace**

The backend session is not ready. Check the bridge terminal for `Desktop auth not ready`, then restart DeepAI Code with the debug port.

**A new tunnel URL appears after a restart**

Quick Tunnel URLs are temporary. Scan the new QR, or configure a private Gist
so the app can recover the new route without rescanning.

**The Gist route is not advertised**

Check that `GIST_TOKEN` has the `gist` scope and that `GIST_ID`, if set, points
to a private Gist. The bridge logs a warning without printing the token or raw
URL; it retries setup every five minutes.

## Files

- `server.js` - routing, pairing, QR, and process lifecycle.
- `start.bat` - smart re-pair launcher: port-specific restart, hidden start, pairing window.
- `pair-window.js` - temporary QR window that closes itself on the first authenticated phone.
- `run-bridge-hidden.vbs` - windowless bridge launcher used by autostart and `start.bat`.
- `install-autostart.ps1` - Scheduled Task registration and desktop shortcut.
- `lib/pairing-state.js` - the `.bridge-data/pairing.json` flag and timestamp.
- `lib/backend-auth.js` - CDP discovery, Network access, token exchange, saved session.
- `lib/proxy.js` - authenticated HTTP and WebSocket proxy.
- `lib/gist.js` - private-Gist endpoint publisher.
- `lib/endpoints.js` - stable Tailscale route persistence.
- `lib/tunnel.js` - Cloudflare Quick Tunnel lifecycle.
- `lib/pages.js` - pairing and setup pages.
- `lib/net.js` - environment, LAN, and Tailscale helpers.
- `lib/log.js` - sanitized console logging.

## Documentation

- [Documentation index](../docs/README.md)
- [Architecture](../docs/ARCHITECTURE.md)
- [Signing and verification](../docs/SIGNING.md)
- [Troubleshooting](../docs/TROUBLESHOOTING.md)
- [Security policy](../SECURITY.md)
