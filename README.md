<div align="center">

<img src="android-app/app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="DeepAI Code Remote launcher icon">

<h1>DeepAI Code Remote</h1>

<p><strong>Your DeepAI Code workspace. On your phone. Through a bridge you control.</strong></p>

<p>A self-hosted Android client and authenticated HTTP/WebSocket bridge for the DeepAI Code desktop server.</p>

<p>
  <a href="https://github.com/qusaykhadour/deepai-code-remote/actions/workflows/android-release.yml"><img src="https://github.com/qusaykhadour/deepai-code-remote/actions/workflows/android-release.yml/badge.svg?branch=main" alt="Build status"></a>
  <a href="https://github.com/qusaykhadour/deepai-code-remote/releases/latest"><img src="https://img.shields.io/badge/release-v2.2.2-0ea5e9?style=flat-square" alt="Latest release: v2.2.2"></a>
  <a href="https://github.com/qusaykhadour/deepai-code-remote/blob/main/LICENSE"><img src="https://img.shields.io/badge/license-MIT-2ea44f?style=flat-square" alt="MIT License"></a>
</p>

<p>
  <a href="https://developer.android.com/"><img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0 or newer"></a>
  <a href="https://nodejs.org/"><img src="https://img.shields.io/badge/Node.js-18%2B-5FA04E?style=flat-square&logo=nodedotjs&logoColor=white" alt="Node.js 18 or newer"></a>
  <a href="SECURITY.md"><img src="https://img.shields.io/badge/security-policy-2ea44f?style=flat-square" alt="Security policy"></a>
  <a href="docs/SIGNING.md"><img src="https://img.shields.io/badge/AAB-signed%20release-0ea5e9?style=flat-square" alt="Signed release bundle"></a>
</p>

<p><a href="#quick-start">Quick start</a> &nbsp;·&nbsp; <a href="docs/ARCHITECTURE.md">Architecture</a> &nbsp;·&nbsp; <a href="docs/SIGNING.md">Signing</a> &nbsp;·&nbsp; <a href="SECURITY.md">Security</a> &nbsp;·&nbsp; <a href="https://github.com/qusaykhadour/deepai-code-remote/releases/latest">Releases</a></p>

</div>

---

> **Current release: v2.2.2.** Keeps the workspace repairs inside the chat surface, hides the phone chrome 2 seconds after connect and 3.5 seconds after a manual reveal, and turns the desktop bridge into a silent background service with a self-closing pairing window. Read the [release notes](RELEASE_NOTES.md).

## Why this exists

DeepAI Code is desktop software. A phone browser is a poor remote control for a workspace built around resizable panes, tool cards, terminals, uploads, and a persistent WebSocket.

DeepAI Code Remote keeps the real workspace and adds the missing mobile shell:

- **One private path** from the phone to the desktop, over LAN, Tailscale, or a Cloudflare Quick Tunnel.
- **No application relay or account**; the bridge forwards directly to the server on your computer, and Cloudflare only carries the optional tunnel.
- **The desktop session stays on the desktop**; the phone gets only a scoped bridge session.
- **A native Android shell** with QR pairing, route health checks, uploads, downloads, and unpair.

## How it works

![Architecture diagram](docs/assets/architecture.svg)

The bridge sits in front of `http://127.0.0.1:3773` and authenticates every proxied HTTP request and WebSocket upgrade.

The phone probes each saved route and opens the first healthy one. A failed route is skipped instead of blocking the workspace.

The WebView opens `/__bridge/connect#<token>`. The token stays in the URL fragment, is read only by the bridge connect page to exchange it for an HttpOnly cookie, and is never handed to the proxied workspace page.

Read the [architecture guide](docs/ARCHITECTURE.md) for the full pairing, routing, trust-boundary, and WebView compatibility flow.

## What you get

**Android app**

- Full desktop workspace in a hardened WebView, with WebSocket streaming and third-party cookies.
- Standard Android Chrome user agent instead of the WebView `wv` identity.
- Pixel-height viewport fallback for WebView builds that report `vh`, `dvh`, and `svh` as zero.
- Auto-hiding top bar and status card after `Connected` (`2 s` on connect, `3.5 s` after a manual reveal), with an always-available floating restore chip and an immediate `^` hide action.
- Workspace-scoped repair for safe tab titles, readable conversation direction, and a portrait/landscape composer that keeps the active model name visible. Portals, dialogs, popovers, and the sidebar are left to the desktop shell.
- Renderer-crash recovery and protection against false `Connected` states.
- Local Wi-Fi, Tailscale, and Cloud Tunnel routes with health checks and automatic reconnect.
- QR pairing, manual pairing-link fallback, encrypted token storage, and complete unpair.
- No analytics, advertising, crash-reporting SDK, or separate chat database.

