# Release process

This is the maintainer checklist for a production release. The Android build runs only on GitHub Actions.

## Version rules

- `versionName` follows semantic versioning: `2.2.0`.
- `versionCode` is a positive integer that increases for every published Android build. The current release uses `6`.
- The bridge `package.json` version and the `VERSION` constant in `desktop-bridge/server.js` must match the release.
- The QR payload reports the same version so a stale bridge is visible during pairing.

## Files to update

- `android-app/app/build.gradle.kts` - `versionCode` and `versionName`.
- `desktop-bridge/package.json` and `package-lock.json`.
- `desktop-bridge/server.js` - `VERSION`.
- `desktop-bridge/.env.example` - version comment.
- `RELEASE_NOTES.md` - user-visible changes, known limitations, checksums, and upgrade notes.
- `README.md`, `CHANGELOG.md`, and affected component guides.

## Pre-release checks

1. Run the bridge syntax checks in [TESTING.md](TESTING.md).
2. Confirm no secret, keystore, `.env`, `.bridge-data`, private Gist URL, or local network address is tracked.
3. Confirm the signing secrets exist in the repository settings when the AAB must be Play-ready.
4. Confirm `versionCode` is higher than the last uploaded build.
5. Review the manual test matrix for the areas changed by the release.

## Publish

From a clean `main` checkout, using the next patch as an example:

```bash
git status --short
git tag -a v2.2.1 -m "DeepAI Code Remote 2.2.1"
git push origin main
git push origin v2.2.1
```

The tag starts [`.github/workflows/android-release.yml`](../.github/workflows/android-release.yml). It runs unit tests, builds both Android artifacts, creates the bridge ZIP, generates `SHA256SUMS`, and creates the GitHub Release.

Wait for the tag workflow to finish with `success`. A green `main` build is not enough; the release is the tagged run.

## Verify the published release

1. Confirm the release is not a draft or prerelease.
2. Confirm exactly four assets exist: APK, AAB, bridge ZIP, and `SHA256SUMS`.
3. Download the assets and run `sha256sum -c SHA256SUMS`.
4. Verify the AAB certificate with `keytool -printcert -jarfile`.
5. Compare the fingerprint and checksums with [SIGNING.md](SIGNING.md).
6. Open the release page and check that `RELEASE_NOTES.md` rendered correctly.
7. Check that the release URLs in the README and privacy policy resolve.

If an asset is wrong, do not move the tag. Fix the source, increment the patch version, and publish a new tag. Replacing assets under an existing tag breaks reproducibility.

## Signing

The release AAB uses the repository release key when `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` are configured.

If they are absent, the workflow falls back to debug signing. That is useful for testing but is not a Play-ready release.

See [SIGNING.md](SIGNING.md) for certificate details and rotation guidance.

## Rollback

- Keep the previous APK and bridge ZIP available.
- Publish a new patch release with the fix; do not delete or retag a published version.
- If a bridge release is faulty, users can restore the previous ZIP and keep `.env` and `.bridge-data`.
- If a release leaks a secret, rotate the secret first, then publish a security note and a new build.

## Post-release

- Confirm the README release badge points to the new version.
- Confirm the release notes and component docs agree on the version.
- Record the certificate and checksums in the next signing record.
- Remove local build and verification artifacts; keep the repository clean.
