### PR #195 review hardening — 2026-12-23

- All Xray/tun2socks child-process launch paths now share a strict environment builder. The config-test and version-probe subprocesses no longer inherit arbitrary application variables; only Android ELF loader/runtime keys survive, with narrowly approved geodata overrides where needed. Added JVM coverage for inherited-secret removal and invalid overrides.
- Local Unix-socket connects for both TUN-FD handoff and the protected-socket client now use the actual `LocalSocket.connect(endpoint, timeout)` overload. `SO_TIMEOUT` alone only bounds later reads.
- The final transport-start commit gate rechecks that the same service-owned protection broker remains open and positively handshaken; an earlier H acknowledgement cannot outlive a broker shutdown and still commit startup.
- A duplicate/concurrent transport-start attempt no longer rolls back the resource group owned by the first attempt.
- The dual-stack TUN and Xray/tun2socks MTU policy now rejects values below 1280 bytes when IPv6 is enabled, consistent with RFC 8200. IPv4-only TUN policies may still use the IPv4 minimum.
- Private config publication now removes a target if post-rename verification fails, avoiding orphaned credential-bearing JSON/YAML. Geodata publication similarly removes a newly created dangling symlink when its target verification fails; a regression test covers that failure.
- The pinned AAR content check now covers both debug and release runtime classpaths and is attached to the common Android `preBuild` task.
- Protected broker/DNS worker shutdown now waits for bounded termination before the session resource group can report success; child-process stop uses one total deadline rather than a full graceful timeout plus a second full forced-stop timeout. The TUN-FD handoff retry budget was shortened so its descriptor critical section cannot hold service teardown for the previous 12+ second worst case.
- The Xray launcher now relies on the config validator's pinned-runtime probe instead of starting a duplicate version-probe subprocess immediately before config-test.
- Tests have been added but not executed. The consolidated CI pass remains deferred until the review batch is complete; no device testing, merge or release is claimed.

### Coordinator cancellation after successful stop

- Hardened the coordinator's stop, profile-replacement and failed-session retry paths against caller cancellation arriving while a bounded `NonCancellable` stop is in progress. If the engine actually stops successfully before cancellation is re-delivered, the coordinator now preserves `Disconnected` and does not start a replacement; a stop timeout or stop failure remains a cleanup failure. Added virtual-time regressions for explicit disconnect and profile replacement cancellation. Tests are added but remain unexecuted pending the consolidated CI pass.

### Coordinator bounded-stop timeout regressions

- Added virtual-time JVM regressions for a timed-out stop during profile replacement and during explicit disconnect. Both assert that the coordinator exposes the generic cleanup-failure state, and replacement startup is blocked when the previous engine cannot be stopped within its configured deadline. These tests are added but remain unexecuted until the consolidated CI pass.

# Native Migration — Missing Gates and Pre-Phase-1 Audit

**Baseline:** main after PR #193, commit `0af2e49a50f5c413749efec0b6732ef0847553be`  
**Purpose:** Close planning gaps found while re-reading the repository and existing migration roadmap before implementing the native runtime.  
**Status:** Planning and source-tree audit only; no live Android VPN or device acceptance is claimed.

## Newly explicit migration gates

These items existed as scattered risks or assumptions, but were not represented clearly enough as hard exit criteria in the compact four-phase roadmap. They must be completed and evidenced before Flutter removal or a production Native release.

### 1. Xray runtime provenance, API and redistribution gate

- Identify the exact Android AAR and all bundled executable/shared-library artifacts, including Xray and tun2socks, by version, ABI, SHA-256, upstream source/build commit and reproducible or source-bound build evidence.
- Inspect the exact artifact contents, exported JNI/native APIs, process launch contract, Unix socket/SCM_RIGHTS TUN-FD handoff, socket-protect callback, DNS behavior, logging and shutdown behavior. Do not assume an AAR coordinate or README statement proves the Kotlin integration API.
- Verify MPL-2.0 obligations for Xray and licenses/notices for every bundled component and modified build artifact. Preserve source offers, notices and corresponding source/build instructions where required.
- Decide and document whether to retain the current `dev.tfox.fluttervless:xray-android:26.11.9-protect1` artifact or build/maintain a clean Native-owned runtime package. Do not make that choice based only on package naming.
- Acceptance evidence: artifact inventory, hash verification, API/ABI integration test, license/notice review and a checked-in decision record.

### 2. App identity, upgrade and data compatibility gate

