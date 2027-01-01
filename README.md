<!-- Project overview and user-facing documentation. Keep release/build internals in docs/RELEASING.md. -->

<p align="center">
  <img src="assets/images/nexo_logo.png" alt="Nexo logo" width="112" />
</p>

<h1 align="center">Nexo</h1>

<p align="center">
  A modern native Android client for managing Xray-based VPN and proxy profiles.
</p>

<p align="center">
  <a href="https://github.com/Erfanbsta/Nexo/releases">Releases</a> ·
  <a href="https://github.com/Erfanbsta/Nexo/issues">Issue tracker</a> ·
  <a href="docs/RELEASING.md">Release guide</a> ·
  <a href="SECURITY.md">Security</a>
</p>

---

## Overview

Nexo is a native Android application for importing, organizing and connecting to VPN/proxy profiles through Xray. It combines a focused profile manager with a native Android VPN service, configurable DNS and routing, and subscription support.

The project is built with **Kotlin, Jetpack Compose and Material 3**. It is Android-native; Flutter and Dart application sources are not part of the current codebase.

> **Project status:** Nexo 6.2.0 is the current stable release. Compatibility remains evidence-tiered: a successful build or config import alone does not establish live VPN reliability, DNS/routing correctness or leak prevention. See the compatibility matrix for the exact runtime and device evidence still outstanding.

## Features

- **Profiles and subscriptions** — import supported share links, Xray JSON and subscription feeds; organize local profiles and subscription-provided configs.
- **Configuration tools** — guided editor for supported profile types, with an advanced raw Xray JSON editor.
- **Connection management** — Android `VpnService` integration with native TUN handoff and Xray/libXray runtime.
- **DNS and routing** — built-in DNS options, custom DNS-over-HTTPS, typed Proxy/Direct/Block routing rules and per-app exclusions.
- **Profile diagnostics** — ping checks, connection status and diagnostic logs with sensitive values redacted where applicable.
- **WireGuard import** — WireGuard share links and wg-quick `.conf` files can be imported; runtime compatibility remains subject to the pinned engine.
- **Native Android experience** — Compose UI, system Back navigation, motion preferences and Android notification integration.

Nexo does not operate VPN servers, sell connectivity or provide user accounts. Connection performance and privacy depend on the profile, remote server operator, network, device and runtime configuration.

## Requirements

- Android **12 (API 31) or newer**
- ARM or x86 Android device supported by the packaged native runtime
- A valid profile or subscription from a server/provider you trust

## Installation

Download an APK from the [GitHub Releases](https://github.com/Erfanbsta/Nexo/releases) page.

Choose the APK matching your device's CPU architecture when available. The universal APK is provided for broader compatibility. Beta releases are marked as pre-releases and may contain regressions. Stable releases are published only after release acceptance.

For updates to an existing production installation, the APK must use Nexo's original package identity and permanent signing key. Do not install a debug APK over the production app.

## Build from source

### Toolchain

- JDK 17
- Android SDK and platform/build tools required by the checked-in Gradle configuration
- Gradle Wrapper included in `native-android/`

### Debug build

```bash
cd native-android
./gradlew --version
./gradlew :app:assembleDebug --no-daemon
./gradlew :app:testDebugUnitTest --no-daemon
```

The debug variant uses the application ID `com.nexo.nexo_vpn.native` so it can coexist with the production app.

### Release build

Release APKs require the project's permanent signing key and the documented release process. See [Release and signing guide](docs/RELEASING.md). Never commit signing files, private keys or credentials to the repository.

## Architecture

Nexo follows a native Android layered design:

`Profile → Config → Runtime → VPN Service`

- **Profile** stores user-facing profile and subscription metadata.
- **Config** converts and validates supported imported or edited configurations.
- **Runtime** integrates the pinned Xray/libXray engine.
- **VPN Service** owns Android VPN lifecycle and TUN integration.

Xray/libXray is the active VPN engine. Import acceptance, config conversion, runtime validation and real-device-tested compatibility are distinct stages; not every upstream Xray capability should be assumed to work in Nexo without verification.

## Documentation

| Document | Description |
| --- | --- |
| [Release guide](docs/RELEASING.md) | Beta/stable release process, signing and device acceptance |
| [Master development plan](docs/MASTER_DEVELOPMENT_PLAN.md) | Current architecture direction and development priorities |
| [Project-wide overhaul review](docs/PROJECT_OVERHAUL_REVIEW_2026-12-31.md) | Current static reliability, security and maintenance findings |
| [Legacy runtime retirement record](docs/LEGACY_XRAY_RUNTIME_CONSUMER_MAP_2026-12-31.md) | Source-level evidence for retiring the obsolete process runtime |
| [Dependency inventory](docs/DEPENDENCIES.md) | Third-party libraries and dependency notes |
| [Native runtime provenance audit](docs/NATIVE_XRAY_RUNTIME_PROVENANCE_AUDIT.md) | Runtime sources, integrity checks and migration notes |
| [Native custom routing policy](docs/NATIVE_CUSTOM_ROUTING_POLICY.md) | Routing syntax, precedence and matching behavior |
| [Android deep-link import](docs/ANDROID_DEEP_LINK_IMPORT.md) | Supported import entry points and handling |
| [Third-party notices](docs/THIRD_PARTY_NOTICES.md) | License and attribution notices |
| [Security policy](SECURITY.md) | Reporting security issues |

## Contributing and support

Please use the [issue tracker](https://github.com/Erfanbsta/Nexo/issues) to report reproducible bugs, request improvements or discuss project work. Include the Nexo version, Android version, device architecture and a redacted diagnostic report when relevant. **Never post server credentials, private keys, subscription tokens or unredacted profile links.**

A build or config test is not a substitute for physical-device VPN acceptance. Before a release is described as production-ready, test routed traffic, DNS, IPv4/IPv6, routing rules, network handover, reconnect/recovery and leak-prevention behavior on real devices.
