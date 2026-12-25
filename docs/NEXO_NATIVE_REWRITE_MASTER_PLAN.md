# Nexo Native Rewrite — Repository Audit & Implementation Master Plan

**Status:** Proposed implementation baseline  
**Audit baseline:** `main` at `42d69b77123c6f64558ecefbe3858d02f3dd7ade`  
**Plan date:** 2026-12-25  
**Purpose:** Replace the current Native foundation with a deliberately designed Kotlin/Compose application, while preserving the Flutter production app until the replacement is accepted.

> This document is based on a source-tree, build, manifest, runtime, persistence, migration, test and existing-roadmap review. It is not a claim of a successful live VPN, device acceptance, complete security audit or release readiness.

## 1. Executive decision

Nexo should be rebuilt as a **single-engine, modular Kotlin Android application**. Xray Core is the only engine in the first product scope. The design should borrow architectural lessons from v2rayNG and Happ, not their source code or assumptions.

The current Native implementation should be treated as a **reference implementation and source of reusable domain behavior**, not as the foundation that must be incrementally expanded. Start a clean Native application structure and port only reviewed, tested capabilities.

### Decisions for the rewrite

1. **One VPN owner:** one Android `VpnService`, one TUN descriptor and one serialized session lifecycle.
2. **One engine:** Xray Core only. Do not add sing-box, an engine registry, multi-engine routing or generic plugin architecture.
3. **Native UI:** Kotlin + Jetpack Compose + Material 3.
4. **Initial process model:** keep the service in the application process for the first working slice. A dedicated `:vpn` process is not the default: it adds Binder/IPC, process-death recovery and cross-process storage complexity. Revisit only if a measured stability or isolation requirement justifies it.
5. **Engine boundary:** isolate all binding-specific code behind a small Xray adapter. AndroidLibXrayLite is the leading candidate, not yet a production-accepted dependency. Prove its exact API, TUN handoff, lifecycle, ABI, 16 KB page compatibility, license and reproducible pinning in Phase 0 before committing to it.
6. **TUN strategy:** prefer Xray's supported native Android TUN integration if the selected binding proves it end-to-end. Do not preserve tun2socks merely because the current Flutter-derived AAR bundles it. Retain a tun2socks path only if a measured compatibility requirement makes it necessary.
7. **Self-exclusion:** exclude the Nexo package from its own VPN in v1 using Android's per-app VPN policy. This avoids routing the engine's own sockets back into its tunnel. It also means Nexo's own bootstrap, subscription and internal requests do not traverse its VPN; document this behavior.
8. **Storage:** Room for structured records, DataStore for preferences, Android Keystore-backed encryption for profile secrets. No shared database access across processes unless a deliberate multi-process design is implemented.
9. **Migration:** Flutter remains installed/buildable and remains the production VPN owner until Native feature parity, data migration, rollback and real-device traffic acceptance pass. Never run two competing VPN services.
10. **Future extensibility:** SSH and MasterDNS are future product capabilities, not v1 implementation tasks. Keep domain boundaries clean without creating unused abstractions now.

## 2. What the repository contains today

### Repository shape

At the audited `main` SHA, the repository has 346 tracked tree entries and three meaningful product/build areas:

- `lib/`, `native/`, `pubspec.yaml`: the existing Flutter product, models, profile/configuration services, settings, subscription behavior and Flutter VPN integration.
- `native-android/`: a Kotlin/Compose Native foundation, currently built as a **single Gradle application module** (`:app`), not the modular architecture proposed for the rewrite.
- `docs/`: several overlapping historical migration, completion, parity, runtime and audit plans. These are useful evidence, but they describe incremental Flutter-to-Native migration and must not be mistaken for the new rewrite specification.

### Current Native implementation — strengths worth reusing selectively

