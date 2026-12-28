# Nexo — Master Development & Architecture Plan

**Single source of truth · Replaces the previous master plan and fragmented roadmap notes**  
**Review baseline:** Native Android repository, source review dated 2026-12-28  
**Product:** Independent Android Xray VPN/proxy client  
**Status:** Strategic plan; implementation and acceptance status must be tracked by evidence, not by this document alone.

## 1. Product vision and scope

Nexo aims to become a dependable, polished, full-featured Android proxy/VPN client with the core workflows and operational maturity users expect from established clients such as v2rayNG, Happ, Hiddify and NekoBox—while keeping its own code, product decisions and simpler native architecture.

The goal is not feature-count parity or copying another app. The goal is to provide:
1. Reliable and leak-resistant VPN operation under normal use and failure conditions.
2. Broad, accurately documented compatibility with configurations supported by the chosen engine.
3. Strong profile, subscription, routing, DNS and connection-management workflows.
4. Transparent diagnostics and predictable recovery.
5. Secure storage, safe updates, maintainable code and verifiable releases.

### Fixed product constraints

- Kotlin + Jetpack Compose; English-only app UI.
- Production package/application ID remains `com.nexo.nexo_vpn`.
- Preserve permanent signing identity, installed-app update compatibility and encrypted user/profile data.
- Xray/libXray is the sole engine for the current product scope.
- One Android `VpnService`, one authoritative TUN and one managed active runtime session.
- No Flutter, sing-box, v2fly, SSH, MasterDNS, root/iptables mode or second engine unless a separate explicit product decision approves it.
- Architecture may learn from public concepts and documented behavior of other projects; do not copy their source code.
- Unsupported profile features must be identified clearly; never silently discard options or claim a profile is supported when it is not.

## 2. Competitive review: what to learn, not what to copy

### v2rayNG — Android/Xray reference

Use as a reference for the essential lifecycle and client workflows:
- clear separation of UI, profile/settings persistence, config generation, runtime/core management and Android service;
- mature profile import, selection, editing, replacement and subscription operations;
- service start/stop/restart, VPN consent, foreground notification and network-change handling;
- batch profile testing, routing and Geo asset management;
- build/release and runtime compatibility practices.

Nexo should implement these principles in its own Kotlin/Compose and libXray contracts. Do not copy v2rayNG's legacy structure or introduce extra processes/services merely to imitate it.

Reference: https://github.com/2dust/v2rayNG

### Happ — Xray management and provider-controlled workflows

Useful capability references:
- subscription/provider options and custom update behavior;
- auto-update, auto-ping and auto-connect;
- fragmentation, Mux and advanced Xray settings where supported;
- profile and app management workflows.

These are potential product features, not mandatory architecture. Provider-controlled settings must be bounded, validated, visible to the user and prevented from overriding security-sensitive local policy without consent.

References:
- https://github.com/Happ-proxy/happ-android
- https://github.com/HappDev/happ_su/blob/main/dev-docs/app-management.md

### Hiddify — breadth, subscriptions and multi-platform product

Useful references:
- broad subscription and profile-format ingestion;
- server testing and selection;
- routing, DNS and split-tunnel controls;
- multi-platform product organization and feature discoverability.

Hiddify uses sing-box; Nexo does not need to adopt sing-box to learn from its product behavior. Engine-specific features must not be advertised as available through Xray unless the pinned Xray runtime actually supports them.

Reference: https://github.com/hiddify/hiddify-app

### NekoBox — advanced profile and routing reference

Use NekoBox as a supplementary reference for advanced proxy-client workflows, profile handling and routing options. Audit exact behavior and current implementation before treating any feature as a requirement.

Reference: https://github.com/MatsuriDayo/nekobox

### Comparison rule

Maintain a capability matrix with four states:
- **Implemented and tested**
- **Implemented; validation pending**
- **Planned**
- **Unsupported / intentionally deferred**

A feature is not “implemented and tested” because a UI toggle exists or a source path compiles. It requires a correct runtime contract and appropriate automated or device evidence.

## 3. Current Nexo architecture — source-level baseline

The active path is the in-process libXray runtime attached to an Android-owned TUN file descriptor. A deprecated child-process Xray/tun2socks path remains in the codebase and must not be treated as the active path or revived casually.

