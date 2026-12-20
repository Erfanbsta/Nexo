# Nexo Repository Maintenance Review

**Review baseline:** `main` at `14233446c808f2c8dba877deb9001eae79c21556`  
**Review date:** 2026-12-21  
**Scope:** Repository structure, Flutter/Dart source, service boundaries, theme/UI consistency, persistence, parser/subscription logic, VPN lifecycle, tests, Android generation and CI scripts.  
**Limitations:** Static source review via GitHub; no local Flutter SDK/build environment or physical Android device was available. This is not a network leak test or Android 17 acceptance report.

## Immediate findings addressed in this maintenance PR

### Legacy settings colors were not fully theme-aware
The new `NexoColors` ThemeExtension existed, but the shared iOS-style settings widgets and several Settings pages still referenced global fixed colors. This could produce inconsistent accent, status and navigation colors in Dark Mode or after theme-token adjustments.

**Changes:** Shared settings tiles now resolve default accent, press overlay, value/chevron color, switch success tint and back-button accent from the active theme. Settings root, DNS and Routing use semantic theme colors rather than hardcoded legacy blue/green/orange/red values. Widget tests cover Light and Dark accent behavior and semantic switch/back colors.

### Subscription reconciliation could preserve an invalid selected profile ID
When the persisted selected ID was stale and did not match any current profile, refresh could leave that invalid ID untouched. This could leave the app with no effective selection even after successful reconciliation.

**Changes:** Reconciliation now preserves the selected ID only when it still exists in the resulting profile list; otherwise it selects the first refreshed profile. A regression test covers the stale-ID case.

## Remaining code-quality and validation priorities

### High — Home screen responsibility and size
`lib/screens/nexo_home_page.dart` is roughly 1,945 lines / 73 KB. It combines lifecycle setup, deep-link queue processing, profile persistence/recovery, import, subscription refresh, VPN actions, delay probes, settings save callbacks, and UI composition. Existing service seams are useful, but Home remains the largest maintenance hotspot. This PR begins the cleanup by moving deep-link and insecure-subscription confirmation dialogs into `lib/widgets/import_confirmation_dialogs.dart`; Home is still about 1,870 lines after that extraction.

**Next:** Extract UI sections and orchestration responsibilities in small, behavior-preserving slices. Add focused tests before moving lifecycle or persistence behavior.

### High — VPN engine behavior needs device validation
`VpnService` has an engine abstraction, operation guards, connect/stop timeouts, and event-driven state. CI tests cannot establish native Android event ordering or prove traffic routing.

**Still needs:** long sessions, process/activity recreation, sleep/wake, network changes, Always-on/lockdown, DNS, IPv4/IPv6, reconnect, real delay, and Split Tunneling checks on the target Android device.

### Medium — Profile storage recovery and failure UX
Encrypted storage and an encrypted unreadable-data backup exist. Recovery is user-confirmed and preserves the backup, but failure and partial-data scenarios should be reviewed further for clear user messaging, recoverability, and no accidental overwrite.

**Still needs:** tests for backup write failure, restore failure, repeated recovery, corrupt backup, and save interruption between profile list and selected-ID writes.

### Medium — Parser and subscription edge cases
Parser and download code already validates supported schemes, generated Xray JSON shape, HTTPS/HTTP consent, redirect policy, host-scoped certificate bypass, response size, timeout and User-Agent. Subscription reconciliation protects against empty and unexpected shrink responses and preserves profile metadata.

**Still needs:** fixtures for malformed/partially valid bulk input, encoding edge cases, duplicate profile identities, redirect loops and cross-host certificate behavior; ensure provider failures never cause unintended profile deletion.

### Medium — Settings and UI boundaries
Settings pages are separated, but Settings root still owns a significant amount of navigation and preference orchestration. Some large UI files contain dense inline composition and callback wiring.

**Next:** Extract repeated presentation patterns and reduce callback/State coupling while retaining existing capabilities and accessibility.

### Medium — Android generated project / patch scripts
The Android project is generated in CI and then modified by guarded scripts. This is maintainable only if Flutter/plugin upgrades keep script markers and output verification current.

**Still needs:** continue testing script idempotence and generated manifest/Gradle output after dependency/toolchain changes; keep patch assumptions documented and fail closed.

### Low/Medium — test coverage quality
The repository already has service, model, parser, storage, reconciliation, lifecycle and widget tests. Remaining value is in failure-path, race, disposal, theme, narrow-screen, text-scale and interaction coverage rather than adding superficial test count.

## Validation boundary
- Main CI baseline before this PR: success at commit `14233446c808f2c8dba877deb9001eae79c21556`.
- This PR's Analyze, tests and generated Android APK validation must be confirmed from its GitHub Actions run.
- Local `flutter analyze`, `flutter test`, local APK build and real-device checks were not run during this review.
- No release build/signing or device/network behavior is certified by this static review.
