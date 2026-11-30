# Architecture

![DeepAI Code Remote architecture](assets/architecture.svg)

DeepAI Code Remote has three moving parts: the Android client, the desktop bridge, and the DeepAI Code server that is already running on the computer.

The bridge is not a second backend and does not copy the workspace. It authenticates the phone, then forwards HTTP and WebSocket traffic to `http://127.0.0.1:3773`.

## Components

**Android client**

- Kotlin and Jetpack Compose shell.
- A hardened WebView that loads the real desktop workspace.
- QR and manual pairing, health checks, endpoint recovery, and unpair.
- Pairing token encrypted with AES-256-GCM under a non-exportable Android Keystore key.

**Desktop bridge**

- Node.js 18+ process, normally on port `3774`.
- Authenticated HTTP reverse proxy and WebSocket upgrade proxy.
- HMAC-derived HttpOnly bridge cookie; the backend session stays on the computer.
- Optional Cloudflare Quick Tunnel and Tailscale route advertisement.
- Optional private-Gist route refresh; the Gist never contains the bridge token.

**DeepAI Code server**

- The desktop application on `127.0.0.1:3773`.
- Its session cookie is read by the bridge and injected into proxied requests.
- The server remains the source of truth for projects, chats, tools, and files.

## Pairing flow

1. The bridge starts and discovers a backend credential through CDP, an explicit token, or a saved backend session.
2. It prints a QR payload with `protocol`, `version`, `localUrl`, `tailscaleUrl`, `publicUrl`, optional `gistRawUrl`, and `token`.
3. The Android app validates the payload and stores the endpoints and encrypted token.
4. The app probes `/__bridge/health` on each route and opens the first healthy route in local, Tailscale, cloud order.
5. The WebView loads `/__bridge/connect#<token>`. The fragment is not sent in the HTTP request.
6. Bridge page JavaScript posts the token to `/__bridge/session`; the bridge sets an HttpOnly `deepai_bridge` cookie and redirects to `/`.
7. HTTP requests and WebSocket upgrades carry the bridge cookie. The bridge forwards the backend session cookie only to the desktop server.

## Route selection

Routes are ordered but probed in parallel:

1. **Local Wi-Fi** - a private IPv4 address, normally `http://192.168.x.x:3774`.
2. **Tailscale** - a `100.x.y.z` address, normally over the tailnet.
3. **Cloud Tunnel** - an HTTPS and WSS Cloudflare Quick Tunnel URL.

A failed page marks that route as avoided and the app retries the remaining routes. If every saved route fails and `gistRawUrl` is present, the app fetches the private recovery document once, accepts only `https://gist.githubusercontent.com`, merges the fresh routes, and retries.

Quick Tunnel URLs change when the tunnel restarts. The bridge refreshes the QR and, when configured, the private Gist.

## WebView compatibility layer

Version 2.1.2 fixed a real Android WebView failure mode observed on a physical device:

- `window.innerHeight` was `705`, while `100vh`, `100dvh`, `100svh`, and `100lvh` all resolved to `0`.
- `html`, `body`, `#root`, the `h-dvh` shell, and the chat pane collapsed to zero height.
- The titlebar remained visible over a black surface, which looked like a dead chat but was a layout collapse.

The client now does two things before and after page load:

1. Sets a standard Android Chrome user agent instead of the WebView identity containing `; wv` and `Version/4.0`.
2. Injects a small viewport repair script that applies explicit pixel heights to the root containers and keeps them in sync on resize, rotation, visual-viewport changes, and DOM updates.

The bridge also normalizes legacy WebView user agents and removes contradictory `sec-ch-ua` client hints. This is defense in depth for older clients and for page code that inspects client hints.

Version 2.2.0 adds a second, narrower compatibility layer for phone-sized layouts. It runs only below a `700px` viewport and does four things:

1. Clamps menus and popovers to `92vw` and moves them back inside the viewport.
2. Reserves space for the tab close button and truncates the title before it.
3. Marks conversation paragraphs and list items with `dir="auto"`; code stays LTR.
4. Reflows the compact composer so the active model name, permission mode, attachments when exposed, and branch controls remain visible.

The repair is intentionally narrow. It does not rewrite application content, intercept messages, or inject credentials.

## Trust boundaries

**Phone boundary**

- The pairing token is encrypted at rest and is not exposed to the proxied workspace page. The bridge connect page reads it from the fragment only to exchange it for a session.
- The WebView receives only the bridge session cookie, not the desktop backend cookie.
- Third-party cookies are enabled only inside the workspace WebView.

**Bridge boundary**

- The bridge is the only component that holds the backend session cookie.
- Failed token exchanges are rate-limited.
- The public tunnel terminates TLS at Cloudflare; the bridge still requires its session cookie for every proxied request.

**Desktop boundary**

- The DeepAI Code server remains on loopback.
- The bridge does not provide a shell, arbitrary file API, or a second chat database.

## Failure behavior

- **Bridge not ready** - the bridge serves a setup page and `/__bridge/health` reports `backend` state.
- **Page error** - the app avoids a false `Connected` state and retries other routes.
- **Renderer crash** - the WebView is destroyed and recreated.
- **Tunnel restart** - the QR and optional Gist receive the new URL; saved routes are tried first.
- **Backend session expired** - the bridge revalidates and recreates it from CDP when possible.

## Source map

- `android-app/app/src/main/java/com/deepai/remote/ui/workspace/WebWorkspaceScreen.kt` - WebView, navigation, uploads, downloads, connection status.
- `android-app/app/src/main/java/com/deepai/remote/ui/workspace/WebViewCompatibility.kt` - user-agent normalization and viewport repair.
- `android-app/app/src/main/java/com/deepai/remote/data/` - pairing payload, endpoint ordering, encrypted storage, network policy.
- `android-app/app/src/main/java/com/deepai/remote/network/` - health probes and private-Gist recovery.
- `desktop-bridge/server.js` - routing, pairing, QR, and lifecycle.
- `desktop-bridge/lib/backend-auth.js` - CDP discovery and backend session handling.
- `desktop-bridge/lib/proxy.js` - HTTP and WebSocket proxy, cookies, and user-agent normalization.
- `desktop-bridge/lib/gist.js` - private-Gist route publisher.
- `desktop-bridge/lib/endpoints.js` - stable Tailscale endpoint storage.
- `desktop-bridge/lib/tunnel.js` - Cloudflare Quick Tunnel lifecycle.
