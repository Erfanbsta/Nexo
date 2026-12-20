# Dependency inventory

**Snapshot:** 2026-12-20  
**Source of truth:** pubspec.yaml declares constraints; pubspec.lock records the exact resolved graph used by CI. Do not edit the lockfile by hand.

## Direct dependencies

| Package | Declared constraint | Locked version | Purpose |
|---|---:|---:|---|
| cupertino_icons | ^1.0.8 | 1.0.9 | Cupertino icon font assets used by Flutter UI. |
| qr_flutter | ^4.1.0 | 4.1.0 | Generate QR codes for configuration sharing. |
| mobile_scanner | ^7.5.1 | 7.5.1 | Camera-based QR/configuration scanning. |
| file_picker | ^11.0.3 | 11.0.3 | Native file selection for configuration import. |
| flutter_vless | exact 1.1.8+1 | 1.1.8+1 | Pinned VPN bridge, configuration parsing and native runtime integration. |
| installed_apps | ^2.2.1 | 2.2.1 | Android app discovery for per-app split tunneling. |
| shared_preferences | ^2.5.3 | 2.5.6 | Non-secret local preferences. Do not use for credentials or subscription URLs. |
| flutter_secure_storage | ^9.2.4 | 9.2.4 | Encrypted platform storage for sensitive local values. |
| package_info_plus | ^8.3.1 | 8.3.1 | Read installed app version/build metadata. |
| flutter_lints (dev) | ^5.0.0 | 5.0.0 | Dart/Flutter lint rules. |
| flutter_test (SDK dev) | Flutter SDK | SDK | Unit and widget test framework. |

Flutter SDK and platform packages are SDK dependencies, not separately versioned pub packages in this application.

## Important transitive dependencies

These are resolved indirectly and must not be promoted to direct dependencies unless application code actually imports their public APIs.

| Transitive package family | Examples in the lockfile | Role |
|---|---|---|
| VPN bridge/runtime | flutter_vless_android, flutter_vless_platform_interface, flutter_vless_macos, flutter_vless_windows | Platform implementations and interface for the pinned bridge. |
| Secure storage platforms | flutter_secure_storage_platform_interface, flutter_secure_storage_linux, flutter_secure_storage_macos, flutter_secure_storage_web, flutter_secure_storage_windows | Platform-specific implementations and interfaces. |
| Preferences platforms | shared_preferences_android, shared_preferences_foundation, shared_preferences_linux, shared_preferences_web, shared_preferences_windows, shared_preferences_platform_interface | Platform-specific preference adapters. |
| App metadata | package_info_plus_platform_interface | Platform interface for package metadata. |
| File/scanner/platform support | file, cross_file, flutter_plugin_android_lifecycle, path_provider, path_provider_android, path_provider_foundation | File abstraction, Flutter plugin lifecycle and platform path services. |
| VPN parsing/crypto/data | archive, crypto, http, http_parser, xml, yaml, path | Data parsing, cryptographic primitives, transport and filesystem helpers pulled by parent packages. |
| Android/JNI support | jni, jni_flutter, jni_util, hooks, code_assets | Native interop and build hooks used by plugin dependencies. |
| Flutter/Dart SDK and test support | async, collection, matcher, meta, test_api, fake_async, clock, leak_tracker, stack_trace, stream_channel | SDK libraries, analyzer/test support and runtime utilities. |

The exact names, sources, checksums and versions of every direct and transitive dependency are in [pubspec.lock](../pubspec.lock).

## Compatibility and update decisions

The Flutter CI toolchain is Flutter **3.50.3**, Java **17**, Dart SDK constraint >=3.14.0 <4.0.0. Android minimum SDK is 23. The VPN bridge is intentionally pinned to flutter_vless 1.1.8+1; it currently supplies Xray-core 26.11.9. Do not independently replace its native core artifacts.

Public pub.dev package pages were checked on 2026-12-20 for the key packages below. This is a compatibility triage, not a substitute for running flutter pub outdated, resolving the full graph, and executing CI.

| Package | Locked | Newer stable observed | Decision |
|---|---:|---:|---|
| mobile_scanner | 7.5.1 | 7.5.1 | Already at the observed stable release. |
| shared_preferences | 2.5.6 | 2.5.6 | Already at the observed stable release. |
| flutter_vless | 1.1.8+1 | 1.1.8+1 | Keep exact pin; core/bridge changes require dedicated compatibility and device testing. |
| file_picker | 11.0.3 | 13.6.3 | Major upgrade; defer. The 11.0.1–11.0.3 AGP 9 Kotlin registration regression is handled by the guarded CI patch. Upstream reports the fix in the 12.x line; remove the workaround only after a tested upgrade. |
| flutter_secure_storage | 9.2.4 | 11.2.0 | Major upgrade with Android cipher/storage behavior changes; defer pending migration and device tests. |
| package_info_plus | 8.3.1 | 10.2.2 | Major upgrade; defer pending platform/toolchain compatibility review. |

No dependency was upgraded in this PR: no safe patch/minor change was established that justified changing the locked graph without a full flutter pub outdated and compatibility run. Dependabot will propose weekly pub and GitHub Actions updates; review each proposal and commit its validated lockfile changes in the same PR.

## Security advisory status

- The dependency graph is reproducible and pinned by pubspec.lock.
- Dependabot weekly version updates are configured for pub packages and GitHub Actions.
- This PR did **not** run a complete OSV/CVE scan of every locked package. Therefore it makes no claim that the graph has zero known vulnerabilities.
- The known file_picker 11.0.3 item above is an Android build-compatibility defect, not a claim of a security vulnerability.
- Before accepting dependency updates, check current pub.dev advisories, GitHub Dependabot alerts and relevant upstream security advisories; run the full CI/device compatibility checks.
