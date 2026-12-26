# Repository Cleanup Review

Updated: 2026-12-26

This review records cleanup findings from the current Native Android repository tree and source/reference checks. It is intentionally conservative: a file is not removed merely because it belongs to an older implementation.

## Current project shape

- Android app is Kotlin + Jetpack Compose under `native-android/`.
- Flutter/Dart is no longer part of the current application build.
- XTLS/libXray in-process is the active connection engine.
- Profile import, subscription parsing, persistence/migration, VPN service/session lifecycle, configuration conversion, tests, CI workflows and documentation remain active project areas.

## Confirmed cleanup decisions

### Keep

- `NativeImportHelpers.kt`: provides strict UTF-8 decoding and a wiping output buffer for profile import; security-related utility, not disposable boilerplate.
- UI drawable icons: reference search confirms icons are used by screens and components; no bulk icon deletion is justified.
- Migration fixtures/tests: required to protect existing user profile/database migration behavior.
- Gradle wrapper, dependency verification metadata, CI scripts and license notices: project reproducibility, validation and compliance files.

### Legacy runtime: do not prune piecemeal

The older Xray/tun2socks child-process + protected-socket broker implementation is marked transitional/deprecated in source and is not the active libXray direct-TUN connection path. However, the legacy runtime classes, service entry points and old Xray executable are still present for configuration validation / asset setup. Tests and runtime contracts cover these components.

Safe removal requires a dedicated cohesive migration:
1. Replace executable-based Xray config validation with an equivalent libXray/API-backed validation path, or explicitly retain the validator contract.
2. Replace or formally isolate the old AAR dependency currently used for executable/geodata resources.
3. Remove obsolete child-process, tun2socks, SCM_RIGHTS and broker wiring together with their tests/contracts.
4. Verify current in-process Xray startup, TUN FD integration, protection/socket behavior, ping and real traffic on device.
5. Run unit tests, Android build and migration checks before deleting the transitional tree.

## Review limits / next pass

This is a source/reference audit, not a claim that every Kotlin file has been exhaustively proven dead. No runtime data, signing material, user database, profile data, or device-only state is touched by repository cleanup.

The next safe pass should focus on duplicated responsibility and unused public/internal APIs across UI, profile conversion, subscription import, engine/session lifecycle, then make small removals only after repository-wide references and tests are checked.

## Additional documentation cleanup completed

Several pre-cutover audit and integration documents contained obsolete statements that Flutter was still the production app or VPN owner, or described the old build system as current. They were not deleted because they retain migration history, technical provenance or third-party license context. Instead, they now carry visible historical-scope notices and point readers to the current README, dependency inventory and cleanup review.

Updated historical-scope headers:
- `docs/PHASE0_AUDIT.md`
- `docs/PROJECT_AUDIT_2026-12-24.md`
- `docs/PROJECT_AUDIT_2026-12-25_NATIVE_ONLY.md`
- `docs/MAINTENANCE_REVIEW_2026-12-21.md`
- `docs/PROJECT_AUDIT_2026-12-25.md` (already marked historical)
- `docs/INFRASTRUCTURE_DEPENDENCY_AUDIT.md` (already marked historical)
- `docs/NATIVE_XRAY_RUNTIME_INTEGRATION_BLOCKERS.md`
- `docs/NATIVE_PROTECTED_SOCKET_BROKER_PROTOCOL.md`
- `docs/NATIVE_XRAY_RUNTIME_PROVENANCE_AUDIT.md`
- `native-android/docs/NATIVE_ENGINE_INTEGRATION_CONTRACT.md`
- Legacy Flutter-era `docs/THIRD_PARTY_NOTICES.md` and Native runtime research notices

A repository-wide reference search confirmed `NativeScreens.kt` had no declarations or source consumers; it was only a 2-line empty placeholder. It was safely deleted in commit `842613870102a84fc5b9aa5becb63f3903f4a6de`. No active behavior, resources, user data or signing identity was changed. Other source/runtime files remain pending deeper dependency proof; the active libXray path and legacy validator/geodata assets still have shared dependencies.


## Source cleanup pass — shared sensitive-buffer utility

The duplicate private `WipingByteArrayOutputStream` implementation in `NativeSubscriptionFetcher.kt` was removed. Subscription fetching now reuses the existing package-internal utility in `NativeImportHelpers.kt`, so both file import and subscription download share one credential-buffer wiping implementation. The change is recorded in commit `3cb0d2bdba419ca26e0c65b5e361cb3cb919dc7c`. This is a source-level refactor; unit tests and Android build have not been run in this cleanup session.


## Source reachability pass — orphan physical DNS helper

Repository-wide code and documentation search found `NativeXrayPhysicalDns.kt` referenced only by its matching unit-test file; no production caller or contract used it. The current libXray path uses `NativeLibXrayDnsProxy` + `AndroidPhysicalNetworkDnsResolver`, while the transitional broker shares that resolver interface. The unused alternate raw-query/fallback helper and its isolated test were removed in commits `06517da155a7e1d5b4c6b1e2124e81f1f2e58f9f` and `254a53efc8b3caeb541f3036bcd53ebfd09671e1`. This removes dead parallel DNS implementation rather than changing the active resolver. Build/tests still need to confirm compilation.


## MainActivity import cleanup

After screen composables were split into focused files, `MainActivity.kt` retained a large block of stale UI/scanner/validation imports. Removed 38 imports that had no remaining source use (commit `c16e8b6c96a6fb9c43ebadfb576813e9e3331854`). A follow-up preserved/re-added Compose `getValue`/`setValue` delegate extensions required by delegated state properties (commit `228e1952d8fd9cd8717027da15773eb9add84df4`). This is a compile-sensitive source cleanup and must be validated by the Android build; no build was run here.


