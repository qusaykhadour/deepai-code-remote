# DeepAI Code Remote Control

An open-source remote control for the DeepAI Code desktop app.

The repository contains two independent parts:

- **`desktop-bridge`** — a Node.js server that attaches to the desktop app over
  CDP, exposes an authenticated REST and WebSocket API, creates a Cloudflare
  Quick Tunnel, and prints a pairing QR code.
- **`android-app`** — a native Kotlin and Jetpack Compose client that pairs by
  QR, connects over local Wi-Fi or the Cloudflare tunnel, follows the live
  transcript, and controls the agent from a phone.

## Quick start

1. Install Node.js 18 or newer on the computer that runs DeepAI Code.
2. Open `desktop-bridge` and double-click `start.bat`.
3. Install the v2.0.0 APK from the GitHub Release, or build the app with
   Android Studio / GitHub Actions.
4. Scan the QR code from the bridge terminal with the app.
5. Read the full chat, watch tool and terminal cards, change the model or
   permission mode, start a new chat, or open the live desktop screen.

## Repository layout

```text
desktop-bridge/   Node.js bridge, REST + WebSocket API, QR pairing
android-app/      Kotlin + Jetpack Compose Android client
```

## Documentation

- Bridge API, WebSocket protocol, configuration, and security model:
  [`desktop-bridge/README.md`](desktop-bridge/README.md)
- Android setup, build commands, architecture, and troubleshooting:
  [`android-app/README.md`](android-app/README.md)

## How the connection works

The Android app probes the bridge in this order:

- local Wi-Fi URL with a two second timeout;
- Tailscale URL with a three second timeout;
- public Cloudflare URL with a ten second timeout.

REST requests and the live socket both use
`Authorization: Bearer <token>`. A private Gist can hold the latest local,
Tailscale, and public URLs, so the phone can recover after a tunnel restart
without scanning a new QR code. The Gist never contains the token.

The status badge distinguishes:

- `Connected • Local Wi-Fi`
- `Connected • Tailscale`
- `Connected • Cloud Tunnel`
- `Offline`

The app reconnects automatically on Wi-Fi, VPN, and network changes, then
probes local Wi-Fi again first.

## Status

Version 2.0.0 adds:

- full open-chat history, not just the visible window;
- live tool, file-edit, and terminal cards;
- active model, context usage, and permission-mode controls;
- New chat and live screen with normalized tap-to-click;
- Tailscale detection and private-Gist URL fallback;
- silent Windows autostart and a desktop shortcut with the debug port;
- targetSdk 35 and a release workflow that attaches exactly three assets:
  `app-debug.apk`, `app-release.aab`, and `deepai-desktop-bridge.zip`.

The Android app has not been published to a store. The AAB is signed with the
repository's release keystore when CI secrets are configured, and with the
debug key as a build-only fallback otherwise.

## Security

The pairing token is stored encrypted with Android Keystore AES-256-GCM and
excluded from Android backups. HTTP is accepted only for localhost, RFC1918,
link-local, and Tailscale/CGNAT addresses; public hosts must use HTTPS and WSS.
The Android network security config cannot express IP ranges, so the app
enforces this policy in code before every REST and WebSocket call.

Anyone with the QR code has the token, so re-pair if it leaks. A Gist used as a
URL fallback must stay private and must never contain the token.

## License

MIT.
