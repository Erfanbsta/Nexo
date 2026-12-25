# Android Deep-Link Configuration Import

## Supported Native schemes

The Native Android app registers VIEW / BROWSABLE intent filters for the share-link formats it currently imports:

- VLESS (vless://)
- VMess (vmess://)
- Trojan (trojan://)
- Shadowsocks (ss://)
- SOCKS (socks://)
- SOCKS5 (socks5://)

Hysteria2 (hysteria2:// / hy2://) is not registered because it is not currently supported by the Native importer. The manifest and NativeProfileShareIntentParser are expected to remain aligned.

When a compatible link is opened from another Android app, Android can offer Nexo as a handler. MainActivity forwards the incoming URI into the Native profile import screen. The existing parser validates the payload, duplicate checks run before persistence, and profile credentials are encrypted before they are saved. Opening a link never bypasses user confirmation, auto-selects a profile, or starts a VPN connection.

## Cold and warm launch handling

- Cold-start share/deep links are read from the Activity's launch Intent.
- New intents are handled by onNewIntent while the Activity is already running.
- The Native Activity routes the link to the profile import screen; the screen validates it before import.
- Import remains an explicit user action and uses the same secure storage path as pasted, clipboard and file-based links.
- Unsupported schemes, malformed payloads and oversized inputs are rejected by the Native parser.
- QR scanning uses the delegated Google Code Scanner UI. The app does not request CAMERA permission.

## Build verification

The manual Nexo Android workflow runs scripts/verify_android_deep_links.py and scripts/verify_android_package_visibility.py after assembling the debug APK. Both scripts inspect the merged Native debug manifest under native-android/app/build/intermediates; they do not patch generated files.

The checks require all supported schemes on the launcher Activity, a launcher-only package visibility query, no broad package-visibility permissions, no app camera permission, disabled app backup and no cleartext-traffic opt-in.

## Limitations

This covers direct configuration share links. It does not add HTTPS App Links for subscription URLs; those require a stable web domain and a verified assetlinks.json association. Subscription URLs continue to use the in-app source-management flow and its HTTPS validation.