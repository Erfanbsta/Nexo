# Nexo Phase 0 — Repository Audit

> **Historical record (2026-12-21):** This audit describes the Flutter/Dart-era repository and is retained for migration history only. Its app architecture, file counts, build instructions and CI status are obsolete for the current Native Android-only project. Use the current [README](../README.md), [Native-only audit](PROJECT_AUDIT_2026-12-25_NATIVE_ONLY.md), and [cleanup review](REPOSITORY_CLEANUP_REVIEW_2026-12-26.md) as current references.

> **Historical record (2026-12-21):** This audit describes the Flutter/Dart-era repository and is retained for migration history only. Its app architecture, file counts, build instructions and CI status are obsolete for the current Native Android-only project. Use the current [README](../README.md), [Native-only audit](PROJECT_AUDIT_2026-12-25_NATIVE_ONLY.md), and [cleanup review](REPOSITORY_CLEANUP_REVIEW_2026-12-26.md) as current references.

# Nexo Phase 0 — Repository Audit

**Audit date:** 2026-12-21  
**Original audit baseline:** `main` at `a6ff2c47a745f7be290a9fb212194dca7c0b5d7a` (Nexo `4.0.0+29`)  
**Previous source baseline reviewed:** `1fcddb7bf42dcee18bff8bfe6aa0a51eacc73358`  
**Method:** Static source, repository tree, workflow, dependency and GitHub Actions review. This is not a penetration test, OSV/CVE scan, local SDK run, traffic-leak test or physical-device acceptance test.

## Executive summary

Nexo is currently a Flutter/Dart Android VPN client. Its main application logic is split into models, repositories, services and widgets, but the Home screen remains a large orchestration hotspot. VPN execution is delegated through the pinned `flutter_vless 1.1.8+1` integration; the README identifies its Android runtime as based on official XTLS/Xray-core `v26.11.9`.

The repository has useful guardrails: encrypted local profile/settings storage, verified legacy migration, preservation of unreadable profile data, bounded subscription downloads, conservative subscription reconciliation, explicit VPN lifecycle states, generated-Android verification scripts, and 35 committed test files.

**No confirmed release-blocking source defect was established by this static audit.** That is not a claim that the app is defect-free. The most important unverified areas are real Android VPN behavior, actual packet/DNS routing, storage recovery on a real upgrade, and the exact native Xray integration contract needed for the Kotlin migration.

**Phase 0 closeout decision (2026-12-21): accepted for roadmap progression with deferred risks.** The static repository audit and CI baseline are complete. Physical-device testing is explicitly deferred and is not a current phase gate. A full lockfile/SBOM advisory scan, exact native Xray AAR/API/checksum verification, and the branch-protection/governance decision remain recorded follow-up risks; they must be addressed before the relevant native-engine or production-release gates, not by reopening this phase.

## Repository baseline

