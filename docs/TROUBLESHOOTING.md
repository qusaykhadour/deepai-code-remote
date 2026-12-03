# Troubleshooting

Start with the release version and the active route. Most setup failures are a stale bridge folder, a missing backend session, or a phone that is not on the expected network.

## The workspace is black or empty

Versions before 2.1.2 could collapse when Android WebView reported every CSS viewport unit as zero.

- Update the app to 2.2.2 or newer.
- Update the bridge ZIP as well, so legacy user agents are normalized.
- Force-stop the app, reopen it, and wait for the page to finish loading.
- If it still fails, open an issue with the app version, Android version, device model, bridge version, and active route. Do not include a pairing QR or token.

See [Architecture](ARCHITECTURE.md#webview-compatibility-layer) for the measured failure.

## A menu or composer control is off screen

Version 2.2.2 keeps its repairs inside the workspace: tab titles, conversation direction, and the portrait/landscape composer. Portals, dialogs, popovers, sheets, drawers, and the sidebar keep the desktop shell's own placement.

- Update the app and bridge to 2.2.2 or newer.
- Rotate the phone once and reopen the menu; the repair runs again after resize.
- If a control is still clipped, note the viewport width from the issue template and attach a screenshot with private thread text covered.

## The APK will not install over the existing app

`INSTALL_FAILED_UPDATE_INCOMPATIBLE` means the installed app and the new APK use different signing keys.

- A debug APK from a different CI run can have a different debug key.
- A release-signed build cannot update a debug-signed installation.
- Uninstalling clears the saved pairing; re-pair after reinstalling.
- For a stable update channel, use a build signed with the same release key as the installed app.

See [Signing](SIGNING.md) before uninstalling.

## The AAB will not install

An Android App Bundle is not an APK. Upload `app-release.aab` to Google Play or generate device APKs with the Play Console or `bundletool`.

For direct sideloading, use `app-debug.apk` from the same release.

## The scanner says this is not a pairing code

Use the QR printed by the bridge, not a QR from the DeepAI Code desktop page or an old screenshot.

The expected payload starts with `protocol`, `version`, and at least one route URL. The token is part of the JSON.

## The bridge asks for desktop authentication

The bridge could not read a backend session.

- Keep DeepAI Code open and signed in.
- Restart DeepAI Code with the debug port when automatic CDP discovery is needed.
- Restart `start.bat`.
- If CDP is blocked, set `DEEPAI_PAIRING_LINK` in the bridge `.env` and restart the bridge.

See the [bridge authentication guide](../desktop-bridge/README.md#how-authentication-works).

## The phone cannot reach the desktop

- Confirm the bridge is running and `/__bridge/health` is healthy on the computer.
- Confirm the phone and computer are on the same Wi-Fi for the local route.
- Allow Node.js on private networks in Windows Firewall.
- If using Tailscale, confirm both devices are in the same tailnet and the `100.x.y.z` URL is reachable.
- For the public route, wait for the Cloudflare Quick Tunnel URL to appear.

## The cloud URL changed after a restart

Quick Tunnel URLs are temporary.

- Scan the new QR code.
- Or configure `GIST_TOKEN` and leave `GIST_ID` empty so the bridge publishes a private recovery document.
- The app tries saved routes first and fetches the Gist only after they fail.

The Gist contains routes, never the bridge token. Its raw URL is still a secret capability.

## The Gist route is not advertised

- Confirm `GIST_TOKEN` has the `gist` scope.
- If `GIST_ID` is set, confirm it points to a private Gist.
- Check `logs/bridge.log`; the bridge does not print the token or raw URL.
- The bridge retries setup periodically.

## A file will not download

Some in-page `blob:` downloads are not handled by Android `DownloadManager`.

- Use a normal HTTPS download when possible.
- Use the desktop app for files that only exist as a browser blob.
- Android 10 and newer save downloads to the public Downloads collection; older releases use app-specific storage.

## A certificate or fingerprint does not match

Check the artifact name and version first.

- `app-release.aab` should match the release certificate in [SIGNING.md](SIGNING.md).
- `app-debug.apk` uses a disposable debug key; its fingerprint can change between CI runs.
- If Play App Signing is enabled, Play may show a different app signing certificate.
- A checksum mismatch means the file is corrupted or not the published file; download it again from the release page.

## Logs and private data

The bridge writes rotating logs to `logs/bridge.log`.

Do not paste pairing QR codes, full pairing links, bridge tokens, private Gist raw URLs, backend cookies, or keystore material into an issue. Redact local IP addresses and tunnel hostnames when they are not needed.