Current architectural strengths observed in source:
- Kotlin/Compose native app and Room-backed profile management.
- Encrypted profile/settings persistence and upgrade compatibility concerns are already part of the project.
- Native Android `VpnService`, TUN FD handoff and protected Xray sockets.
- Session coordinator serializes lifecycle actions and performs bounded recovery.
- Connected state is gated on runtime readiness and authenticated packet-path verification, not process launch alone.
- Config-test and runtime derive from a shared canonical native-TUN config builder; source regression coverage exists.
- Typed profile-resolution failures and redacted diagnostic conventions exist.
- Native DNS, routing policy and app-exclusion support are present in the current product scope.

Open validation gaps:
- Running the current JVM/unit/instrumentation tests on the exact candidate commit.
- Physical-device VPN traffic, DNS, IPv4/IPv6 and routing acceptance.
- Always-on, Lockdown, process-death and reboot recovery behavior.
- Recovery and network handover no-leak behavior.
- Long-duration stability, battery behavior and repeated connect/disconnect.
- Complete dependency/SBOM/license/vulnerability review and all-ABI packaged runtime validation.

These are source observations, not a claim that the app is already production-accepted.

## 4. Target architecture and ownership contracts

Keep the current native project and evolve it through reviewable changes. Do not perform a broad rewrite without evidence.

| Layer | Owns | Must not own |
|---|---|---|
| Compose UI / ViewModels | Screens, navigation, user intent, display state | TUN/FD, runtime lifecycle, secret config assembly |
| Application use cases | Connect/disconnect, profile and subscription workflows, tests | Android service internals |
| Domain | Typed profile/source/rule models, capability matrix, session states | Android, Room or libXray API details |
| Data repositories | Room/DataStore, migrations, cache, encrypted secret references | VPN lifecycle and UI-only state |
| Profile compatibility | URI/QR/JSON parsing, normalization, capability checks | Starting/stopping the VPN |
| Canonical config | Build and validate one immutable session config | Consent, foreground service or TUN ownership |
| Xray adapter | Pinned libXray API, config test, start/stop/readiness/health/stats | UI, profile CRUD or Android consent |
| VPN/platform adapter | One VpnService, TUN, foreground lifecycle, socket protect, underlay callbacks, teardown | Subscription parsing or profile editor |
| Session orchestrator | State machine, serialized lifecycle, recovery policy and health decisions | UI rendering or persistence implementation |
| Diagnostics/security | Safe typed events, redaction, secret handling, dependency evidence | Raw profile/config logging |

### Hard invariants

1. Exactly one authoritative owner for TUN and active session resources.
2. Start, stop, restart, profile switch, revoke and recovery are serialized, idempotent and bounded.
3. Runtime resources are stopped before their TUN/FD and dependent resources are closed.
4. No socket may bypass required protection while the VPN session owns the runtime.
5. Connected means a verified usable packet path—not merely a running service or engine.
6. Config validation and runtime use the same canonical outbound, inbound, DNS and routing structure, except explicitly documented runtime-only bindings such as TUN FD.
7. The active profile/session is an immutable prepared snapshot. UI edits cannot mutate a running session silently.
8. No implicit fallback to another engine, protocol, outbound or routing behavior.
9. Cancellation is preserved; cleanup runs non-cancellably when required and has bounded timeouts.
10. Secrets, UUIDs, passwords, keys, full subscription URLs and raw profile JSON never enter logs or diagnostic exports.
11. Production app ID, signing identity, database migration compatibility and user data remain stable.
12. Deprecated paths are removed only after reference, test, migration and runtime-provenance audits.

## 5. Prioritized roadmap

### Track A — Reliability, lifecycle and leak prevention (P0)

**A1. Define a lifecycle state machine**
- Document legal transitions: Idle, Preparing, Starting, Connected, Recovering, Stopping, Failed.
- Define ownership and cleanup guarantees for every transition and partial-start failure.
- Ensure duplicate UI/system actions cannot create parallel sessions or corrupt state.
- Ensure stale callbacks and old recovery jobs cannot affect a newer session.

**A2. Recovery and health-check policy**
- Separate engine liveness, authenticated packet-path health, underlay availability and external destination failure.
- Avoid using one endpoint failure as proof that the entire VPN is broken.
- Use bounded timeouts, consecutive-failure thresholds, backoff and jitter where appropriate.
- Prefer recoverable in-place runtime/network operations when proven safe; do not keep a broken TUN merely for appearance if the runtime cannot safely use it.
- Record recovery reason, attempt number, elapsed time and cleanup outcome without sensitive data.
- Make exhausted recovery enter a deterministic fail-closed state.

