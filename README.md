# Nexo VPN

A modern Android VPN client powered by the Xray-based `flutter_vless` engine.

## Features

- Import VLESS, VMess, Trojan, Shadowsocks, SOCKS and Hysteria2 share links.
- Import multi-profile subscriptions, Xray JSON, Clash YAML and sing-box JSON.
- Import WireGuard profiles through supported Clash YAML or sing-box JSON formats.
- Save, search, rename, duplicate, group and remove server profiles.
- Refresh subscription profiles.
- Connect and disconnect through Android VPN permission and tunnel integration.
- TCP/TLS endpoint reachability scanner (not a VPN latency benchmark).
- Local configuration storage and a clean, lightweight interface.

Protocol parsing/import support does not guarantee that every server configuration is compatible with every Android device or runtime version. Verify protocol connections on real devices before relying on a profile.

## Version

See `pubspec.yaml` for the application and build version.

## Build Requirements

- Flutter stable
- Java 17
- Android SDK
- Android minimum SDK 23

## Build

```bash
flutter pub get
dart run flutter_vless:setup --platform android --vpn
dart run flutter_vless:doctor --platform android --vpn
flutter build apk --release
```

The local build uses Flutter's generated Android signing configuration. Public releases are built with the repository's permanent Android signing key through GitHub Actions. See [docs/RELEASING.md](docs/RELEASING.md) before publishing.

## APK Output

```text
build/app/outputs/flutter-apk/app-release.apk
```

## Disclaimer

A valid server configuration and Android VPN permission are required for a VPN connection. Nexo VPN does not provide VPN servers or guarantee availability, anonymity, or protection against traffic leaks.
