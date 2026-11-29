# DeepAI Code Remote 2.0.0

This release connects the Android app to the desktop bridge with full chat
history, live tool cards, model and permission controls, and an optional live
desktop screen.

## Assets

- app-debug.apk - installable debug build for Android 8.0+.
- app-release.aab - release bundle for Play Console after signing with your upload key.
- deepai-desktop-bridge.zip - Windows bridge bundle without Android files or
  node_modules.

## Bridge highlights

- Full open-chat history scan, up to 4000 messages.
- Live tool, file-edit, and terminal cards.
- Model list, permission mode, New chat, and screen endpoints.
- Tailscale address detection in the QR payload.
- Optional private-Gist URL fallback without the pairing token.
- install-autostart.bat for silent boot startup and a debug-port shortcut.

## Android highlights

- Local, Tailscale, then Cloudflare connection order with automatic reconnect.
- Full history with scroll-back and collapsible tool cards.
- Active model and context percentage in the top bar.
- Model, mode, New chat, and live screen controls at the bottom.
- Camera rationale, in-app privacy policy, and targetSdk 35.
- HTTP is rejected for public hosts; private LAN and Tailscale may use HTTP.

## Security

The pairing token is required for every request and WebSocket. It is encrypted
with Android Keystore on the phone and never placed in the Gist. Treat the QR
code like a password and re-pair if it leaks.

## Install

1. Download app-debug.apk and allow installation from your browser or file
   manager.
2. Download and extract deepai-desktop-bridge.zip on the Windows PC.
3. Run start.bat, or install-autostart.bat for a silent boot start.
4. Scan the QR code printed by the bridge.