- Kotlin + Compose entry point, navigation and settings foundations.
- Room profile metadata repository and DataStore preferences.
- Keystore-backed profile secret handling and encrypted profile vault.
- Profile import/export/edit, URI parsing, subscription parsing/fetch/review and migration codecs.
- Extensive JVM tests around parsers, bounds, encryption, migration, session coordination and resource ownership.
- Xray config assembly/validation, pinned runtime artifact checks, process supervision, protected-socket broker, TUN resource ownership, tun2socks FD handoff and authenticated packet-path probe building blocks.
- Explicit fail-closed behavior: `NativeXrayVpnService.ACTION_START` intentionally refuses to start until the full Activity consent/binding/session path is wired.

These capabilities reduce discovery work, but their presence does not make the current Native app production-ready.

### Important gaps and architectural liabilities

- `native-android/settings.gradle.kts` includes only `:app`; data, domain, UI and engine code are mostly packages inside one application module. Package names alone do not enforce dependency boundaries.
- `NexoAppContainer` manually constructs a large graph of persistence, profile, config, runtime, service and session objects. Composition and lifecycle ownership need a deliberate redesign.
- `NativeXrayVpnService` is large and owns many service/runtime/resource concerns. The actual start command remains fail-closed; Activity consent, service binding, user-facing connection flow and production orchestration are not complete.
- The current Xray artifact is `dev.tfox.fluttervless:xray-android:26.11.9-protect1`, inherited from the Flutter integration. Its package coordinate and checksum do not establish clean Native provenance, maintainability, API stability or license compliance.
- The current runtime path uses external Xray and tun2socks processes plus a protected-socket broker and FD handoff. This is a complex integration contract that must be compared against a clean native binding and native TUN path, rather than copied automatically.
- Native build metadata is behind Flutter metadata: Native `4.0.0 / versionCode 29`, Flutter `4.1.1+30`. Production application ID/signing/update compatibility must be resolved as a release gate.
- Native `minSdk 23` conflicts with the leading AndroidLibXrayLite candidate built against API 24 unless API 23 compatibility is independently demonstrated or minSdk is raised deliberately.
- Flutter feature parity is incomplete: connection UI/runtime, DNS/routing semantics, subscriptions reconciliation, full settings parity, diagnostics and final migration acceptance remain open in the historical parity/audit documents.
- The repository has overlapping historical plans and status claims. The rewrite needs one authoritative plan and a current decision log.

### What must not be inferred

A successful APK build, a packaged Xray executable, a version probe, a valid Xray config, a process launch, a socket-protection handshake or a transferred TUN FD does **not** prove user traffic traverses the VPN. Only an authenticated packet-path test and real-device network acceptance can establish that.

## 3. Keep, rewrite, defer, remove

| Area | Direction | Rationale |
|---|---|---|
| Flutter product and current release path | Keep temporarily | Production behavior and rollback reference until Native acceptance |
| Native parsers and profile fixtures | Review and port | Reuse behavior only after defining canonical domain models and tests |
| Encrypted profile vault / Keystore patterns | Review and port | Preserve security properties; simplify ownership and APIs |
| Room entities/repository and DataStore preferences | Re-design, then port data | Avoid carrying accidental schema and package coupling into the new app |
| Current Native VPN service/coordinator | Re-implement from contracts | Useful failure cases/tests, but service and orchestration are too entangled with the transitional runtime |
| Current protected broker + tun2socks stack | PoC decision, not default | Keep only if the selected Xray binding requires it and packet-path tests prove it |
| Flutter-derived Xray AAR | Replace or explicitly justify | Avoid an undocumented dependency on Flutter's fork/runtime packaging |
| Existing migration codecs/backups | Reuse selectively | Preserve real Flutter serialization compatibility and recovery guarantees |
| Historical architecture/phase docs | Supersede and cross-reference | Stop contradictory roadmaps from defining the new design |
| sing-box / multi-engine | Out of scope | No current product requirement |
| SSH / MasterDNS | Future phases after v1 | Do not create placeholder code or speculative interfaces |

## 4. Target architecture

### Runtime flow

