# DeepAI Code Remote 2.2.2

This patch makes the phone shell step aside predictably, keeps the workspace repairs inside the chat surface, and turns the desktop bridge into a quiet background service with a self-closing pairing window.

## Android highlights

- The Compose top bar and status card hide `2,000 ms` after the workspace reports `Connected`, leaving only the small floating restore chip.
- A manual reveal with that chip keeps the bars on screen for `3,500 ms` before they hide again; `^` still hides them immediately.
- Disconnecting restores both bars immediately, so the reconnect state is never hidden.
- The injected layout repair now touches workspace surfaces only: the tab strip stays `dir="ltr"`, tab titles truncate with `text-overflow: ellipsis`, the close button keeps a reserved inline slot, and conversation prose alone receives `dir="auto"`.
- At a height of `450px` or less the composer keeps a compact editor; below `420px` in portrait the model row wraps instead of clipping the model name.
- The 2.2.1 global overlay rules (`z-index: 10000`, `96vw`, `85vh` on portals, dialogs, popovers, sheets, drawers, and the sidebar) are removed, so the desktop shell keeps its own overlay placement and menus no longer jump when they open.
- Existing viewport, cookie, renderer-crash, route fallback, and pairing behavior is unchanged.
- `versionCode` is `8`; `versionName` is `2.2.2`.

## Bridge highlights

- `start.bat` is now the smart re-pair path: it stops only the `node.exe` that owns port `3774`, starts the bridge hidden through `wscript.exe`, then opens one temporary window with the pairing QR and the loopback pairing page link.
- That window closes itself as soon as the phone completes its first authenticated connection; the bridge keeps running in the background.
- `install-autostart.bat` registers the per-user Scheduled Task `DeepAI Code Remote Bridge`, which runs `run-bridge-hidden.vbs` at Windows sign-in with no console window and a single allowed instance.
- A second bridge that finds `3774` busy logs one warning and exits instead of crash-looping.
- New loopback-only endpoints `/__bridge/pairing.json` and `/__bridge/pairing-status` serve the pairing window. They are rejected for LAN, Tailscale, and tunnel requests.
- The bridge records the first authenticated pairing in `.bridge-data/pairing.json`: a flag and a timestamp, never a token.
- The bridge reports version `2.2.2` in its health payload and pairing document.
- Authentication, cookie handling, proxy headers, tunnels, and Gist recovery are unchanged.

## Assets

- `app-debug.apk` - installable debug build for Android 8.0 and newer.
- `app-release.aab` - Play Console bundle. CI signs it with the release key when the signing secrets exist; otherwise it is a debug-signed test artifact.
- `deepai-desktop-bridge.zip` - portable Windows bridge without local environment files, `.bridge-data`, `node_modules`, or logs.
- `SHA256SUMS` - SHA-256 checksums for the three files above.

## Release integrity

The release AAB is signed with the project release key:

```text
CN=Qusay Khadour, OU=Development, O=Qusay Khadour, L=Damascus, ST=Damascus, C=SY
SHA-256 83:83:FD:F1:57:19:EA:F4:8B:E3:97:6B:5C:F7:2D:E1:DA:EB:CD:79:6B:36:6A:73:09:B5:E2:19:8E:64:74:A5
```

The debug APK uses a disposable CI debug key. Its certificate is not a stable update identity and is not suitable for production distribution.

See [Signing and verification](https://github.com/qusaykhadour/deepai-code-remote/blob/main/docs/SIGNING.md) for the certificate, the `SHA256SUMS` verification commands, and Play App Signing notes.

## Verification

- Bridge modules pass `node --check`.
- Android unit tests cover the user-agent normalization, the viewport repair markers, and the scoped workspace layout selectors.
- The tag workflow runs `testDebugUnitTest`, builds `app-debug.apk` and `app-release.aab`, creates the bridge ZIP, generates `SHA256SUMS`, and publishes the release.
- The pairing window behavior is verified on Windows: it renders the QR, closes on the first authenticated request, and leaves the bridge listening on `3774`.

## Upgrade notes

- Replace the bridge folder with the new ZIP, keep your `.env` and `.bridge-data/`, then run `start.bat` once to pair again if the phone was unpaired.
- Phones already paired keep their cookie and reconnect without scanning.
- Run `install-autostart.bat` once more to replace the old Startup shortcut with the scheduled task.
- `uninstall-autostart.bat` removes the task and the desktop shortcut; it does not delete the bridge folder.

## Security

The QR payload contains the bridge token, so treat it like a password.

The token is exchanged for an HttpOnly bridge session and is never placed in a URL query string.

Backend session cookies stay on the computer. The hidden launcher still runs with `--no-qr`, so the token never reaches `logs/bridge.log`.
