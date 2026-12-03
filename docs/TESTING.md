# Testing

Android builds and unit tests are authoritative on GitHub Actions. A local Gradle run is not required for a release and should not be treated as a substitute for the tagged CI run.

## Automated coverage

**Android unit tests**

- `android-app/app/src/test/java/com/deepai/remote/data/PairingPayloadTest.kt` - pairing JSON, deep links, URL validation, and protocol handling.
- `android-app/app/src/test/java/com/deepai/remote/ui/workspace/WebViewCompatibilityTest.kt` - Chrome user-agent normalization, Android version sanitization, viewport repair markers, and mobile overlay/composer markers.

Run by the workflow with:

```bash
./gradlew testDebugUnitTest --no-daemon --stacktrace
```

**Artifact build**

```bash
./gradlew assembleDebug bundleRelease --no-daemon --stacktrace
```

**Bridge syntax checks**

Every Node.js entry point should parse before a release:

```bash
node --check desktop-bridge/server.js
node --check desktop-bridge/lib/backend-auth.js
node --check desktop-bridge/lib/proxy.js
node --check desktop-bridge/lib/gist.js
node --check desktop-bridge/lib/endpoints.js
node --check desktop-bridge/lib/tunnel.js
node --check desktop-bridge/lib/pages.js
node --check desktop-bridge/lib/net.js
node --check desktop-bridge/lib/log.js
```

The bridge has no committed automated integration suite. HTTP and WebSocket proxy behavior is exercised with a local backend during release verification.

## GitHub Actions

The workflow is [`.github/workflows/android-release.yml`](../.github/workflows/android-release.yml).

On every push to `main`, every `v*` tag, and manual dispatch it:

1. checks out the repository and installs JDK 17;
2. restores the release keystore when the signing secrets exist;
3. runs Android unit tests;
4. builds the debug APK and release AAB;
5. builds `deepai-desktop-bridge.zip`;
6. uploads three workflow artifacts;
7. on a tag, generates `SHA256SUMS` and publishes the GitHub Release.

A tag build is the release gate. Do not publish artifacts from an untagged, failed, or locally assembled build.

## Live verification for 2.1.2

The zero-height bug was reproduced through Chrome DevTools Protocol on a physical Android device before the fix:

- `window.innerHeight` was `705`.
- `100vh`, `100dvh`, `100svh`, and `100lvh` each resolved to `0`.
- `html`, `body`, `#root`, the `h-dvh` shell, and `main` had a height of `0`.

After applying the pixel-height repair:

- `html`, `body`, `#root`, the workspace shell, and `main` were `705`.
- The chat pane was `647`.
- The workspace showed chat history, the composer, and sidebar controls instead of a black panel.

The WebSocket trace showed a `101` handshake and bidirectional RPC frames through the Cloudflare tunnel. The sponsored card endpoint returned `401`; that request is separate from chat layout and WebSocket health.

These values are evidence for that release, not a substitute for the unit tests or the tagged CI run.

## Live verification for 2.2.1 (historical overlay measurements)

The mobile repair was checked through Chrome DevTools Protocol at `360x800` and `800x360`:

- At `360x800`, the model popup measured `306x218` at `x=30, y=524`, the details panel `315x379` at `x=8, y=48`, the thread menu `315px` wide, the composer surface `316x48`, and the context strip `302x84`.
- At `800x360`, the sidebar measured `224x329` with a scrolling viewport, the composer surface `466x61`, the context strip `456x26`, and the details panel `768x278`.
- The tab strip, titlebar, and window buttons reported `dir="ltr"`; conversation blocks reported `dir="auto"`.
- The sidebar switched the active conversation end to end.
- The model picker and details panel opened from their real controls without clipping.

These checks cover the layout changes in that release; they do not replace the tagged CI build or a physical-device smoke test.

Version 2.2.2 removed the global `z-index: 10000`, `96vw`, and `85vh` overlay rules those measurements described, so the overlay geometry above is history. Re-measure the workspace with the 2.2.2 build before quoting it.

## Manual test matrix

Run these before a feature release when the relevant device or network is available:

| Area | Check |
| --- | --- |
| Fresh install | Install the APK, pair from QR, and load the workspace. |
| Manual pairing | Paste a valid payload and open the workspace without a camera. |
| LAN | Pair and reconnect with the phone and computer on the same Wi-Fi. |
| Tailscale | Disable Wi-Fi, use the tailnet address, and send a chat message. |
| Cloud tunnel | Use the HTTPS route and confirm the status is not HTTP. |
| Viewport | Rotate the phone, open and close the keyboard, and confirm the composer stays visible. |
| Auto-hide | Wait 2 seconds after `Connected` and confirm the bars hide; reveal them with the floating chip and confirm they hide again after 3.5 seconds; press `^` and confirm an immediate hide; disconnect and confirm both bars return. |
| Pairing window | Run `start.bat`, confirm one window shows the QR and the pairing page link, pair the phone, and confirm the window closes while the bridge keeps listening on `3774`. |
| Autostart | Sign out and back in, confirm the bridge starts with no console window, and confirm a second copy exits without a second listener on `3774`. |
| Portrait | At `360x800`, open the sidebar, select a conversation, then open the thread menu, details, and model picker; confirm no content is clipped. |
| Landscape | At `800x360`, scroll the project and chat lists, open details, and confirm the composer stays compact and above the keyboard. |
| WebSocket | Send a message, receive a streamed response, and reconnect after backgrounding the app. |
| Upload | Choose a file through the system picker and confirm it reaches the workspace. |
| Download | Download a normal file and confirm it appears in Android Downloads. |
| Failure | Stop the bridge, reopen the app, and confirm it does not show a false Connected state. |
| Recovery | Change the tunnel URL with Gist recovery configured and reopen the workspace. |
| Unpair | Confirm endpoints, token, cookies, and workspace data are cleared. |

## Known gaps

- No Android instrumentation or screenshot-diff suite is committed.
- No automated bridge test server is committed; proxy integration remains manual.
- The debug APK is signed with a CI debug key and is not a stable update channel.
- Google Play submission checks and Play App Signing are external to this workflow.

## Release checklist

- [ ] Version bumped in Gradle, bridge `package.json`, `server.js`, and docs.
- [ ] Release notes describe user-visible changes and known limitations.
- [ ] Unit tests and both Android artifacts pass in GitHub Actions.
- [ ] Bridge syntax checks pass.
- [ ] Tagged workflow publishes exactly three artifacts and `SHA256SUMS`.
- [ ] Certificate and checksums match [SIGNING.md](SIGNING.md).
- [ ] Privacy policy and security policy links resolve.
- [ ] `origin` is clean and no temporary files, secrets, or local keystores are committed.
