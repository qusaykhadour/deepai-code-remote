# Contributing

Thanks for helping improve DeepAI Code Remote. Keep changes focused, preserve the self-hosted trust model, and document user-visible behavior.

## Before you start

- Open an issue for a large feature, a protocol change, or a security-sensitive change.
- Do not report vulnerabilities in a public issue; follow [SECURITY.md](SECURITY.md).
- Do not include real pairing payloads, tokens, private Gist URLs, or personal network addresses in examples.

## Workflow

1. Fork the repository and create a branch from `main`.
2. Make the smallest coherent change.
3. Update the user documentation when behavior, setup, or security properties change.
4. Add or update tests where the change can be tested without a device.
5. Open a pull request using the template.

Android builds are validated by GitHub Actions. Do not commit `build/`, `.gradle/`, APKs, AABs, or bridge ZIPs.

## Code expectations

**Android**

- Kotlin and Jetpack Compose conventions already used in the project.
- Keep WebView changes narrow; do not add script injection that reads credentials or rewrites application state.
- Preserve HTTPS enforcement for public endpoints and TLS validation.
- Keep the pairing token out of the proxied workspace page and logs.

**Bridge**

- Node.js 18+ and CommonJS.
- Never log tokens, backend cookies, private Gist URLs, or full pairing links.
- Keep HTTP and WebSocket authentication checks symmetric.
- Preserve exact backend `Origin` and `Host` behavior when changing proxy headers.

## Verification

At minimum:

- run the bridge syntax checks from [TESTING.md](docs/TESTING.md);
- run the Android tests and artifact build through GitHub Actions;
- manually exercise the route, viewport, or authentication path you changed;
- confirm the README and docs still describe the actual behavior.

## Commit and pull request style

- Use a short imperative subject, for example `Fix WebView viewport height fallback`.
- Explain the root cause and the verification in the pull request.
- Keep unrelated formatting or refactoring out of a functional change.
- Link the issue when one exists.

## Documentation style

- Prefer concrete commands and observable results.
- Separate verified behavior from expectations.
- Do not claim audits, certifications, or Play approval that the project does not have.
- Update [docs/SIGNING.md](docs/SIGNING.md) only with measured certificate or checksum values.

## License

By contributing, you agree that your contribution is licensed under the repository [MIT License](LICENSE).
