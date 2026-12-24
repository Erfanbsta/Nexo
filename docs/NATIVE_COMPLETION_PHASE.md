# Native Completion Phase — Single-PR Scope and Acceptance Plan

**Status:** Implementation in progress; this historical plan is superseded by the post-Phase-6 checkpoint at the end of this document.  
**Target:** Continue from the current `main`; do not reuse historical feature branches.  
**Goal:** Complete the remaining native Android implementation as one cohesive phase/PR, avoiding a sequence of partial feature PRs. The phase may use internal commits on this branch, but the user reviews and merges one final PR.

## Non-negotiable constraints

- Target is a native Android application using Kotlin + Jetpack Compose, with Xray-core running through a supported native integration independent of Flutter.
- Preserve package/application ID `com.nexo.nexo_vpn`, signing identity/update compatibility, existing user data, profile IDs, selected profile, and preferences.
- The current Flutter VPN plugin remains the sole active `VpnService`/TUN owner until native runtime integration and real traffic are verified and an explicit safe cutover is accepted. Never create a parallel VPN service or TUN owner.
- No automatic or silent migration; provide user consent, verified backup/restore, rollback/recovery, and idempotent migration.
- Do not remove Flutter/Dart, `flutter_vless`, or legacy storage before native feature parity and data/lifecycle acceptance.
- CI builds/test APK artifacts only. No public release after merge; publishing remains behind explicit manual approval.
- Do not downgrade dependencies as a speculative workaround. Diagnose dependency resolution and update Android SDK/AGP/Gradle/Kotlin only as a coordinated, justified, CI-tested set.
- Device testing can be deferred while implementing, but final VPN traffic, DNS, routing, lifecycle, and no-leak acceptance must be performed on real devices before cutover/removal.

## Current verified starting point

- Native Kotlin/Compose entry point is a foundation/demo shell, not the production Nexo UI.
- Room profile metadata repository, encrypted profile payload vault, DataStore preferences, and Keystore-backed cipher primitives exist.
- Phase 6 migration UX and schema-v2 implementation are merged and automated validation passed. Real installed-app handoff remains a deferred acceptance gate.
- Native Xray packaging/process proof is not equivalent to a working VPN. No accepted native TUN packet flow exists.
- Flutter remains production source of truth and current VPN engine/service owner.
- Native feature parity, complete migration, operational diagnostics, security/endurance and final device acceptance remain outstanding.

## Latest branch increments (implementation only; not acceptance)