```text
Compose UI
   |
ViewModels (screen state + user intent)
   |
Application use cases (connect, disconnect, import, update subscription)
   |-------------------------------|
Profile / Settings / Subscription  VPN Session Coordinator
Repositories                       |
   |                               Android VpnService
Room + DataStore + Keystore         |-- VPN consent + foreground lifecycle
                                   |-- TUN Builder / routes / DNS / app policy
                                   |-- Xray Engine Adapter
                                   |      |
                                   |   Xray Core (single runtime)
                                   |
                                   Session state + diagnostics
```

Rules:
- UI never owns a process, TUN descriptor, raw Xray JSON or persistent secret.
- Application use cases coordinate product behavior but do not depend on Android service implementation details.
- `:core:vpn` owns Android VPN lifecycle, TUN and serialized session transitions.
- `:engine:xray` owns Xray-specific config mapping, binding calls and runtime diagnostics.
- The service is the only owner of the established TUN descriptor. Ownership transfer and close semantics must be explicit and tested.
- Session state is published from the service/coordinator, not inferred from a button click or process existence.
- Logs and errors are typed and redacted; credentials never appear in logs, intents, command arguments or crash metadata.

### Proposed initial Gradle modules

Start with a small number of modules. Split further only when a real dependency boundary or build-time benefit exists.

```text
:nexo-app                 Application, MainActivity, navigation, DI composition
:core:model               Pure Kotlin domain models and result/error types
:core:data                Room, DataStore, repositories, migrations, secret storage
:core:profile             URI/JSON parsing, validation, import/export, subscription parsing
:core:vpn                 VpnService, TUN policy, session coordinator, state machine
:engine:xray              Xray binding adapter, config builder/validator, runtime capabilities
:feature:home             Home and connection ViewModel/UI
:feature:profiles         Profile list/editor/import UI
:feature:subscriptions    Subscription source and update UI
:feature:settings         Settings, DNS and routing policy UI
:feature:diagnostics      Diagnostics and statistics UI
:platform:android         Android-only adapters shared across core/features when justified
:build-logic              Shared Gradle conventions only when repetition warrants it
```

Do not create an abstract multi-engine API for one engine. The Xray boundary should be a small Nexo-owned interface for start, stop, readiness, capabilities and diagnostics, with only one implementation.

### Process and persistence policy

The first implementation should use one process and a bound/local service contract where practical. A separate `:vpn` process is a possible later ADR, not a default architecture decision. If introduced, pass immutable, versioned session snapshots over Binder; do not let both processes independently mutate Room/DataStore. Keep database writes in one designated owner process or adopt a supported multi-process storage design explicitly.

## 5. Canonical domain boundaries

- **Profile:** stable ID, display metadata, protocol identity, canonical connection payload, group/order and source metadata. Never expose raw secrets to Compose state.
- **Protocol payload:** protocol-specific typed data or a validated canonical representation. Xray JSON is an engine output, not the stored product model.
- **Subscription source:** stable identity, encrypted URL/credentials where required, fetch policy and last successful snapshot metadata. Refresh must be transactional and preserve user edits.
- **Network policy:** DNS mode, route rules, IPv4/IPv6 policy, MTU and per-app include/exclude policy. Validate before applying to Android or Xray.
- **Connection session:** immutable profile/policy snapshot, session ID, lifecycle state, start/stop result and sanitized diagnostics.
- **Engine capabilities:** explicit support matrix for protocol, transport, TLS/REALITY, flow, multiplex and DNS features. Reject unsupported combinations visibly; never silently discard fields.

Protocol implementation order should be based on the existing product's real usage and compatibility fixtures. Initial candidates: VLESS, VMess, Trojan, Shadowsocks, SOCKS and HTTP, with each transport/security combination individually validated against the pinned Xray version. Do not claim support for every possible Xray combination by default.

## 6. Implementation roadmap and exit gates

### Phase 0 — Architecture freeze and runtime proof