**Desktop bridge**

- Authenticated HTTP and WebSocket reverse proxy for the real DeepAI Code server.
- One-time browser pairing, HttpOnly HMAC session, and rate-limited token checks.
- Exact backend `Origin` and `Host` headers with cookie merging.
- Optional Cloudflare Quick Tunnel, Tailscale detection, and private-Gist route recovery.
- Stable Tailscale endpoint persistence and sanitized logs.
- Version 2.2.2 keeps the same authenticated proxy and tunnel behavior; the release focuses on the phone shell timing and on silent, self-repairing bridge startup.
- Portable Windows launcher, scheduled silent autostart, and a one-command re-pair window that closes itself once the phone connects.

## Quick start

### 1. Download

Open the [latest release](https://github.com/qusaykhadour/deepai-code-remote/releases/latest):

- `app-debug.apk` installs directly on Android 8.0 or newer.
- `app-release.aab` is a Google Play bundle, not a sideloadable APK.
- `deepai-desktop-bridge.zip` is the portable Windows bridge.
- `SHA256SUMS` verifies the three release assets.

### 2. Start the bridge

1. Install [Node.js 18 or newer](https://nodejs.org/).
2. Extract the bridge ZIP to a permanent folder.
3. Keep DeepAI Code open and signed in.
4. Double-click `start.bat`.
5. Allow Node.js on private networks if Windows Firewall asks.

The launcher stops only the previous bridge process that owns port `3774`, starts the bridge hidden, opens one temporary window with the pairing QR and the pairing page link, and closes that window by itself once the phone connects.

On macOS or Linux, run `npm install` and then `node server.js` in `desktop-bridge`.

### 3. Pair the phone

1. Install `app-debug.apk`.
2. Open the app and scan the QR code.
3. Or paste the complete pairing payload into the manual field.
4. Grant camera access only for scanning; manual entry always works.
5. Wait for the workspace to load; the status bar shows the active mode.

### 4. Use the workspace

The app mirrors the DeepAI Code web workspace: projects, chats, diffs, terminals, uploads, and settings.

Use the top bar to retry the connection, view the active mode, or unpair. Android back navigation follows the WebView history before leaving the workspace.

## Routes and recovery

**Local Wi-Fi** is the fastest path. The phone and computer must be on the same network.

**Tailscale VPN** works from anywhere when both devices are in the same tailnet.

**Cloud Tunnel** uses a Cloudflare Quick Tunnel over HTTPS and WSS. The URL is unlisted but not secret; the bridge session still protects every request.

The QR payload contains `localUrl`, `tailscaleUrl`, `publicUrl`, an optional `gistRawUrl`, and the bridge token. The token is never added to a URL query string.

If every saved route fails and `gistRawUrl` is present, the app fetches the private recovery document, validates the GitHub host, merges the fresh routes, and retries. The Gist contains routes only, never the bridge token.

## Configuration

Copy `desktop-bridge/.env.example` to `.env` only when you need overrides.

- `PORT` - bridge port, default `3774`.
- `BACKEND_URL` - local DeepAI Code server, default `http://127.0.0.1:3773`.
- `CDP_URL` - desktop debug endpoint, default `http://127.0.0.1:9222`.
- `ENABLE_TUNNEL` - set `false` for LAN and Tailscale only.
- `SECRET_TOKEN` - generated automatically; set it only for a stable token.
- `LAN_HOST` or `TAILSCALE_URL` - optional address overrides.
- `GIST_ID` and `GIST_TOKEN` - optional private-Gist route recovery.
- `GIST_FILENAME` - recovery document name, default `deepai-remote.json`.

See the [bridge guide](desktop-bridge/README.md) for the complete reference.

## Run it 24/7

From the extracted bridge folder, run once:

```bat
install-autostart.bat
```

This registers the per-user Scheduled Task `DeepAI Code Remote Bridge`, which starts the bridge at Windows sign-in through `wscript.exe` with no console window and one instance only, plus a desktop shortcut that opens DeepAI Code with the debug port. The old Startup shortcut is removed during the migration.

Output goes to `logs/bridge.log`. The hidden launcher suppresses the QR so the token is not written to the log. To pair a phone while it runs, run `start.bat` once: it restarts the bridge, shows the QR in a temporary window, and closes that window as soon as the phone connects.

Remove the task and both shortcuts with `uninstall-autostart.bat`.

## Release integrity

Every tagged release publishes the APK, AAB, bridge ZIP, and `SHA256SUMS`.

The v2.2.2 AAB is signed with the project release key:

```text
CN=Qusay Khadour, OU=Development, O=Qusay Khadour, L=Damascus, ST=Damascus, C=SY
SHA-256 83:83:FD:F1:57:19:EA:F4:8B:E3:97:6B:5C:F7:2D:E1:DA:EB:CD:79:6B:36:6A:73:09:B5:E2:19:8E:64:74:A5
```

The debug APK uses a disposable CI debug key and is not a stable production update channel. Read [Signing and verification](docs/SIGNING.md) for the full certificate, checksums, Play App Signing notes, and verification commands.

## Security and privacy

- The bridge token is required to create a browser session; failed attempts are rate-limited.
- The browser receives an HttpOnly, SameSite bridge cookie derived with HMAC-SHA256 from the token.
- Backend session cookies are held by the bridge and are never sent to the phone.
- Plain HTTP is used only on LAN and Tailscale; public access goes through HTTPS and WSS.
- The pairing token is encrypted with a non-exportable Android Keystore key.
- The optional Gist contains only route URLs; its raw URL is a secret capability.
- No analytics, advertising, crash reporting, or chat database on the phone.
- Camera frames are decoded on-device with ML Kit and are never uploaded.

Read the [security policy](SECURITY.md) and the [public Privacy Policy](https://gist.github.com/qusaykhadour/0361cf29cc20126873fd1e52d90e775b). The source privacy copy is in `PRIVACY_POLICY.md`.

This project does not claim an external audit or a security certification. The signing certificate is an identity, not a certification.

## Compatibility

- Android 8.0 (API 26) or newer; `targetSdk 35`, `compileSdk 36`.
- Node.js 18 or newer.
- Windows 10 or 11 for the included helper scripts; macOS and Linux can run the bridge manually.
- DeepAI Code desktop, signed in, with the bridge able to reach `127.0.0.1:3773`.

## Documentation

- [Documentation index](docs/README.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Signing and verification](docs/SIGNING.md)
- [Testing](docs/TESTING.md)
- [Release process](docs/RELEASE_PROCESS.md)
- [Troubleshooting](docs/TROUBLESHOOTING.md)
- [Bridge guide](desktop-bridge/README.md)
- [Android guide](android-app/README.md)
- [Security policy](SECURITY.md)
- [Changelog](CHANGELOG.md)
- [Release notes](RELEASE_NOTES.md)
- [Privacy policy](PRIVACY_POLICY.md)

## Repository layout

```text
.
├── android-app/               Kotlin + Jetpack Compose + WebView client
├── desktop-bridge/            Node.js reverse proxy, tunnel, Windows helpers
├── docs/                      architecture, signing, testing, release, recovery
├── .github/workflows/         Android CI and tagged release workflow
├── PRIVACY_POLICY.md          Android privacy policy
├── SECURITY.md                vulnerability reporting and security posture
├── CHANGELOG.md               release history
└── RELEASE_NOTES.md           current release notes
```

## Build and release

Android artifacts are built only on GitHub Actions; the project never requires a local Gradle run.

Pushing a `v*` tag runs the [release workflow](.github/workflows/android-release.yml), runs the unit tests, builds `app-debug.apk` and `app-release.aab`, creates `deepai-desktop-bridge.zip`, generates `SHA256SUMS`, and publishes the GitHub Release.

Local bridge checks are listed in [Testing](docs/TESTING.md).

## Contributing

Keep changes focused and document user-visible behavior. Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request.

Never commit `.env`, tokens, pairing links, private Gist URLs, tunnel URLs, LAN addresses, signing keys, or keystore files.

## Developer & Contact

**Qusay Khadour** — developer and maintainer.

- GitHub profile: <https://github.com/qusaykhadour>
- Repository: <https://github.com/qusaykhadour/deepai-code-remote>
- Facebook: <https://www.facebook.com/QUSAY.KHADOUR>

## License

Released under the [MIT License](LICENSE).

---

This is an independent community project and is not affiliated with or endorsed by DeepAI.