- Native VLESS link import now checks encrypted existing payloads for duplicates and appends sort order from current records; tests cover duplicate rejection and ordering.
- Native subscription content import validates bounded plain/Base64 content, rejects duplicates already in the vault, encrypts all incoming payloads before persistence, and writes the complete batch through a Room transaction. URL source persistence/UI supports encrypted HTTPS URLs, rename/update/delete, fetch/review/import, and generic last-fetch status. Automatic background refresh, safe reconciliation/update of existing subscription profiles, and DataStore repository integration tests remain outstanding.
- A code review found and fixed an importer reference error (`existingProfiles` was used before being defined); latest branch changes need CI validation.
- Native Xray runtime contract reviewed against producer revision `XIIIFOX/flutter_vless@a56429a73d0229ffd5ac5223bfabdcd6a7c19724`: the pinned AAR includes Xray, tun2socks and geodata for four ABIs; Xray uses a session-scoped Unix socket broker with real SCM_RIGHTS descriptor transfer (H/P/D commands), while the service routes TUN packets through a separate tun2socks process. This is a source-level integration specification, not a working Nexo VPN.
- Native runtime diagnostics now require exact Xray Core version `26.11.9` and both executable libraries. APK packaging explicitly extracts JNI libraries because they are launched as child processes. A new APK verifier checks all eight ABI/library combinations, ELF class/machine, and GeoIP/GeoSite assets; the manual Native workflow runs this verifier after assembling the debug APK.
- Native config validation now reports storage failure if its credential-bearing temporary JSON cannot be deleted, even when Xray returns a successful config-test result; regression coverage simulates cleanup failure.
- Profile and subscription import now use strict UTF-8 decoding for existing encrypted payloads. Profile import reports a protocol-neutral duplicate error and guards sort-order overflow. Subscription import rejects duplicate entries inside a single batch before persistence; HTTPS fetch rejects malformed UTF-8 responses. Regression tests cover these cases. CI has not yet been run on this branch.
- Subscription hardening now also rejects malformed UTF-8 inside Base64-wrapped subscription content, redacts transport/connection-factory exceptions that may contain URL query tokens, and stores only generic fetch status text. Saved subscription URLs are decoded strictly and raw error details are not persisted. Tests cover malformed Base64 text and URL-token redaction.
- The APK verifier checks ET_DYN shared-object type/version, ABI-specific ELF class/machine, every PT_LOAD segment's 16 KiB alignment, and bundled GeoIP/GeoSite files. Seven targeted Python verifier tests pass locally; Android Gradle compile/unit tests remain pending on the branch.
- Added NativeXrayAssetInstaller: bounded (128 MiB/file) staging, fsync, owner-only file permissions, atomic create-only symlink publication, preservation of existing caller/Core data, and both Xray geodata environment keys. The config validator now requires these assets and passes the environment to Xray; the profile screen exposes a clearly labeled config-test action that never starts a VPN. Asset-installation and config-validator regression tests were added; Android CI remains pending.
- The config validator now runs NativeXrayRuntimeProbe first, requiring the exact pinned Xray version and packaged tun2socks executable before accepting any profile config-test result. Regression coverage rejects a mismatched engine version.
- Config validation and the standalone version probe now propagate interruption as cancellation, forcibly terminate their child process, bound reaping/output-reader shutdown, and still clean credential-bearing temporary config files. A regression test verifies cancellation does not leave the temp config behind.
- Added a pinned-runtime compatibility gate that rejects Xdrive transports and scheduled geodata updater configurations until Nexo owns those service lifetimes; ordinary GeoIP/GeoSite rules remain eligible because static assets are installed. Malformed JSON is still classified by Xray itself.
- Added NativeXrayConfigAssembler to build a session-ready config with a loopback-only password-protected SOCKS inbound, per-session random credentials, a collision-checked local port, and a routing rule to the default outbound. It also provides the matching tun2socks YAML; the config-test action now validates this assembled form, but does not start either process.
- Added NativeTun2SocksController for an already-established TUN: it writes owner-only YAML, starts the packaged forwarder without putting credentials in argv, transfers the caller-owned TUN FD over the pinned Unix-socket SCM_RIGHTS protocol with bounded owner-aware retries, monitors unexpected exit, and only removes private files after process termination. It does not create or own a VpnService/TUN.
- Added minSdk 23-compatible child-process timeout/reaping helpers; no API-26-only timed Process.waitFor/isAlive calls are required by the new process controllers.
- Added a third-party notice for the reviewed upstream Android integration source and explicitly kept Xray Core/tun2socks/geodata license, SBOM, provenance and CVE verification open as separate release gates.
- Added NativeXrayPhysicalDns and a scoped NativeXraySocketProtector helper. The broker authenticates the peer UID, bounds concurrent clients/reads, transfers real SCM_RIGHTS descriptors for H/P protection, supports D queries on a selected non-VPN physical Network, and has bounded shutdown observation. It is deliberately not a VpnService and is not yet connected to a production session owner; real descriptor/traffic tests and service lifecycle integration remain outstanding.
- The socket broker now defaults to denying physical DNS until the owning session explicitly selects config-mode DNS or a pinned proxy-endpoint allowlist. It also exposes bounded physical-network-only bootstrap resolution for proxy hostnames; the session owner must pin those IPs before TUN activation.
- Hardened NativeVpnSessionCoordinator profile switching: it keeps only an in-memory SHA-256 fingerprint of the active config, treats identical requests as idempotent, and stops the prior session before starting a different profile. Fingerprints are cleared on stop/failure; regression coverage verifies switch ordering.
- Extended strict UTF-8 handling to profile export, profile edit duplicate checks, the profile editor screen, and both file-import screens so corrupted bytes are never silently replacement-decoded.
- Centralized encrypted profile payload limits and enforced ciphertext/plaintext bounds before duplicate checks, edits, config resolution, and subscription-source URL decryption; added oversized stored-ciphertext regression coverage.
- Added a process-wide Native profile mutation mutex shared by profile import, subscription batch import, and profile editing so their read/decrypt/duplicate-check/write sequences cannot race each other. Concurrent duplicate-import regression tests verify only one record is persisted.

