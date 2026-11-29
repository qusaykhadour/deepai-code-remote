# Android network policy

This app talks to a desktop bridge that may listen on plain HTTP inside a
home network or over a private VPN such as Tailscale. Android's network
security config can allow or block cleartext by domain, but it cannot express
an allowlist of private IP ranges. The manifest therefore sets
`android:usesCleartextTraffic="true"`, and the app enforces a stricter policy
before every REST and WebSocket request.

## Accepted addresses

- `localhost`, `*.localhost`, and `*.local`.
- IPv4 loopback, RFC 1918, link-local, and Tailscale/CGNAT (`100.64.0.0/10`).
- IPv6 loopback, unique-local (`fc00::/7`), and link-local (`fe80::/10`).
- Public hosts only over HTTPS or WSS.

## Enforcement points

- `data/NetworkPolicy.kt` validates every pairing URL and probe endpoint.
- `network/EndpointProbe.kt` contacts only the saved routes over the policy-
  approved scheme.
- `ui/workspace/WebWorkspaceScreen.kt` blocks public cleartext main-frame
  navigation and never bypasses TLS errors.
- `PairingStore` keeps the token encrypted; there is no Gist refresh in the
  v2.1 pairing flow.

## Why not a strict XML config

A network security config can permit cleartext only for named domains.
Enumerating every possible private address is impossible, and a wildcard for
all cleartext would be weaker than the app-level checks. The current split
keeps LAN and Tailscale usable while making a public HTTP downgrade fail
closed.

## Review notes

Google Play may ask why cleartext is enabled. The answer is the local-first
design: the bridge runs on the user's own computer and is reached directly
over LAN or a private tunnel. No public endpoint is ever accepted over HTTP,
and no third-party cleartext host is contacted.

## Manual checks

- Pair with a LAN URL; the app connects and shows `Local`.
- Disable Wi-Fi, enable Tailscale; the app reconnects and shows `Tailscale`.
- Use a public `http://` URL; pairing rejects it.
- Use a public `https://` tunnel; the app connects and shows `Cloud`.