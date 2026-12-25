# Native Android-only repository boundary

**Current source baseline:** `main` at `452a16512b97f13395c33d409e8cde981020b487` (2026-12-25; refreshed after toolchain/docs/theme alignment).  
**Purpose:** Record the completed source/build-tooling removal of Flutter and prevent accidental reintroduction.

## What is removed

The tracked tree on the baseline contains 208 files and has:

- No tracked `.dart` files.
- No `pubspec.yaml` or `pubspec.lock`.
- No Flutter project metadata (`.metadata`, `.packages`, or Flutter plugin manifests).
- No root `lib/` Flutter source tree or generated root `android/` project.
- No Flutter or Dart build/test commands in the active GitHub Actions workflows.

The root project is Kotlin/Jetpack Compose under `native-android/`. The manual `Nexo Android` workflow builds the Native debug APK, verifies Xray/tun2socks packaging, runs Native JVM tests and optionally signs/publishes a release when explicitly requested.

## What the remaining Flutter references mean

Some older audit, migration, dependency, architecture and third-party-notice documents describe the pre-migration Flutter implementation. They are historical records, not evidence that Dart source or Flutter build tooling is still part of the current tracked project.

The Xray Android runtime artifact retains the upstream Maven coordinate `dev.tfox.fluttervless:xray-android:26.11.9-protect1`. Its coordinate and historical attribution do not add a Dart runtime or require Flutter tooling in this repository.

## Reproducible check

Run from the repository root:

```bash
python3 scripts/verify_native_only_repository.py
```

The same check runs immediately after checkout in the manual Android build workflow. It fails if tracked Dart files, Flutter project manifests, the legacy generated project directories, or Flutter/Dart build commands reappear.

## Remaining release and device gates

Removing Flutter source/build tooling does not certify VPN behavior. Continue validating the Native connection session, Xray/tun2socks runtime, authenticated packet path, DNS, IPv4/IPv6, routing, split tunneling, network handover, process death, permission revocation, reconnect and no-leak behavior on real devices. Keep the production application ID and permanent signing identity stable. Do not claim production network acceptance from compilation or unit tests alone.
