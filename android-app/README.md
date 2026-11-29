# DeepAI Code Remote — Android app

The Android client for [`desktop-bridge`](../desktop-bridge/README.md). It is a
native Kotlin app built with Jetpack Compose and Material 3.

## Features

- **QR pairing.** Scans the JSON QR code printed by `desktop-bridge` with
  CameraX and ML Kit. Manual entry is available when the camera is unavailable.
- **Hybrid connection.** Probes `localUrl` (2s), then `tailscaleUrl` (3s), then
  the Cloudflare `publicUrl` (10s). The connection badge shows
  `Connected • Local Wi-Fi`, `Connected • Tailscale`,
  `Connected • Cloud Tunnel` or `Offline`.
- **Full history.** Loads `GET /api/messages?full=1&limit=4000` after connecting
  and merges WebSocket updates without dropping the older messages.
- **Projects and chats.** The navigation drawer lists every chat grouped by
  project and switches the active chat through `POST /api/switch-chat`.
- **Live transcript.** WebSocket snapshots keep the feed current. Fenced code
  blocks get their own scrollable panel with a copy button; inline code and bold
  text are styled too. Tool calls, file edits, and terminal output appear in
  collapsible cards above the feed.
- **Top bar status.** Shows the active model and the context-window percentage,
  turning red at 85%.
- **Bottom controls.** Model picker, permission mode, New chat with confirmation,
  and a live desktop screen with tap-to-click.
- **Agent control.** A prominent bar appears while the agent is working or
  waiting for approval, with **Stop**, **Accept** and **Reject** actions wired
  to `POST /api/action`.
- **Command composer.** Sends instructions through `POST /api/send`, restores
  the draft if the request fails, and enforces the bridge's 32,000 character
  limit.
- **Recovery.** Reconnects automatically, re-probes local Wi-Fi first, and shows
  an offline banner with a manual retry button.

## Requirements

- Android Studio (current stable) with the Android SDK installed.
- JDK 17 or newer. Android Studio's bundled JDK works.
- Android SDK Platform **36** and Build-Tools **36.0.0** (the project compiles
  against API 36 and targets API 35).
- An Android device or emulator running **Android 8.0 (API 26)** or newer.
- `desktop-bridge` running on the computer that hosts DeepAI Code.

## Open and run in Android Studio

1. Start Android Studio and choose **File → Open**.
2. Select the **`android-app`** folder itself, not the repository root.
3. Let Gradle sync finish. The checked-in wrapper downloads Gradle 8.14.3 and
   the Android Gradle Plugin automatically.
4. If the SDK is not found, create `android-app/local.properties` with the
   path to your SDK:
   ```properties
   sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk
   ```
   On macOS or Linux use the equivalent path. `local.properties` is ignored by
   Git and must not be committed.
5. Select the **app** run configuration, pick a device, and press **Run**.

The app opens on the pairing screen. Start `desktop-bridge` on the desktop,
then scan the QR code from its terminal.

## Build and test from the command line

### Windows

```powershell
cd android-app
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```

### macOS / Linux