- Repository-wide static architecture/risk audit added at `docs/PROJECT_AUDIT_2026-12-24.md`. It inventories 335 tracked entries and records the verified production ownership boundary, migration/runtime/parity gaps, missing Room schema snapshots, CI coverage, licensing/provenance and device acceptance gates.
- Wired the previously orphaned Flutter migration exporter into Settings with explicit sensitive-data confirmation and a native JSON save-file dialog; export refuses incomplete profile storage or pending recovery backups and leaves Flutter data unchanged. Added a widget regression test.
- Hardened the legacy migration file boundary: strict UTF-8 decoding of original bytes, bounded off-main-thread reads, cleanup of owned temporary buffers, cancellation propagation, migration-marker consistency checks, and correct clearing/reapplying of Native selected-profile preference and settings on retry.
- Native profile-vault, subscription-source, subscription-import and backup-restore paths now clear temporary plaintext/ciphertext buffers on success and rejection. Subscription batch import also detects duplicates against the actual URI inside migrated Flutter profile envelopes.
- Critical migration integration correction: Flutter exports the complete `ServerModel.toJson()` envelope, not a bare connection URI. Native migration now validates the envelope and supported URI before consent/import, keeps the complete legacy profile/subscription metadata encrypted, and teaches the Native resolver/exporter/editor/duplicate checks to operate on the actual connection URI without discarding metadata.
- Added regression tests for migrated profile resolution to Xray JSON, share-link export, metadata-preserving edits, duplicate detection against migrated profiles, invalid UTF-8, unsupported protocols, mismatched envelope identity/protocol, migration record integrity and schema v2 settings validation/decoding. These tests are committed on the working branch but have not yet been run in CI.


- Added `NativeSubscriptionFetcher`: HTTPS-only URL validation (no embedded credentials or nonstandard ports), redirect refusal, finite connect/read timeouts, declared and streamed byte-size guards, empty-response rejection, and parser validation before returning content. Added Internet permission and URL validation tests. This fetcher does not persist source URLs or mutate profile records.\n\n## Work packages — all part of this one phase

### A. Foundation, dependency wiring, and production structure
- Audit current Native module and dependency graph from the actual resolved Gradle graph; fix the current Native Foundation CI failure at its root without speculative downgrades.
- Establish Application/container lifecycle, navigation, ViewModels, repositories/use cases, typed errors/results, coroutine cancellation, threading, lifecycle-aware state collection, and test seams.
- Add production theme, reusable Compose components, loading/empty/error/confirmation states, accessibility labels, and UI test scaffolding.
- Keep Flutter and Native module boundaries explicit; avoid cross-module secret/config leakage.

### B. Native profile management and configuration domain
- Complete encrypted profile CRUD, selection, duplicate handling, validation, safe deletion/clear, and repository error recovery.
- Implement supported profile formats and robust parsing/import/export/share-link handling, QR scan/generate, clipboard, file picker, malformed input and size limits.
- Port/implement profile protocol and config conversion needed by the currently supported Nexo profiles; document unsupported cases rather than silently changing them.
- Preserve IDs and metadata where possible; redact secrets in logs, errors, previews, analytics, and UI state.
- Add repository/parser/config conversion tests and round-trip fixtures based on the current Flutter behavior.