**A3. Android service resilience**
- Test explicit UI start, Android system binding, Always-on, Lockdown, reboot, app process death, activity death, notification action, consent revocation and OS restrictions.
- Verify foreground-service type and Android version requirements.
- Confirm that service restart restores the last approved profile safely and does not auto-connect unexpectedly against user policy.
- Treat Android OEM background restrictions as a documented compatibility concern, not as a universal app bug.

**A4. Packet, DNS and route safety**
- Validate IPv4 and IPv6 behavior, DNS routing, MTU, route coverage and app exclusions.
- Test for direct traffic during startup, recovery, teardown, failed startup, offline state and service death.
- Distinguish VPN-not-connected behavior from Android Lockdown behavior.
- Use packet capture or controlled endpoint tests to prove no-leak claims; logs alone are insufficient.

**P0 exit gate:** automated lifecycle regression tests plus physical-device acceptance for repeated connect/disconnect, profile switch, Wi-Fi↔mobile handover, airplane mode, offline/online, sleep/wake, process death, revoke and no-leak scenarios. No production readiness claim before these pass.

### Track B — Runtime/config correctness and provenance (P0)

- Keep a single canonical Xray session config.
- Maintain golden fixtures for every supported protocol/transport/security combination.
- Compare config-test and runtime config after normalizing documented runtime-only values.
- Test the exact pinned libXray build and packaged runtime, not just a mock adapter.
- Record upstream version, commit, archive checksum, API contract, ABI coverage, license and redistribution notices.
- Verify socket protection, DNS, TUN FD ownership, config-test, start, readiness, stop and statistics contracts.
- Audit all ABI artifacts and ELF alignment requirements; report the actual check result.
- Retire transitional legacy AAR and child-process/tun2socks code only after proving it is unused and documenting why removal is safe.

**P0 exit gate:** config parity tests pass; exact pinned runtime accepts supported configs; ABI smoke tests and device packet-path evidence exist; provenance and license records are current.

### Track C — Profile compatibility and management (P1)

- Build a documented compatibility matrix for protocol, transport, security, flow and optional settings.
- Expand URI/QR/clipboard/deep-link/file/raw JSON import and export without silent option loss.
- Add fixtures for real-world share links and malformed/oversized input; fuzz parser boundaries.
- Profile manager: groups, search, sort, edit, clone, rename, delete, selection, duplicate detection and safe replacement.
- Preserve stable profile IDs and selection through import, subscription refresh, reorder, restart and upgrade.
- Show a clear unsupported-feature reason and offer raw JSON/import alternatives where appropriate.
- Add batch config-test and delay-test with bounded concurrency, cancellation and per-profile result.

**P1 exit gate:** round-trip and parser fixtures, repository/UI tests, engine config-test, and device connection evidence for representative supported profiles.

### Track D — Subscription system (P1)

- Multiple sources and groups, enable/disable, custom headers, update one/all, progress and per-source status.
- Background refresh via WorkManager with network constraints, cancellation and best-effort scheduling semantics.
- TLS validation, bounded redirects, host/origin and credential/header protection, response-size/time limits.
- Atomic refresh: parse and validate new snapshot before applying; preserve last-good data on every failure.
- Detect add/change/remove; preserve manual profiles, IDs, groups and selected profile.
- Optional workflow: update → test → sort → remove invalid, with user-controlled policy and preview.
- Cache metadata and safe source status; do not expose bearer tokens or full secret URLs.
- Handle HTTP 200/304, auth, redirects, TLS errors, timeout, offline, empty, duplicate, malformed and oversized feeds.

**P1 exit gate:** subscription fixture suite and rollback tests prove failed refresh never destroys a working last-good profile set.

### Track E — Routing, DNS and app policy (P1)

- Typed Proxy/Direct/Block rules with documented precedence and deterministic matching.
- DNS presets, supported custom DoH/DoT choices, bootstrap/fallback policy and leak-aware routing.
- GeoIP/Geosite import/update with version, checksum, rollback and offline behavior.
- Android per-app policies: Exclude selected apps and Include only selected apps; never mix both Builder modes.
- Route IPv4/IPv6 consistently and report unsupported policy combinations.
- Add a routing explain/test tool that shows which rule matched a sample domain/IP without exposing user secrets.

**P1 exit gate:** deterministic rule tests and device packet/DNS tests for proxy, direct, block, IPv4, IPv6 and app-policy modes.

### Track F — Connection quality and smart selection (P1/P2)

