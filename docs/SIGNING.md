# Signing and release verification

This page records the signing identity and checksums of the published **v2.2.0** artifacts. It is a verification reference, not a claim that the project has a third-party security certification.

## Release signing certificate

The Google Play bundle `app-release.aab` is signed with the project release key.

- **Distinguished name:** `CN=Qusay Khadour, OU=Development, O=Qusay Khadour, L=Damascus, ST=Damascus, C=SY`
- **Serial number:** `a988fe41e77c433b`
- **Key:** 2048-bit RSA
- **Signature algorithm:** `SHA384withRSA`
- **Validity:** 2026-11-30 to 2054-04-17
- **SHA-256 fingerprint:**

```text
83:83:FD:F1:57:19:EA:F4:8B:E3:97:6B:5C:F7:2D:E1:DA:EB:CD:79:6B:36:6A:73:09:B5:E2:19:8E:64:74:A5
```

The certificate is self-signed. It is an APK/AAB signing identity, not a public TLS certificate and not a certification authority.

If the project is enrolled in **Play App Signing**, Google Play re-signs distributed builds with the app signing key. The fingerprint above is then the upload key identity, not necessarily the certificate users see in the Play Store. Check the Play Console for the app signing certificate.

## Debug APK certificate

`app-debug.apk` is signed by the Android debug key used by the CI runner for that build.

- **Distinguished name:** `C=US, O=Android, CN=Android Debug`
- **SHA-256 fingerprint:** not recorded; the CI debug keystore is disposable.

A later CI run can produce a different debug certificate, so do not pin the debug fingerprint or use it as a stable update identity. Run `apksigner verify --print-certs app-debug.apk` for the certificate of the file you downloaded. A debug APK cannot update an installation signed by a different debug key; uninstalling removes the pairing.

## Artifact checksums

Download the files from the [v2.2.0 release](https://github.com/qusaykhadour/deepai-code-remote/releases/tag/v2.2.0) and verify them with the matching `SHA256SUMS` asset.

- `app-debug.apk` - `44,037,144` bytes
- `app-release.aab` - `24,369,770` bytes
- `deepai-desktop-bridge.zip` - `37,156` bytes

SHA-256:

```text
47DC652B7ABC8C7C1EED14D98182A1FC0FC1870FB1B4827F738D9277C85AA814  app-debug.apk
5D915785292389522E569D561C03CF4C296158A975D49130D824AE07556B1852  app-release.aab
5494B00BEA098E9B7F4B75D8A65890F934C8556649E528412107EFF07FB41195  deepai-desktop-bridge.zip
```

Check the file on Linux or macOS:

```bash
sha256sum -c SHA256SUMS
```

Check one file on Windows:

```powershell
Get-FileHash .\app-debug.apk -Algorithm SHA256
```

Checksums detect accidental corruption and modified downloads only when the checksum file itself came from a trusted source. They are not a signature. Use the certificate and the GitHub release page as the trust anchors.

## Verify the certificates

Android SDK build-tools:

```bash
apksigner verify --print-certs app-debug.apk
```

JDK:

```bash
keytool -printcert -jarfile app-release.aab
```

Expected release output includes the SHA-256 fingerprint above and `CN=Qusay Khadour`.

On Windows, use the full path to `apksigner.bat` and `keytool.exe` from the installed Android SDK and JDK.

## CI signing inputs

The workflow uses these repository secrets when they exist:

- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

If the secrets are absent, the release AAB falls back to the debug signing config so CI can still produce test artifacts. That fallback is not suitable for Play publishing.

Never commit a keystore, a base64-encoded keystore, passwords, or `local.properties` to the repository.

## Rotation and compromise

- A lost or exposed upload key cannot be repaired by editing this repository. Follow the Play Console upload-key reset process and publish a new build.
- A leaked bridge token is separate from the Android signing key. Rotate it by removing `SECRET_TOKEN` from the bridge `.env`, restarting the bridge, and re-pairing every phone.
- A leaked private Gist raw URL is a capability. Revoke the GitHub token, delete or replace the Gist, and re-pair.
- Do not move or reuse an existing release tag after assets are published. Publish a new patch version instead.

## What this is not

`SHA256SUMS`, a signing certificate, or a GitHub release badge does not mean the project is audited, certified, or approved by Google, DeepAI, or any standards body.

For the security posture and reporting process, see [SECURITY.md](../SECURITY.md).
