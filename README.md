# Nexo

Nexo is an Android VPN client for managing and using proxy and VPN server configurations from one place.

## Features

- Import VLESS, VMess, Trojan, Shadowsocks, SOCKS and Hysteria2 share links.
- Import subscription links and supported Xray, Clash and sing-box configuration formats.
- Import WireGuard profiles through supported Clash YAML or sing-box JSON formats.
- Manage profiles from the Home screen: select, rename, duplicate, group and remove configurations.
- Refresh subscription profiles from the Home screen.
- Connect and disconnect using Android's VPN permission and tunnel integration, with live status and session duration.
- Test the active connection delay (ping) through the VPN engine.
- Select Cloudflare, Google or Quad9 DNS-over-HTTPS for new VPN sessions.
- Define advanced domain, IP/CIDR, GeoIP and GeoSite routing rules with Proxy, Direct or Block actions.
- Exclude selected Android apps from the VPN tunnel with per-app split tunneling.
- Set a custom User-Agent for subscription imports and refreshes.
- Use a light interface with dedicated Home and Settings tabs.
- Store imported profiles locally on the device using encrypted Android storage.

> Import and parsing support does not guarantee that every configuration is compatible with every server, device or runtime. Test your profiles on the device and network you intend to use.

## VPN runtime

Nexo uses the native Android Xray runtime delivered by the pinned flutter_vless integration package. The 2.7.0 build pins flutter_vless 1.1.8+1, whose Android AAR is based on the official [XTLS/Xray-core v26.11.9 release](https://github.com/XTLS/Xray-core/releases/tag/v26.11.9). Flutter is the application framework and platform bridge; Xray-core performs proxy protocol processing.

## Project status

Nexo is actively developed. Check [GitHub Releases](https://github.com/Erfanhs2003/Nexo/releases) for published Android builds and the [Changelog](CHANGELOG.md) for version updates.

## Build from source

### Requirements

- Flutter stable 3.50.3 (the same version used by CI)
- Java 17
- Android SDK and Android build tools
- Android minimum SDK 23

### Recommended: build an installable APK with GitHub Actions

The repository intentionally does not track generated Android platform files. The workflow creates the Android project, applies Nexo's app label and launcher/notification assets, patches the VPN notification integration, configures the native VPN runtime, and builds the APK.

1. Open **Actions → Nexo Android Build → Run workflow**.
2. Select the main branch.
3. Keep publish_release disabled and leave release_tag empty for a test build.
4. Wait for the workflow to finish successfully.
5. Download the Nexo artifact from that workflow run.

A signed installable APK requires the four permanent signing secrets described in [Release Guide](docs/RELEASING.md). A validation-only push or pull-request run does not create an APK.

### Local development setup

From a clean checkout, generate the Android platform project before running Flutter's Android tooling:

```bash
flutter create --platforms=android --project-name nexo_vpn --org com.nexo .
flutter pub get
python3 scripts/patch_flutter_vless_notification.py
dart run flutter_vless:setup --platform android --vpn
dart run flutter_vless:doctor --platform android --vpn
flutter build apk --debug
```

The workflow is the canonical path for installable release APKs because it also generates the branded launcher and notification image resources and configures permanent signing. The local command above is intended for development/debug builds.

### Dependency lockfile

This is an application, so the resolved dependency graph is tracked in pubspec.lock. If the lockfile needs to be generated or refreshed, run **Actions → Refresh Flutter lockfile**. That workflow resolves dependencies using Flutter 3.50.3 and opens a pull request containing the generated lockfile; review and merge that pull request before relying on the updated dependency set.

For signed release builds and publishing, see [Release Guide](docs/RELEASING.md).

## Privacy and limitations

- Imported profile data is stored using Android encrypted secure storage. Android app backup is disabled because profile links may contain server credentials. Export or transfer profiles manually only to a trusted destination.
- Listing installed apps for split tunneling uses Android package visibility (QUERY_ALL_PACKAGES) through the app-list plugin. This permission is restricted by Google Play policy and may require a permitted core use and declaration; sideloaded builds are not subject to Play review.

Nexo does not provide VPN servers or user accounts. Your imported server profiles are stored locally by the app. Connection privacy and availability depend on the server configuration, server operator, network, and runtime; Nexo does not guarantee anonymity or protection against every form of traffic leak.

## Links

- [Releases](https://github.com/Erfanhs2003/Nexo/releases)
- [Issues and bug reports](https://github.com/Erfanhs2003/Nexo/issues)
- [Release guide](docs/RELEASING.md)