- Keep production application ID `com.nexo.nexo_vpn`, signing identity and update path compatible.
- Reconcile Native version metadata with the current Flutter app (`pubspec.yaml` currently reports `4.1.1+30`; Native foundation currently reports `versionCode 29` / `versionName 4.0.0`). Version alignment must be deliberate before a Native candidate is distributed.
- Define and test profile IDs, selected profile, groups, subscription sources, app settings, DNS/routing/split-tunnel preferences and encrypted-storage format migration.
- Provide user-visible consent, a verified encrypted backup, resumable migration state, idempotent retry, transaction/rollback behavior and a documented recovery path. Never delete or overwrite legacy data before Native reads and backup verification succeed.
- Acceptance evidence: migration fixtures, interruption/failure injection, rollback and upgrade/install compatibility checks.

### 3. Security, privacy and supply-chain gate

- Run a complete lockfile-based OSV/CVE review and generate an SBOM for Native app dependencies and packaged runtime artifacts; record unresolved findings and disposition.
- Audit logs, crash reports, exported components, intent/deep-link parsing, profile secrets, backup/export behavior, file permissions, temporary files and child-process handling.
- Confirm the Android VPN service declaration/foreground behavior and permission flow are least-privilege and comply with current target SDK requirements.
- Document repository license status and third-party notices; Nexo currently has no repository-level LICENSE, which is a project-owner decision and must not be confused with dependency licenses.
- Acceptance evidence: dated dependency/SBOM report, security checklist, license review and no credential-bearing diagnostic output.

### 4. Real tunnel and traffic acceptance gate

- CI compilation, unit tests, config validation, packaged binary checks and process-start tests are not proof of a functioning VPN.
- Prove exactly one owner of Android VPN consent and TUN descriptor; the Native implementation must not coexist with or compete against the legacy Flutter VPN service.
- Verify live traffic through Xray↔TUN/tun2socks, DNS, routes, MTU, IPv4/IPv6, app exclusions, direct/proxy/block rules, reconnect/revoke/stop failure handling and no-leak behavior.
- Acceptance must include real devices and networks: Wi-Fi/mobile handoff, screen-off/doze, app background/foreground, Always-on/lockdown, repeated connect/disconnect, permission denial, process death, upgrade and rollback.
- Acceptance evidence: reproducible test matrix with device/Android/network context, expected/actual outcomes and safe redacted logs. No production migration before this gate.

### 5. Flutter-removal and clean-build gate

- Inventory all Flutter/Dart/plugin references, generated Android project assumptions, build scripts, CI workflows, docs, assets, tests, release signing and artifact validation.
- Replace the Flutter build/release path with a Native-only reproducible build and verify APK/AAB contents, ABI coverage, runtime packaging, app ID, signing/update compatibility and notices.
- Remove Flutter/Dart, `flutter_vless`, Flutter-generated project setup and obsolete bridge patches only after Native parity and recovery are accepted.
- Prove from a clean checkout that the final app builds, tests, packages and installs without Flutter/Dart tooling or artifacts. Keep release publishing opt-in and separate from merge/integration CI.

## Baseline observations to keep visible

- Native module is currently a Kotlin/Compose foundation, not a production VPN client.
- Native manifest declares INTERNET/network-state and foreground-service permissions, an exported `VpnService` protected by `BIND_VPN_SERVICE`, and the Android 14+ `systemExempted` foreground-service type/permission. Exported binding is required for Android's system process; ordinary apps remain blocked by the binding permission. The service has guarded foreground, consent, TUN, resource-ownership, protected-broker, Xray/tun2socks and FD-handoff hooks plus an internal rollback transaction. However, `onStartCommand` remains fail-closed: Activity consent-result orchestration and production startup wiring are not enabled, and the transport transaction stops at FD handoff pending authenticated packet-path proof.
- Native runtime/session abstractions and config tests do not establish a live packet path.
- Native DataStore persists a validated `native_blocked_applications` set (the Native equivalent of legacy `blockedApps`) with a bounded package count, deterministic ordering, duplicate/malformed-name rejection and protection against excluding Nexo itself. `NativeXrayVpnService` now exposes a suspending preparation adapter that reads the saved set before building the validated full-tunnel configuration; `NativeTunInterfaceConfiguration.applyTo()` applies each entry through Android's `addDisallowedApplication()`. The adapter is not yet invoked from `onStartCommand`, and installed-package resolution plus complete startup/rollback orchestration remain Phase 1 gates.
- Native app version metadata trails the current Flutter app version.
- Current README still describes Flutter and `flutter_vless` as the production framework/runtime integration; that description should only be replaced during the final cutover, after the old path is actually removed.
- No project-level Nexo LICENSE is present. Third-party notices are not a substitute for a project license decision.
- Physical-device testing was previously deferred during development, but it remains mandatory for final acceptance.

