# DeepAI Code Remote 2.2.1

This patch makes the phone workspace usable in portrait and landscape: the native shell steps aside on a timer, and the desktop menus, details, tabs, and composer stay inside the screen.

## Android highlights

- The Compose top bar and status card hide `2,000 ms` after the workspace reports `Connected`.
- A manual reveal starts a fresh `2,000 ms` timer. A fresh press on the top bar resets it, and the `^` control collapses the bars immediately.
- Disconnecting restores both bars immediately, so the reconnect state is never hidden.
- The thread actions menu, thread details, model picker, dialogs, sheets, drawers, and dropdowns are fixed above the workspace at `z-index: 10000` and bounded to `96vw` and `85vh`.
- The details positioner and popup size to their content; `Changes` and `Context Window` are no longer clipped.
- The tab strip, titlebar, and window buttons stay `dir="ltr"`. Only conversation content receives `dir="auto"` and plaintext bidi isolation, so titles never collide with the close or add controls.
- Tab titles truncate with `text-overflow: ellipsis`; the close button is a normal flex sibling, not an absolute overlay.
- At a height of `450px` or less, the project and chat lists scroll inside the sidebar and the composer stays compact instead of taking half the screen.
- The pairing screen includes a Developer & Contact card with the maintainer's GitHub profile, repository, and Facebook links.
- Existing viewport, cookie, renderer-crash, route fallback, and pairing behavior is unchanged.
- `versionCode` is `7`; `versionName` is `2.2.1`.

## Bridge highlights

- The bridge reports version `2.2.1` in its health payload and pairing document.
- Authentication, cookie handling, proxy headers, tunnels, and Gist recovery are unchanged.
- The bridge continues to normalize legacy WebView user agents and remove contradictory client hints.

## Assets

- `app-debug.apk` - installable debug build for Android 8.0 and newer.
- `app-release.aab` - Play Console bundle. CI signs it with the release key when the signing secrets exist; otherwise it is a debug-signed test artifact.
- `deepai-desktop-bridge.zip` - portable Windows bridge without local environment files, `.bridge-data`, or `node_modules`.
- `SHA256SUMS` - SHA-256 checksums for the three files above.

## Release integrity

The v2.2.1 AAB is signed with the project release key.

```text
CN=Qusay Khadour, OU=Development, O=Qusay Khadour, L=Damascus, ST=Damascus, C=SY
SHA-256 83:83:FD:F1:57:19:EA:F4:8B:E3:97:6B:5C:F7:2D:E1:DA:EB:CD:79:6B:36:6A:73:09:B5:E2:19:8E:64:74:A5
```

The debug APK uses a disposable CI debug key. Its certificate is not a stable update identity and is not suitable for production distribution.

See [Signing and verification](https://github.com/qusaykhadour/deepai-code-remote/blob/main/docs/SIGNING.md) for checksums, commands, and Play App Signing details.

## Verification

- A CDP audit at `360x800` measured a `306x218` model popup, a `315x379` details panel, a `315px` thread menu, a `316x48` composer surface, and a `302x84` context strip; all stayed inside the viewport.
- A CDP audit at `800x360` measured a `224x360` sidebar with a `208x218` scroll viewport and `648px` of chat rows, a `466x61` composer surface, a `456x26` context strip, and a `768x278` details panel; the sidebar lists scroll and the composer stays compact.
- The direction repair applied `dir="auto"` to conversation blocks and left the tab strip and titlebar LTR.
- The sidebar switched the active conversation end to end, and the model picker and details panel opened from their real controls.
- Bridge modules pass `node --check`; Android unit tests and both app artifacts are built by GitHub Actions with no local Gradle run.
- The tag workflow generates the release assets and the matching `SHA256SUMS`.

## Security

The QR payload contains the bridge token, so treat it like a password.

The token is exchanged for an HttpOnly bridge session and is never placed in a URL query string.

Backend session cookies stay on the computer.

Public access uses HTTPS and WSS through Cloudflare Quick Tunnel.

The optional Gist contains only endpoint URLs. Its raw URL is a secret capability; keep it out of screenshots, issues, and logs.

Re-pair every phone if the bridge token, GitHub token, or Gist raw URL is exposed.

## Upgrade from 2.2.0

Replace the bridge folder with the new ZIP, keep your `.env` and `.bridge-data/`, then restart `start.bat`.

Install the new APK over the old one only when both builds use the same signing key. A debug APK from a different CI run can have a different key; Android then reports `INSTALL_FAILED_UPDATE_INCOMPATIBLE`. Uninstalling first clears the pairing and requires a new scan.

## Privacy

The public policy is at <https://gist.github.com/qusaykhadour/0361cf29cc20126873fd1e52d90e775b>. The source copy is in `PRIVACY_POLICY.md`.

## Install

1. Download `app-debug.apk` and allow installation from your browser or file manager.
2. Start the bridge with `start.bat` and scan the QR from the app.
3. Keep the bridge terminal open while you use the workspace.
