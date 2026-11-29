# Privacy Policy

DeepAI Code Remote is a self-hosted remote control for the DeepAI Code desktop
app. This policy describes the Android client in this repository and the
optional desktop bridge.

Last updated: 2026-01-01

## Summary

- No account, analytics, advertising, or crash-reporting SDK.
- No chat database is kept on the phone.
- The pairing token is encrypted with a key held by Android Keystore.
- Camera frames are processed on-device and are never uploaded.
- Data goes only to the bridge you pair with, and through the tunnel you choose.

## Data stored on the phone

The app stores:

- the bridge local, Tailscale, public, and optional Gist URLs;
- the pairing token, encrypted with AES-256-GCM using a non-exportable Android
  Keystore key.

The token ciphertext is kept in Preferences DataStore. Android backup is
disabled for the app, so these values are not copied into cloud backups. All
values are removed when you choose Change pairing.

## Data sent to the desktop bridge

When you use the app, it sends:

- the pairing token on every REST request and WebSocket connection;
- commands you type, chat selections, model and permission-mode changes;
- New chat requests and normalized screen-tap coordinates;
- status, chat, history, and screen requests.

The bridge runs on hardware you control. It reads the DeepAI Code desktop UI and
returns the requested content. The project does not operate a central server.

## Camera

The camera is used only to scan the pairing QR code. A rationale is shown before
the first permission request, and manual entry is always available. QR frames
are decoded on-device with Google ML Kit; frames and images are not uploaded or
stored by this app.

## Network connections

- On the local network and over Tailscale, the bridge normally uses HTTP. The
  token authenticates every request.
- Outside those networks, the app requires HTTPS/WSS through the Cloudflare
  Quick Tunnel.
- If you configure a private Gist fallback, the app reads it over HTTPS. The
  Gist contains only bridge URLs and version metadata. It never contains the
  pairing token.
- Cloudflare and your network operator may process connection metadata under
  their own policies. This project does not receive that data.

## What the app does not do

- It does not create an account or collect an email address.
- It does not sell, share, or use data for advertising.
- It does not read your contacts, location, files, or microphone.
- It does not keep a copy of your chat history after the app process stops.

## Children

The app is a developer tool and is not directed to children under 13.

## Changes

Material changes will be documented in the repository and in the app release
notes.

## Contact

Open an issue in the project repository:

https://github.com/qusaykhadour/deepai-code-remote/issues