## Roadmap mapping

- **Phase 1 — Native Xray runtime + real VPN service/TUN:** satisfy runtime provenance/API prerequisites first; implement one Native service owner and real FD/traffic path, with Flutter still the production owner until proven.
- **Phase 2 — Feature parity + migration:** include identity/version compatibility, encrypted backup, consent, durable migration, interruption recovery and rollback.
- **Phase 3 — Security/stability/final acceptance:** include full SBOM/CVE/license review and device/network no-leak/endurance matrix.
- **Phase 4 — Flutter/Dart/bridge removal:** include clean-checkout Native-only build, APK/AAB and signing/update compatibility verification, docs/workflow cleanup, and explicit release opt-in.

## Explicit non-goals of this audit PR

- No VPN service or runtime behavior changes.
- No Xray dependency replacement or version bump.
- No profile/storage schema changes or migration execution.
- No app version or signing changes.
- No release publishing.


### Latest continuation update (2026-12-23 — selected-profile preparation and secret-buffer cleanup)
- Added `NativeVpnSessionPreparationUseCase` and registered it in `NexoAppContainer`. It reads the selected Native profile ID from DataStore, resolves/decrypts the stored profile, assembles the Xray/tun2socks session configuration using one bounded MTU, and runs the pinned Xray config-test validator. It returns the assembled session only when engine validation succeeds; all other outcomes are typed failures. This is preparation only and does not start a VPN service or claim packet readiness.
- Hardened `NativeProfileConfigResolver`: decrypted profile byte buffers are now zeroed after strict UTF-8 decoding, on malformed UTF-8, and before rejecting oversized decrypted payloads. Added JVM regression tests for all three cleanup paths.
- No actual service startup was enabled. Consent/foreground lifecycle, rollback, TUN establishment, child launch, authenticated packet-path readiness and connection UI remain outstanding.


### Latest continuation update (2026-12-23 — session snapshot and TUN policy consistency)
- Refined `NativeVpnSessionPreparationUseCase` to collect the selected profile ID and blocked-app list from a single combined DataStore Flow snapshot. It validates the persisted exclusions again at the preparation boundary and returns a typed failure for corrupt/invalid stored policy.
- A successful preparation outcome now carries both the validated `NativeXraySessionConfig` and the exact disallowed-application snapshot. The service TUN-policy factory consumes that same snapshot and takes MTU directly from the prepared session config, preventing a profile/preference race or Xray-vs-tun2socks-vs-TUN MTU drift.
- Added JVM tests for no profile selected, DataStore read failure, malformed persisted split-tunnel policy, and cancellation propagation. These tests are added but have not been executed.
- Startup remains intentionally unwired from `onStartCommand`; no Native tunnel is activated.


### Latest continuation update (2026-12-23 — Native transport startup transaction)
- Added a single background-thread service transaction that consumes only a successful `NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime` snapshot. It initializes the one session resource owner, starts the protected broker, writes both private configs, launches Xray and waits for the positive H protection handshake, establishes TUN using the same prepared MTU and blocked-app snapshot, starts tun2socks and transfers the TUN FD.
- Any exception during this transaction closes the service-owned resource group before propagating the failure. The service does not create a second VPN service or alter the Flutter-owned production tunnel.
- The transaction returns the deliberately explicit `FdHandoffCompleteAwaitingPacketProbe` state. This is not Connected: an authenticated end-to-end packet-path probe and service/coordinator integration are still blocking gates.
- Added a successful preparation regression test asserting that the engine-validated session config and exact split-tunnel exclusions survive together, including the chosen MTU. The new tests are not yet executed.
- No service startup was enabled from `onStartCommand`; this transaction is an internal integration boundary pending packet-path readiness and lifecycle/consent wiring.

### Latest continuation update (2026-12-23 — serialized service teardown)
- Serialized Native VPN service cleanup with foreground/session initialization so concurrent stop, revoke and destroy paths cannot race the service's foreground/session bookkeeping.
- Teardown now clears stale session-group and protected-broker references after the one-shot owner closes, treats foreground-notification removal failure as an unsuccessful cleanup, and keeps the failure sticky. The service owner remains terminal; this does not enable an unsafe same-instance restart.
- This is lifecycle hardening only. The start command remains fail-closed, Flutter remains the production tunnel owner, and no CI/device test or release is claimed.

