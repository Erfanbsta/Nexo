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
- New intents are forwarded while Nexo is already running; the native bridge buffers up to five unique links until Flutter subscribes.
- Flutter keeps a bounded queue of five links, suppresses duplicates, and displays one confirmation at a time. Overflow is reported to the user.
- The confirmation displays only the protocol and host:port (or a generic endpoint label), never credentials, path, query, or fragment. Cancel does not import, and import does not auto-select or connect the profile.
- The app waits for saved profiles to finish loading before import, and cancels rather than saving if profile storage failed to load.
- URI-shaped unknown schemes are passed through for an explicit `Unsupported protocol: X` message; malformed candidates, whitespace-containing input, empty input, and payloads larger than 2 MiB are rejected before import.
- QR scanning provides explicit camera-permission denied and unsupported-camera states. On permission denial, an Open Settings action deep-links to Android app settings; if that native action is unavailable, the UI provides manual instructions.

## Android build integration

The Android project is generated during CI and manual build preparation. scripts/configure_android_deep_links.py patches the generated manifest and writes the Kotlin MainActivity event-channel bridge. CI runs this script after flutter create and before Gradle manifest validation/build.

## Limitations

This change supports direct configuration share links using the schemes above. It does not add HTTPS App Links for subscription URLs; HTTPS App Links require a stable web domain and a verified Android assetlinks.json association. Subscription URLs continue to use the existing in-app import flow and its explicit HTTP/TLS consent.