Deliver:
- Inventory of every Flutter feature, persisted field, profile format, setting, deep link and user workflow.
- ADRs for process model, Xray binding, TUN strategy, self-exclusion, minSdk, app identity and storage ownership.
- Minimal Android PoC using the candidate binding on a real device: start/stop, actual TUN packet flow, DNS, IPv4/IPv6 behavior, network handover and repeat cycles.
- Runtime artifact inventory: upstream source commit, build recipe, hashes, ABI/ELF metadata, 16 KB page-size compatibility, license/notices and supported Android API.
- Binding comparison against the current Flutter-derived AAR and libXray; decide only from measured requirements.

Exit gate: one binding/TUN path is selected with evidence; unresolved critical provenance, API or traffic blockers stop the rewrite before UI expansion.

### Phase 1 — Clean Native foundation

Deliver:
- New module graph, build conventions, version catalog/locked dependencies and reproducible Gradle wrapper/toolchain.
- Application composition, navigation, Material 3 theme, RTL/localization foundation and typed error/result conventions.
- Room/DataStore/Keystore boundaries, schema snapshots and repository tests.
- Logging/redaction policy, dependency verification and baseline unit-test setup.

Exit gate: clean checkout builds the Native shell; module dependency rules are enforced; no old runtime or Flutter plugin is required by the Native app.

### Phase 2 — Profile and configuration domain

Deliver:
- Canonical profile model and protocol capability matrix.
- Bounded, strict UTF-8 URI/JSON/Base64 parsing; import from clipboard, QR, file, share intent and deep link.
- Profile CRUD, selection, ordering, groups, duplicate handling, editing and export.
- Xray config builder/validator isolated in `:engine:xray`.
- Real-world compatibility fixtures and round-trip tests.

Exit gate: supported profile workflows pass deterministic tests and unsupported options produce actionable errors.

### Phase 3 — VPN runtime and service lifecycle

Deliver:
- VPN consent and foreground service flow.
- Single serialized session coordinator and explicit state machine.
- TUN establishment, routes, DNS, MTU and self-exclusion policy.
- Xray adapter start/readiness/stop with bounded timeouts and deterministic rollback.
- Network callbacks, revoke, cancellation, process death and repeated start/stop handling.
- Packet-path probe that tests traffic from outside the Nexo package.

Exit gate: authenticated traffic traverses the selected Xray/TUN path on physical devices; 20 repeated start/stop cycles, DNS checks, IPv4/IPv6 policy and network-switch tests pass. A delay ping alone is not sufficient.

### Phase 4 — Product UI and feature parity

Deliver:
- Home connection UX driven by real session state.
- Profile, subscription, settings, DNS/routing, per-app policy and diagnostics screens.
- Subscription fetch/update/reconciliation with last-good snapshot rollback.
- Statistics, delay semantics, notifications, share/QR/deep links and accessibility.
- Feature parity matrix with each Flutter feature marked implemented, intentionally excluded or deferred with reason.

Exit gate: no fake controls; each shipped UI capability has a tested application use case and runtime behavior where applicable.

### Phase 5 — Data migration and recovery

Deliver:
- Versioned export/import contract based on actual Flutter serialization fixtures.
- Preview, explicit consent, encrypted backup and verified restore.
- Durable migration journal, idempotent retry, interruption recovery and rollback.
- Preservation of IDs, groups, selected profile, subscription metadata and supported settings.
- Upgrade/signing/application-ID compatibility validation.

Exit gate: migration succeeds on representative real datasets and injected failures never destroy the original Flutter data.

### Phase 6 — Reliability, security and release readiness

Deliver:
- Device matrix for supported Android versions, OEM background behavior, Wi-Fi/mobile handover, screen-off, revoke, Always-on/lockdown where supported and endurance.
- No-leak checks for DNS, IPv4/IPv6, route policy and app exclusions.
- FD/process/thread leak checks, memory/battery/throughput/latency measurements.
- SBOM, CVE review, license notices, runtime provenance and supply-chain checks.
- Backup rules, exported components, intents, secrets, logs, crash diagnostics and network security review.
- Native version/signing/update path and clean Native-only build validation.