### Latest continuation update (2026-12-23 — dependency-aware teardown)
- Fixed Native session teardown ordering. Xray must complete its protected-socket handshake before the TUN can be established, but that startup dependency previously meant reverse-registration cleanup could close TUN before Xray.
- Added identity-checked moveToEnd for an already-owned resource and move the Xray process behind the TUN in the ownership order only after the protection handshake and TUN establishment succeed.
- Reverse teardown is now: tun2socks child/socket, Xray child, TUN descriptor, private config files, then protected broker/resolver. Added unit coverage for this ordering and for rejecting moves of foreign/closed resources.
- Hardened tun2socks forwarder close so private socket unlink is attempted even if child shutdown fails; if both operations fail, the second failure is retained as suppressed.
- These changes do not activate the service or claim packet readiness. CI remains deferred until the implementation batch is complete.


### Latest continuation update (2026-12-23 — startup/teardown commit gate)
- Linearized the final Native transport-startup success decision with service stop/revoke/destroy. Startup still runs off the main thread; a short synchronized commit gate now verifies consent, foreground state, active session identity, accepting resource ownership, and live owned Xray/tun2socks processes before returning the FD-handoff-pending result.
- This closes the window where teardown could complete during the final FD handoff and the startup caller could nevertheless receive a stale success result. The result still does not mean Connected; authenticated packet-path readiness remains mandatory.
- Tests have not been run; CI remains deferred until the implementation batch is complete.


### Latest continuation update (2026-12-23 — cancellation-safe failed-session retry)
- A caller cancellation could previously interrupt the coordinator's cleanup attempt before retrying a failed Native session. The coordinator now performs that stop attempt in a bounded NonCancellable section, matching the existing startup-failure and disconnect cleanup guarantees.
- Added a regression test that cancels a retry while previous-session cleanup is blocked and verifies that cleanup completes and no replacement engine session starts.
- Test source was added but has not been executed; CI remains intentionally deferred.


### Latest continuation update (2026-12-23 — session resource ownership regression coverage)
- Added JVM regression coverage that moving an already-last resource does not duplicate its ownership/close, and that a rejected late resource whose close fails permanently marks session cleanup unsuccessful.
- This supplements the dependency-order tests and protects the fail-closed cleanup contract. Tests remain unexecuted pending the planned consolidated CI pass.


### Latest continuation update (2026-12-23 — idempotent session resource registration)
- Made registration identity-idempotent: accidentally adding the exact same resource instance twice no longer creates duplicate ownership entries or double-closes it. A duplicate registration is accepted as the existing ownership rather than closing a still-owned resource.
- Added a JVM regression test verifying the resource remains open while owned and is closed exactly once at session teardown. Tests remain unexecuted pending consolidated CI.


### Latest continuation update (2026-12-23 — coordinator readiness contract)
- Tightened the `NativeVpnEngine` contract so startup returns an explicit result. The coordinator accepts `Connected` only for `AuthenticatedPacketPathReady`; `AwaitingPacketPathProbe` is treated as a startup failure and triggers bounded cleanup.
- Added a regression test proving that a successful process/TUN-FD handoff without authenticated packet-path verification cannot leave the coordinator in `Connected`.
- This is a fail-closed contract, not an implementation of the authenticated probe. No production adapter currently supplies that proof, so service startup remains disabled and Flutter remains the production tunnel owner.


### Latest continuation update (2026-12-23 — startup rollback observability)
- The coordinator now distinguishes a failed startup from a failed rollback in its redacted session state. If engine startup fails and the bounded NonCancellable stop attempt also fails/times out, state reports `Native VPN engine cleanup failed.` rather than implying ordinary startup failure.
- Added a JVM regression test verifying the stop attempt occurs and the state exposes only the generic cleanup failure, not process/endpoint exception details.
- This improves failure observability; it does not claim that cleanup succeeded. The session remains Failed and a subsequent retry must complete another bounded stop before replacement startup.
- Tests remain unexecuted pending the consolidated CI pass.


### Latest continuation update (2026-12-23 — stop-failure state accuracy)
- Coordinator disconnect, replacement-stop and failed-session retry paths now report a redacted cleanup-failure state when the engine cannot stop within the bounded operation, rather than retaining a stale generic startup error.
- A failed-session retry cannot proceed to a replacement start unless the previous runtime stop succeeds. Added regression coverage for failed stop during replacement and failed stop during retry; fixed the Kotlin JSON fixture escaping during review.
- Tests remain unexecuted pending consolidated CI.


