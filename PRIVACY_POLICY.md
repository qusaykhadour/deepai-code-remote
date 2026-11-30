# Privacy Policy

DeepAI Code Remote is a self-hosted Android client and desktop bridge for the
DeepAI Code desktop app. This policy describes the Android app and the bridge
in this repository.

Last updated: 2026-12-01

Public copy: https://gist.github.com/qusaykhadour/0361cf29cc20126873fd1e52d90e775b

## Summary

- No account, analytics, advertising, or crash-reporting SDK.
- No separate chat database is kept by the app.
- The bridge pairing token is encrypted with a key held by Android Keystore.
- Camera frames are decoded on-device and are never uploaded.
- Workspace data goes only to the bridge you paired with, through the network
  path you choose.

## Data stored on the phone

The app stores:

- the bridge local, Tailscale, and public URLs;
- the optional private-Gist recovery URL when it is present in the QR code;
- the bridge pairing token, encrypted with AES-256-GCM using a non-exportable
  Android Keystore key.

The token ciphertext is kept in Preferences DataStore. Android backup is
disabled, so these values are not copied into cloud backups. Unpairing removes
the saved endpoints, the recovery URL, the encrypted token, and the bridge
WebView cookies and site data.

The WebView can retain workspace site data, cache, and the bridge session cookie
while you are paired, including content you create in the workspace. This data
is cleared on unpair.

## Data sent to the desktop bridge

When you use the workspace, the app sends:

- the bridge session cookie on HTTP requests and WebSocket connections;
- the pages, messages, prompts, and settings you enter in the workspace;
- files you explicitly choose to upload;
- requests to download files you choose;
- pairing data from the QR code or pasted pairing link.

The bridge runs on hardware you control. It forwards HTTP and WebSocket
traffic to the local DeepAI Code server and does not operate a central relay.

The desktop backend session cookie is held by the bridge and is not sent to
the phone.

If endpoint recovery is configured, the app fetches a private Gist from
GitHub. That request contains no bridge token, but GitHub receives the request
and its network metadata. The Gist contains only route addresses and format
metadata.

## Camera

The camera is used only to scan the pairing QR code. A rationale is shown
before the first permission request, and manual entry is always available.

QR frames are decoded on-device with Google ML Kit. Frames and images are not
uploaded or stored by this app.

## Network connections

- On the local network and over Tailscale, the bridge normally uses HTTP. The
  bridge session authenticates every request.
- Public access uses HTTPS and WSS through a Cloudflare Quick Tunnel.
- Cloudflare and your network operator may process connection metadata under
  their own policies. This project does not receive that data.
- The app connects only to the bridge URL you paired with, plus the optional
  private Gist when all saved routes fail.
- The DeepAI Code desktop app may contact DeepAI services under its own
  privacy policy.

## Files and downloads

Uploads use the Android system file picker and are sent only after you choose a
file. Downloads are handed to the Android DownloadManager. Android 10 and newer
save them to the public Downloads collection; older releases use app-specific
storage. The app does not request broad storage access.

## Permissions

- Camera: optional QR scanning.
- Internet and network state: connect to the bridge and detect network changes.

The app does not request contacts, location, microphone, SMS, or broad file
access.

## What the app does not do

- It does not create an account or collect an email address.
- It does not sell, share, or use data for advertising.
- It does not include third-party analytics or tracking SDKs.
- It does not create its own chat database; WebView site data may remain until
  you unpair.

## Children

The app is a developer tool and is not directed to children under 13.

## Changes

Material changes will be documented in this repository and in the app release
notes.

## Contact

Open an issue or comment on the public policy page:

https://gist.github.com/qusaykhadour/0361cf29cc20126873fd1e52d90e775b

Developer and maintainer: Qusay Khadour

GitHub profile:

https://github.com/qusaykhadour

Project repository:

https://github.com/qusaykhadour/deepai-code-remote

Facebook:

https://www.facebook.com/QUSAY.KHADOUR