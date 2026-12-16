
# Nexo VPN

A modern Android VPN client powered by Xray.

## Features

- VLESS, VMess and Trojan configurations
- Import VPN share links
- Save and manage server configurations
- Connect and disconnect from VPN servers
- TCP and TLS connectivity scanner
- Light and minimal user interface
- Local configuration storage
- Android VPN system integration

## Version

2.0.0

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

## APK Output

```text
build/app/outputs/flutter-apk/app-release.apk
```

## Disclaimer

A valid server configuration and Android VPN permission are required for a VPN connection.