### C. Subscription and update workflows
- Native subscription source management, fetch/update, parsing, deduplication, status/error/last-updated display, batch refresh, cancellation/timeouts, and safe profile reconciliation.
- Preserve subscription identity and existing user choices; no destructive replacement on partial or failed refresh.
- Network retry/backoff and response size/content validation; never log subscription URLs or tokens.

### D. Settings and user-facing feature parity
- Migrate real settings from Flutter, not only theme/haptics: app behavior, engine/config options, DNS/routing, per-app/split tunnel, notifications, language/theme, and relevant advanced settings.
- Build native Home/dashboard, profile list/detail/editor, import/export, subscription management, Settings, connection controls, connection state/error UX, delay testing, and diagnostics.
- Inventory every current Flutter screen/action and map it to native implementation or an explicit reviewed exclusion. No fake buttons or placeholder “foundation” text in production paths.
- Support deep links, QR/share intents, clipboard and file intents as relevant to current product behavior.

### E. Safe legacy migration and recovery UX
- Production user-visible migration flow with source detection, clear explanation, explicit consent, preflight, verified encrypted backup, progress/cancellation policy, conflict handling, and recovery instructions.
- Include transfer/handoff strategy between old and new stores, app upgrade/restart recovery, migration marker handling, restore/rollback path, and duplicate/retry UX.
- Export and preserve supported global app settings and the global subscription User-Agent in schema v2, in addition to profiles and per-profile subscription metadata. Native applies portable preferences to DataStore; legacy engine options are Keystore-encrypted and retained verbatim pending a reviewed Xray mapping. DNS/routing settings are not yet connected to a live Native service. Flutter has no separate subscription-source registry to migrate.
- Migration must be tested against actual Flutter-produced export data and never delete/alter the original source until user-accepted validation and native parity gates pass.

### F. Native Xray runtime — real integration, not a mock
- Select and document a maintainable native Xray packaging strategy (AAR/JNI/gomobile or supported equivalent), exact upstream/version/hash, reproducible build/provenance, licenses, ABI support, and update/security policy.
- Implement typed Kotlin API for config conversion, start/stop/status, cancellation, logs/error handling, repeated starts, crashes and cleanup.
- Verify the actual runtime is loaded and invoked from Kotlin without Flutter/method-channel dependency; include ABI/load and runtime smoke tests.
- Do not claim live VPN functionality based only on binary packaging or a process-start test.

### G. Single-owner VPN service and traffic proof
- Implement one native `VpnService` lifecycle, foreground notification, permission handling, TUN creation/closure, engine coordination, serialized connect/disconnect/reconnect, timeout and stale callback handling, process death recovery, and resource cleanup.
- Establish the real Xray-to-TUN handoff based on the selected runtime’s supported API; do not assume FD/socket semantics.
- Implement and test routes, DNS, IPv4/IPv6, MTU, per-app allow/deny split tunneling, network change behavior, and error/stop states.
- Keep the existing Flutter engine/service as sole owner until a reversible cutover is explicitly approved. No dual-running services or TUNs.

### H. Quality, security, and CI
- Unit tests for domain, repository, parser, config conversion, settings, migration and runtime wrapper; integration tests for Room/DataStore/Keystore boundaries; Compose UI tests for key flows.
- Add regression cases for corrupt/oversized imports, malformed subscriptions, duplicate IDs, interrupted migration, backup restore, cancellation, service start failure, repeated connection requests, and secret redaction.
- Add/repair Native Foundation workflow to run compile, unit/instrumentation where available, lint/static checks, dependency/ABI checks and artifact verification; keep Flutter Android Build workflow distinct.
- Review permissions, exported components, deep links, backup policy, encrypted data, logging, dependency vulnerabilities, binary provenance and licensing.
- No release publishing in CI. Keep build artifacts clearly labeled test-only.

## Required deliverables for the final PR

1. Native feature implementation across packages A–G to the extent feasible without claiming unverified device acceptance.
2. Feature parity matrix mapping each current Flutter user-facing capability to Native implementation, tests, or a clearly justified deferred gate.
3. Migration/data mapping and recovery guide, runtime provenance/license/ABI record, VPN lifecycle/ownership diagram, and Native build/test instructions.
4. CI fixes with root-cause notes and test evidence; no dependency downgrades without a documented compatibility reason.
5. Updated roadmap status, limitations, and explicit remaining acceptance gates.

