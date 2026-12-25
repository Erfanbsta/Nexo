# Nexo Native Android Migration Roadmap

**Baseline:** `main` at `2d9938cd55baed94557cb71a1e3c427a5d862720` (2026-12-26). This document is a live status record, not evidence that build/device gates passed.  
**Target:** Native Android Kotlin + Jetpack Compose only. Flutter/Dart sources have been removed; remaining work protects legacy user data and proves Native upgrade/runtime acceptance.  
**Execution:** Continue in cohesive commits on `main`; do not run Actions/builds unless explicitly requested. Merged code alone does not mean a phase is complete.

## Hard constraints

- Preserve app ID `com.nexo.nexo_vpn`, permanent signing identity, update compatibility, encrypted user data, profile IDs/selection, and settings.
- The Native Android app owns the single Android `VpnService`/TUN lifecycle in the current Native-only repository. Never add a parallel VPN service or TUN owner; physical-device traffic and no-leak acceptance remains a mandatory release gate.
- Xray-core is Go-based; final native app must use a supported packaged native runtime (AAR/JNI/gomobile or maintained equivalent), not Flutter as the Xray bridge.
- A packaging/process PoC is not a working VPN. Require actual TUN ownership, packet flow, DNS, routing, split tunneling, lifecycle, and recovery proof.
- Preserve any legacy Flutter-era user data until Native migration, encrypted backup/restore, recovery and upgrade compatibility are verified; never silently delete or overwrite legacy data.
- No release after merge/CI. Publishing requires explicit manual `publish_release=true`; Stable is the default channel and Beta remains available only when explicitly selected. No version is preselected.
- No app ID/signing key changes, uncontrolled dependency/toolchain updates, or silent migration.
- Device tests may be deferred during implementation, but final VPN/network acceptance is mandatory and user-run.

## Current status (verified baseline)

| Phase | Scope | Status / limitation |
|---|---|---|
| 0 | Audit and baseline | Initial/static audit done; not full CVE, native binary, or device audit |
| 1 | Native build/toolchain | Native Gradle/AGP/Kotlin toolchain and manual validation workflow are configured; latest changes still require a fresh build/test |
| 2 | Architecture/contracts | Native repository, session, migration and UI contracts exist; continue targeted review of orchestration hotspots |
| 3 | Native Xray runtime | Pinned Xray/tun2socks runtime and Kotlin process integration are present; package checks exist, but physical traffic acceptance and independent artifact provenance review remain open |
| 4 | Native VPN lifecycle | Native service/session/resource ownership and authenticated readiness probe are implemented; physical-device lifecycle, traffic, DNS, routing and no-leak acceptance remain open |
| 5 | Native app foundation | Native Kotlin/Compose app, Room, DataStore and Keystore-backed storage are implemented; Room schema export, latest build/test and signing/upgrade validation remain open |
| 6 | Profile/data migration | Encrypted vault, versioned migration contracts, verified backup and transactional executor groundwork exist; end-to-end legacy handoff, restart recovery and upgrade acceptance remain incomplete |
| 7 | Native UI and feature parity | Substantial Native UI and settings are implemented, including profile management, import, QR capture, subscriptions and routing controls. Remaining parity, localization/accessibility and source-to-profile reconciliation require targeted review; connection/status behavior still requires device acceptance |
| 8 | Security/parity/endurance/device acceptance | Static source review completed; automated build/test confirmation, Room schema history, full supply-chain review and physical-device acceptance remain open |
| 9 | Native release | Native-only source and manual Stable/Beta release paths are present; release remains gated on build/test, migration, signing/version compatibility and physical-device acceptance |

