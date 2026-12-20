# Nexo Repository Maintenance Review

**Review baseline:** `main` at `1fcddb7bf42dcee18bff8bfe6aa0a51eacc73358`  
**Review date:** 2026-12-21  
**Scope:** Repository structure, Flutter/Dart source, service boundaries, theme/UI consistency, persistence, parser/subscription logic, VPN lifecycle, tests, Android generation and CI scripts.  
**Limitations:** Static source review via GitHub; no local Flutter SDK/build environment or physical Android device was available. This is not a network leak test or Android 17 acceptance report.

## Changes already merged in PR #138

### Legacy Settings colors are theme-aware
The shared iOS-style settings widgets and Settings pages now use semantic theme colors instead of fixed legacy colors for accent, press overlay, values/chevrons, switch success tint and back-button accent. Widget tests cover Light/Dark accent behavior and semantic switch/back colors.

### Subscription reconciliation repairs stale selected profile IDs
The selected ID is preserved only when it exists in the reconciled result. If the persisted ID is stale, reconciliation selects the first refreshed profile. A regression test covers the stale-ID case.

The changes above are already part of the audited main commit. They are not changes proposed by this Phase 0 documentation PR.

## Remaining code-quality and validation priorities

### High — Home screen responsibility and size
`lib/screens/nexo_home_page.dart` still combines lifecycle setup, deep-link queue processing, profile persistence/recovery, import, subscription refresh, VPN actions, delay probes, settings callbacks and UI composition.

**Next:** Extract cohesive responsibilities in behavior-preserving slices. Add focused tests before moving lifecycle or persistence behavior.

### High — VPN engine behavior needs device validation
CI tests cannot establish native Android event ordering or prove traffic routing.

**Still needs:** long sessions, process/activity recreation, sleep/wake, network changes, Always-on/lockdown, DNS, IPv4/IPv6, reconnect, real delay and Split Tunneling checks on Android 17 target hardware.

### Medium — Profile storage recovery and failure UX
Encrypted storage and an encrypted unreadable-data backup exist. Recovery and backup preservation need focused tests for backup-write failure, restore failure, repeated recovery, corrupt backup and interrupted saves.

### Medium — Parser and subscription edge cases
Existing code validates supported schemes, generated Xray JSON shape, HTTPS/HTTP consent, redirect policy, host-scoped certificate bypass, response size, timeout and User-Agent. Reconciliation protects against empty and unexpectedly shrunken results and preserves metadata.

**Still needs:** fixtures for malformed/partially valid bulk input, encoding edge cases, duplicate profile identities, redirect loops and cross-host certificate behavior.

### Medium — Settings and UI boundaries
Settings pages are separated, but Settings root still owns navigation and preference orchestration. Some UI files contain dense inline composition and callback wiring.

**Next:** Extract repeated presentation patterns and reduce callback/state coupling while retaining capabilities and accessibility.

### Medium — Android generated project / patch scripts
The Android project is generated in CI and modified by guarded scripts. Continue checking script idempotence and generated manifest/Gradle output after Flutter, AGP or plugin changes.

### Low/Medium — Test coverage quality
Prioritize failure-path, race, disposal, theme, narrow-screen, text-scale and interaction coverage over superficial test-count growth.

## Validation boundary

- Audited main commit: `1fcddb7bf42dcee18bff8bfe6aa0a51eacc73358`.
- Android Build run 515 for this commit: successful.
- Local `flutter analyze`, `flutter test`, local APK build and real-device checks were not run during this review.
- No release signing or device/network behavior is certified by this static review.
