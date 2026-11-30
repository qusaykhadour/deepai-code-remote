# DeepAI Code Remote 2.1.2

This release fixes the live black workspace panel on Android and presents the
WebView as regular Chrome instead of an embedded `wv` browser.

## Root cause

Live Chrome DevTools Protocol inspection on the phone showed:

- `window.innerHeight` was `705`, but every CSS viewport unit
  (`vh`, `dvh`, `svh`, and `lvh`) resolved to `0`.
- `html`, `body`, `#root`, and the `h-dvh` workspace shell therefore had
  zero height, while the web titlebar stayed visible over a black surface.
- The WebView user agent still contained `; wv` and `Version/4.0`.

## Android highlights

- A standard Android Chrome user agent replaces the WebView identity.
- A small page script sets an explicit pixel viewport height and keeps it in
  sync on resize, rotation, keyboard changes, and DOM updates.
- The repair targets `html`, `body`, `#root`, `h-dvh`, and `min-h-svh`
  containers, so the chat pane and composer receive a real height.
- Third-party cookies, renderer-crash recovery, collapsible top bar, endpoint
  fallback, and private-Gist recovery remain unchanged.

## Bridge highlights

- Legacy WebView user agents are normalized before proxying to the desktop.
- Contradictory `sec-ch-ua` client hints are removed when normalizing.
- The bridge still forwards exact backend `Origin` and `Host` headers, merges
  cookies, and proxies HTTP and WebSocket traffic in both directions.

## Assets

- `app-debug.apk` - installable debug build for Android 8.0 and newer.
- `app-release.aab` - Play Console bundle. CI signs it with the upload key
  when the signing secrets exist; otherwise it is a test artifact.
- `deepai-desktop-bridge.zip` - portable Windows bridge without local
  environment files, `.bridge-data`, or `node_modules`.

## Verification

- Live CDP test confirmed the zero-height viewport chain and the repaired
  705px workspace height on device `23090RA98C`.
- The workspace screenshot after the repair showed the chat history,
  composer, and sidebar controls instead of a black panel.
- WebSocket trace showed a `101` handshake and bidirectional RPC frames
  through the Cloudflare tunnel.
- Bridge modules pass `node --check`; Android unit tests and both app
  artifacts are built by GitHub Actions with no local Gradle run.

## Security

The QR payload contains the bridge token, so treat it like a password.

The token is exchanged for an HttpOnly bridge session and is never placed in
a URL query string.

Backend session cookies stay on the computer.

Public access uses HTTPS and WSS through Cloudflare Quick Tunnel.

The optional Gist contains only endpoint URLs. Its raw URL is a secret
capability; keep it out of screenshots, issues, and logs.

Re-pair every phone if the bridge token, GitHub token, or Gist raw URL is
exposed.

## Upgrade from 2.1.1

Replace the bridge folder with the new ZIP, keep your `.env` and
`.bridge-data/`, then restart `start.bat`.

Install the new APK over the old one. The pairing is retained.

## Privacy

The public policy is at
<https://gist.github.com/qusaykhadour/0361cf29cc20126873fd1e52d90e775b>.
The source copy is in `PRIVACY_POLICY.md`.

## Install

1. Download `app-debug.apk` and allow installation from your browser or file
   manager.
2. Download and extract `deepai-desktop-bridge.zip` on the Windows PC.
3. Keep DeepAI Code open, then run `start.bat`.
4. Scan the QR code from the Android app.