## Application dependency-graph cleanup — unused legacy launcher instances

A source/reference search confirmed that `NexoAppContainer` created `NativeXrayRuntimeLauncher`, `NativeTun2SocksRuntimeLauncher` and their shared `NativeRuntimeChildProcess` supervisor without any consumer in the active UI or in-process libXray connection path. The unused launcher instances and supervisor construction were removed from the app graph in commit `b0afe366c8a4ff4e4b2881e2fa94ca79d75a893c`. Their implementation classes, service legacy entry points, assets and tests remain intact pending the coordinated legacy-runtime retirement described above. This avoids app-level dead construction without deleting compatibility or validation behavior. Build/tests have not yet run.


## Follow-up import audit — remaining UI files

A conservative import-usage scan was run across the extracted UI/action files. It flagged and removed three imports that appeared only in their own import declarations:
- `CardDefaults` from `NativeNetworkSettingsScreen.kt` (commit `178f604`)
- `OutlinedButton` from `NativeProfilesScreen.kt` (commit `18d585f`)
- `TextButton` from `NativeSettingsScreen.kt` (commit `8177918`)

The same scan found five stale imports in `MainActivity.kt` (`Row`, `Button`, `Card`, ML Kit `Barcode`, and coroutine `Flow`), removed in commit `aa735fc`. Compose state delegate extension imports `getValue`/`setValue` were deliberately preserved because they are required by delegated state syntax despite often appearing only once. This is a text-level import audit; compiler validation is still pending.

## Dependency-boundary pass — legacy Xray AAR status clarified

The Android Gradle dependency declaration now explicitly labels `dev.tfox.fluttervless:xray-android:26.11.9-protect1` as a transitional legacy AAR, not the active VPN engine. Current remaining uses are the executable-based config validator and bundled GeoIP/GeoSite assets; therefore removing the dependency now would break retained behavior. The comment also records the required prerequisite for retirement: replace those consumers first. Commit: `bc9e3c194d1297c6040c275a736b32b6c07d36a9`.

This pass found no additional file safe to delete based solely on repository-level evidence. Legacy classes/tests, native libraries, Room schema/migration fixtures, profile encryption, signing configuration, and workflow behavior remain protected. The next meaningful reduction is a coordinated legacy-validator/geodata migration, not more speculative pruning. Gradle build and tests have not been run during this cleanup pass.

## Cleanup pass wrap-up

The 2026-12-26 conservative cleanup pass is complete at the source-review level. The current tree was rechecked for stale `NativeScreens.kt` references, obvious TODO/FIXME markers, old runtime launcher construction in the app graph, duplicate import helpers, and the legacy Xray dependency boundary. The infrastructure audit now correctly states that screens live in focused source files and the empty placeholder has been removed.

No further deletion was justified by the evidence collected in this pass. Historical migration/audit documents, transitional runtime classes and their tests, AAR/geodata dependencies, database schemas and migration fixtures, profile secret handling, native runtime libraries, Gradle wrapper/verification metadata, and CI/release workflows are retained intentionally. This is a completed conservative cleanup review—not a claim that the repository has undergone a full compiler-backed dead-code analysis.

**Validation still required before treating the cleanup as build-verified:** run the repository's manual Android build and unit-test workflow, then confirm app install, profile/subscription import, VPN connect/disconnect, and existing user-data migration on device. No workflow was dispatched and no APK/artifact/release was created during this pass.


## Final stable 5.4.0 readiness review — 2026-12-26

Reviewed the current mainline release/build configuration and prepared a focused 5.4.0 candidate branch. This is a configuration/documentation review; no APK was built and no release was published.

### Checks reviewed

- Native-only repository guard is part of the manual validation workflow; debug compile, packaged runtime/manifest/deep-link/package-visibility checks and unit tests run before the release job.
- Release is manual opt-in only (`publish_release=false` by default); signed APKs and SHA-256 file are uploaded to GitHub Release assets, not Actions artifacts.
- Production package ID remains `com.nexo.nexo_vpn`; debug uses `.native` suffix. Permanent signing secrets remain required and unchanged.
- Release channel/tag format and exact changelog section are validated; beta is marked prerelease. No tag/release was created in this review.
- Pinned libXray archive SHA-256, AAR class/ABI validation and legacy Xray/geodata dependency checks remain present.
- Updated candidate metadata to 5.4.0 with fallback versionCode 35; release workflow now computes `GITHUB_RUN_NUMBER + 34`, exceeding the current candidate baseline 34 from run number 1 onward.
- Refreshed the release guide from stale beta.3 instructions to the latest beta.5 and the planned stable target v5.4.0.

### Outstanding release blockers

1. Run the manual Android validation workflow on the exact PR merge commit; verify compile, all repository/runtime/manifest checks and unit tests are green.
2. Install the signed candidate on a physical device over the existing production installation and verify signature continuity, upgrade behavior, preserved profiles/settings, import/subscription refresh, VPN connect/disconnect, DNS/routed traffic, app exclusions, network handover and recovery.
3. Confirm the generated release versionCode is greater than the version installed on the target devices and confirm all four permanent signing secrets work.
4. Inspect the final signed APK set and checksums from the release workflow before publishing the draft.
5. Only after acceptance, merge the PR and run the stable workflow for `v5.4.0` with `publish_release=true`.

This review does not certify the app as production-stable: CI and real-device acceptance are still outstanding.
