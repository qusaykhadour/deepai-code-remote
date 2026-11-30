# DeepAI Code Remote 2.1.2

This release fixes the live black workspace panel on Android and presents the WebView as regular Chrome instead of an embedded `wv` browser.

## Root cause

Live Chrome DevTools Protocol inspection on the phone showed:

- `window.innerHeight` was `705`, but every CSS viewport unit (`vh`, `dvh`, `svh`, and `lvh`) resolved to `0`.
- `html`, `body`, `#root`, and the `h-dvh` workspace shell therefore had zero height, while the web titlebar stayed visible over a black surface.
- The WebView user agent still contained `; wv` and `Version/4.0`.

## Android highlights

- A standard Android Chrome user agent replaces the WebView identity.
- A small page script sets an explicit pixel viewport height and keeps it in sync on resize, rotation, visual-viewport changes, and DOM updates.
- The repair targets `html`, `body`, `#root`, `h-dvh`, and `min-h-svh` containers, so the chat pane and composer receive a real height.
- Third-party cookies, renderer-crash recovery, collapsible top bar, endpoint fallback, and private-Gist recovery remain unchanged.

## Bridge highlights

- Legacy WebView user agents are normalized before proxying to the desktop.
- Contradictory `sec-ch-ua` client hints are removed when normalizing.
- The bridge still forwards exact backend `Origin` and `Host` headers, merges cookies, and proxies HTTP and WebSocket traffic in both directions.

## Assets

- `app-debug.apk` - installable debug build for Android 8.0 and newer.
- `app-release.aab` - Play Console bundle. CI signs it with the release key when the signing secrets exist; otherwise it is a debug-signed test artifact.
- `deepai-desktop-bridge.zip` - portable Windows bridge without local environment files, `.bridge-data`, or `node_modules`.
- `SHA256SUMS` - SHA-256 checksums for the three files above.

## Release integrity

The v2.1.2 AAB is signed with the project release key.

```text
CN=Qusay Khadour, OU=Development, O=Qusay Khadour, L=Damascus, ST=Damascus, C=SY
SHA-256 83:83:FD:F1:57:19:EA:F4:8B:E3:97:6B:5C:F7:2D:E1:DA:EB:CD:79:6B:36:6A:73:09:B5:E2:19:8E:64:74:A5
```

The debug APK uses a disposable CI debug key. Its certificate is not a stable update identity and is not suitable for production distribution.

See [Signing and verification](https://github.com/qusaykhadour/deepai-code-remote/blob/main/docs/SIGNING.md) for checksums, commands, and Play App Signing details.

## Verification

- Live CDP test confirmed the zero-height viewport chain and the repaired `705`px workspace height on a physical Android device.
- The workspace screenshot after the repair showed the chat history, composer, and sidebar controls instead of a black panel.
- WebSocket trace showed a `101` handshake and bidirectional RPC frames through the Cloudflare tunnel.
- Bridge modules pass `node --check`; Android unit tests and both app artifacts are built by GitHub Actions with no local Gradle run.
- The tag workflow generated the release assets. A matching `SHA256SUMS` asset is attached for verification; the workflow now generates it automatically.

## Security

The QR payload contains the bridge token, so treat it like a password.

The token is exchanged for an HttpOnly bridge session and is never placed in a URL query string.

Backend session cookies stay on the computer.

Public access uses HTTPS and WSS through Cloudflare Quick Tunnel.

The optional Gist contains only endpoint URLs. Its raw URL is a secret capability; keep it out of screenshots, issues, and logs.

Re-pair every phone if the bridge token, GitHub token, or Gist raw URL is exposed.

## Upgrade from 2.1.1

Replace the bridge folder with the new ZIP, keep your `.env` and `.bridge-data/`, then restart `start.bat`.

Install the new APK over the old one only when both builds use the same signing key. A debug APK from a different CI run can have a different key; Android then reports `INSTALL_FAILED_UPDATE_INCOMPATIBLE`. Uninstalling first clears the pairing and requires a new scan.

## Privacy

The public policy is at <https://gist.github.com/qusaykhadour/0361cf29cc20126873fd1e52d90e775b>. The source copy is in `PRIVACY_POLICY.md`.

## Install

1. Download `app-debug.apk` and allow installation from your browser or file manager.
2. Download and extract `deepai-desktop-bridge.zip` on the Windows PC.
3. Keep DeepAI Code open, then run `start.bat`.
4. Scan the QR code from the Android app.

## Documentation

- [Documentation index](https://github.com/qusaykhadour/deepai-code-remote/blob/main/docs/README.md)
- [Architecture](https://github.com/qusaykhadour/deepai-code-remote/blob/main/docs/ARCHITECTURE.md)
- [Signing and verification](https://github.com/qusaykhadour/deepai-code-remote/blob/main/docs/SIGNING.md)
- [Troubleshooting](https://github.com/qusaykhadour/deepai-code-remote/blob/main/docs/TROUBLESHOOTING.md)
- [Changelog](https://github.com/qusaykhadour/deepai-code-remote/blob/main/CHANGELOG.md)
