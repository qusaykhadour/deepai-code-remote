# DeepAI Code Remote — Android app

Native Kotlin client for the self-hosted DeepAI Code desktop bridge.

The app scans one pairing QR code and opens the real DeepAI Code workspace in
a hardened WebView. It is not a reimplementation of the desktop chat UI.

## What it does

- Pairs from one JSON QR code or a pasted pairing link.
- Probes the local, Tailscale, and Cloud Tunnel routes and opens the first
  healthy bridge.
- Renders the complete desktop workspace with JavaScript, cookies, uploads,
  downloads, and WebSockets enabled.
- Presents a standard Android Chrome user agent and repairs zero-height
  WebView viewports with an explicit pixel-height fallback.
- Enables third-party cookies for the proxied workspace and recreates the
  WebView after a renderer crash.
- Shows the active route and connection state in a compact status bar that hides 2 seconds after `Connected`, re-hides 2 seconds after a manual reveal, and returns on disconnect.
- Repairs compact workspace popovers, details, tab titles, bidirectional text, sidebar scrolling, and the composer at phone widths and short landscape heights.
- Shows a Developer & Contact card on the pairing screen.
- Reconnects automatically after a dropped page or a network change.
- Remembers the pairing across restarts; the token is encrypted with Android
  Keystore.
- Clears bridge cookies, cache, and pairing data on unpair.

## Requirements

- Android 8.0 (API 26) or newer.
- The `desktop-bridge` from this repository running on the computer with
  DeepAI Code.
- Android Studio with Android SDK Platform 36 and Build-Tools 36.0.0 for IDE
  work.

`targetSdk` is 35. The app requests only internet, network state, and optional
camera access.

## Pairing

Start the bridge on the desktop:

```text
desktop-bridge\start.bat
```

Keep the bridge running, then scan the QR code from the Android app. The pairing window closes itself once the phone connects.

The QR payload contains:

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

You can also paste the complete JSON or a supported deep link. The app rejects
public HTTP addresses; public routes must use HTTPS.

After a successful scan the app saves the pairing and opens the workspace
immediately. Manual entry opens it with the **Open workspace** button.

## Route selection

Each saved route is checked through `GET /__bridge/health` in parallel:

- **Local Wi-Fi** first, normally `http://<private-ip>:3774`.
- **Tailscale VPN** second, normally `http://100.x.y.z:3774`.
- **Cloud Tunnel** last, normally `https://<name>.trycloudflare.com`.

The first healthy route is loaded. A failed page marks that route as avoided
and retries the remaining routes.

When every saved route fails and the QR contains `gistRawUrl`, the app fetches
the private recovery document once, accepts only `https://gist.githubusercontent.com`
URLs, merges the fresh routes, and saves them encrypted. The Gist document
never contains the bridge token.

## How the workspace is loaded

The WebView first opens:

```text
<route>/__bridge/connect#<token>
```

The token stays in the URL fragment and is not sent in the initial request.

Bridge JavaScript posts it to `/__bridge/session`. The bridge sets an HttpOnly
`deepai_bridge` cookie and redirects to `/`, where the proxied DeepAI Code
application loads.

HTTP and WebSocket requests then use that cookie. The bridge keeps the desktop
backend session; the phone never receives it.

## Security choices

- Pairing token encrypted with AES-256-GCM and a non-exportable Keystore key.
- Android backup disabled for the pairing DataStore.
- Cleartext allowed only for private LAN, localhost, and Tailscale addresses.
- TLS certificate errors are never bypassed.
- Mixed content is blocked.
- Third-party cookies are accepted only inside the locked-down workspace WebView.
- The private-Gist recovery fetch sends no bridge token and uses strict timeouts.
- External links are limited to `mailto`, `tel`, and `sms`; other schemes are
  ignored.
- WebView debugging is disabled in the app build.
- The WebView uses a standard Chrome user agent and a narrow viewport repair
  script; the script does not read tokens or rewrite application messages.
- Uploads use the system document picker. Downloads use Android
  `DownloadManager`; Android 10 and newer save to public Downloads, older
  releases use app-specific storage, without broad storage permission.

## Privacy

The app has no account, analytics, ads, or crash-reporting SDK.

Chat content and files travel only to the bridge you paired with.

Camera frames are decoded on-device for QR scanning and are never uploaded.

See the repository [privacy policy](../PRIVACY_POLICY.md) and the
[security policy](../SECURITY.md).

## Build through GitHub Actions

This project does not build Gradle locally. Every Android build runs on GitHub
Actions.

The workflow is `.github/workflows/android-release.yml`. It runs on pushes to
`main`, on version tags, and manually.

For a release, push a tag such as `v2.2.2`; the workflow runs unit tests, builds
`app-debug.apk` and `app-release.aab`, creates
`deepai-desktop-bridge.zip`, generates `SHA256SUMS`, and attaches those assets
to the GitHub Release.

Without tag signing secrets the AAB falls back to debug signing so CI can
still produce a test artifact. It is not suitable for Play upload. For Play
publishing, add:

- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

Never commit a keystore or its passwords. Debug APKs from different CI runs
can use different disposable keys, so a debug APK may not update an existing
installation; see [Signing and verification](../docs/SIGNING.md).

## Source map

- `data/PairingPayload.kt` — QR JSON, deep-link, and URL parsing.
- `data/PairingStore.kt` — encrypted DataStore persistence.
- `data/BridgeEndpoint.kt` — ordered local, Tailscale, and cloud routes.
- `data/NetworkPolicy.kt` — private-address and HTTPS rules.
- `network/EndpointProbe.kt` — parallel health checks.
- `network/EndpointRecovery.kt` — validated private-Gist route recovery.
- `ui/pairing/` — QR scanner, manual entry, permissions, and privacy dialog.
- `ui/workspace/WebWorkspaceScreen.kt` — WebView, upload/download, status,
  reconnect, and unpair.
- `ui/workspace/WebViewCompatibility.kt` — Chrome user-agent normalization and
  the viewport repair script.
- `ui/AppViewModel.kt` and `ui/AppRoot.kt` — pairing state and routing.

## Troubleshooting

**The workspace is black or empty.**

Update the app and bridge to 2.2.2 or newer. Older WebView builds can collapse
when CSS viewport units resolve to zero. If the problem remains, include the
app version, Android version, device model, bridge version, and active route
in a bug report; never include the pairing QR code or token.

**The scanner says the code is not a pairing code.**

Scan the QR printed by `desktop-bridge`, not the desktop app pairing page.

**The app says the desktop is unreachable.**

Confirm the bridge is running, the phone is on the same Wi-Fi or Tailscale, and
Windows Firewall allows Node.js on private networks.

**The workspace opens but the bridge asks for authentication.**

DeepAI Code is not signed in, or the bridge cannot read the desktop session.
Restart DeepAI Code with the debug port and restart `start.bat`.

**The cloud route stopped working.**

Quick Tunnel URLs change on restart. Scan the new QR code, or configure a
private Gist on the bridge so the app can recover the new route automatically.

**A file will not download.**

Some in-page `blob:` downloads are not handled by DownloadManager. Use the
desktop app for that file or download it from a normal HTTPS link.
