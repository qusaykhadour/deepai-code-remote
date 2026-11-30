# DeepAI Code Remote 2.2.0

This release makes the desktop workspace usable on a phone: the native shell steps out of the way after connecting, and the compact workspace keeps its menus, details, tabs, messages, and composer inside the screen.

## Android highlights

- The Compose top bar and status card hide 1.5 seconds after the workspace reports `Connected`.
- Disconnecting restores both bars immediately, so the reconnect state is never hidden.
- A compact floating control at the top-right restores the bars without opening the menu.
- The thread actions menu and the thread details card are clamped to `92vw` and kept inside the viewport.
- The titlebar details control is pinned to the top-right and separated from the thread actions button.
- Tab titles truncate with `text-overflow: ellipsis`; the close button is a normal flex sibling, so it never covers the title.
- Conversation blocks receive `dir="auto"` and plaintext bidi isolation; code blocks remain LTR.
- The compact composer keeps the active model name beside `Max`, `High`, `Medium`, or `Low`.
- Attachments (when the workspace exposes them), model, permission mode, and branch controls stay readable and on screen at `360px`.
- Existing viewport, cookie, renderer-crash, route fallback, and pairing behavior is unchanged.
- `versionCode` is `6`; `versionName` is `2.2.0`.

## Bridge highlights

- The bridge reports version `2.2.0` in its health payload and pairing document.
- Authentication, cookie handling, proxy headers, tunnels, and Gist recovery are unchanged.
- The bridge continues to normalize legacy WebView user agents and remove contradictory client hints.

## Assets

- `app-debug.apk` - installable debug build for Android 8.0 and newer.
- `app-release.aab` - Play Console bundle. CI signs it with the release key when the signing secrets exist; otherwise it is a debug-signed test artifact.
- `deepai-desktop-bridge.zip` - portable Windows bridge without local environment files, `.bridge-data`, or `node_modules`.
- `SHA256SUMS` - SHA-256 checksums for the three files above.

## Release integrity

The v2.2.0 AAB is signed with the project release key.

```text
CN=Qusay Khadour, OU=Development, O=Qusay Khadour, L=Damascus, ST=Damascus, C=SY
SHA-256 83:83:FD:F1:57:19:EA:F4:8B:E3:97:6B:5C:F7:2D:E1:DA:EB:CD:79:6B:36:6A:73:09:B5:E2:19:8E:64:74:A5
```

The debug APK uses a disposable CI debug key. Its certificate is not a stable update identity and is not suitable for production distribution.

See [Signing and verification](https://github.com/qusaykhadour/deepai-code-remote/blob/main/docs/SIGNING.md) for checksums, commands, and Play App Signing details.

## Verification

- CDP inspection at a `360x800` mobile viewport confirmed the menu, details card, tab close button, model name, and composer controls stay inside the screen.
- The direction repair set `dir="auto"` on Arabic conversation paragraphs and left code blocks LTR.
- Bridge modules pass `node --check`; Android unit tests and both app artifacts are built by GitHub Actions with no local Gradle run.
- The tag workflow generates the release assets and the matching `SHA256SUMS`.

## Security

The QR payload contains the bridge token, so treat it like a password.

The token is exchanged for an HttpOnly bridge session and is never placed in a URL query string.

Backend session cookies stay on the computer.

Public access uses HTTPS and WSS through Cloudflare Quick Tunnel.

The optional Gist contains only endpoint URLs. Its raw URL is a secret capability; keep it out of screenshots, issues, and logs.

Re-pair every phone if the bridge token, GitHub token, or Gist raw URL is exposed.

## Upgrade from 2.1.2

Replace the bridge folder with the new ZIP, keep your `.env` and `.bridge-data/`, then restart `start.bat`.

Install the new APK over the old one only when both builds use the same signing key. A debug APK from a different CI run can have a different key; Android then reports `INSTALL_FAILED_UPDATE_INCOMPATIBLE`. Uninstalling first clears the pairing and requires a new scan.

## Privacy

The public policy is at <https://gist.github.com/qusaykhadour/0361cf29cc20126873fd1e52d90e775b>. The source copy is in `PRIVACY_POLICY.md`.

## Install

1. Download `app-debug.apk` and allow installation from your browser or file manager.
2. Start the bridge with `start.bat` and scan the QR from the app.
3. Keep the bridge terminal open while you use the workspace.
