# Nexo Phase 0 — Repository Audit

**Audit date:** 2026-12-19  
**Audited baseline:** `main` at `c7619a9a3d1c83528590a54037c300e926a3f08a` (Nexo 3.2.0+25)  
**Scope:** Static repository review, CI/release workflow review, dependency and test inventory. This is not a device/network penetration test or a replacement for Android 17 hands-on validation.

## Executive summary

The repository is a Flutter/Dart Android VPN client using the pinned `flutter_vless 1.1.8+1` integration and Xray runtime. The current main branch is green on the latest recorded Android Build workflow (run 50450653337 / run number 382). The app keeps imported profile data in encrypted storage, documents the sensitive-data rationale for disabling Android backup, and has bounded subscription download behavior and a set of lifecycle, storage, parser, reconciliation, routing, and UI regression tests.

No new runtime dependency, engine upgrade, storage-format migration, or broad architecture rewrite is justified by this Phase 0 review. Those would expand risk and belong in a targeted later phase with compatibility and device validation.

## Repository and baseline

- Repository: [Erfanbsta/Nexo](https://github.com/Erfanbsta/Nexo)
- Default branch: `main`
- Baseline commit: `c7619a9a3d1c83528590a54037c300e926a3f08a`
- App version: `3.2.0+25`
- Repository is public and the connected GitHub integration reports admin/maintain/push permissions.
- Generated Android platform files are intentionally not tracked. CI generates Android project files, configures VPN integration, patches plugin/build metadata, and verifies the merged manifest. This audit therefore reviewed the generator and CI scripts rather than a committed `android/app/src/main/AndroidManifest.xml`.
- The repository contains numerous older feature, release, audit, and roadmap branches. They were left untouched; this PR is based directly on current main, not an old branch.

## Areas reviewed

### App and runtime
- Flutter/Dart application entry and Home screen lifecycle wiring.
- VPN connection controller and the service/engine abstraction.
- Connect, disconnect, initialize, status listener, delay probe and local state reset surfaces.
- Settings repository and storage service.
- Server profile model and repository.
- Configuration parser and subscription download flow.
- Subscription reconciliation and metadata retention.
- DNS profile customization and routing profile customization.
- Split-tunnel settings and app package visibility workflow.
- Current UI/design tokens and settings-page structure.

### Build, dependency and release
- `pubspec.yaml` and committed `pubspec.lock`.
- Flutter SDK pin in CI (3.50.3), Java 17 and Ubuntu 24.04 build runner.
- Android project generation and `flutter_vless` setup/doctor calls.
- `file_picker 11.0.3` AGP 9 Kotlin registration workaround.
- Native VPN notification branding patch.
- Launcher icon, app label, backup disabling and package-visibility manifest transformations.
- Release tag/version/changelog checks, permanent signing secret validation, APK split/universal build and artifact/release publication gates.
- Strict lockfile resolution in the Android build workflow.

### Tests and CI
- Parser malformed-input and import tests.
- Storage encryption/migration and migration failure coverage.
- Subscription reconciliation and edge-case tests.
- VPN lifecycle, controller ownership/disposal, reset and recovery tests.
- Routing/DNS customizer tests.
- Settings, split-tunnel, connection control and server widget tests.
- Latest main push workflow: [Run 50450653337](https://github.com/Erfanbsta/Nexo/actions/runs/50450653337) — completed successfully.
- Main commit combined status endpoint returned no individual status entries; the workflow-run result above is the positive evidence.

## Positive findings / existing guardrails

- Dependency versions and lockfile are committed; CI uses `flutter pub get --enforce-lockfile` to detect drift.
- Runtime engine and secure-storage dependencies remain pinned rather than being upgraded without API and data migration evidence.
- Profile/settings persistence uses `flutter_secure_storage` with Android encrypted shared preferences; legacy plaintext migration verifies the secure copy before removing the old entry.
- Unreadable or partially malformed profile data is backed up in encrypted storage and logged without printing profile contents.
- Subscription fetch enforces HTTPS unless the user explicitly opted into HTTP, rejects URL userinfo, caps response size, applies timeouts and redirect limits, and scopes certificate-bypass consent to the original host.
- Subscription reconciliation rejects empty results and large unexpected shrinkage and retains local identity/metadata where matching is unambiguous.
- Routing validation rejects empty matchers and preserves imported rules/outbounds when applying custom rules.
- CI disables Android backup for credential-bearing profiles, removes broad `QUERY_ALL_PACKAGES` visibility in favor of launcher intent queries, and checks the merged manifest.
- Release workflow checks tag/version/changelog consistency and requires permanent signing secrets; no automatic release on every main merge.
- README appropriately warns that parser/import support does not guarantee runtime compatibility or anonymity.

## Findings and follow-up priorities

### P0 / P1 — No confirmed blocking defect from this static pass

No exploitable or release-blocking defect was confirmed in the reviewed source and workflow paths. This is a bounded static audit result, not a guarantee of absence of defects.

### P2 — Storage recovery UX and preservation semantics

The storage layer preserves raw unreadable/partially malformed profile data in a separate encrypted backup and returns readable profiles (or an empty list) to the app. A later normal save writes the currently loaded profile list; the backup key remains separate and there is no user-facing recovery/export flow identified in this pass. This is safer than silently discarding the raw payload, but recovery and backup replacement behavior should receive focused tests and a deliberate UX/API decision in the storage-hardening phase. No data migration or storage behavior change was made here.

### P2 — VPN lifecycle needs device-level confirmation

Unit tests cover the service/controller lifecycle, timeout and recovery paths, but native status event ordering, Android VPN permission/process recreation, stop timeout behavior, Always-on VPN interaction, and long-running tunnel stability require real-device/network validation. They cannot be certified from GitHub source or CI alone.

### P2 — Subscription and engine compatibility

The parser delegates profile conversion and runtime config generation to the pinned `flutter_vless` package. This keeps the integration maintainable but means protocol edge-case support and Xray behavior depend on that package/core. No dependency upgrade was made. Add compatibility fixtures and run server/device tests before changing the engine version.

### P2 — Generated Android project and patch scripts

The Android project is generated in CI, so native manifest/Gradle state is determined by Flutter and the pinned plugin tooling plus Nexo's guarded scripts. The scripts generally fail closed on unexpected source markers; maintain this behavior and verify generated outputs whenever Flutter, AGP, or plugin versions change. Local build steps are documented, but CI remains the canonical signed-release path.

### P3 — Repository branch housekeeping

Many stale branches exist from prior phases, fixes, releases and audits. They were not deleted or rewritten because branch ownership and retention are user-controlled. Review and prune them separately if desired; this is not a code-quality defect and does not block the audit.

## Recommended roadmap after Phase 0

1. **Phase 1 — Quality, security and infrastructure:** targeted tests for storage backup/recovery and failure paths; safe logging review; subscription reconciliation invariants; shared theme/color architecture; CI/test quality and docs.
2. **Phase 2 — UI/UX:** continue only after Phase 1 guardrails and current device-test feedback.
3. **Phase 3 — VPN engine/network:** verify real delay semantics, DNS/routing behavior, lifecycle recovery, IPv4/IPv6 and Android 17/Always-on behavior on device before engine upgrades.
4. **Phase 4 — Profiles/subscriptions:** complete import/export, metadata-preserving refresh, duplicate handling and recovery flows with regression coverage.
5. **Later phases:** advanced routing/protocol features, diagnostics and release hardening, gated by actual core/API capability and device validation.

## Changes made by this audit PR

- Adds this audit report and records the baseline, review scope, confirmed guardrails, risk areas and next-phase recommendations.
- No app behavior, dependency version, storage schema, signing identity, Android application ID, or release version is changed.
- No branch is merged, no release is created, and no secret or signing artifact is added.

## Validation status

- GitHub source and tree review: completed against the recorded main SHA above.
- Main Android Build workflow: previously completed successfully (run 50450653337).
- Local Flutter analyze/test/build: not run from this GitHub-only editing session.
- PR CI: expected to validate the audit-only documentation change after PR creation.
- Manual Android 17 / Samsung Galaxy A55 validation: remains with the project owner.
