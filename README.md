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
3. Open `android-app` in Android Studio and run it on an Android 8.0+ device.
4. Scan the QR code from the bridge terminal with the app.
5. Control the active chat, approve actions, or stop the agent from the phone.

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

The Android app probes the bridge's LAN URL first with a two second timeout.
When the phone is away from that network, it falls back to the public Cloudflare
URL. REST requests use `Authorization: Bearer <token>`, and the live socket uses
`/ws?token=<token>`.

The status badge distinguishes:

- `Connected • Local Wi-Fi`
- `Connected • Cloud Tunnel`
- `Offline`

The app reconnects automatically and probes local Wi-Fi again first, so it
returns to the fast LAN path when possible.

## Status

Phase 2 is complete:

- the desktop bridge is implemented and documented;
- the Android client is implemented with QR pairing, hybrid connection, chat
  switching, live transcript, code blocks, approvals, stop, and command
  composer.

Both parts are ready to open and build locally. The Android app has not been
published to a store.

## Security

The pairing token is stored encrypted with Android Keystore AES-256-GCM and
excluded from Android backups. LAN traffic uses HTTP on the local network; use
the Cloudflare HTTPS URL when you are not on your own Wi-Fi. Anyone with the QR
code has the token, so re-pair if it leaks.

## License

MIT.