```bash
cd android-app
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

The debug APK is written to:

```text
android-app/app/build/outputs/apk/debug/app-debug.apk
```

Install it on a connected device with:

```bash
adb install -r android-app/app/build/outputs/apk/debug/app-debug.apk
```

## Release signing

The GitHub Actions workflow builds `assembleDebug` and `bundleRelease`. To sign
the AAB with a real upload key, add these repository secrets:

- `ANDROID_KEYSTORE_BASE64` — the keystore file, base64-encoded.
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

When `ANDROID_KEYSTORE_BASE64` is absent, the release bundle falls back to the
debug signing key so the tagged build still produces an artifact for local
inspection. A debug-signed AAB is not suitable for Play upload; re-sign it with
your upload key or configure the secrets above before publishing.

The debug APK is always signed with the debug key and is meant for direct
installation, not for Play.

## Pairing details

The QR code contains:

```json
{
  "protocol": 2,
  "version": "2.0.0",
  "localUrl": "http://bridge.local:8080",
  "tailscaleUrl": "http://<tailscale-ip>:8080",
  "publicUrl": "https://random-words.trycloudflare.com",
  "gistRawUrl": "https://gist.githubusercontent.com/user/id/raw/deepai-bridge.json",
  "token": "the-bridge-token"
}
```

- `localUrl` is required. A bare LAN address such as `bridge.local:8080` is
  accepted and defaults to `http`.
- `tailscaleUrl` and `publicUrl` are optional. A host without a scheme defaults
  to `https`.
- `gistRawUrl` is optional and must be an HTTPS
  `gist.githubusercontent.com` URL. Invalid values are dropped silently.
- The token must be at least 16 characters, matching the bridge.
- Query strings and fragments are stripped before storing the URLs.

The token is encrypted with an AES-256-GCM key held by the Android Keystore and
stored as ciphertext in Preferences DataStore. The raw token is never written
to logs or preferences. Re-pairing replaces the old values; changing pairing
removes them.

## Connection lifecycle

1. Probe `GET /api/status` on `localUrl` with a **2 second** timeout.
2. If that fails, probe `tailscaleUrl` with a **3 second** timeout.
3. If that fails, probe `publicUrl` with a **10 second** timeout.
4. Open `/ws?token=<token>` against the winning URL and subscribe to
   `hello`, `snapshot` and `status` frames.
5. Load the full open-chat history from `/api/messages?full=1&limit=4000`.
6. If the socket closes, mark the app offline, wait, and probe local first
   again. A ConnectivityManager callback also retries after Wi-Fi or VPN
   changes.
7. If the bridge is reachable but the desktop DeepAI Code app is not attached,
   the transcript is still shown and a separate banner asks you to open the
   desktop app.
8. When a private Gist fallback URL is configured, refresh the URL set at most
   once every 30 seconds and persist a newer local/Tailscale/public URL.

REST calls use:

```http
Authorization: Bearer <token>
```

The WebSocket authenticates with the token in the query string, exactly as the
bridge expects.

## API used

- `GET /api/status` — probe and full status snapshot.
- `GET /api/chats` — chats, projects and the active chat.
- `GET /api/messages?full=1&limit=4000` — full history, controls, operations.
- `POST /api/switch-chat` — body `{ "key": "<chat key>" }`.
- `POST /api/send` — body `{ "message": "<command>" }`.
- `POST /api/action` — body `{ "action": "stop" | "accept" | "reject" }`.
- `GET /api/controls` — model list, permission modes, context usage.
- `POST /api/set-model` — body `{ "model": "<name>" }`.
- `POST /api/set-mode` — body `{ "mode": "Full access" | "Ask" | "Auto" }`.
- `POST /api/new-chat` — starts a new thread.
- `GET /api/screen` — base64 JPEG frame of the desktop window.
- `POST /api/screen-tap` — normalized `x` and `y` between 0 and 1.
- `POST /api/refresh` — asks the bridge to re-read the desktop app.
- `WS /ws?token=<token>` — live updates.

The bridge wraps REST responses in `{ "ok": true, "data": ... }`; the client
decodes that envelope and surfaces `error.message` when a request fails.

## Source layout

```text
app/src/main/java/com/deepai/remote/
├── MainActivity.kt              Compose entry point
├── data/
│   ├── NetworkPolicy.kt         HTTP only for private/Tailscale hosts
│   ├── PairingPayload.kt        QR JSON parsing and URL validation
│   ├── PairingStore.kt          DataStore persistence
│   ├── TokenCipher.kt           Keystore AES-GCM encryption
│   └── model/                   Wire models and request bodies
├── network/
│   ├── ApiClient.kt             OkHttp REST client and probes
│   ├── BridgeSocket.kt          authenticated WebSocket
│   ├── NetworkJson.kt           tolerant JSON configuration
│   ├── RemoteRepository.kt      connection lifecycle and commands
│   └── RemoteState.kt           UI state and connection modes
└── ui/
    ├── AppRoot.kt               pairing vs workspace routing
    ├── AppViewModel.kt          combines DataStore and repository state
    ├── components/              badge, drawer, feed, agent bar, composer,
    │                            control bar, tool cards, live screen
    ├── pairing/                 pairing form, QR scanner, privacy policy
    ├── theme/                   Material 3 colors and theme
    ├── util/                    timestamp formatting
    └── workspace/               main screen and banners
```

The app uses a single activity and a single `AppViewModel`. Pairing is observed
from DataStore; the repository owns the socket, reconnection loop and command
serialization. UI state is exposed as a `StateFlow` and collected with
`collectAsStateWithLifecycle`.

## Security notes

- The LAN and Tailscale bridge use plain HTTP because they are private
  services. Android's network security config cannot allowlist IP ranges, so
  the OS layer permits cleartext and `NetworkPolicy.kt` rejects HTTP for any
  public host before the request or socket is opened. Public hosts must use
  HTTPS/WSS.
- The optional Gist URL is restricted to `https://gist.githubusercontent.com`
  and never contains the pairing token.
- `android:allowBackup="false"` prevents the encrypted preferences from being
  copied into cloud backups.
- A plain-language camera rationale is shown before the first permission
  request, with a manual-entry alternative. QR decoding happens on the device
  with ML Kit; images are not uploaded. The pairing screen also links to the
  in-app privacy policy and `PRIVACY_POLICY.md`.
- Anyone with the QR code has the token. Treat it like a password and re-pair if
  it leaks.

## Troubleshooting

- **SDK location not found.** Add `sdk.dir` to `local.properties` as shown
  above, or set `ANDROID_HOME`.
- **Unsupported class file major version.** Point Gradle at JDK 17 or newer in
  Android Studio's Gradle settings.
- **QR code is not detected.** Use manual entry. Make sure the terminal is
  showing the current QR code; the bridge refreshes it when the public URL
  changes.
- **Local connection fails but cloud works.** The phone may be on a different
  network, or the PC firewall may block the port. Allow Node.js through the
  firewall or use the public URL.
- **Token rejected.** The bridge was restarted with a new token, or the QR code
  is stale. Re-pair with the current code.
- **The app is connected but commands are disabled.** The desktop app is not
  attached, the bridge snapshot is stale, or the composer is not available.
  Open DeepAI Code on the desktop and tap **Retry**.

## Limitations

- There is no push notification or background service. Live updates require the
  app process to be running; it reconnects when brought back to the foreground.
- Approval details come from the bridge's `statusPayload.approvalDetail`. If
  the bridge does not provide them, the app shows a generic approval prompt
  while still offering Accept and Reject.
- Release builds are not minified yet. `proguard-rules.pro` documents the
  serialization keep rules to add before enabling R8.
- The live screen is a polling JPEG view, not a low-latency video stream. It
  pauses when the dialog closes and never records frames.
- GitHub Actions is the release build path. Local Gradle builds are not part of
  the maintainer workflow.