- Repository: [Erfanbsta/Nexo](https://github.com/Erfanbsta/Nexo)
- Default branch: `main`
- Current audited commit: `4ed6b851869a18326527d8bc2e0bdc7393e60600`
- App version: `4.0.0+29`
- PR #139 (documentation audit refresh) was merged into this baseline.
- [Android Build run 517](https://github.com/Erfanbsta/Nexo/actions/runs/50682399867) for the current main commit completed successfully.
- PR validation run 516 also completed successfully and included the unsigned Release-variant APK build.
- Run 517 was a push-to-main validation run: it passed analysis, Flutter tests, Android generation/configuration, merged-manifest checks and VPN doctor checks; it did **not** build an APK.
- The repository contains 104 tracked files in the inspected tree, including 35 test files. No `android/` source files are tracked.
- Android project files are generated in CI with Flutter 3.50.3 and Java 17, then modified by repository scripts. The generated project is therefore a build artifact, not the checked-in native source of truth.

## Architecture and feature inventory

### Application layers

- **UI:** `lib/screens/` and `lib/widgets/`; Home owns most app-level orchestration, while Settings has dedicated pages and shared iOS-style settings widgets.
- **Domain/data models:** `ServerModel`, appearance preferences and ping result models.
- **Repositories:** `ServerProfileRepository` and `AppSettingsRepository` separate persistence access from parts of the UI.
- **Services:** configuration parsing/import, secure storage, subscription reconciliation, VPN lifecycle/controller, DNS/routing customization, deep-link queue and profile filtering.
- **Platform/runtime:** Flutter method/event-channel integration through `flutter_vless`; Android VPN service and Xray runtime are supplied by that dependency.
- **Build integration:** generated Android project plus guarded Python scripts for deep links, package visibility, plugin Gradle workaround and VPN notification branding.

### Existing user-facing capabilities to preserve during migration

- Profile create/import, manual entry, clipboard, QR and file import; QR export; duplicate, rename, group, favorite, search, sort and delete.
- VLESS, VMess, Trojan, Shadowsocks, SOCKS and Hysteria2 share-link parsing; supported Clash/sing-box/Xray import paths; WireGuard import through supported container formats.
- Subscription download, custom User-Agent, refresh and conservative profile reconciliation.
- Connect/disconnect, engine status, session duration and traffic counters, active connection delay and per-profile delay probes.
- DNS presets/custom DoH, routing rules and per-app split tunneling.
- Quick Tile and engine options exposed by the pinned integration.
- Deep-link share intents, app notification branding, appearance/accessibility settings and secure local persistence.

Import recognition does not guarantee every option in every third-party profile is supported by the runtime. Runtime compatibility must remain a separately tested acceptance item.

## Confirmed strengths

### Storage and privacy

- Profile data and VPN-related preferences use `flutter_secure_storage`; ordinary preferences use `shared_preferences`.
- Legacy plaintext values are deleted only after a secure write is read back and verified.
- Malformed or partially unreadable profile payloads are retained in an encrypted recovery key before the loader returns an empty/partial list.
- The build workflow sets Android `allowBackup=false` because profile links may contain credentials.
- Deep-link confirmation is designed to display only protocol and endpoint information, not credentials or URI query/fragment data.
- App discovery for split tunneling removes broad `QUERY_ALL_PACKAGES` and `REQUEST_DELETE_PACKAGES` permissions and verifies launcher-only package visibility.

### Subscription and parser safety

- Subscription URLs require HTTPS by default; HTTP requires explicit consent.
- URL userinfo is rejected; HTTPS-to-HTTP redirects are rejected even if HTTP was opted into for the original URL.
- Downloads use timeout and response-size bounds, a redirect limit, and close the HTTP client in a `finally` block.
- Certificate bypass, when explicitly enabled, is scoped to the original subscription host; it is not silently expanded to redirected hosts.
- Empty subscription results and unexpectedly large profile shrinkage are rejected to avoid accidental deletion.
- Reconciliation preserves identity and user metadata only when matching is sufficiently unambiguous; insecure transport consent is retained only for an unchanged generated configuration.

### VPN lifecycle

- `VpnService` exposes explicit disconnected/connecting/connected/disconnecting states.
- The service reports connected only after an engine status event; connect and disconnect operations have guards and timeouts.
- A stop request is not treated as proof that the native tunnel stopped; timeout preserves a disconnecting state instead of falsely reporting disconnected.
- Error messages sanitize configuration links before displaying/logging them.
- Engine abstraction and lifecycle tests provide a seam for testing state transitions without a live Android tunnel.

### CI and release controls

- The build workflow pins Flutter 3.50.3 and Java 17, enforces the committed lockfile, runs Dart analysis and Flutter tests, generates Android, verifies plugin patch idempotence, validates merged manifest state and runs the VPN doctor.
- Pull requests compile an unsigned/debug-signed Release variant and upload a short-lived test artifact.
- Main-branch pushes validate but do not publish APKs.
- Release publishing is isolated in a job with `contents: write`; signing secrets are required and the stable application ID is asserted before signing.
- Release artifacts include ABI-specific and universal APKs plus SHA-256 checksums.

## Findings and risks

### High — Real VPN behavior is not established by CI

CI and unit/widget tests cannot prove Android VPN permission behavior, process/service recreation, native event ordering, packet routing, DNS behavior or absence of traffic leaks.

**Required owner-run matrix on the target Samsung / Android 17 device:**
1. First connect, permission denial/approval, disconnect and repeated reconnect.
2. Long session, screen off/sleep/wake, app background/foreground, activity recreation and process termination/relaunch.
3. Wi-Fi to mobile data and mobile data to Wi-Fi transitions.
4. Android Always-on VPN and lockdown interactions.
5. DNS presets/custom DoH, IPv4 and IPv6 behavior, and routing rules.
6. Split tunneling with included/excluded apps.
7. Notification title/icon/status consistency, Quick Tile, real delay and traffic counters.
8. Import from clipboard, file, QR, manual entry and external share intent; subscription refresh.
9. Upgrade/install over an existing signed build and verify profiles/settings remain readable.

Record Android version, device, Nexo version, result and any failure for each case. Do not use production credentials in shared logs or screenshots.

### High — Native migration has no checked-in Android implementation yet

There is no tracked `android/` directory or Kotlin application source in the repository. The Android VPN service and Xray runtime are currently delivered through the pinned `flutter_vless` integration. A Kotlin/Compose migration cannot simply replace the Flutter UI and assume the current native engine is independently reusable.

**Required before engine migration:** inspect the exact AAR/native artifacts and their licenses, identify the supported Xray start/stop/configuration API, determine how the TUN file descriptor is acquired and transferred, document ABI packaging and lifecycle ownership, and build a minimal Kotlin proof-of-concept that connects and disconnects without relying on Flutter. Do not assume tun2socks is required or that the current plugin exposes a stable public native API; verify the actual runtime contract.

### High — Home screen responsibility and size

`lib/screens/nexo_home_page.dart` remains a large stateful screen combining lifecycle setup, deep-link processing, profile persistence/recovery, imports, subscriptions, VPN actions, delay probes and UI composition.

**Recommendation:** stabilize behavior first, then extract one cohesive responsibility at a time behind tested service/repository contracts. Avoid a broad rewrite during stabilization.

### Medium — Storage recovery and persistence atomicity

Encrypted recovery preservation exists, but failure-path coverage remains incomplete for backup-write failure, corrupt backup, repeated restore, interrupted saves and selected-profile persistence. `ServerProfileRepository.save` persists the profile collection and selected ID as separate writes; failure between them should be tested and recovery behavior documented.

Do not change storage keys/schema or secure-storage versions until upgrade/restore compatibility has been tested against real prior app data.

### Medium — Parser and subscription edge cases

Existing tests cover several malformed formats and redirect rules, but additional fixtures are warranted for partially valid bulk imports, encoding boundaries, duplicate canonical identities, redirect loops, certificate exceptions across redirect hosts and provider failures that must not remove local data.

### Medium — Repository workflow governance

- The `main` branch currently reports branch protection disabled and no required status checks.
- `refresh-lockfile.yml` has a write-enabled job that commits a resolved lockfile directly to `main` after validation instead of proposing a PR.
- This makes the lockfile workflow an intentional exception to normal review and means a future ruleset must account for it or change the workflow to open a PR.
- The Android Build workflow runs the full validation pipeline for every PR, including documentation-only changes. This is reliable but may spend unnecessary CI time; consider path-aware validation or a lightweight docs check only if it can be implemented without weakening code-change gates.

No repository settings or workflow behavior were changed during this audit.

### Medium — Generated Android project and patch scripts

The scripts are guarded and CI checks idempotence for deep-link and File Picker patches. However, the File Picker workaround is tied to exact version `11.0.3` and expected source text; the notification patch also depends on matching upstream Kotlin source. Flutter/AGP/plugin upgrades must validate these assumptions and fail closed when upstream changes.

### Low/Medium — Test scope

There are 35 committed test files covering models, services, screens, theme and widgets. The tree has no dedicated `integration_test/` suite. The existing suite is useful but does not replace device-level tests for native VPN behavior, process death, real traffic or upgrade persistence.

## Security review boundary

- Static review covered secure storage use, migration ordering, backup policy, URL/redirect/certificate behavior, logging/error sanitization, package visibility and release-secret handling.
- The inspected application logs use generic recovery/status messages; the VPN error path strips configuration URI strings. This is a source-level observation, not proof that every native dependency avoids sensitive logging.
- No current OSV/CVE scan, GitHub Dependabot alert review, third-party native binary audit, penetration test or traffic-leak test was performed in this session.
- `SECURITY.md` documents responsible reporting and asks users not to publish credentials or production profiles.
- No project-level LICENSE file is present; third-party notices do not grant a license to the Nexo application itself.

## Phase 0 exit assessment

| Area | Status | Evidence / remaining action |
|---|---|---|
| Repository structure and baseline | Reviewed | Current main commit and tracked tree inspected |
| Dependency manifest and lockfile | Reviewed | `pubspec.yaml`, `pubspec.lock`, dependency inventory |
| CI baseline | Passed | Main run 517; PR run 516 also passed |
| Core source/service boundaries | Static review complete | Flutter/Dart sources and service boundaries inspected |
| Existing test inventory | Reviewed | 35 test files; no dedicated integration_test suite |
| Storage/parser/subscription safeguards | Static review complete | Source and focused tests inspected; further failure fixtures remain |
| Android generation and build scripts | Static review complete | Workflow and scripts inspected; native generated output not independently rebuilt here |
| Branch governance | Risk identified | Branch protection disabled; lockfile workflow writes directly to main |
| Native Xray migration feasibility | Not proven | Requires AAR/API/TUN-FD inspection and Kotlin proof-of-concept |
| Local analyze/test/build in this session | Not run | CI evidence is available; no local SDK execution |
| Android 17 physical-device matrix | Outstanding | Owner-run manual validation required |
| Current CVE/OSV and native binary scan | Outstanding | Must be reviewed before phase gate closure |
| Traffic/DNS leak test | Outstanding | Must be performed on target device/network |

## Phase 0 gate

**Phase 0 remains open.** The static audit and CI baseline are complete enough to guide stabilization, but the phase gate is not passed until:
1. The target-device VPN/upgrade acceptance matrix is completed or each untestable item is explicitly accepted as a known risk.
2. Current dependency advisories and the pinned native Xray/plugin artifacts are reviewed.
3. The native migration proof-of-concept scope and technical unknowns are documented before any engine replacement work.
4. The workflow governance risks (branch protection and direct-to-main lockfile automation) have an agreed disposition.

Phase 1 must not start merely because this report is merged. No application code, dependency, storage schema, signing or release changes are proposed by this documentation update.

## Changes in this audit update

- Moves the baseline to the actual current main commit after PR #139.
- Records the latest main CI run and the separate PR Release-variant build result.
- Adds the native migration readiness, test inventory, workflow governance and security boundaries.
- Distinguishes completed static review from outstanding device/security validation.


## Phase 0 closeout follow-up — 2026-12-21

### Post-merge CI

- PR #140 was merged as commit `a6ff2c47a745f7be290a9fb212194dca7c0b5d7a`.
- Main push workflow run 519 completed successfully: Dart analysis, Flutter tests, Android project generation, merged-manifest/package-visibility checks and VPN doctor all passed.
- This push run intentionally did not build an APK and did not publish a release. PR run 516 remains the evidence for unsigned Release-variant APK compilation.

### Targeted advisory review (not a full SBOM scan)

- Xray-core `v26.11.9` is later than the advisory's patched floor `v26.7.11` for GHSA-5wf9-h793-w73c. The reported issue concerns a specific `pinnedPeerCertSha256` CA-pinning path; this version comparison does not prove every runtime patch or configuration is safe.
- `file_picker 11.0.3` is outside CVE-2026-38093's affected range (versions through `10.3.10`).
- Upstream mobile_scanner has a GitHub `v7.5.2` release with a CameraX stop/dispose race fix. The package index inspected during this review still listed `7.5.1` as the latest stable Pub.dev version, so do not change the lockfile to an unpublished/unresolvable version. Re-check Pub.dev before the next dependency batch and upgrade once 7.5.2 is actually available there.
- Targeted searches did not establish a matching advisory for the other direct dependencies. This is not equivalent to a complete OSV scan of every locked transitive package or a review of GitHub Dependabot alerts.

### Native Xray/TUN feasibility — preliminary, not a PoC

- The pinned Dart package is `flutter_vless 1.1.8+1`; its 1.1.8 changelog says the native runtime was updated to Xray-core `26.11.9`.
- The upstream Android runtime guide describes a separately published Maven AAR, `dev.tfox.fluttervless:xray-android:26.11.9-protect1`, containing `libxray.so` and `libtun2socks.so`; it documents socket-based TUN-FD transfer using Unix sockets/SCM_RIGHTS and protected socket handling.
- This makes a Kotlin-native migration technically plausible, but does not establish a supported public Kotlin API for launching/stopping the runtime independently of the plugin. The exact resolved AAR coordinate/checksum and wrapper API used by this repository still need to be captured from a generated Android build.
- Phase 3 PoC acceptance criteria: (1) pin and verify the exact AAR/POM/checksums and all required ABIs; (2) inspect the AAR/JAR public classes and native exports; (3) identify documented, supported start/configure/stop entry points or prove that a small maintained bridge is required; (4) create a Kotlin `VpnService` that obtains the Android TUN descriptor, transfers/owns it correctly, starts Xray and tun2socks, and tears down deterministically; (5) prove socket protection, DNS, IPv4/IPv6 routing, app allow/deny lists, notifications, reconnect and process-death behavior on device; (6) confirm 16 KiB ELF alignment and ABI packaging; (7) compare behavior with the current Flutter implementation before any engine replacement.
- Do not assume tun2socks can be removed or that copying the existing plugin's private classes creates a stable API. Keep the current engine intact until the PoC passes.

### Remaining Phase 0 gates

1. Owner-run Samsung / Android 17 VPN and upgrade matrix (including real DNS/routing and leak checks).
2. Full lockfile/SBOM advisory scan and exact native AAR checksum/source review.
3. Agreement on repository governance: recommended required CI checks on `main`, and changing lockfile refresh from direct-to-main commit to a PR.

No app/runtime code, dependency, lockfile, storage schema, signing, workflow or repository setting was changed by this follow-up.

## Owner-directed continuation — 2026-12-21

After PR #141 was merged, the repository owner explicitly authorized Phase 1 stabilization to proceed using the phase-level development workflow. The owner-run Android 17 device matrix and full dependency/native AAR review remain outstanding and are carried forward as known risks; this authorization is not evidence that those checks passed and does not close the device/security gates required before native engine replacement or production release.
