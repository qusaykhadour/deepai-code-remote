<div align="center">

<h1>DeepAI Code Remote</h1>

<p><strong>Your desktop coding agent, in your pocket.</strong></p>

<p>A self-hosted Android remote for the DeepAI Code desktop app. Read the full chat, watch tool calls live, and control the agent securely from your phone.</p>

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
<a href="https://playwright.dev/"><img src="https://img.shields.io/badge/Playwright-2EAD33?style=flat-square&logo=playwright&logoColor=white" alt="Playwright"></a>

</div>

---

## ✨ Overview

DeepAI Code Remote connects a native Android client to a small, self-hosted bridge running next to the DeepAI Code desktop app. The bridge reads the desktop UI over the Chrome DevTools Protocol, exposes an authenticated REST and WebSocket API, and gives the phone a fast, live view of the current session.

There is no central account, no subscription, and no project-operated relay. The bridge runs on hardware you control, and the same pairing QR code can carry local Wi-Fi, Tailscale, and public tunnel addresses.

The repository contains two independent parts:

- **Android client** — Kotlin, Jetpack Compose, and Material 3. Pairs by QR, keeps the token encrypted, and reconnects automatically.
- **Desktop bridge** — Node.js, Express, WebSocket, Playwright/CDP, and an optional Cloudflare Quick Tunnel. Prints the pairing QR and serves the API.

## 🚀 Features in v2.0.0

### 📱 Android experience

- **Full chat history** — loads the complete open-chat transcript, not only the visible window, with smooth scrolling from top to bottom.
- **Live operations** — collapsible tool, file-edit, and terminal cards update while the agent works.
- **Model and context awareness** — the active model, context usage, and permission mode stay visible in the top bar and bottom controls.
- **Agent controls** — change model or permission mode, start a new chat after confirmation, refresh state, and stop an active run.
- **Live desktop screen** — near-live screen streaming with normalized tap-to-click, so taps stay accurate at any phone size.
- **Resilient connection** — probes local Wi-Fi, then Tailscale, then the public tunnel, and reconnects after network or VPN changes.
- **Privacy-first pairing** — QR scan with an in-app camera rationale, manual fallback, encrypted token storage, and no chat database.

### 🖥️ Desktop bridge

- **One-command launch** — `start.bat` finds DeepAI Code, enables the debug port, installs dependencies, and starts the bridge.
- **Secure API** — bearer-token authentication on every route and WebSocket upgrade, constant-time comparison, and rate limiting.
- **Flexible reachability** — local Wi-Fi, auto-detected Tailscale address, and a Cloudflare Quick Tunnel for access outside the LAN.
- **Private Gist fallback** — optionally publishes only the latest bridge URLs, never the token, so the phone can recover after a tunnel restart.
- **Runs unattended** — silent Windows sign-in autostart, hidden console, a persistent log, and a desktop shortcut that opens the app with the debug port.

### 📦 Release artifacts

Each tagged release publishes exactly three assets:

- `app-debug.apk` — installable debug-signed Android build.
- `app-release.aab` — Play Console upload bundle.
- `deepai-desktop-bridge.zip` — portable bridge, scripts, documentation, and autostart helpers.

> **Signing note:** the AAB is signed with the release keystore when the CI signing secrets are configured. Otherwise it uses the debug key as a build-only fallback. Re-sign with your Play upload key before publishing.

## 🏗️ Architecture

```mermaid
flowchart LR
    subgraph Phone["📱 Android app"]
        direction TB
        UI["Kotlin + Jetpack Compose"]
        Policy["Network policy<br/>private HTTP, public HTTPS"]
    end

    subgraph PC["🖥️ Your computer"]
        direction TB
        Bridge["Node.js bridge<br/>Express + WebSocket"]
        App["DeepAI Code desktop"]
        Tunnel["Cloudflare Quick Tunnel"]
        Gist["Private GitHub Gist<br/>optional URL fallback"]
    end

    UI --> Policy
    Policy -->|"LAN / Tailscale (HTTP + token)"| Bridge
    Policy -->|"HTTPS / WSS (token)"| Tunnel
    Tunnel --> Bridge
    Bridge <-->|"CDP on 127.0.0.1:9222"| App
    Bridge -.->|"QR pairing"| UI
    Bridge -.->|"publish URLs, never the token"| Gist
    Gist -.->|"recover URLs after reconnect"| UI
```

