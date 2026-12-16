
# NEXO VPN

A modern Android VPN client powered by the Xray engine.

## Features

- VLESS, VMess and Trojan profiles
- Import VPN share links
- Manage and save server profiles
- VPN connection status
- TCP and TLS endpoint scanner
- Dark interface with blue accents
- Local profile storage

## Build Requirements

- Flutter stable
- Java 17
- Android SDK
- Android minimum SDK 23

## Build Instructions

```bash
flutter pub get
dart run flutter_vless:setup --platform android --vpn
dart run flutter_vless:doctor --platform android --vpn
flutter build apk --release
```

## Output

The release APK is generated at:

build/app/outputs/flutter-apk/app-release.apk

## Disclaimer

A working VPN connection requires a valid server configuration and Android VPN permission.