- Separate TCP reachability, TLS/Reality or engine-aware validation, and real proxy-path latency.
- Never label a raw TCP connect time as “proxy ping”.
- Add bounded parallel testing, cancellation, timeout, per-profile results and last-test timestamps.
- Add optional auto-select based on reliable measured criteria; retain manual selection and explain the chosen profile.
- Avoid switching servers during an active session unless user enables a defined safe policy.
- Add session duration and runtime-supported traffic stats; do not invent speeds when the engine API cannot provide them.

**Exit gate:** tests prove each metric's meaning and device measurements correlate with actual usable proxy connectivity.

### Track G — Essential Android product capabilities (P2)

- Quick Settings Tile for connect/disconnect and clear state feedback.
- Opt-in auto-connect on app launch, network return or boot, with user policy and Android lifecycle constraints.
- Always-on and Lockdown setup guidance, detection where available and diagnostics for system-managed state.
- Notification actions, stable notification identity, status and accessibility.
- Include-only app policy, profile groups and safe batch actions.
- Backup/export and restore with explicit secret inclusion choice, encryption and compatibility validation.
- Geo assets manager, update status and rollback.
- Connection troubleshooting page with safe actionable errors.

**Exit gate:** end-to-end UI walkthrough and lifecycle/device acceptance; no inert controls or misleading labels.

### Track H — Advanced Xray capabilities and transports (P2/P3)

- Audit pinned Xray support and current converter boundaries before implementation.
- Candidate transport work: XHTTP, HTTPUpgrade and other Xray-supported transports not yet converted from share URIs.
- Advanced Xray settings: Mux, Fragment where supported, routing/DNS options and protocol-specific flow.
- Raw JSON remains an advanced escape hatch but must be validated, normalized and clearly marked.
- Provider-controlled settings must be opt-in, schema-validated, bounded and unable to bypass local safety policy.
- Add only features with clear compatibility, test fixtures and maintenance ownership.

**Exit gate:** feature-specific fixtures, exact-runtime config-test and device test; compatibility documentation updated. Do not advertise experimental or engine-incompatible features.

### Track I — Maintenance, security and release maturity (continuous / P0)

- Small, reviewable PRs; behavior changes separated from broad refactors.
- CI on exact commit, including compilation, unit tests, parser/config fixtures, manifest checks and runtime packaging checks.
- Device test required for VPN lifecycle, TUN, DNS, routing, socket protection, recovery and update/install compatibility.
- Dependency inventory, complete transitive SBOM, license notices, vulnerability review and artifact provenance.
- Threat review for imports, subscriptions, deep links, files, logs, backup, temporary data and update delivery.
- Signed APK verification and checksum; preserve permanent signing key and release identity.
- Release checklist includes clean install, upgrade over existing app without data wipe, profile preservation, connect/disconnect, notification, recovery and rollback.
- No automatic merge, tag, release, signing or artifact publication without explicit approval.

## 6. Feature parity matrix

Use this matrix as a living tracker. Status must be updated only with evidence.

| Capability | Product target | Current source-level view | Required proof |
|---|---|---|---|
| Xray/libXray runtime + native TUN | Core | Active path present | Device traffic + ABI/runtime test |
| Authenticated packet-path readiness | Core | Source implementation present | Exact runtime/device test |
| Config-test/runtime parity | Core | Shared builder + regression test | Execute tests + packaged core |
| Recovery and health checks | Core | Coordinator + bounded retry present | Network/device matrix + no-leak |
| Always-on / Lockdown | Core Android behavior | Not accepted as proven | Reboot/process-death/device tests |
| VLESS/VMess/Trojan/SS/SOCKS/raw JSON | Core supported subset | Converters present; exact option matrix incomplete | Fixtures + config-test + device |
| URI/QR/deep link/file import | Core workflow | Existing paths; coverage audit needed | Parser and end-to-end tests |
| Profile groups/edit/clone/search/sort | Core workflow | Partial/implemented; verify coverage | Repository/UI tests |
| Subscription refresh and last-good rollback | Core workflow | Basic management present; automation/policy gaps | HTTP fixture and rollback suite |
| Custom DNS/routing/Geo assets | Core advanced | Native DNS/routing present; coverage needs audit | DNS and route leak tests |
| Exclude apps | Core | Source support present | Device route verification |
| Include-only apps | Planned | Not established | Builder policy + device tests |
| TCP reachability vs proxy delay | Core diagnostics | Separate probes exist/under development | Metric semantics tests |
| Smart server selection | Planned | Not established | Controlled measurement and UX tests |
| Quick Settings Tile | Planned | Not established | System UI/device test |
| Auto-connect | Planned / opt-in | Not accepted as proven | Policy and lifecycle tests |
| Traffic statistics | Runtime-supported | API coverage to confirm | Runtime/device measurement |
| XHTTP / HTTPUpgrade URI conversion | Compatibility expansion | Not in current converters | Fixtures + exact Xray acceptance |
| Mux / Fragment | Advanced opt-in | Capability/UX audit needed | Exact runtime + interoperability |
| Backup/restore | Product maturity | Coverage to audit | Encrypted round-trip/upgrade tests |
| Second engine / SSH / MasterDNS | Deferred | Out of scope | Separate product/architecture decision |