**How the app chooses a route**

1. Local Wi-Fi URL, with a two-second timeout.
2. Tailscale URL, with a three-second timeout.
3. Public Cloudflare URL, with a ten-second timeout.

REST requests and the live WebSocket use `Authorization: Bearer <token>`. The connection badge shows which route is active. If the network changes, the app reconnects and starts again from the local route.

## ⚡ Quick Start

### 1. Download the release

Open the [latest release](https://github.com/qusaykhadour/deepai-code-remote/releases/latest) and download:

| Asset | Purpose |
| --- | --- |
| [`app-debug.apk`](https://github.com/qusaykhadour/deepai-code-remote/releases/latest/download/app-debug.apk) | Install directly on an Android phone. |
| [`deepai-desktop-bridge.zip`](https://github.com/qusaykhadour/deepai-code-remote/releases/latest/download/deepai-desktop-bridge.zip) | Extract on the computer running DeepAI Code. |

The `app-release.aab` asset is for uploading to Google Play, not for direct installation.

### 2. Start the bridge

On Windows 10 or 11:

1. Install [Node.js 18 or newer](https://nodejs.org/).
2. Extract `deepai-desktop-bridge.zip` to a permanent folder.
3. Double-click `start.bat`.
4. Allow Node.js through Windows Firewall on **private networks** if prompted.
5. If DeepAI Code is already open without the debug port, save your work and choose `Y` when asked to restart it.

The bridge installs npm dependencies on first launch, starts DeepAI Code with the debug port when needed, and prints a pairing QR code. On macOS or Linux, run `npm install` and then `node server.js` inside the extracted folder.

### 3. Pair the phone

1. Install `app-debug.apk` and allow installs from your browser or file manager when Android asks.
2. Open the app and scan the QR code from the bridge terminal.
3. Grant camera access only if you want QR scanning; manual payload entry is always available.
4. Put the phone on the same Wi-Fi as the computer, or connect both devices through Tailscale.

The first connection can take a few seconds while the public tunnel or Tailscale route becomes available. Later launches normally connect over local Wi-Fi immediately.

### 4. Use the session

- Read the full transcript and scroll through older messages.
- Expand tool, file, and terminal cards to inspect live work.
- Change the model or permission mode from the bottom bar.
- Confirm before starting a new chat.
- Open **Live screen** for a near-live desktop view and tap to click.

## ♾️ Run It 24/7

The bridge is designed to stay out of the way on an always-on Windows machine.

### Windows sign-in autostart

From the extracted bridge folder, run once:

```bat
install-autostart.bat
```

This creates:

- a Startup shortcut that launches `run-bridge-hidden.vbs` at sign-in, without a console window;
- a desktop shortcut named **DeepAI Code Remote** that opens DeepAI Code with the debug port enabled.

Bridge output is written to `logs/bridge.log`. No administrator rights are required.

To remove both shortcuts:

```bat
uninstall-autostart.bat
```

### For genuinely unattended operation

- Disable sleep and hibernation on the host, or keep the machine awake with its power plan.
- Enable automatic Windows sign-in if the bridge must start after a reboot without a person present.
- Keep DeepAI Code signed in.
- Prefer Tailscale for a stable private address; Quick Tunnel URLs can change when the tunnel restarts.
- Use the private Gist fallback if you want the phone to recover the new tunnel URL automatically.
- Keep the bridge and Node.js updated, and review `logs/bridge.log` after upgrades.

> The autostart scripts start the bridge at **Windows sign-in**, not as a Windows service. A locked screen is fine; a signed-out session is not.

## 🔒 Security & Privacy

### Security model

- A 256-bit random token is required for every HTTP route and every WebSocket upgrade.
- Token comparisons use constant-time comparison; repeated failed authentication is rate-limited.
- REST mutations are limited per IP, and WebSocket commands are limited per connection.
- Public access goes through HTTPS/WSS. Plain HTTP is accepted only for localhost, RFC1918, link-local, and Tailscale/CGNAT addresses.
- The bridge never exposes a shell or arbitrary file API. It can send prompts that the desktop agent may act on with your user permissions, so treat the token like a password for the desktop session.
- The pairing token is printed only in the intentional pairing block. It is stored in `.env`, which is git-ignored.
- Rotate the token if a device is lost: set `TOKEN_ROTATE=1` once, or remove `SECRET_TOKEN` from `.env` and restart.
- Do not expose port `8080` directly to the internet. Use the Quick Tunnel or a VPN.

### Privacy by design

- No account, analytics, advertising, or crash-reporting SDK.
- No chat database is kept on the phone after the app process stops.
- The pairing token is encrypted with AES-256-GCM using a non-exportable Android Keystore key, and Android backup is disabled.
- Camera frames are used only for QR pairing and are decoded on-device with ML Kit; frames are never uploaded.
- The optional Gist fallback contains bridge URLs and version metadata only. It never contains the token and should remain private.
- The project operates no central server. Data goes only to the bridge you pair with and through the tunnel or VPN you choose.

Read the full [Privacy Policy](PRIVACY_POLICY.md) and the [Android network notes](android-app/README-android-network.md).

## 🧰 Tech Stack

| Layer | Technology |
| --- | --- |
| Android | Kotlin, Jetpack Compose, Material 3, OkHttp, kotlinx.serialization |
| Camera and QR | CameraX, Google ML Kit barcode scanning |
| Desktop bridge | Node.js 18+, Express 5, `ws`, Playwright/CDP |
| Remote access | Cloudflare Quick Tunnel, Tailscale, private GitHub Gist fallback |
| Android baseline | `minSdk 26`, `targetSdk 35`, `compileSdk 36`, JVM 17 |
| CI | GitHub Actions, JDK 17, Gradle release build on Ubuntu |

## 🗂️ Repository Layout

```text
.
├── android-app/               Kotlin + Jetpack Compose client
│   ├── app/src/main/          UI, networking, pairing, storage
│   └── app/src/test/          unit tests
├── desktop-bridge/            Node.js bridge and Windows helpers
│   ├── server.js              REST, WebSocket, CDP, tunnel, Gist
│   ├── start.bat              one-command Windows launcher
│   └── install-autostart.*    silent sign-in autostart
├── .github/workflows/         Android and release automation
├── PRIVACY_POLICY.md          Android privacy policy
└── RELEASE_NOTES.md           release asset notes
```

## 📚 Documentation

- [Desktop bridge guide](desktop-bridge/README.md) — configuration, API, WebSocket protocol, security model, and troubleshooting.
- [Android app guide](android-app/README.md) — setup, architecture, build commands, and troubleshooting.
- [Android network policy](android-app/README-android-network.md) — why private HTTP is handled in app code.
- [Release notes](RELEASE_NOTES.md) — what ships in each release.

## 🤝 Contributing

Issues and pull requests are welcome. Keep changes focused, document user-visible behavior, and never commit tokens, `.env` files, private IP addresses, Gist URLs, or signing material.

For bridge changes, run:

```bash
node --check desktop-bridge/server.js
```

Release Android builds are produced by GitHub Actions so the artifacts stay reproducible. See the [release workflow](.github/workflows/android-release.yml).

## 📄 License

Released under the [MIT License](LICENSE).

---

This is an independent community project and is not affiliated with or endorsed by DeepAI.