Exit gate: documented real-device acceptance and no unresolved critical security, runtime or data-loss defects.

### Phase 7 — Controlled cutover and Flutter retirement

Deliver:
- User-approved production cutover with a rollback plan.
- Native release candidate install/upgrade test using the production app identity and signing key.
- Keep Flutter source and migration recovery available until post-cutover stability criteria are met.
- Remove Flutter/Dart, `flutter_vless`, legacy bridges and obsolete workflows only after the Native release is accepted and rollback is no longer required.

Exit gate: Native is the sole production app/runtime, existing users can upgrade safely, and a clean checkout builds without Flutter tooling.

### Future roadmap — SSH and MasterDNS

Only after the Xray Native release is stable:
- Evaluate SSH as a separately scoped transport/backend with explicit product requirements and threat model.
- Design MasterDNS as a separately owned DNS capability/service with clear resolver, bootstrap, routing and privacy semantics.
- Add no speculative SSH or MasterDNS classes to the v1 runtime.

## 7. Test strategy and acceptance evidence

| Layer | Required evidence |
|---|---|
| Domain/parser | malformed input, strict encoding, bounds, duplicate and round-trip fixtures |
| Persistence | Room migrations, encrypted secrets, transaction rollback, process restart |
| Config | schema validation, supported/unsupported feature matrix, deterministic output |
| Engine adapter | start/stop/readiness, timeout, cancellation, crash and redacted diagnostics |
| VPN service | consent, foreground, TUN ownership, revoke, rollback, repeated lifecycle |
| Packet path | independent external probe, DNS resolver observation, IPv4/IPv6, route policy |
| Device | Wi-Fi/mobile handover, screen-off, OEM behavior, endurance, battery/performance |
| Migration | real Flutter fixtures, backup verification, interruption, retry, restore and rollback |
| Supply chain | pinned source/build, hashes, ABI/ELF, 16 KB compatibility, SBOM, CVE and license review |

Suggested initial targets are measurement goals, not claims: 20 successful start/stop cycles; 30-minute sustained session; 10 network handovers; zero leaked descriptors/processes; and explicit pass/fail evidence for DNS and IPv6 policy. Tune latency/throughput thresholds only after recording a repeatable reference device and network.

## 8. PR and decision discipline

- One PR should deliver one coherent phase or independently reviewable slice.
- Record architecture decisions in `docs/adr/` with context, alternatives, decision, consequences and revisit trigger.
- The user merges PRs and runs manual builds. Do not merge, publish or trigger release workflows without explicit approval.
- CI is not the current delivery gate; keep changes testable locally and provide exact manual build/test commands.
- Every PR states what was tested, what was not tested and which device-only gates remain.
- Update this master plan and the feature parity matrix when scope or evidence changes.

## 9. Immediate next steps

1. Treat this plan as the proposed rewrite baseline and reconcile/close the conflicting incremental architecture proposal in PR #228 before implementation begins.
2. Do not merge PR #229 as a strategic foundation; its extraction is a small refactor of the transitional runtime, not a prerequisite for the clean rewrite. Preserve any useful tests/logic as reference.
3. Create the Phase 0 ADR set and a minimal binding/TUN PoC branch; compare AndroidLibXrayLite, libXray and the existing artifact with the same real-device acceptance harness.
4. Once Phase 0 selects the binding and TUN strategy, create the clean Native module skeleton. Port reviewed domain behavior in vertical slices; do not transplant the existing monolithic service.
5. Keep Flutter production behavior unchanged until the cutover gates are met.

---

**Audit limitation:** this review inspected the current Git tree, Gradle settings/build file, Android manifest, key application composition and VPN/runtime classes, plus the existing migration/parity/audit documents and open PRs. It is a repository-level architecture audit, not an exhaustive line-by-line security review or a physical-device VPN test.