## Acceptance gates (do not mark phase complete prematurely)

- Native module builds and its automated test suite passes; Flutter analyze/tests/build remain green.
- Native UI can create/import/edit/export/manage profiles and subscriptions, persists encrypted payloads, and restores safely.
- Migration tested with real Flutter-exported data; backup verification, restart recovery, idempotence and rollback pass.
- Kotlin invokes the real pinned Xray runtime on supported ABIs, with no Flutter bridge.
- Only one VPN service/TUN owner exists at every transition; native connect/disconnect lifecycle and error states are covered by automated tests.
- Real-device acceptance confirms traffic, DNS, routes, split tunneling, IPv4/IPv6 behavior, network changes, notification/lifecycle, reconnect and no unexpected leaks.
- Native parity and migration accepted before Flutter/`flutter_vless` removal; Flutter removal is a later controlled final step, not an incidental cleanup.
- Public release is not part of this PR and requires separate explicit user authorization.

## Execution policy

Batch implementation on this branch and submit one final comprehensive PR for review. If a critical integration requires a separate prerequisite or cannot be responsibly verified in CI (especially Xray/TUN), document it as a blocking acceptance gate and do not fake or bypass it. User merges; assistant does not merge.


## Implemented increment on this branch (not a completion claim)

- Added a conservative VLESS URI parser with host/port/scheme validation and size/name limits.
- Added a Native import screen and importer that encrypts the original VLESS share link through the injected Android Keystore cipher before persisting it.
- Added explicit export that decrypts and validates the saved VLESS link, then copies it to the clipboard with a warning that the link is a secret.
- Added parser unit tests for valid links, explicit names, unsupported schemes, missing ports, blank input, and oversized input.
- Added importer/exporter round-trip tests using a test cipher and in-memory repository; confirms stored payload differs from plaintext and export restores the original URI.
- Expanded URI parser tests for oversized user IDs/name fragments and correct decoding of `+` versus percent-encoded spaces.
- Added metadata-only rename validation and bounded import text fields; repository lookup retains a default interface implementation to avoid breaking existing fakes/adapters.
- Native import is profile storage only: it does not create a runtime config, invoke Xray, connect, or alter the Flutter-owned VPN service.
- Added persistent Native-only selected-profile metadata and select/delete UI. This selection is not the active VPN profile.
- Added metadata-only profile rename and group assignment/clear flows without decrypting or modifying the encrypted share-link payload.
- Native importer checks existing encrypted payloads to reject duplicate VLESS links, with a round-trip test for duplicate prevention.
- Latest source still requires CI/build verification. Native VPN runtime, actual TUN traffic, subscriptions, full parity, production migration/recovery and device acceptance remain outstanding.


## Follow-up Native increment after PR #181 merge

- Added a Native subscription-source repository using DataStore for source metadata and Android Keystore-backed encryption for the saved HTTPS URL. It validates source URLs before storage, caps the source count, supports rename, secure URL replacement, URL retrieval with revalidation, and atomic source deletion without touching imported profiles.
- Added a Compose source-management screen: save HTTPS source, fetch with the bounded fetcher, display validated content/count for user review, then explicitly import the reviewed content. Failed fetches do not mutate profiles; deleting a source leaves imported profiles intact.
- Wired the source-management route from Native profile management. This is still Native profile metadata/content import only; it does not refresh/reconcile an existing subscription automatically or activate VPN.
- Automated CI must verify this increment. Subscription repository Android-context/DataStore integration tests, source edit UI, last-refresh/error metadata, safe reconciliation and complete migration UX remain follow-up items.


## Expanded Native migration follow-up (PR #182)

