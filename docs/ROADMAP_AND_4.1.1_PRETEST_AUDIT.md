# Nexo Roadmap and 4.1.1 Pre-Test Audit

**Audit snapshot:** 2026-12-21  
**Main source baseline reviewed:** `9422a5395caf43735904b6d6828a60c2fb1fb837` (after PR #172)  
**Candidate prepared in this PR:** Nexo `4.1.1+30`  
**Scope:** Tracked repository tree, core Flutter/Dart models and services, VPN lifecycle, profile storage/recovery, import/parser/subscription flows, routing/DNS customization, native Kotlin migration foundation, tests inventory, build workflows, release instructions and phase docs.

This is a static source/configuration review plus latest hosted CI evidence. It is not a local Flutter/Gradle execution, Android device acceptance, live VPN/traffic leak test, complete CVE/SBOM scan, penetration test or native binary/API audit.

## Summary

- No confirmed release-blocking defect in the current Flutter production code was established by this static review. This does not mean the app is bug-free or device-verified.
- Main CI after PR #172 is green: [Flutter Android Build #50883214045](https://github.com/Erfanbsta/Nexo/actions/runs/50883214045) and [Native Android Foundation #50883214163](https://github.com/Erfanbsta/Nexo/actions/runs/50883214163).
- PR #172 restored the previously CI-validated Android toolchain and added guardrails against uncoordinated Dependabot major upgrades.
- A workflow/documentation mismatch was found: README previously directed a default manual run to download an APK artifact, but the workflow default was validation-only and did not upload an installable APK. This PR adds an explicit signed test-APK artifact mode that does not publish a GitHub Release.
- The candidate version is `4.1.1+30`. This is a test-build preparation, not a Stable release or device acceptance.
- Native Kotlin/Compose work remains a migration foundation, not the current production UI or VPN runtime. The Flutter app and existing `flutter_vless` VPN Service remain authoritative; no second VPN/TUN owner is introduced.

## Code review inventory

### Flutter app and architecture
- Reviewed the tracked tree and the main model, repository, app-settings, parser, deep-link, subscription, DNS/routing, ping, VPN engine options and lifecycle files.
- The app has service/repository seams and meaningful tests, but `lib/screens/nexo_home_page.dart` remains a large orchestration hotspot for lifecycle, imports, subscriptions, persistence, VPN operations and UI.
- Avoid broad refactoring before 4.1.1 device testing. Future extraction should be incremental and test-backed.

### VPN lifecycle
- `VpnService` reports connected/disconnected only from engine status callbacks; connect/disconnect are guarded and time-bounded.
- A stop request or timeout is not treated as proof the native tunnel has stopped. Failed cleanup remains in a disconnecting state, preventing a competing connection.
- Per-profile delay probes are blocked while the tunnel is active, avoiding a second concurrent core session.
- The VPN runtime remains `flutter_vless 1.1.8+1`; no Kotlin engine integration or live Xray VPN is claimed.

### Profiles, storage and import
- Flutter secure storage verifies legacy migration writes before deleting plaintext SharedPreferences entries.
- Unreadable profile records are retained in encrypted recovery backup; recovery is user-confirmed and does not discard the backup.
- Profile list and selected ID are persisted as separate keys with repository-level best-effort rollback. A crash or failed rollback remains a known recovery risk.
- Parser and subscription code bounds response size/time, limits redirects, rejects URL userinfo and HTTPS-to-HTTP downgrade, scopes TLS exception to original host, and protects against empty or unexpectedly shrunken subscription results.
- Profile reconciliation preserves IDs/user metadata only when matching is sufficiently safe; security consent is not carried to changed generated configurations.
- File/deep-link imports are bounded and route through the same parser/import pipeline.

### Native Kotlin migration
- Phase 5 contains a separate Kotlin/Compose/Room/DataStore/Keystore foundation; it is not bundled as the current Flutter APK's feature UI.
- Phase 6 slices #161–#164 add encrypted native payload storage, export DTO/preflight, and an explicit migration executor.
- The migration executor's rollback is best-effort per profile, not a Room transaction. It does not yet export from Flutter secure storage, create/verify backup, obtain consent, persist durable migration state, restore interrupted migration, or control VPN profiles.
- **Do not run native migration in production or remove Flutter storage/runtime yet.** There is no second VPN Service/TUN owner.

### Build and release workflow
- Flutter CI pins Flutter 3.50.3 and Java 17, enforces `pubspec.lock`, runs analysis/tests, generates Android files and verifies deep links, package visibility, VPN setup and Xray runtime packaging.
- Native Foundation CI builds/tests the Kotlin shell separately.
- Main push CI does not publish a GitHub Release. Default manual dispatch is validation-only.
- `build_test_apk=true` is added in this PR as an explicit path to build APKs signed with the permanent key and upload a short-lived installable artifact while `publish_release=false`. This avoids publishing a public Release for test installs.
- `publish_release=true` remains the separate explicit manual Stable/Beta publishing path. The workflow is triggered by main pushes or manual dispatch; a tag push alone does not trigger it.
- The permanent signing key and application ID `com.nexo.nexo_vpn` must remain unchanged for update compatibility.

## Roadmap status

| Phase | Status | Accurate scope |
|---|---|---|
| 0 — Repository audit | Static audit/CI baseline accepted for progression; device/security risks deferred | Not a full security audit or device certification |
| 1 — Flutter stabilization | Closed for roadmap progression | Existing profile save/recovery and VPN lifecycle regression coverage |
| 2 — Architecture seams | Complete | Repository/settings contracts; Home still needs future decomposition |
| 3 — Native Xray PoC | Process/runtime packaging PoC only | Not a live VPN or standalone Kotlin API proof |
| 4 — VPN lifecycle boundary | Complete as an engine-neutral Flutter lifecycle boundary | Existing plugin still owns Android VPN Service/TUN |
| 5 — Native app foundation | Complete as standalone shell | Not production UI/feature parity; not part of Flutter APK |
| 6 — Native profile migration | Slices #161–#164 merged; overall phase incomplete | Preflight/executor exists, safe transactional Flutter-to-native migration still missing |
| 7 — Native UI and feature migration | Not started | Requires verified native engine/data migration and parity plan |
| 8 — Parity, security and endurance | Not started | Includes real device/network and migration acceptance |
| 9 — Flutter removal and native release | Not started | Only after native parity and VPN ownership acceptance |

## 4.1.1 owner test checklist

After this PR merges and the main Flutter Build passes, run the manual workflow with `build_test_apk=true`, `publish_release=false`, and download the signed artifact. Before wider acceptance, test:

1. Install/update over the existing signed Nexo app; confirm application ID, signing identity, profiles and settings survive.
2. Import one profile by share link, clipboard, manual entry, QR and file; export/copy/QR and rename/duplicate/delete.
3. Connect, disconnect, repeat reconnect, permission denial/approval and recovery after app background/foreground.
4. Subscription import/refresh, HTTP/TLS consent, User-Agent, partial/empty provider failure and profile preservation.
5. DNS presets/custom DoH, routing rules, split tunneling, real delay, counters and notifications.
6. Screen off/sleep/wake, Wi-Fi/mobile transition, IPv4/IPv6, Android Always-on/lockdown and actual routed traffic/DNS leak behavior.
7. Verify no test workflow run created a GitHub Release.

These device/network checks are deliberately left to the owner; CI alone cannot prove them. Use non-production profiles and do not share credential-bearing logs/screenshots.

## Remaining pre-native-production risks

- Exact resolved Xray Android AAR/API/checksum and standalone Kotlin TUN-FD integration are not proven.
- Full lockfile/transitive CVE scan, SBOM/license scan and native binary audit are not complete.
- Native migration needs encrypted backup/restore, user consent, Room transaction, durable interrupted-run recovery and Flutter export adapter.
- Branch protection and the lockfile-refresh workflow governance need a repository-owner decision.
- Device VPN, DNS/routing and update-continuity acceptance remain manual.

## PR scope

This PR prepares version `4.1.1+30`, corrects the manual test-artifact workflow/documentation mismatch, and records the current code/roadmap audit. It does not change VPN runtime behavior, profile schema, storage keys, dependencies, signing identity, native service ownership, or publish a Release.