## 7. Execution order and decision gates

Recommended order:
1. **Freeze feature expansion temporarily** while validating the current connection path.
2. Run the source audit against current main and remove stale claims from older docs.
3. Execute existing unit tests and config-parity tests; fix failures only with reproducible evidence.
4. Complete lifecycle, Always-on, handover and no-leak device matrix.
5. Close runtime provenance, ABI, dependency and license gates.
6. Improve profile compatibility and subscription safety.
7. Add routing/DNS and include-only app policy where gaps are confirmed.
8. Add connection testing and smart selection.
9. Add Android convenience features (Tile, auto-connect, backup/restore).
10. Expand Xray transports and advanced capabilities from measured user demand.
11. Release only after exact-commit CI, signing/update compatibility and device acceptance.

A failure in a P0 gate blocks new feature work that increases runtime complexity. Feature priorities may be reordered only with a documented user-impact reason.

## 8. PR and validation policy

Every PR should state:
- user-visible goal and affected architectural layer;
- root cause or requirement, with source evidence;
- behavior and migration/data impact;
- automated tests added and exact tests executed;
- CI result tied to the exact commit SHA;
- whether real-device validation is required and whether it was performed;
- limitations, unsupported combinations and rollback path.

Never state “fixed”, “stable”, “no leak”, “Always-on works”, “production ready” or “tested” without the corresponding evidence. Source presence, a green compile and a successful single connection are different levels of proof.

Do not bundle UI redesign, engine changes, lifecycle refactor and data migration in one large PR. Preserve small reviewable steps and manual merge/release control.

## 9. Definition of done for a stable release

A stable release requires all of the following:
- exact-commit CI green and required automated tests executed;
- pinned libXray/runtime provenance and supported ABI package checks;
- no unresolved critical/high security issue;
- representative profile/transport config-test and device acceptance;
- repeated connect/disconnect, profile switch, sleep/wake, handover, offline/online, revoke and recovery tests;
- DNS, IPv4/IPv6, routing, app policy and no-leak evidence;
- signed install and update over the existing production app without uninstall or data wipe;
- profile/settings/subscription preservation and rollback test;
- safe diagnostics, changelog, release notes and checksums;
- manual approval before tag, release or artifact publication.

## 10. Deferred decisions

These are explicitly not current commitments:
- sing-box or any second engine;
- v2fly runtime;
- SSH and MasterDNS;
- root/iptables transparent proxy;
- proxy chaining, WebDAV/cloud backup or multi-device sync;
- desktop/iOS ports;
- unsupported or experimental Xray transports;
- any feature whose runtime support, security boundary or maintenance cost is unclear.

Revisit only with a written user need, technical feasibility review, security impact, migration plan and separate approval.

## 11. Evidence and references

Nexo source and project docs:
- https://github.com/Erfanbsta/Nexo
- `docs/ARCHITECTURE_AUDIT_PHASE_0_2026-12-27.md`
- `docs/NATIVE_LIBXRAY_RUNTIME_PROVENANCE.md`
- `docs/DEPENDENCIES.md`
- `docs/RELEASE_CANDIDATE_CHECKLIST.md`

Competitor references:
- v2rayNG: https://github.com/2dust/v2rayNG
- Happ Android: https://github.com/Happ-proxy/happ-android
- Happ app management: https://github.com/HappDev/happ_su/blob/main/dev-docs/app-management.md
- Hiddify: https://github.com/hiddify/hiddify-app
- NekoBox: https://github.com/MatsuriDayo

Android platform references:
- VpnService: https://developer.android.com/reference/android/net/VpnService
- VpnService.Builder: https://developer.android.com/reference/android/net/VpnService.Builder
- Android VPN guide: https://developer.android.com/develop/connectivity/vpn
- WorkManager periodic work: https://developer.android.com/reference/androidx/work/PeriodicWorkRequest

**Final note:** This plan defines direction and gates. It does not certify current implementation, CI, device behavior or release readiness. Update status from actual source and test evidence, not from roadmap completion alone.
