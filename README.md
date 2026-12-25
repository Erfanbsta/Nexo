# Nexo

Nexo is an Android VPN client for managing proxy/VPN profiles. The repository is now **Native Android only**: Kotlin + Jetpack Compose, with Flutter/Dart app sources and Flutter build tooling removed.

## Current scope

- Xray Core is the only supported VPN engine in the current implementation.
- Native Compose UI, profile/subscription parsing and persistence foundations.
- Android VPN service and Xray/tun2socks runtime integration.
- Native DNS presets and Custom DoH applied to new sessions, typed Proxy/Direct/Block routing rules, and Android app-exclusion policy.
- Custom routing syntax, precedence and matcher/action semantics are documented in [Native Custom Routing Policy](docs/NATIVE_CUSTOM_ROUTING_POLICY.md).

The Native consent, service-binding, connect/disconnect and Xray/tun2socks startup path are now integrated. **Build success is not proof of a working VPN tunnel.** Real-device traffic, DNS, IPv4/IPv6, routing, handover, reconnect, process-death recovery and no-leak acceptance remain required before claiming production readiness. See the [Native architecture roadmap](docs/V2RAYNG_INSPIRED_NATIVE_ROADMAP.md).

## GitHub Actions build

1. Open **Actions → Nexo Android → Run workflow** on `main`.
2. Leave `publish_release` disabled for a validation build. The workflow compiles Native Kotlin/Compose, checks packaged Xray/tun2socks assets and runs unit tests. It does not upload an APK or consume Actions artifact storage.
3. To produce an installable signed APK, enable `publish_release`, select `beta` for the current pre-release channel, and enter a matching tag (`vX.Y.Z-beta.N`). Stable builds require a matching reviewed CHANGELOG section. The workflow uploads the APK and checksum directly to a draft GitHub Release and then publishes it.
4. Releases require the permanent signing secrets documented in [Release Guide](docs/RELEASING.md). The workflow builds and verifies a signed APK, then publishes it with SHA-256 checksums.

The workflow is manual-only; pushes and PR updates do not trigger repeated builds. A GitHub Release is published only when the manual release option is explicitly enabled.

## Local build

Requirements: Java 17, Android SDK/build tools and Gradle 9.8.1 (the same version used by the manual GitHub Actions workflow). This repository intentionally invokes the installed Gradle CLI and does not currently include a Gradle Wrapper. Minimum Android SDK is 23.

```bash
gradle --version  # must report Gradle 9.8.1
cd native-android
gradle :app:assembleDebug --no-daemon
gradle :app:testDebugUnitTest --no-daemon
```

Debug uses package ID `com.nexo.nexo_vpn.native` to coexist with older installs. Release uses `com.nexo.nexo_vpn` and must be signed with the same permanent key to update an existing installation. Keep that key safe; never replace it casually.

## Documentation

- [Native architecture roadmap](docs/V2RAYNG_INSPIRED_NATIVE_ROADMAP.md)
- [Release and signing guide](docs/RELEASING.md)
- [Dependency inventory](docs/DEPENDENCIES.md)
- [Third-party notices](docs/THIRD_PARTY_NOTICES.md)
- [Security policy](SECURITY.md)
- [Issues](https://github.com/Erfanbsta/Nexo/issues)

Nexo does not provide VPN servers or user accounts. Connection availability and privacy depend on the imported profile, server operator, network and runtime.
