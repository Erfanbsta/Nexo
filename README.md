# Nexo

Nexo is an Android VPN client for managing proxy/VPN profiles. The repository is **Native Android only**: Kotlin + Jetpack Compose. Flutter/Dart application sources and build tooling have been removed.

## Current scope

- Xray is the only supported VPN engine; the active runtime is the managed in-process libXray Android binding.
- Native Compose UI, guided manual config creation/editing, profile and subscription import, encrypted profile persistence, and Room-backed profile management.
- WireGuard share-link and wg-quick `.conf` import, alongside raw Xray JSON.
- Android `VpnService` integration with native TUN file-descriptor handoff and protected Xray sockets.
- Native DNS presets, Custom DoH, typed Proxy/Direct/Block routing rules, and Android app-exclusion policy.
- Profile conversion and runtime validation are limited to protocols/configurations supported by the current Xray engine. Unsupported protocols are reported explicitly.
- Custom routing syntax, precedence and matcher/action semantics are documented in [Native Custom Routing Policy](NATIVE_CUSTOM_ROUTING_POLICY.md).

**A successful build or startup does not prove that the VPN is production-ready.** Real-device traffic, DNS, IPv4/IPv6, routing, network handover, reconnect, process-death recovery and leak-prevention acceptance still require testing. The current implementation and cleanup/development direction are tracked in the [Master Development Plan](docs/MASTER_DEVELOPMENT_PLAN.md).

## GitHub Actions build

1. Open **Actions → Nexo Android → Run workflow** on `main`.
2. Leave `publish_release` disabled for a validation build. The workflow compiles Native Kotlin/Compose, checks packaged runtime assets and runs unit tests. It does not upload an APK to Actions artifacts or consume artifact storage.
3. To produce a signed APK for release, enable `publish_release`, select the intended release channel, and enter a matching release tag. Stable builds require a matching reviewed CHANGELOG section. Release APKs and checksums are uploaded directly to GitHub Releases, not Actions artifacts.
4. Releases require the permanent signing secrets documented in [Release Guide](RELEASING.md). The workflow verifies the signed APK and publishes SHA-256 checksums.

The workflow is manual-only; pushes and PR updates do not trigger builds. A GitHub Release is created only when the manual release option is explicitly enabled.

## Local build

Requirements: Java 17 and Android SDK/build tools. The checked-in Gradle Wrapper pins Gradle 9.8.1 and verifies the distribution SHA-256. Minimum Android version is Android 12 (API 31).

```bash
cd native-android
./gradlew --version  # Gradle 9.8.1
./gradlew :app:assembleDebug --no-daemon
./gradlew :app:testDebugUnitTest --no-daemon
```

Debug uses package ID `com.nexo.nexo_vpn.native` to coexist with older installs. Release uses `com.nexo.nexo_vpn` and must be signed with the same permanent key to update an existing installation. Keep that key safe; never replace it casually.

## Documentation

- [Master Development Plan](docs/MASTER_DEVELOPMENT_PLAN.md)
- [Release and signing guide](docs/RELEASING.md)
- [Dependency inventory](docs/DEPENDENCIES.md)
- [Current Native-only repository review](docs/PROJECT_AUDIT_2026-12-25_NATIVE_ONLY.md)
- [Android deep-link import](docs/ANDROID_DEEP_LINK_IMPORT.md)
- [Third-party notices](docs/THIRD_PARTY_NOTICES.md)
- [Security policy](SECURITY.md)
- [Issues](https://github.com/Erfanbsta/Nexo/issues)

Nexo does not provide VPN servers or user accounts. Connection availability and privacy depend on the imported profile, server operator, network and runtime.
