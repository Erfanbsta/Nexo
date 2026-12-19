# Android Deep-Link Configuration Import

## Scope

Nexo registers Android VIEW / BROWSABLE intent filters for these configuration share-link schemes:

- VLESS (vless://)
- VMess (vmess://)
- Trojan (trojan://)
- Shadowsocks (ss://)
- SOCKS (socks://)
- Hysteria2 (hysteria2:// and hy2://)

When a compatible link is opened from another Android app, Android can offer Nexo as a handler. Nexo forwards the URI into the existing configuration parser and profile persistence flow. It does not bypass the existing parser validation, profile duplicate behavior, or secure-storage path.

## Cold and warm launch handling

- Cold-start URIs are held by the native activity until Flutter subscribes to the event channel.
- New intents are forwarded while Nexo is already running.
- The app waits for saved profiles to finish loading before import, and cancels rather than saving if profile storage failed to load.
- Unsupported schemes, whitespace-containing input, empty input, and payloads larger than 2 MiB are rejected before import.

## Android build integration

The Android project is generated during CI and manual build preparation. scripts/configure_android_deep_links.py patches the generated manifest and writes the Kotlin MainActivity event-channel bridge. CI runs this script after flutter create and before Gradle manifest validation/build.

## Limitations

This change supports direct configuration share links using the schemes above. It does not add HTTPS App Links for subscription URLs; HTTPS App Links require a stable web domain and a verified Android assetlinks.json association. Subscription URLs continue to use the existing in-app import flow and its explicit HTTP/TLS consent.
