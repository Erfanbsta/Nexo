# Phase 5 — Native Android app foundation

**Branch:** phase5/native-app-foundation
**Status:** implementation prepared; post-merge CI is the completion gate.

## Purpose

Create an independently buildable Kotlin + Jetpack Compose app foundation alongside the current Flutter application. This is a parallel migration shell, not a replacement APK yet. The existing Flutter app remains the production feature baseline until native feature parity and safe profile migration are proven.

## Foundation included

- Standalone Gradle Android application under native-android/, using Kotlin, Compose, Navigation Compose, and Java 17.
- Minimal native Home/Settings navigation shell, deliberately not the final Nexo UI redesign.
- Metadata-only Room profile references; raw share links/configuration must not be stored in Room.
- Preferences DataStore for system/light/dark theme selection and haptics.
- Android Keystore AES-GCM helper for encrypting profile secrets before a future repository persists them.
- Initial domain validation and preference enum unit tests.
- Main-branch-only native Gradle validation workflow; no PR build spam and no public release.

## Migration safety decisions

- Keep the existing Flutter app, flutter_vless VPN service, profiles, and release flow untouched.
- Do not introduce a second Android VPN service or TUN owner in this phase.
- Do not claim the native shell has Xray connectivity. Phase 3's process probe is not a live VPN runtime.
- Native profile migration and engine integration are future phases; current profile files remain the source of truth until migration is implemented and validated.
- Never persist credentials in Room, logs, notifications, or Compose state. Store encrypted payloads through the Keystore-backed secret seam.

## Exit criteria

- Standalone native Gradle project compiles and unit tests pass in main CI.
- Compose shell, DataStore preferences, Room metadata schema, Keystore encryption primitive, and domain seam exist.
- Existing Flutter tests, Xray runtime checks, and integrated APK build continue passing.
- No device validation or public release is claimed in this phase.