### Latest continuation update (2026-12-24 — service-backed Native engine adapter)
- Added `NativeXrayVpnEngineAdapter`, which binds one locally-bound `NativeXrayVpnService` to the coordinator contract and requires exact equality with the prepared config and split-tunnel snapshot.
- Added a local binder for app-owned service binding while preserving Android's system VPN binding path. The service remains inert from `ACTION_START`; no Activity consent/binding/connect flow has been enabled.
- Added `startRuntimeSession` to compose the existing protected Xray/TUN/tun2socks/FD-handoff transaction with the authenticated HTTPS 204 probe. Probe failure, cancellation, or lost service ownership rolls back the resource group; successful probe is followed by a service-ownership recheck.
- Added an app-container factory to construct the coordinator after the UI binds to the service; each `connect(prepared)` passes the current typed profile/MTU/exclusion snapshot, allowing safe profile replacement without rebuilding the coordinator.
- Added regression coverage for coordinator propagation of the exact prepared config and exclusion list, and for exclusion-order-independent session fingerprints.
- PR #213 contains these changes stacked on PR #212. GitHub reports the branch is mergeable and 14 commits ahead of its base. CI/tests have not been run; do not treat the adapter as production-ready until the UI consent/bind flow and consolidated automated validation are complete. Flutter remains the only active VPN/TUN owner.


### Latest continuation update (2026-12-24 — explicit Native service binding owner)
- Added `NativeVpnServiceBinding`, a single-owner helper that explicitly binds the Activity/app process to the exact `NativeXrayVpnService` instance and resolves its local binder without changing Android's system VPN binding path.
- The helper rejects duplicate bindings, handles transient disconnection, binding death and null binding, and supports idempotent unbind. It does not request VPN consent, enter foreground, start a tunnel or change Flutter's active VPN ownership.
- This closes only the low-level binding utility gap. ActivityResult-based VPN consent, lifecycle-scoped binding ownership, preparation/coordinator invocation, connect/disconnect UI and automated validation remain outstanding. PR #214 is stacked on #213 (which is stacked on #212); review in dependency order. No CI or device tests have been run.


### Native consent and connection-session orchestration groundwork (2026-12-24)
- Added `NativeVpnConnectionSession` as an inert Activity-owned orchestration boundary. It requests consent only through a caller-supplied Activity result launcher, independently re-checks `VpnService.prepare()`, binds to the exact local Native service, prepares the selected profile/policy snapshot, and delegates startup to the authenticated-readiness-gated coordinator.
- Exposes explicit connection state and typed preparation/start outcomes. A service loss is surfaced as a failed state; cleanup failure prevents the lifecycle owner from silently releasing the service binding.
- This is not wired into the Home screen or enabled as a second active VPN owner. Flutter remains the only active tunnel owner. A product-level Native cutover must still be explicitly planned and must not overlap Flutter's active tunnel.
- Added an inert app-container factory so the Activity can obtain this orchestration object without constructing runtime resources or binding the service.
- Service process death releases the binding and discards the stale coordinator; startup checks the service generation before and after preparation/runtime startup to avoid reporting Connected after service loss. Closing the session is terminal and prevents a late consent result from starting a tunnel.
- Remaining: ActivityResult/UI integration at the deliberate cutover point, lifecycle/ViewModel ownership and recreation policy, regression tests for orchestration and cancellation, compile/unit validation, and end-to-end traffic acceptance. No CI/device tests have been run.

### Latest continuation update (2026-12-24 — Native connection lifecycle and stale binding callback hardening)

- Consolidated the remaining Phase 7 lifecycle work in PR #218. The Activity-owned connection session now races pending VPN-consent results against permanent closure, avoids launching consent after closure, and bounds service-binding callback waits without converting a caller-owned timeout into a platform binding failure.
- Added regression tests for consent cancellation, pre-closed sessions, caller-vs-platform binding deadlines, and service-binding callback ownership.
- Hardened NativeVpnServiceBinding so terminal callbacks (onBindingDied and onNullBinding) are ignored when they belong to a connection that is no longer the active binding. This prevents a queued callback from an obsolete ServiceConnection from incorrectly marking a newer session as disconnected.
- Reconnect still retries a stale platform unbind before creating a new binding; cached binder/coordinator references are cleared only after Android accepts release. Startup remains fail-closed and Connected still requires authenticated packet-path proof.
- No Home-screen connect action, parallel VPN service, Flutter tunnel handoff, Flutter removal, or production cutover is enabled. Flutter remains the sole active production VPN/TUN owner.
- The tests are source additions only and have not been executed. No Gradle build, CI run, or device test has been performed for this PR; manual Native Android Foundation validation remains required.