- Native subscription source management now includes encrypted URL persistence, duplicate-URL prevention, editable source name/URL, secure fetch/review/import, source deletion that preserves imported profiles, and persistent last-fetch timestamp/result.
- Added a versioned JSON decoder matching Flutter `LegacyProfileMigrationExporter` schema v1 and v2, with a 16 MB snapshot cap, bounded profile count and strict settings validation.
- Added an explicit Native migration UI to select a Flutter JSON snapshot, preview schema/count/selected profile and hash, run side-effect-free preflight, require consent, create and verify an encrypted app-private backup, and then import via the existing atomic Room migration executor. Selected profile metadata is restored after successful import.
- Native profile import/export now accepts validated VLESS, VMess, Trojan, Shadowsocks/SOCKS/Hysteria2 share-link payloads and raw Xray JSON with a bounded outbound validator; payloads remain encrypted and are never executed by this import path.
- Added a Native profile payload editor: decrypted content exists only in transient UI state, the edited payload is revalidated, duplicate payloads are rejected, and the encrypted value is updated without changing profile ID/order/group or selection.
- Added the exact Phase 3 Xray Android runtime coordinate to the Kotlin Native app with the existing strict AAR/POM/Sources/Javadoc checksum verification policy, plus a bounded Kotlin process-level version probe and settings diagnostic action. The probe only invokes `libxray.so version`; it does not run user configs, start tun2socks, create VpnService/TUN, or connect traffic.
- Native subscription parsing accepts newline lists and Base64-wrapped multi-protocol share-link lists, rejecting unsupported entries and duplicates rather than silently skipping them.
- Added unit coverage for snapshot decode, nullable group/selection fields, malformed JSON and size cap, raw Xray JSON validation, credential validation, multi-protocol subscription entries, raw JSON export, encrypted profile edit metadata preservation and runtime-probe process behavior.
- Flutter source remains unchanged. Schema v2 migrates supported app preferences; engine-specific options are encrypted and preserved but not activated. The Native screen supports an encrypted pending-migration journal, automatic post-commit settings/selection recovery after restart, user-driven same-file retry for pre-commit interruption, and explicit verified export of retained encrypted backups. Recovery never changes Flutter or Native profiles; the user can keep using the existing Flutter app/tunnel as the non-destructive rollback path. Automatic import of a source file after pre-commit interruption and destructive rollback of Native rows are intentionally not implemented.
- CI has not been re-run by request: complete this implementation batch first, then run the aggregate checks and fix compile/test issues together.

- Follow-up hardening: subscription source name/URL edits now validate and persist atomically; duplicate checks fail closed if existing encrypted source data is missing or cannot be decrypted; source IDs use strict UUID format validation. Starting a new fetch clears the previous reviewed payload to prevent accidental import of stale content after a failed fetch, and source deletion is serialized with other UI operations.

- Additional safety hardening in this implementation batch: subscription URL validation rejects whitespace/control characters and fragments; the fetch loop checks coroutine cancellation; profile editor and subscription import abort if an existing encrypted profile cannot be decrypted during duplicate checks; VMess and legacy Shadowsocks Base64 input receive stricter character validation; the Xray version probe drains output concurrently with bounded buffering to avoid a process pipe deadlock. Added URL validation regression cases.
- Fixed VMess parser JVM-test NPEs: import validation and the config converter now share a bounded, strict pure-Kotlin Base64 decoder (no Android framework stub dependency); malformed JSON/UTF-8 and over-limit payloads produce explicit import-validation errors. Parser tests use the JVM Base64 encoder and assert the specific error categories.


- Legacy migration backup hardening: enforced the 16 MiB snapshot cap again at the backup-storage boundary (not only in the JSON decoder), bounded encrypted backup reads before allocation/decryption, restricted backup directory/file permissions to the app owner, synced the encrypted temporary file before atomic publication, and verified restored plaintext size plus SHA-256. Added pure size-limit tests.
- Legacy migration preflight now bounds profile IDs and display names in addition to group names and payloads. An idempotent retry must match the committed profile count and selected-profile metadata; a retry with a changed plan is rejected rather than reported as already committed. Added regression coverage.
- These are source-level changes only. The Android Gradle compile/unit-test suite and CI still need to run against the final PR head; no Native VPN/TUN/device acceptance is implied.


