# DeepAI Code Remote 2.1.0

This release replaces the old control API with a secure reverse proxy for the
full DeepAI Code workspace, and adds a native Android WebView client.

## Assets

- `app-debug.apk` - installable debug build for Android 8.0 and newer.
- `app-release.aab` - Play Console bundle. CI signs it with your upload key when
  the signing secrets exist; otherwise the fallback is debug-signed for testing.
- `deepai-desktop-bridge.zip` - portable Windows bridge without Android files,
  local environment files, or `node_modules`.

## Android highlights

- Full native WebView workspace with desktop layout and dark theme.
- HTTP and WebSocket traffic through the bridge.
- File uploads, downloads, and normal in-app navigation.
- Connection status bar with Local Wi-Fi, Tailscale VPN, and Cloud Tunnel.
- Parallel endpoint health checks and automatic reconnect after network or
  tunnel changes.
- Unified QR pairing and manual pairing-link entry.
- Pairing token encrypted with Android Keystore; bridge cookies cleared on
  unpair.
- Official DeepAI Code launcher icon and adaptive icon.
- `targetSdk 35`, camera rationale, in-app privacy policy, and no tracking SDK.

## Bridge highlights

- Authenticated reverse proxy for `http://127.0.0.1:3773`.
- HTTP and WebSocket upgrade support.
- One-time token exchange for an HttpOnly HMAC bridge cookie.
- Automatic backend session discovery through the local CDP port.
- Local, Tailscale, and Cloudflare Quick Tunnel addresses in one QR payload.
- Rate-limited failed token checks and no token in URL query strings.
- Hidden Windows autostart, rotating log output, and updated `start.bat`.

## Security

The QR payload contains the bridge token, so treat it like a password.

The token is exchanged for an HttpOnly bridge session and is never placed in
a URL query string.

Backend session cookies stay on the computer.

Public access uses HTTPS and WSS through Cloudflare Quick Tunnel.

Re-pair every phone if the bridge token changes or a device is lost.

## Upgrade from 2.0.0

Remove the old bridge folder and extract the new ZIP; old Gist settings and
the old control API are not used by this release.

Open DeepAI Code with the debug port, run `start.bat`, then scan the new QR
from the updated Android app.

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