# DeepAI Code Remote 2.1.1

This release tightens the zero-config pairing flow and repairs the remaining
reasons the Android workspace could open black or ask for authentication.

## Assets

- `app-debug.apk` - installable debug build for Android 8.0 and newer.
- `app-release.aab` - Play Console bundle. CI signs it with your upload key when
  the signing secrets exist; otherwise the fallback is debug-signed for testing.
- `deepai-desktop-bridge.zip` - portable Windows bridge without Android files,
  local environment files, or `node_modules`.

## Android highlights

- Third-party cookies are enabled for the proxied workspace so the bridge
  session survives the desktop login flow.
- A page error can no longer be overwritten by a late `onPageFinished` and
  falsely show `Connected`.
- A crashed WebView renderer is destroyed and recreated instead of leaving a
  black surface.
- The top bar collapses to give the workspace more height, with a floating
  button to restore it.
- When every saved route fails, the app can fetch a private-Gist recovery
  document, validate its GitHub host, and save the fresh local, Tailscale, or
  public route.
- The QR parser keeps `gistRawUrl` but never exposes it to page JavaScript.

## Bridge highlights

- The bridge asks the desktop to enable Network access and switches the
  exposure mode to `network-accessible` automatically through local CDP.
- Backend sessions are revalidated every four minutes and recreated from CDP
  when they expire.
- HTTP and WebSocket requests now carry the exact backend `Origin` and `Host`
  headers expected by the integrated server; cookies are merged both ways.
- The last Tailscale address is persisted by bridge port in
  `.bridge-data/endpoints.json`, so a temporary detection failure no longer
  removes the stable route from the QR.
- Optional private-Gist recovery publishes fresh routes when the Cloudflare
  tunnel changes. The document contains no bridge token and logs never print
  the GitHub token or the raw Gist URL.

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

## Upgrade from 2.1.0

Replace the bridge folder with the new ZIP, keep your `.env` and
`.bridge-data/`, then restart `start.bat`.

Install the new APK over the old one. The pairing is retained.

To enable route recovery, add `GIST_TOKEN` to `.env`. Leave `GIST_ID` empty
to create a private Gist automatically, or point it at an existing private
Gist. The next QR includes `gistRawUrl`.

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

## Verification

- Bridge modules pass `node --check`.
- Proxy integration test confirms exact `Host`, exact `Origin`, merged
  cookies, and a bidirectional WebSocket echo.
- Android unit tests and both artifacts are built by GitHub Actions; no local
  Gradle run is used.