PR history: phases 0–4 (#139–#159), phase 5 (#160), phase 6 groundwork (#161, #162, #164), toolchain guardrails (#172), audit/test-build preparation (#175). Confirm current main/CI before treating history as acceptance evidence.

## Phase 0 — Repository audit and baseline
**Status:** Initial review done; audit depth incomplete. **PR:** report plus safe, directly related fixes only.
- Map screens, domain models, profile storage, import/parser, subscriptions, DNS/routing, split tunneling, delay, VPN lifecycle, notifications/deep links, and release/build workflows.
- Inventory Flutter/Dart, Kotlin, Gradle/Wrapper, AGP, JDK, SDK/NDK, native artifacts, Actions runtimes, transitive packages, licenses, CVEs, and update policy.
- Document app ID/signing, versioning, minimum SDK, ABIs, permissions, privacy/security flows, known bugs, debt, and keep/rewrite/remove decisions.
**Gate:** Reproducible subsystem/dependency map, risk register, audit limitations, and reviewed plan before high-risk migration.

## Phase 1 — Flutter stabilization and reproducible build
**Status:** Initial stabilization done; maintain until retirement. **PR:** batch related stability/CI fixes.
- Lock dependency graph and compatible Flutter/Java/Gradle/Android toolchain; fix confirmed analyzer, tests, build, storage, parser, import, lifecycle, and CI issues.
- Keep checks distinct: analyze/tests, generated Android VPN setup/doctor, manifest/deep links, native foundation compile, APK compile, dependency/security scan.
- Investigate recurring Kotlin-plugin/watcher warnings against current versions; fix causes, do not suppress real errors.
- Keep release publishing manual.
**Gate:** Clean locked checkout passes checks; no public release unless explicitly dispatched; failures have regression coverage or documented limits.

## Phase 2 — Architecture and migration contracts
**Status:** Initial seams done. **PR:** contracts/adapters/tests together.
- Define native/domain contracts for profiles, repository, import/export, subscription, settings, DNS/routing, split tunnel, connection state, delay, and VPN engine.
- UI uses use cases/contracts; Android/engine implementations stay behind interfaces.
- Specify error/result types, cancellation, threading, lifecycle, persistence ownership, logging/redaction, and migration mapping.
- Extract only code needed for migration; avoid speculative abstraction or broad Home rewrite.
**Gate:** Tested contracts and dependency direction; no contract permits two tunnel owners; diagrams/mapping reflect real code.

## Phase 3 — Native Xray runtime and API proof
**Status:** Packaging/process PoC only. **PR:** wrapper, artifact provenance/ABI checks, API, tests.
- Select maintainable native Xray packaging (AAR/JNI/gomobile or equivalent); pin source version/hash, build recipe, licenses, ABI matrix, and update process.
- Provide typed Kotlin start/stop/status/config/error API; test real runtime startup/shutdown, config conversion, cancellation, repeated runs, logs, crash/error handling.
- Verify artifact architecture/symbols and Flutter independence. Investigate actual TUN handoff API/FD/socket requirements; do not assume one.
**Gate:** Kotlin test calls actual runtime with known config; supported ABIs load; provenance/API documented. Still not accepted as VPN until Phase 4 traffic proof.

## Phase 4 — Single-owner VPN Service/TUN integration
**Status:** Native service/session integration is implemented in the Native-only app; device acceptance remains open.
- Design one VpnService, foreground notification, permission flow, TUN create/transfer/close, engine lifecycle, process death, and cleanup.
- Serialize connect/disconnect/reconnect; prevent duplicate service starts, stale callbacks, races, false disconnected state, resource leaks.
- Integrate Xray with real TUN traffic; implement DNS, routes, per-app split tunnel, MTU, IPv4/IPv6, network changes.
- Keep current plugin sole owner until atomic, reversible, accepted switch; never run both owners.
**Gate:** One active service/TUN; accurate timeout/error state; lifecycle tests cover denial, start failure, repeats, cancellation, process death, network changes; device verifies traffic/DNS/routing/no leaks before cutover.

## Phase 5 — Native app foundation
**Status:** Native Kotlin/Compose/Room/DataStore/Keystore foundation is implemented; build, schema and upgrade validation remain open.
- Build native module layers, Compose navigation/theme, ViewModel/use-case/repository, lifecycle/coroutine conventions, dependency wiring.
- Define Room schema/migrations, DataStore settings, encrypted profile storage, Keystore lifecycle, backup/recovery, redacted logs.
- Add typed errors, localization/accessibility/resources, tests, startup diagnostics, and test feature flags.
- Native build runs alongside Flutter; do not replace production APK path yet.
**Gate:** Native CI build and architecture/unit tests pass; encryption/key-loss behavior documented; current signed Flutter update path/data unaffected.

## Phase 6 — Safe profile/settings migration
**Status:** Migration contracts, encrypted backup, consent and transactional import groundwork exist; end-to-end legacy export/handoff and restart recovery remain release blockers.
- Build Flutter export adapter from exact persisted model/serialization (including profile list, selected ID, supported metadata); version DTO and report unsupported fields.
- Provide deterministic manifest/count/hash and user preview; require explicit consent for sensitive transfer.
- Make encrypted source backup and verify integrity/restorability before any native write.
- Use Room transaction or durable staged commit/journal; per-profile best-effort rollback alone is insufficient.
- Persist migration state across restart; make repeat runs idempotent; recover interruption; support abort/restore.
- Handle malformed/unreadable data, duplicate IDs/name conflicts, empty data, unsupported configs, Keystore/cipher/write failures.
- Keep Flutter data, selection, and active VPN unchanged until approved cutover; add real serialization fixtures and integration proof.
**Gate:** Round-trip tested; verified encrypted backup; atomic/recoverable batch; clear consent/progress/error/retry/restore; opt-in only, no automatic legacy deletion.

## Phase 7 — Native UI and feature parity
**Status:** In progress; Native network-settings editor increment is being consolidated into one Phase 7 PR. **PR:** one cohesive feature batch; order by dependency, avoid unrelated redesign.
1. App shell/navigation/theme/localization/accessibility/settings; profile list now supports search, saved-order/A–Z sorting and safe duplication.
2. Profile list/detail: create/import/select/rename/duplicate/group/delete/search/sort/selection persistence.
3. Import/export: VLESS, VMess, Trojan, Shadowsocks, SOCKS, Hysteria2 where runtime-supported; clipboard/file/deep-link import is implemented for validated formats; Google Code Scanner QR capture is wired with no camera permission, with device acceptance pending.
4. Subscriptions: add/refresh/User-Agent, bounded redirects/size/time, preserve last good profiles after empty/failing refresh.
5. Connection/status, permission, connect/disconnect, duration, notification, reconnect/recovery via sole Phase 4 engine.
6. DNS, domain/IP/CIDR/GeoIP/GeoSite Proxy/Direct/Block, per-app split tunnel, IPv4/IPv6.
7. Delay/diagnostics/About/version and remaining settings.
8. Match current behavior; document intentional changes/deferred features.
**Gate:** Feature matrix says implemented/tested/changed/deferred for every Flutter feature; native end-to-end use without Flutter UI/channels; inputs validated and secrets not logged.

## Phase 8 — Security, parity, endurance, device/network acceptance
**Status:** Static review and targeted hardening completed; build/test, supply-chain and device acceptance remain open.
- CVE/license/SBOM, Xray source/artifact/hash/ABI/symbol audit; threat review of imports, subscriptions, deep links, storage, backup, logs, permissions, and routing.
- Test corrupt storage, key invalidation, upgrade/install-over, migration interruption, low storage, crashes, process death, long sessions, sleep/wake, network handover, reconnect.
- Compare with 4.1.1 Flutter baseline; verify DNS, IPv4/IPv6, routes, split tunnel, real traffic, notifications, delay, and leak behavior on physical devices/networks.
- Run analysis, unit/integration, lint, dependency checks, native build, APK inspection, workflow validation.
**Gate:** Automated checks pass; critical/high findings resolved or explicitly accepted; documented device/network evidence and user confirmation; no unexplained parity gap, data loss, duplicate service, or routing leak.

## Phase 9 — Flutter removal and native release
**Status:** Native-only repository and release workflow are present; final validation and user approval remain required.
- Verify parity, opt-in migration, backup/restore, signed update continuity, and acceptance.
- Remove Flutter/Dart app, generated Android integration, method channels, plugins, `flutter_vless`, obsolete workflows/dependencies/docs after source dependency audit.
- Retain required native Xray and Android service; update notices/SBOM; switch CI to Kotlin/Gradle/Android native build.
- Preserve app ID, signing, monotonic versionCode, manual release gate; prepare release, migration, rollback, and known-limitations docs.
**Gate:** No Flutter runtime/app/plugin in shipping graph (temporary migration tooling explicitly documented); reproducible native APK installs as signed update; user data preserved; device acceptance and rollback approved before Stable/Beta release.

## Phase and PR discipline
- Default **one compact PR per phase**. Split only for a clearly independent/high-risk prerequisite, document why, keep sequence explicit, and do not mark phase complete after partial merge.
- Each PR states scope/modules, migration/data impact, risks, tests run/not run, acceptance checklist, rollback, and “no release created.”
- Batch changes before integrated main CI where repository rules permit; never bypass required checks or merge failed CI without explicit risk decision.
- Status vocabulary: **Not started → In progress → Code merged → CI passed → User/device accepted → Complete**. Code merged is not complete.
- Device tests may be deferred during coding but final VPN/network acceptance stays pending and cannot be claimed passed.
- Update this roadmap/status in each phase PR. Do not start Flutter removal before runtime, VPN ownership, migration, parity, security, and device gates pass.

## Consolidated Native Completion Phase — single comprehensive PR

**Status:** In progress; scope is defined in `docs/NATIVE_COMPLETION_PHASE.md`. This supersedes the immediate sequential execution of separate remaining Phases 6–9 for implementation planning, while retaining their safety/acceptance gates.

- Bring all remaining Native feature work into one implementation branch and one final comprehensive PR: foundation/CI root-cause fixes, native profile/config/parser/import-export/QR flows, subscription management, settings and UI parity, production migration/recovery UX, native Xray runtime, single-owner VPN service/TUN integration, diagnostics, security and tests.
- Existing Phase 6 migration core is reused and completed; do not rewrite or bypass its consent, encrypted backup, verification, transaction, idempotence, and source-preservation guarantees.
- Do not downgrade dependencies as a speculative fix. Investigate the Native CI dependency graph and coordinate any necessary SDK/AGP/Gradle/Kotlin change as a tested set.
- Batch implementation; user reviews and merges one PR. No release after merge.
- The PR must include a Flutter-to-Native parity matrix, runtime provenance/ABI/license notes, migration/recovery guide, lifecycle/ownership diagram, and test evidence.
- **Hard gates remain:** native Xray runtime invocation, actual TUN packet flow, one service/TUN owner, real device traffic/DNS/routing/no-leak validation, verified migration/recovery, and user acceptance. Do not claim the phase complete or remove Flutter/`flutter_vless` merely because CI compiles.
- If a high-risk integration cannot be honestly implemented and verified in the phase, it must remain explicitly blocking/deferred with a concrete evidence requirement—not a fake stub or unsafe cutover.

Detailed checklist and acceptance criteria: `docs/NATIVE_COMPLETION_PHASE.md`.


## PR #188 current implementation progress (2026-12-22)

- Implemented a VLESS-to-Xray JSON converter for TCP/WS/gRPC and TLS/Reality; explicit rejects for unsupported transport/security and insecure TLS.
- Implemented encrypted Native profile → engine config resolver (VLESS conversion and raw Xray JSON structural validation; unsupported share-link protocols fail explicitly).
- Implemented bounded Xray `-test -config` process validator with private temp-file cleanup and structured timeout/runtime/storage/rejection outcomes.
- Added a serialized Native VPN session coordinator contract and unit tests for lifecycle states, repeated connect, failure cleanup, and empty config. This is not a production `VpnService` adapter.
- Unit tests are added for converter, resolver, validator and coordinator. The Native Foundation CI has multiple PR-head runs in progress; the earlier failed test-lambda compile issue is fixed in the branch, but current-head green status is not yet confirmed.
- Production Xray process startup with Android TUN FD handoff, `VpnService` lifecycle, packet flow, DNS/routes/split tunnel, complete profile format support, full migration recovery UX/settings/subscription parity, security supply-chain scan and final device acceptance remain incomplete and blocking. Do not merge as complete or cut over Flutter based on this progress alone.


## PR #188 current batch update (2026-12-23)
- Native CI and main Android build workflows are now manual-dispatch only during the migration batch; no PR/push auto-runs.
- Native foundation workflow no longer uploads a debug APK artifact, to avoid consuming Actions artifact storage quota. It still compiles and runs unit tests when manually dispatched.
- Native profile config resolution now converts VLESS, VMess, Trojan, SIP002 Shadowsocks and basic SOCKS5 into Xray JSON, with conservative rejection of unsupported options. These are config conversion paths, not live VPN.
- VMess Base64 decoding has strict input/padding/trailing-bit validation and dedicated regression tests.
- Remaining high-risk gates are still runtime packaging/API provenance, actual Xray-to-TUN integration under a single VPN owner, transactional legacy settings/subscription migration, UI/feature parity, and security/device acceptance. Do not mark phases 3, 4, 6, 7, 8 or 9 complete based on this groundwork.


## PR #188 latest converter hardening batch (2026-12-23)
- VLESS, VMess, and Trojan converters now reject unsupported TLS fingerprint identifiers and malformed/empty ALPN list elements instead of emitting questionable Xray settings.
- VLESS Reality short IDs are checked for even-length hexadecimal encoding and a maximum of 16 characters.
- Dedicated regression tests were added for malformed fingerprint, ALPN, and Reality short-ID cases.
- This is parser/config-conversion hardening only. It does not prove native Xray runtime startup, VPN/TUN packet flow, or feature parity. Run the manual Native CI workflow at a deliberate batch checkpoint before relying on these changes.


## Follow-up converter input hardening batch (2026-12-23)
- Shadowsocks credentials decoded from Base64 are now decoded as strict UTF-8; malformed byte sequences fail instead of being replaced silently. Regression coverage added.
- SOCKS URI credentials now reject multiple username/password separators rather than silently truncating ambiguous input. Regression coverage added.
- These changes harden imported profile parsing only. They do not add support for Shadowsocks plugins/advanced modes or establish native VPN runtime connectivity.


## Native profile resolver boundary checks (2026-12-23)
- Resolver now rejects blank encrypted profile data before invoking the decryptor, with a regression test proving the decrypt step is not called.
- This closes a small input-validation gap at the encrypted-storage boundary; it does not change encryption format or perform data migration.


## VMess import UTF-8 hardening (2026-12-23)
- Native import metadata validation now rejects malformed UTF-8 bytes in VMess Base64 payloads instead of allowing Java replacement decoding to alter the JSON text.
- Added a regression test with an invalid UTF-8 byte sequence inside an otherwise Base64-valid payload.
- This check protects the import boundary; the stricter Native VMess config converter still performs its own bounds, schema-field, and transport validation when resolving a profile.

- VMess import now enforces the converter's 16 KiB link limit before Base64 decoding, preventing large links from passing import checks only to fail later at config resolution. A boundary regression test was added.

- VMess import metadata validation now applies strict ASCII Base64 alphabet/padding checks and a 12 KiB decoded-payload cap before UTF-8/JSON parsing, aligned with the actual config converter. Regression tests cover malformed padding and decoded-size overflow.

## Phase 7 continuation checkpoint — 2026-12-24 (PR #222 candidate)

- Latest main before this batch: `b806536475379a3d9799cb907360b6e7ecd1194c`; Native Foundation and Nexo Android Build both passed on this SHA.
- This PR adds a Native Network Settings route and editor for migrated DNS mode, custom DNS endpoint/bootstrap, routing rules, split-tunnel package exclusions, and subscription User-Agent.
- Persistence uses a single DataStore edit transaction; routing rules/custom endpoint/User-Agent are encrypted through the existing Keystore-backed cipher. Package exclusions reuse strict package validation.
- These settings remain inert with respect to the active Flutter VPN and any Native live connection. No Native connect action is exposed and no second service/TUN owner is created.
- This is one cohesive implementation increment inside Phase 7, **not a claim that Phase 7 is complete**. Still open: real Xray/TUN startup transaction and authenticated packet flow, engine-backed DNS/routing/split tunnel, QR camera scanner, profile/subscription parity and diagnostics/localization/accessibility. Device acceptance remains deferred and mandatory before cutover.
- CI/build evidence must be attached from the final PR head after this batch; the branch has not yet been built or unit-tested locally.


## Phase 7 UI/settings parity continuation — 2026-12-24 (PR #222)

- Added Native About/readiness details and a clearer non-production boundary for the Native VPN path.
- DNS mode choices now match Flutter's persisted enum and Native persistence validates supported modes plus custom DoH HTTPS endpoint and numeric bootstrap IP. JVM tests cover invalid cases.
- Native Settings now includes persisted Reduce Motion and 80%–140% text-scale controls.
- No Native tunnel start, second service, Flutter VPN ownership change, data deletion or release was introduced. Phase 7 remains in progress; profile/subscription/QR and engine/runtime parity gaps remain.


## PR #222 review follow-up — 2026-12-24

- Native text-scale control and Compose density now share the same 80%–140% effective range; the UI no longer offers values that are silently clamped by the theme.
- Routing-rule validation now rejects all unsafe ISO control characters while preserving normal line breaks and tabs; regression tests cover NUL, low controls, ESC and allowed formatting.
- These changes are code-reviewed against the current branch; no Gradle build or unit-test execution has been performed on this latest head yet.

- PR #222 follow-up hardening: custom DNS endpoint and bootstrap inputs now have repository-level length caps (512/64 characters) and reject ISO control characters before URI/IP validation. Added JVM regression coverage for oversized endpoints and control-character bootstrap values. This is source-level validation only; latest PR head still needs the manual Gradle/unit-test run.

- PR #222 now includes a searchable launcher-app picker for split-tunnel package exclusions. It is a selection UI only; it does not apply allow/deny policy through `VpnService.Builder`.


## Phase 7 additive subscription refresh — 2026-12-24 (PR #222)

- Native subscription source flow now supports an explicit review-then-additive-refresh action.
- Refresh adds only unseen profiles atomically, reports added/already-present counts, preserves existing profile records, rejects empty/invalid responses without writes and never deletes entries removed upstream.
- Repeated refresh is idempotent; strict import remains separate and rejects duplicates.
- This is not full subscription reconciliation: source ownership mapping, in-place update of changed entries, removal policy and last-good snapshot rollback are still not implemented.


## Phase 7 clipboard import continuation — 2026-12-24 (PR #222)

- Added validated clipboard paste for Native profile and subscription-content import.
- Clipboard data is parsed off-main and remains in an editable/review state until the user explicitly imports it.
- QR camera scanning and Hysteria2 Native runtime support remain outstanding; unsupported formats continue to fail closed.


- Migrated Flutter profile rename/group actions now synchronize the encrypted ServerModel envelope with Room metadata, preserving subscription/provider/favorite/security fields and preventing later editor/export metadata mismatches.


- Follow-up parity correction: migrated profile rename now updates the Flutter `customName` override consistently, group-only changes preserve a null override, and duplication writes its generated copy label as the new custom-name override while retaining provider metadata.


## Phase 7 asynchronous UI race-hardening continuation — 2026-12-25 (PR #222)

- Native profile edit now snapshots its payload before validation/save and locks editing/navigation until completion.
- Native network settings snapshots all submitted fields before its DataStore transaction and locks the editor/selectors/navigation while saving.
- Subscription source edits conservatively invalidate reviewed content for that source after every successful edit, preventing stale fetched entries from being imported after URL normalization or source changes.
- These are parity-quality and data-integrity improvements; they do not close the engine-backed DNS/routing/split-tunnel, source reconciliation, connection UI, or VPN runtime acceptance gates.


## Release policy update — 2026-12-26

- No 5.2.0 beta or other public beta build is planned. The intended public milestone is one final Stable release after implementation and acceptance gates.
- The manual release workflow accepts Stable tags only. Its release tag is intentionally blank by default so no stale version can be published accidentally.
- Do not choose a version, create a tag, run a release workflow, or publish until the owner explicitly approves the final release.
