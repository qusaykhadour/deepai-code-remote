# Changelog

All notable changes to this project are documented here.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the project uses semantic versioning.

## [2.2.2] - 2026-12-04

### Fixed

- Workspace repairs are scoped to the chat surface again. The 2.2.1 global `z-index: 10000`, `96vw`, and `85vh` overrides on portals, dialogs, popovers, sheets, drawers, and the sidebar are removed, so the desktop shell keeps its own overlay placement and menus no longer jump when they open.
- Tab titles truncate inside the tab and the close button keeps a reserved inline slot instead of an absolute overlay.
- A second bridge instance that cannot bind port `3774` logs one warning and exits instead of crash-looping.

### Changed

- The Compose top bar and status card hide `2,000 ms` after `Connected`. A manual reveal through the floating chip keeps them for `3,500 ms`, and `^` hides them immediately; disconnecting restores both bars.
- `start.bat` restarts only the `node.exe` that owns port `3774`, starts the bridge hidden through `wscript.exe`, and opens one temporary pairing window. That window shows the QR and the loopback pairing page link, then closes itself on the first authenticated connection from the phone while the bridge keeps running.
- `install-autostart.bat` registers the per-user Scheduled Task `DeepAI Code Remote Bridge`, which runs `run-bridge-hidden.vbs` at Windows sign-in, hidden and single-instance. The startup shortcut is removed as part of the migration.
- New loopback-only endpoints `/__bridge/pairing.json` and `/__bridge/pairing-status` feed the pairing window and are rejected for LAN, Tailscale, and tunnel requests.
- The bridge records the first authenticated pairing in `.bridge-data/pairing.json`: a flag and a timestamp, never a token.
- `versionCode` is now `8` and `versionName` is `2.2.2`.
- The bridge reports version `2.2.2`; proxy, authentication, and tunnel behavior are unchanged.
- `_preview/` is git-ignored, and the local screenshots are no longer part of the tree.

## [2.2.1] - 2026-12-01

### Fixed

- Phone overlays are portaled at `z-index: 10000` and bounded to `96vw` and `85vh`, so thread actions, details, model picker, dialogs, sheets, drawers, and dropdowns stay above the workspace and inside the viewport.
- The details positioner and popup grow to their content instead of keeping a fixed height that clipped `Changes` and `Context Window`.
- The tab strip, titlebar, and window controls stay `dir="ltr"`; `dir="auto"` and `unicode-bidi: plaintext` apply only to conversation content.
- Tab titles truncate with ellipsis, the close button is a fixed flex sibling, and the add button no longer competes with the title.
- The landscape layout below `450px` scrolls the project and chat lists inside the sidebar and keeps the composer compact instead of using half the screen.

### Changed

- The Compose top bar and status card now hide `2,000 ms` after `Connected`, not `1,500 ms`.
- A manual reveal starts a fresh `2,000 ms` timer; a fresh press on the top bar resets it, and the `^` control collapses it immediately.
- `versionCode` is now `7` and `versionName` is `2.2.1`.
- The bridge reports version `2.2.1`; proxy, authentication, and tunnel behavior are unchanged.
- README, release notes, security policy, privacy policy, and component guides are aligned with `2.2.1`.
- A Developer & Contact card was added to the pairing screen with the maintainer's GitHub profile, repository, and Facebook links.

## [2.2.0] - 2026-11-30

### Added

- The Compose top bar and status card hide 1.5 seconds after the workspace reports `Connected`, and return immediately on disconnect.
- A compact floating control restores the hidden bars without reopening the menu.
- A WebView compatibility script repairs the phone layout of the desktop workspace: popovers stay inside `92vw`, tab titles truncate before the close button, and conversation blocks use `dir="auto"` with plaintext bidi isolation.
- The compact composer keeps the active model name beside the thinking level, with attachment, model, permission, and branch controls kept on screen.
- Architecture, testing, signing, release, and troubleshooting guides.
- Security policy, contribution guide, issue templates, and pull request template.
- Release checksum generation in the tag workflow.

### Changed

- `versionCode` is now `6` and `versionName` is `2.2.0`.
- The bridge reports version `2.2.0`; proxy, authentication, and tunnel behavior are unchanged.
- README and component docs aligned with the 2.2.0 release.
- Signing certificate and artifact checksums documented for verification.

## [2.1.2] - 2026-11-30

### Fixed

- Android workspace no longer collapses to a black panel when WebView reports `vh`, `dvh`, and `svh` as zero.
- Workspace shell, root containers, chat pane, and composer receive explicit pixel heights that update on resize, rotation, visual-viewport changes, and DOM updates.
- False `Connected` states after a page error and renderer crash recovery remain covered.

### Changed

- Android WebView presents a standard Android Chrome user agent instead of `; wv` with `Version/4.0`.
- The bridge normalizes legacy WebView user agents and removes contradictory `sec-ch-ua` client hints.

### Added

- Unit tests for user-agent normalization and viewport repair markers.

### Security

- Pairing token, HttpOnly bridge cookie, and backend-cookie separation are unchanged from 2.1.1.
- QR payloads remain secrets; optional Gist documents still contain routes only.

## [2.1.1] - 2026-11-30

### Fixed

- Third-party cookies now survive the proxied desktop login flow.
- A late `onPageFinished` can no longer overwrite a page error with a false `Connected` state.
- A crashed WebView renderer is destroyed and recreated instead of leaving a black surface.

### Added

- Private-Gist route recovery after every saved route fails.
- Automatic backend Network access enablement and exposure mode through local CDP.
- Backend session revalidation and recreation from CDP.
- Exact backend `Origin` and `Host` headers with cookie merging.
- Stable Tailscale endpoint persistence by bridge port.

## [2.1.0] - 2026-11-30

### Added

- Native Android WebView client for the complete desktop workspace.
- Authenticated HTTP and WebSocket reverse proxy.
- One-time token exchange for an HttpOnly HMAC bridge cookie.
- Local, Tailscale, and Cloudflare Quick Tunnel routes in one QR payload.
- Parallel route health checks, automatic reconnect, uploads, downloads, and unpair.
- Android Keystore encryption for the pairing token.
- Camera rationale, in-app privacy policy, and `targetSdk 35`.

### Changed

- Replaced the earlier control API with a proxy to the real workspace.

## [2.0.0] - 2026-11-30

### Added

- Android client with full chat history, live tool cards, model controls, and optional live desktop screen.
- Bridge history scan, model and permission controls, Tailscale detection, and optional private-Gist fallback.
- Silent Windows autostart and debug-port launcher.

## [1.0.0] - 2026-11-29

### Added

- Initial Android client and desktop bridge release.

[2.2.2]: https://github.com/qusaykhadour/deepai-code-remote/releases/tag/v2.2.2
[2.2.1]: https://github.com/qusaykhadour/deepai-code-remote/releases/tag/v2.2.1
[2.2.0]: https://github.com/qusaykhadour/deepai-code-remote/releases/tag/v2.2.0
[2.1.2]: https://github.com/qusaykhadour/deepai-code-remote/releases/tag/v2.1.2
[2.1.1]: https://github.com/qusaykhadour/deepai-code-remote/releases/tag/v2.1.1
[2.1.0]: https://github.com/qusaykhadour/deepai-code-remote/releases/tag/v2.1.0
[2.0.0]: https://github.com/qusaykhadour/deepai-code-remote/releases/tag/v2.0.0
[1.0.0]: https://github.com/qusaykhadour/deepai-code-remote/releases/tag/v1.0.0
