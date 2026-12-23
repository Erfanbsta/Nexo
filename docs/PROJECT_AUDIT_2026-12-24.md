# Repository-wide Native Migration Audit — 2026-12-24

**Reviewed baseline:** `main` at `476e63621f9f85c43845d37ae1d2cc99a6603266` (PR #206 merge).
**Working branch:** `feat/native-completion-main-batch`, created from that exact baseline.
**Review type:** Repository inventory and static architecture/security review. This is not a claim that every source line, transitive dependency, native binary, or physical-device behavior has been exhaustively verified.

## Repository map

The baseline contains 335 tracked tree entries across:

- Flutter/Dart production application: screens, widgets, models, services, persistence, routing/DNS/split-tunnel settings, subscription reconciliation, tests and package lock.
- Native Android Kotlin application: Compose entry/navigation, profile and subscription UI, Room/DataStore/Keystore persistence, import/export/migration, Xray config conversion, child-process controls, protected-socket broker, TUN/tun2socks handoff, VPN lifecycle scaffolding and JVM/instrumentation tests.
- Android/Gradle build and GitHub Actions workflows, verification scripts, pinned runtime dependency metadata, documentation and third-party notices.

The repository default branch is `main`; the baseline had no open pull requests. Existing branches named for earlier Native completion work are stale ancestors of the current main and were not reused.

## Confirmed architecture and safety boundaries

- Flutter remains the production UI, profile source of truth and active VPN service/TUN owner.
- Native Android is a parallel implementation/foundation, not yet a production cutover.
- `NativeXrayVpnService.onStartCommand(ACTION_START)` intentionally fails closed and stops; its internal transport helpers are not a connected production service adapter.
- The Native session coordinator requires authenticated packet-path readiness before reporting Connected. Process startup, protection handshake and FD handoff alone are insufficient.
- Do not add a second active VPN service/TUN owner. Do not remove Flutter, `flutter_vless`, legacy storage or migration source data before all parity, recovery and device gates are accepted.
- Both Android workflows are manually dispatched. The release workflow defaults `publish_release=false`; publishing is isolated behind an explicit opt-in input, so merge does not release. Device/network acceptance remains a later user-run gate.

## Confirmed remaining blockers

1. **Native runtime/service integration:** the pinned AAR packaging checks and process/controller code do not prove a complete, running VPN. The service start action remains deliberately disabled; authenticated end-to-end TUN packet flow, DNS, IPv4/IPv6 routing, split tunneling, network handover and leak behavior remain unaccepted.
2. **Migration completeness:** schema v2 exports profiles and selected-profile metadata plus supported global DNS/routing/split-tunnel/custom DNS settings, global subscription User-Agent, appearance preferences and legacy engine options. Native applies portable settings to DataStore and encrypts retained routing rules, custom DNS endpoint, User-Agent, engine options and the pending restart-recovery journal with Keystore. Engine options remain archived pending reviewed Xray mapping; DNS/routing are not active in a Native VPN. File handoff, explicit consent, verified backup, transactional Room import, stable-hash retry and verified recovery export exist. Committed imports automatically finish DataStore selection/settings application after restart using an encrypted pending journal. If the process died before the Room commit, the user must reselect the same JSON to retry. A real installed-app export fixture remains open. Flutter stores per-profile subscription URLs/User-Agents on each ServerModel and has no separate subscription-source registry; Native's source manager is a new feature. The ServerModel envelope/resolver mismatch is corrected on the working branch and awaits CI/fixture validation.
3. **Selection recovery:** the profile batch and migration marker commit in Room, while selected-profile preference is applied separately in DataStore. A crash between those writes requires an idempotent retry/recovery path; startup recovery is not yet implemented.
4. **Feature parity:** the Native feature matrix remains partial for connection dashboard, QR scanning, settings (DNS/routing/split tunnel), subscription reconciliation/refresh, diagnostics and protocol/options coverage.
5. **Supply chain and acceptance:** Xray/tun2socks source provenance, reproducible artifact build, complete SBOM/CVE/license review and physical-device traffic/no-leak acceptance remain release gates. No project-level Nexo LICENSE is currently present.
6. **CI coverage:** the Native Foundation workflow compiles the debug APK, verifies packaged Xray/tun2socks assets and runs JVM unit tests. It does not currently run Android instrumentation/Compose UI tests or the complete Flutter analyze/test/build matrix. The Flutter Android workflow remains separate.

## Maintainability observations

- The Flutter Home screen and Native `MainActivity` are large orchestration files; future parity work should keep new business logic in repositories/use cases rather than expanding those entry points.
- Native service/process/resource ownership has explicit boundaries and extensive JVM tests, but code-level contracts must not be mistaken for Android lifecycle or real-network proof.
- Room schema export is configured, but `native-android/app/schemas` is absent on the reviewed baseline; add and review exported schema snapshots before relying on future Room migrations. Migration-level integration validation is also still needed.
- The Native app currently has a lower version identity than the existing production Flutter app. App ID/signing/update compatibility must be explicitly reconciled before any shipping-path switch.

## Changes started from this audit

- The Flutter `LegacyProfileMigrationExporter` service existed but was not connected to any user-facing UI. A Settings export action with explicit sensitive-data confirmation and Android save-file support is now included on the working branch.

On `feat/native-completion-main-batch`:

- Legacy migration snapshot files are now decoded with strict UTF-8 validation; malformed byte sequences are rejected instead of silently replaced.
- Snapshot file read buffers and temporary encoded snapshot byte arrays are cleared on exit paths where owned by the migration UI/codec.
- Migration UI re-applies the recorded selection for an idempotent retry and applies a null selection too, preventing stale Native selection from surviving an import with no selected profile.
- Migration coroutine cancellation is propagated instead of being converted into a normal user-facing import error.
- The Native migration preflight now validates the Flutter ServerModel envelope and its real connection URI. The Native resolver, editor, exporter and duplicate detection understand the encrypted legacy envelope while preserving all legacy metadata; regression tests cover these paths.
- Native subscription fetch/import/save/edit/delete operations now propagate coroutine cancellation rather than converting it into a normal operation failure; cleanup failures do not replace the original fetch error.
- Migration backup encryption and verification clear temporary ciphertext/plaintext byte arrays after their bounded file/hash operations.
- Native subscription-source URL encryption/decryption, subscription profile batch import, and vault/backup rejection paths now clear owned temporary byte arrays. Subscription imports also compare actual URIs inside migrated profile envelopes to prevent duplicate profile insertion.
- Regression tests cover malformed UTF-8 and empty snapshot bytes.

**Validation status:** source changes are committed on the working branch; CI has not yet been run for this branch. The user should review the resulting PR and manually dispatch the Native Foundation workflow at the agreed batch checkpoint. No merge or release was performed.


## Phase 6 settings/recovery update — 2026-12-24

- Migration schema v2 now includes supported app-level settings and appearance preferences. Flutter export fails closed if profile or settings reads fail.
- Native DataStore persists imported settings in one transaction, while legacy engine-specific options are archived verbatim and not activated until a reviewed Xray mapping exists.
- The Native migration screen can discover existing encrypted backups and export a verified recovery snapshot after explicit confirmation; encrypted backups are retained.
- Schema v1 remains readable. Schema v2 validation rejects malformed DNS modes, package identifiers, unsafe User-Agent values, invalid appearance settings and oversized engine-options payloads.
- These changes are on the draft working branch and have not been CI-validated.
