# Documentation

DeepAI Code Remote is an Android client and a self-hosted Node.js bridge for the DeepAI Code desktop workspace.

These documents describe version **2.2.2** and the current `main` branch.

## Start here

- [Quick start](../README.md#quick-start) - download, start the bridge, pair, use the workspace.
- [Release notes](../RELEASE_NOTES.md) - what changed in 2.2.2.
- [Troubleshooting](TROUBLESHOOTING.md) - fix a black workspace, pairing, routes, or updates.

## Understand the design

- [Architecture](ARCHITECTURE.md) - components, request flow, route selection, and the WebView compatibility layer.
- [Security](../SECURITY.md) - supported versions, reporting, controls, and limitations.
- [Signing and verification](SIGNING.md) - release certificate, artifact checksums, and verification commands.

## Operate it

- [Bridge guide](../desktop-bridge/README.md) - configuration, authentication, routes, Gist recovery, and autostart.
- [Android guide](../android-app/README.md) - pairing, workspace behavior, permissions, and build details.
- [Privacy policy](../PRIVACY_POLICY.md) - what the app stores and sends.

## Maintain it

- [Testing](TESTING.md) - unit tests, CI gates, live verification, and the manual test matrix.
- [Release process](RELEASE_PROCESS.md) - versioning, tags, assets, checksums, and post-release checks.
- [Changelog](../CHANGELOG.md) - release history.
- [Contributing](../CONTRIBUTING.md) - change workflow and review expectations.

## Documentation rules

- Keep user-facing setup in the README and bridge guide.
- Keep security claims in `SECURITY.md` and signing claims in `SIGNING.md`.
- Update this index when a new document is added.
- Never paste tokens, pairing links, private Gist URLs, or keystore material into documentation.
