<div align="center">

<h1>DeepAI Code Remote</h1>

<p><strong>The full DeepAI Code workspace, on your phone.</strong></p>

<p>A self-hosted Android client and secure reverse-proxy bridge for the DeepAI Code desktop server.</p>

<a href="https://github.com/qusaykhadour/deepai-code-remote/actions/workflows/android-release.yml">
  <img src="https://github.com/qusaykhadour/deepai-code-remote/actions/workflows/android-release.yml/badge.svg" alt="Cloud build status">
</a>
<a href="https://github.com/qusaykhadour/deepai-code-remote/releases/latest">
  <img src="https://img.shields.io/github/v/release/qusaykhadour/deepai-code-remote" alt="Latest release">
</a>
<a href="https://github.com/qusaykhadour/deepai-code-remote/blob/main/LICENSE">
  <img src="https://img.shields.io/github/license/qusaykhadour/deepai-code-remote" alt="License">
</a>

<a href="https://kotlinlang.org/"><img src="https://img.shields.io/badge/Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin"></a>
<a href="https://developer.android.com/jetpack/compose"><img src="https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=flat-square" alt="Jetpack Compose"></a>
<a href="https://nodejs.org/"><img src="https://img.shields.io/badge/Node.js-5FA04E?style=flat-square&logo=nodedotjs&logoColor=white" alt="Node.js"></a>
<a href="https://developers.cloudflare.com/cloudflare-one/connections/connect-networks/"><img src="https://img.shields.io/badge/Cloudflare-Tunnel-F38020?style=flat-square&logo=cloudflare&logoColor=white" alt="Cloudflare Tunnel"></a>

</div>

---

## Overview

DeepAI Code Remote turns the official DeepAI Code web workspace into a native Android experience.

The desktop bridge is a small reverse proxy that sits in front of the local DeepAI Code server at `http://127.0.0.1:3773`.

It forwards HTTP and WebSocket traffic, adds bridge authentication, and can expose the same server over LAN, Tailscale, or a Cloudflare Quick Tunnel.

The Android app scans one QR code, stores the pairing secret in Android Keystore, then opens the complete workspace in a hardened WebView.

There is no account, no project relay, no analytics, and no copy of your chat on the phone.

## v2.1.2

### Android

- Full native WebView workspace with desktop layout and dark theme.
- Standard Android Chrome user agent instead of the WebView `wv` identity.
- Pixel-height viewport fallback when a WebView reports every CSS `vh`/`dvh`
  unit as zero and collapses the workspace to a black panel.
- WebSocket support, file uploads, downloads, and normal in-app navigation.
- Third-party cookies enabled so the proxied workspace keeps its session.
- Collapsible top bar, renderer-crash recovery, and protection against false
  `Connected` states after a page error.
- Connection status bar with `Local Wi-Fi`, `Tailscale VPN`, and `Cloud Tunnel` modes.
- Smart endpoint fallback with health checks and automatic reconnect after network or tunnel changes.
- Optional private-Gist recovery when every saved route fails.
- Unified QR pairing with encrypted token storage and a manual pairing-link fallback.
- Official DeepAI Code launcher icon and adaptive icon.
- `targetSdk 35`, camera rationale, in-app privacy policy, and no tracking SDK.

### Desktop bridge

- Authenticated HTTP and WebSocket reverse proxy for the real DeepAI Code server.
- Legacy WebView user agents are normalized before they reach the backend.
- Exact backend `Origin` and `Host` headers, with cookies forwarded both ways.
- One-time browser pairing, HttpOnly bridge session, and rate-limited token checks.
- Local, Tailscale, and Cloudflare Quick Tunnel addresses in a single QR payload.
- Stable Tailscale address kept in `.bridge-data/endpoints.json` across restarts.
- Optional private Gist that publishes fresh routes without scanning a new QR.
- Automatic backend session discovery and Network access enablement over local CDP.
- Hidden Windows autostart, log file, and one-command `start.bat`.

## Architecture

```mermaid
flowchart LR
    Phone["Android app<br/>Compose + WebView"] -->|"HTTP / WebSocket"| Bridge["Bridge<br/>Node.js reverse proxy"]
    Bridge -->|"HTTP / WebSocket"| Backend["DeepAI Code server<br/>127.0.0.1:3773"]
    Bridge -.->|"optional"| Tunnel["Cloudflare Quick Tunnel"]
    Tunnel -.-> Phone
    Bridge -.->|"optional"| Tailscale["Tailscale VPN"]
    Tailscale -.-> Phone
```

The phone tries the local address first, then Tailscale, then the cloud tunnel.

Each candidate is checked against `/__bridge/health`; a failed route is skipped instead of blocking the workspace.

The WebView and the WebSocket share the same bridge session cookie, so the live workspace reconnects without exposing the pairing token to JavaScript.

## Quick start

### 1. Download