### Phase 7 continuation — binding cancellation and failure-state regressions (2026-12-24)
- Added lifecycle regression tests proving caller cancellation cancels an in-flight service bind and propagates instead of being translated into a platform bind failure.
- Added a regression test proving an ordinary platform binding exception propagates when session closure has not won the race.
- Added pure state-transition tests proving cancellation and generic startup failures cannot erase a more specific service-loss or uncertain-cleanup failure.
- Added coverage for the conservative fallback when a coordinator is unavailable during disconnect.
- These are source-level test additions only. No Gradle build, unit-test task, CI workflow, or device test was run for this update.
- The Native service remains inert from ACTION_START; no Home UI connection action, Flutter tunnel handoff, parallel VPN service, or production cutover was introduced.
- Added a timeout-cleanup regression test verifying that expiry of the binding-specific deadline cancels the suspended platform callback wait before returning a safe binding-timeout failure.

### Phase 7 continuation — explicit close outcome and retained binding ownership (2026-12-24)
- Added `closeAndReport()` with explicit engine-stop and platform-unbind outcomes so Activity disposal can distinguish a clean shutdown from uncertain tunnel cleanup or failed Android binding release.
- Updated `close()` to throw a safe cleanup failure rather than silently unbinding after coordinator stop failure. A failed engine stop now retains the binding/coordinator references for diagnosis and retry instead of clearing ownership optimistically.
- Pre-existing service-loss failure with no coordinator is treated as an unconfirmed engine stop during permanent close; this avoids converting a failure state into a false clean shutdown.
- These changes remain lifecycle foundation only. No Home UI integration or production tunnel ownership switch has been enabled. Source changes and test additions have not been compiled or executed; manual validation is still required.


## Phase 7 completion checkpoint — 2026-12-24

**Implementation status: complete in PR #218; validation status: pending.** The Phase 7 lifecycle foundation now includes the single service-binding owner, reconnect/release semantics, typed prepared-session handoff, consent revalidation, authenticated packet-path readiness gate, service-loss detection, cancellation/close races, binding-specific timeout handling, explicit shutdown outcomes, and regression test source for these lifecycle contracts.

The phase is considered implementation-complete only for this lifecycle foundation. The following remain acceptance/cutover gates and are intentionally not counted as unfinished Phase 7 code: running the Native Android Foundation Gradle/unit-test workflow; ActivityResult and Home UI connect/disconnect wiring; ViewModel/recreation policy and user-facing connection UX; installed-device consent/reconnect/traffic/no-leak/endurance validation; switching production VPN ownership from Flutter; and Flutter/Dart/bridge removal. Until those gates are reviewed and accepted, Native connection orchestration remains inert unless explicitly invoked by a caller, and Flutter remains the sole active production VPN/TUN owner. No CI, Gradle build, unit tests, or device tests have been run for PR #218 as of this checkpoint.


### Repository audit and runtime consolidation — 2026-12-25

- `NativeXrayVpnService` now composes the protected broker/DNS resolver, Xray process launcher, TUN establishment, tun2socks launcher, SCM_RIGHTS FD handoff and authenticated packet-path probe under one service-owned resource group. The typed adapter/coordinator does not report Connected until the packet-path probe succeeds.
- The Activity-owned consent/binding/connect/disconnect flow is still not wired into the Native UI. `ACTION_START` remains fail-closed; Flutter remains the only active production VPN/TUN owner. Do not treat source-level transaction wiring as live device acceptance.
- Retired the superseded unreferenced process/controller prototype stack (`NativeXrayProcessController`, `NativeXrayEngineRuntime`, `NativeXraySocketProtector`, `NativeTun2SocksController` and their obsolete interfaces/tests). The active implementation is the service-owned `NativeXrayRuntimeLauncher`, `NativeTun2SocksRuntimeLauncher`, `NativeProtectedRuntimeResources` and `NativeTun2SocksFdHandoff` path.
- Native Debug app identity is now isolated as `com.nexo.nexo_vpn.native`; the production application ID remains unchanged.
- A fresh Native Foundation workflow run and real-device acceptance are still required on the final PR head.
