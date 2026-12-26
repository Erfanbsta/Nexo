# Repository-wide Native Migration Audit — 2026-12-24

> **Historical snapshot:** Written before the Native-only cutover. Its Flutter production-owner, release-workflow and migration-status conclusions are no longer current. Retained for migration history; use README, `docs/DEPENDENCIES.md`, and the dated Native-only/cleanup reviews for present state.

**Reviewed baseline:** `main` at `823e22523ec1e28e51b83966c83adcec863b4ca0` (PR #210 merge).
**Review type:** Repository inventory plus targeted static architecture, migration, build, and security review. This is not a claim that every source line, transitive dependency, native binary, or physical-device behavior has been exhaustively verified.
**Inventory:** 340 Git tree entries (283 tracked file blobs) at the reviewed baseline.

## Repository map

- Flutter/Dart production app: UI, profile/settings models, persistence, subscription management, VPN plugin integration and tests.
- Native Android Kotlin/Compose app: profile and subscription management, Room/DataStore/Keystore persistence, migration, Xray config conversion, process controllers, protected-socket broker, TUN/tun2socks handoff, VPN lifecycle scaffolding and JVM/instrumentation tests.
- Android build workflows, runtime verification scripts, dependency verification metadata, documentation and third-party notices.

## Verified architecture and safety boundaries

- Flutter remains the production UI, profile source of truth and active VPN service/TUN owner.
- Native Android is a substantial implementation foundation, but not yet the production connection path.
- `NativeXrayVpnService.onStartCommand(ACTION_START)` deliberately fails closed and stops. The internal Xray/tun2socks and protected-socket components are not yet wired into a complete service startup transaction.
- The Native session coordinator requires authenticated packet-path readiness before reporting Connected. Process startup, protection handshake and FD handoff alone are insufficient.
- Do not create a second active VPN service/TUN owner. Do not remove Flutter, `flutter_vless`, legacy storage or migration source data before feature parity, recovery, runtime and acceptance gates pass.
- Android workflows are manually dispatched. `Nexo Android Build` defaults `publish_release=false`; release publication is behind an explicit opt-in. Merge does not publish a release.
- PR #210 is merged. Validation-only manual builds skip APK artifact upload, avoiding the GitHub Actions artifact-storage quota failure seen in run #568.

## Phase 6 — legacy migration status

**Implementation and automated validation: complete.**

- Flutter Settings exposes explicit-consent schema-v2 export; export is read-only and fails closed on unreadable profile/settings state.
- Native supports schema v1/v2, strict preflight, encrypted profile/settings payloads, metadata-preserving envelope resolution/edit/export, encrypted backup-before-import, atomic Room batch/marker, idempotent retry and encrypted post-commit restart journal.
- Recovery backup listing/export verifies integrity and retains the encrypted backup. Flutter source data and its active VPN remain untouched.
- A shared Flutter/Native golden fixture validates the schema contract. It is not a captured export from an installed device.
- Native Foundation run #240 passed the Native unit suite and packaged Xray/tun2socks verification. Nexo Android Build run #568 passed Flutter analysis, all Flutter tests and APK builds; only artifact upload failed due storage quota. PR #210 addresses that upload behavior.
- Real installed-app handoff/restart and physical-device traffic tests remain deferred acceptance gates, not reasons to block implementation progress. The latter is required before production cutover.

## Confirmed remaining blockers

1. **Native runtime/service integration:** the service start action remains disabled. Authenticated end-to-end TUN packet flow, DNS, IPv4/IPv6 routing, split tunneling, network handover, lifecycle recovery and leak behavior are not yet accepted.
2. **Native feature parity:** the feature matrix remains partial for connection dashboard, QR scanning, DNS/routing/split-tunnel UI and runtime application, subscription reconciliation/refresh, diagnostics, localization/accessibility and protocol/options coverage.
3. **Migration/runtime boundary:** schema-v2 DNS/routing values and legacy engine options are preserved, not activated in a live Native VPN. Engine-option mapping requires explicit review against the pinned Xray runtime.
4. **Version/update compatibility:** Flutter declares `4.1.1+30`; Native Android currently declares `4.0.0+29`. Reconcile versionCode/versionName, signing identity and upgrade behavior before changing the shipping path.
5. **Supply chain and licensing:** Xray/tun2socks provenance, reproducible artifact build, complete SBOM/CVE/license review and a project-level Nexo LICENSE remain open release gates.
6. **Database/build maintainability:** Room schema export is configured but `native-android/app/schemas` is not present in the reviewed tree. Add reviewed schema snapshots before relying on future Room migrations. The Native source directory has no committed Gradle wrapper; confirm the intended wrapper/build entrypoint as part of build reproducibility work.
7. **Device acceptance:** real device tests for VPN consent, foreground lifecycle, traffic, DNS, IPv4/IPv6, network changes, reconnect and no-leak behavior remain mandatory before cutover/removal. Device testing remains deferred during implementation as requested.

## Maintainability observations

- Flutter Home and Native `MainActivity` are large orchestration files. New business logic should remain in focused repositories/use cases instead of expanding entry points.
- Native process/resource ownership has explicit boundaries and JVM coverage, but unit tests do not prove Android lifecycle or real-network behavior.
- The Native app currently has a lower version identity than Flutter; this is a migration/shipping compatibility gate, not a reason to change version values speculatively.
- No dependency downgrades or broad toolchain upgrades should be used as speculative fixes. Toolchain changes must be coordinated and CI-validated.

## Next implementation sequence

1. Complete the single-owner Native service startup/stop transaction and authenticated packet-path readiness. Keep Flutter as the sole active owner until an explicit cutover is accepted.
2. Wire DNS, routing and split-tunnel policy to the same prepared session snapshot used for Xray and TUN.
3. Complete remaining Native feature parity and operational diagnostics.
4. Resolve version/update compatibility, Room schema snapshots, reproducible build entrypoints and supply-chain/license gates.
5. Only after all parity and device acceptance gates pass, plan Flutter removal as a separate explicit decision.

**Safety invariant:** no parallel VPN service, no automatic migration, no release on merge, and no deletion of Flutter data or source until accepted cutover.