Open the [latest release](https://github.com/qusaykhadour/deepai-code-remote/releases/latest):

- `app-debug.apk` installs directly on Android 8.0 or newer.
- `app-release.aab` is for Google Play Console.
- `deepai-desktop-bridge.zip` is the portable Windows bridge.

### 2. Start the bridge

1. Install [Node.js 18 or newer](https://nodejs.org/).
2. Extract the bridge ZIP to a permanent folder.
3. Keep DeepAI Code open and signed in.
4. Double-click `start.bat`.
5. Allow Node.js on private networks if Windows Firewall asks.

The script installs dependencies, opens DeepAI Code with the debug port when needed, starts the bridge on port `3774`, and prints one QR code.

On macOS or Linux, run `npm install` then `node server.js` in `desktop-bridge`.

### 3. Pair the phone

1. Install `app-debug.apk`.
2. Open the app and scan the QR code.
3. Or paste the complete pairing payload into the manual field.
4. Grant camera access only for scanning; manual entry always works.
5. Wait for the workspace to load; the status bar shows the active mode.

### 4. Use the workspace

The Android app mirrors the DeepAI Code web workspace: projects, chats, diffs, terminals, uploads, and settings.

Use the top bar to retry the connection, view the active mode, or unpair.

Android back navigation follows the WebView history before leaving the workspace.

## Bridge modes

**Local Wi-Fi** is the fastest path. The phone and computer must be on the same network.

**Tailscale VPN** works from anywhere when both devices are in the same tailnet.

**Cloud Tunnel** uses a Cloudflare Quick Tunnel over HTTPS and WSS. The URL is unlisted but not secret, so the bridge session still protects every request.

The QR payload contains `localUrl`, `tailscaleUrl`, `publicUrl`, an optional
`gistRawUrl`, and the bridge token.

The token is never added to a URL query string. The connect page receives it in the URL fragment, then exchanges it for an HttpOnly session cookie.

## Configuration

Copy `desktop-bridge/.env.example` to `.env` only when you need overrides.

Common settings:

- `PORT` - bridge port, default `3774`.
- `BACKEND_URL` - local DeepAI Code server, default `http://127.0.0.1:3773`.
- `CDP_URL` - desktop debug endpoint, default `http://127.0.0.1:9222`.
- `ENABLE_TUNNEL` - set `false` for LAN and Tailscale only.
- `SECRET_TOKEN` - generated automatically; set it only for a stable token.
- `LAN_HOST` or `TAILSCALE_URL` - optional address overrides.
- `GIST_ID` and `GIST_TOKEN` - optional private-Gist endpoint recovery.
- `GIST_FILENAME` - recovery document name, default `deepai-remote.json`.
- `GIST_RAW_URL` - optional raw URL override for an existing private Gist.

See the [bridge guide](desktop-bridge/README.md) for the complete reference.

## Run it 24/7

From the extracted bridge folder, run once:

```bat
install-autostart.bat
```

This creates a silent bridge startup shortcut and a desktop shortcut that opens DeepAI Code with the debug port.

Output goes to `logs/bridge.log`. The hidden launcher suppresses the QR so the
token is not written to the log. To pair, open
`http://127.0.0.1:3774/__bridge/pairing` on the same computer and scan it.

Remove both shortcuts with `uninstall-autostart.bat`.

For unattended use, keep the computer awake, keep DeepAI Code signed in, and prefer Tailscale for a stable private address.

Quick Tunnel URLs change when the tunnel restarts. The bridge refreshes its QR
and, when configured, its private Gist automatically. The app fetches that Gist
only after every saved route fails, then saves the new route.

## Security and privacy

- The bridge token is required to create a browser session; failed attempts are rate-limited.
- The browser receives an HttpOnly, SameSite bridge cookie derived with HMAC-SHA256 from the token.
- Backend session cookies are held by the bridge and are never sent to the phone.
- Plain HTTP is used only on LAN and Tailscale; public access goes through HTTPS and WSS.
- The pairing token is encrypted with a non-exportable Android Keystore key.
- The optional Gist contains only route URLs and never the bridge token;
  its raw URL is a secret capability stored locally.
- No analytics, advertising, crash reporting, or chat database on the phone.
- Camera frames are decoded on-device with ML Kit and are never uploaded.

Read the [public Privacy Policy](https://gist.github.com/qusaykhadour/0361cf29cc20126873fd1e52d90e775b). The source copy is in `PRIVACY_POLICY.md`.

## Build and release

Android artifacts are built only on GitHub Actions; the project never requires a local Gradle run.

Pushing a `v*` tag runs the release workflow and publishes `app-debug.apk`, `app-release.aab`, and `deepai-desktop-bridge.zip`.

Local bridge checks:

```bash
node --check desktop-bridge/server.js
node --check desktop-bridge/lib/backend-auth.js
node --check desktop-bridge/lib/proxy.js
node --check desktop-bridge/lib/gist.js
node --check desktop-bridge/lib/endpoints.js
node --check desktop-bridge/lib/tunnel.js
node --check desktop-bridge/lib/pages.js
node --check desktop-bridge/lib/net.js
node --check desktop-bridge/lib/log.js
```

## Repository layout

```text
.
├── android-app/               Kotlin + Jetpack Compose + WebView client
├── desktop-bridge/            Node.js reverse proxy, tunnel, Windows helpers
├── .github/workflows/         Android CI and tagged release workflow
├── PRIVACY_POLICY.md          Android privacy policy
└── RELEASE_NOTES.md           release notes
```

## Documentation

- [Desktop bridge guide](desktop-bridge/README.md)
- [Android guide](android-app/README.md)
- [Public privacy policy](https://gist.github.com/qusaykhadour/0361cf29cc20126873fd1e52d90e775b)
- [Release notes](RELEASE_NOTES.md)

## Contributing

Keep changes focused and document user-visible behavior.

Never commit `.env`, tokens, private pairing links, tunnel URLs, LAN addresses, signing keys, or keystore files.

## License

Released under the [MIT License](LICENSE).

---

This is an independent community project and is not affiliated with or endorsed by DeepAI.