- Found and fixed an encrypted-profile capacity mismatch: the parser/resolver allowed 1 MiB plaintext profiles (up to 3 MiB encrypted Base64), while the Room domain contract had capped ciphertext at 32 KiB. This prevented larger otherwise-valid imports from being persisted. The domain limit now matches the parser's shared 3 MiB envelope ceiling.
- Hardened NativeProfileVault save/load with a 1 MiB plaintext cap, encrypted-envelope cap, and ProfileReference metadata validation. Added regression coverage for accepting the maximum supported payload and rejecting one byte over the limit.


- Fixed another JVM-test portability defect in Shadowsocks import validation: SIP002 and legacy credentials no longer use Android `Base64.decode()` from local unit-test code. They now share the bounded pure-Kotlin strict decoder used by VMess, and malformed UTF-8 test fixtures use the JVM Base64 encoder. Added valid SIP002 and legacy Shadowsocks parser cases.


- Final migration-boundary review found that legacy preflight limits (IDs/names/groups) were wider than the Native Room `ProfileReference` contract. Aligned them to the actual persistence limits (ID 128 chars, display/group names 120 chars), and made `LegacyProfileMigrationExecutor` re-run side-effect-free preflight validation at the persistence boundary before writes. Added tests for oversized group names and plans that bypass preflight. This still does not enable or perform automatic migration; explicit consent and verified encrypted backup remain mandatory.


## Post-Phase-6 checkpoint — 2026-12-24

This section supersedes earlier branch-specific and pre-merge status notes above.

- PR #207 and the follow-up PR #208 are merged. Native Foundation run #240 passed Native unit tests and packaged Xray/tun2socks verification.
- Nexo Android Build run #568 passed Flutter analysis, all Flutter tests and APK builds. The run failed only at artifact upload because the GitHub Actions storage quota was exhausted. PR #210 is now merged and validation-only manual runs skip artifact upload.
- Phase 6 implementation is complete. A real installed-app file handoff/restart and device acceptance remain deferred gates; they do not imply unfinished migration source implementation.
- Current production ownership is unchanged: Flutter remains the sole active VPN/TUN owner. Native `ACTION_START` still deliberately fails closed. Do not expose a Native connect action or create a second VPN service until the full authenticated packet path and service lifecycle are integrated and verified.
- Next development target is Native runtime/service integration, followed by DNS/routing/split-tunnel activation and remaining feature parity. Keep version/update compatibility, Room schema snapshots, supply-chain provenance, SBOM/CVE/license review and real-device no-leak acceptance as explicit gates.
- Do not remove Flutter or publish a release as part of these implementation PRs.


## Repository consolidation — 2026-12-25

- The current `NativeXrayVpnService` source now contains the service-owned startup transaction: protected runtime resources, Xray launch and H handshake, TUN establishment, tun2socks launch, FD handoff, packet-path probe, rollback and stop ownership. The typed adapter and coordinator require authenticated packet-path readiness before Connected.
- The Activity-owned consent/bind/connect/disconnect flow is still not wired into the Native UI. `ACTION_START` remains fail-closed, and Flutter remains the only active production VPN/TUN owner. Source-level service composition is not device acceptance.
- Removed the superseded, unreferenced controller stack (`NativeXrayProcessController`, `NativeXrayEngineRuntime`, `NativeXraySocketProtector`, `NativeTun2SocksController` and their obsolete interfaces/tests). The active implementation is `NativeXrayRuntimeLauncher`, `NativeTun2SocksRuntimeLauncher`, `NativeProtectedRuntimeResources` and `NativeTun2SocksFdHandoff`.
- Native Debug builds now use `com.nexo.nexo_vpn.native` so they can be installed alongside Flutter without replacing the production app. The release application ID remains unchanged.
- The source-level build/test workflow has not yet been rerun on the consolidated PR head. Physical-device traffic, DNS, IPv4/IPv6, routing, network handover, stop/revoke and no-leak acceptance remain outstanding.
