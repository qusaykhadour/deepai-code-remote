# Security policy

DeepAI Code Remote is a self-hosted bridge between an Android phone and a DeepAI Code desktop session. It is designed to keep the desktop session on the computer and expose only the authenticated bridge surface.

This page describes the security posture of version 2.2.x. It does not claim an external audit, ISO certification, SOC 2 report, or a Google Play security certification.

## Supported versions

- **2.2.x** - security fixes and supported releases.
- **2.1.x and older** - no longer supported; update to 2.2.1 or newer.

Security fixes are released on `main` and in a new patch tag. A previously published tag is never silently moved to different content.

## Report a vulnerability

Do not open a public issue for a vulnerability.

Open the repository Security tab:

https://github.com/qusaykhadour/deepai-code-remote/security

If GitHub shows **Report a vulnerability**, use that private form. If private reporting is unavailable, contact the maintainer through the GitHub profile and ask for a private channel. Do not post details publicly.

Do not send tokens, pairing QR codes, cookies, keystore files, or private Gist URLs in the first message.

Please include:

- the affected version and component (Android app or bridge);
- a concise reproduction with secrets removed;
- the expected impact;
- whether the issue is already public.

Reports are handled on a best-effort basis. There is no bug bounty or guaranteed response time.

## Security properties

- The bridge token is generated with 32 random bytes and required to create a browser session.
- The token is exchanged for an HttpOnly, SameSite bridge cookie derived with HMAC-SHA256. Failed exchanges are rate-limited.
- The token is not placed in a URL query string. The connect page receives it in the URL fragment.
- Backend session cookies are held by the bridge and are not sent to the phone.
- The Android app encrypts the pairing token with AES-256-GCM under a non-exportable Android Keystore key.
- Android backup is disabled for the pairing DataStore.
- Cleartext is allowed only for private LAN, localhost, and Tailscale addresses; public routes require HTTPS.
- TLS certificate errors are not bypassed and mixed content is blocked.
- Uploads use the system document picker. Downloads use Android DownloadManager without broad storage permission.
- The optional Gist contains route URLs and format metadata only; it never contains the bridge token or backend cookie.
- No analytics, advertising, crash-reporting SDK, or separate chat database is included.

## Trust boundaries

**Trusted**

- The computer that runs DeepAI Code and the bridge.
- The Android device and its OS keystore.

**Untrusted or external**

- The public Cloudflare Quick Tunnel network path.
- The optional GitHub Gist hosting service.
- Any page loaded in the WebView outside the proxied workspace.

The bridge does not add a separate shell, arbitrary file-system API, or general-purpose remote access service beyond what the DeepAI Code workspace already provides. It proxies the server that is already running.

## Known limitations

- The release signing certificate identifies the signer; it is not a security audit or a certificate of quality.
- The release certificate is self-signed. It is not a publicly trusted TLS certificate.
- The debug APK is signed with a disposable CI debug key and is not a stable production update channel.
- Cloudflare Quick Tunnel URLs are unlisted, not secret. The bridge session is still required for every proxied request.
- A private Gist raw URL is a secret capability even though the document contains no bridge token.
- The project does not defend against a compromised phone, a compromised desktop, a malicious Android keyboard, or an attacker with physical access to an unlocked device.
- The project does not implement certificate pinning; it relies on the platform TLS trust store and standard hostname verification.
- The bridge binds to `0.0.0.0` by default for LAN and Tailscale use. Do not forward its port on a router; use Tailscale or the Cloudflare tunnel for access outside the LAN.

## Secret handling

- Never commit `.env`, `.bridge-data`, `logs`, keystores, signing passwords, pairing QR codes, bridge tokens, private Gist URLs, or backend cookies.
- Treat a pairing QR like a password for the desktop session.
- If a bridge token leaks, remove `SECRET_TOKEN` from the bridge `.env`, restart, and re-pair every phone.
- If a GitHub token or Gist raw URL leaks, revoke the GitHub token, replace or delete the Gist, and re-pair.
- If the Android signing key is exposed, follow the Play Console upload-key reset process and publish a new build.

## Dependency and release hygiene

- Android tests and artifacts are built by GitHub Actions from a tagged commit.
- Each release includes a `SHA256SUMS` asset; the tag workflow now generates it automatically.
- The AAB certificate and artifact checksums are recorded in [SIGNING.md](docs/SIGNING.md).
- The bridge ZIP excludes `.env`, `.bridge-data`, logs, `node_modules`, and temporary files.

## Related documents

- [Signing and verification](docs/SIGNING.md)
- [Architecture and trust boundaries](docs/ARCHITECTURE.md)
- [Privacy policy](PRIVACY_POLICY.md)
- [Troubleshooting](docs/TROUBLESHOOTING.md)
