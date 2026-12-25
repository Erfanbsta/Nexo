# Nexo Native Architecture Roadmap — v2rayNG-inspired, independently implemented

**Status:** approved direction / implementation roadmap  
**Reference:** the layered Android architecture of [2dust/v2rayNG](https://github.com/2dust/v2rayNG), studied as an architectural reference only. Nexo will not fork, vendor, translate, or copy its source code.

## 1. Architectural decision

Nexo will follow the proven separation of responsibilities used by v2rayNG:

- **UI layer:** screens, Compose components, navigation and ViewModels. UI never starts native processes or owns a TUN descriptor.
- **Application/handler layer:** profile selection, import/export, subscriptions, settings, routing policy, connection orchestration and use cases.
- **Core/runtime layer:** engine-specific config generation, runtime packaging, process launch/monitoring, health checks and engine capabilities.
- **Android service layer:** one app-owned VpnService, one TUN owner, foreground lifecycle, Android VPN consent, network callbacks, protect-socket integration and deterministic teardown.
- **Persistence layer:** repositories abstract storage; profile/settings/subscription data must not be coupled to UI or a particular engine.
- **Platform integration:** notifications, boot/reconnect policy, per-app routing and Android lifecycle are adapters around the service/application contracts.

This is a design translation, not a source-code port. Nexo retains its own Kotlin/Compose implementation, naming, models, storage and visual identity.

## 2. Engine decision and boundaries

- **Only supported engine:** upstream Xray Core, integrated through a Nexo-owned Android binding and lifecycle manager. The current Flutter-derived Xray Android artifact is transitional and must be audited/replaced; Nexo must not depend on Flutter plugin APIs or Flutter lifecycle to run the core. Build and pin the native Android binding from an explicit upstream Xray Core revision, with ABI/hash/provenance checks. Follow the CoreNativeManager-style responsibility boundary, but implement Nexo's own wrapper/API rather than copying v2rayNG code.
- Nexo is deliberately single-engine. Do not add a second-engine path, generic engine registry or multi-engine abstractions.
- Keep the Xray runtime boundary narrow: config preparation/validation, runtime initialization, start, readiness, stop and diagnostics. Keep Xray-specific JSON, ABI and process details inside the Xray implementation.
- SSH and MasterDNS are not part of the first implementation slice. Keep extension points in the application/network policy design, but do not add unused abstractions or ship incomplete protocol support.
- A single Android VpnService and a single TUN descriptor remain authoritative for the Xray runtime. The runtime may not independently create a second VPN service or TUN.

## 3. Target module boundaries

| Area | Responsibility | Must not own |
|---|---|---|
| ui/ | Compose screens, ViewModels, connection presentation | processes, TUN, raw engine config |
| handler/ or application/ | use cases, profile/subscription orchestration, connection state | Android service internals |
| data/ | repositories, Room/DataStore, migrations, import/export | UI state, engine process lifecycle |
| core/ | Xray runtime contract, Xray adapter, config translation, runtime health | Android consent UI |
| service/ | single VpnService, TUN, foreground lifecycle, protect/bind/teardown | profile editing UI |
| platform/ | Android-specific adapters and callbacks | business rules |

Existing packages may be mapped into these boundaries incrementally; avoid a risky mass package move before tests cover behavior.

## 4. Phased implementation plan

### Phase A — Architecture baseline and inventory
- Map every current Native class to UI, application, data, core, service or platform ownership.
- Trace the real profile-to-config-to-process-to-TUN-to-readiness path.
- Identify duplicate responsibilities, direct cross-layer dependencies and unowned lifecycle state.
- Publish an ADR with the final package map, engine contract and explicit non-goals.
- Acceptance: every active class has one owner; no speculative rewrite or destructive migration.

### Phase B — Establish v2rayNG-style application boundaries
- Introduce/normalize repositories and use cases for profiles, subscriptions, settings and connection commands.
- Make ViewModels consume application interfaces only.
- Move engine config assembly and capability validation behind the Xray Xray adapter.
- Replace the Flutter-derived Xray Android runtime artifact with a Nexo-owned, reproducibly built Android binding to a pinned upstream Xray Core revision; verify gomobile/AAR ABI, runtime callbacks, traffic stats, delay probes and stop semantics before removing the old artifact.
- Keep persistence and migration behavior backward-compatible.
- Acceptance: JVM tests prove layer boundaries and existing import/profile behavior remains unchanged.

### Phase C — Single service lifecycle and Android consent
- Wire ActivityResult VPN consent, explicit service binding, start/stop commands and service-loss handling.
- Keep the existing single NativeXrayVpnService as the sole Native TUN owner.
- Make startup transactional: validate profile/config, protect outbound sockets, launch Xray, establish TUN, launch tun2socks, transfer FD, prove packet path; rollback all resources on any failure.
- Report Connected only after authenticated packet-path readiness.
- Keep ACTION_START fail-closed until the complete UI-owned consent/binding path is implemented and tested.
- Acceptance: deterministic connect/disconnect, revoke, process death, cancellation, retry and cleanup tests.

### Phase D — Profile and subscription parity
- Complete supported URI/JSON import, QR/share, duplicate handling, group selection and subscription update flows.
- Preserve unsupported fields as explicit validation failures; never silently rewrite user configs.
- Add compatibility fixtures and round-trip tests against representative real-world configs.
- Acceptance: profile and subscription behavior matches the required Nexo feature matrix.

### Phase E — DNS, routing and per-app policy
- Integrate DNS as an explicit policy pipeline, not scattered engine-specific behavior.
- Complete IPv4/IPv6 routes, virtual/system DNS, per-app allow/deny lists, bypass/block rules and split tunneling.
- Keep physical-network endpoint resolution and protect-socket behavior outside the VPN route.
- Acceptance: deterministic config tests plus device packet-capture/traffic checks; no DNS or route leaks.

### Phase F — Reliability, diagnostics and Android integration
- Add network handover, reconnect/backoff, always-on compatibility where supported, boot behavior and notification actions.
- Provide actionable engine/service diagnostics without exposing credentials.
- Bound process output, retries, queues and cleanup; verify no FD/process leaks.
- Acceptance: endurance, airplane-mode, Wi-Fi/mobile handover, revoke and force-stop recovery tests.

### Phase G — Security, supply chain and release readiness
- Complete runtime source/provenance, hashes, ABI checks, SBOM, CVE and license/redistribution review.
- Commit Room schema snapshots and validate migration paths.
- Review backup/restore, encrypted secrets, app identity, signing and update compatibility.
- Acceptance: reproducible manual builds and documented security/release gates.

### Phase H — Native cutover
- Run full feature parity and real-device acceptance on supported Android versions/devices.
- Compare connection success, throughput, latency, battery and memory against the current Flutter release.
- Switch production VPN ownership only after explicit acceptance.
- Remove Flutter VPN/UI/bridge code only after rollback, data migration and update compatibility are proven.
- Acceptance: a signed release candidate passes the full checklist; no automatic release publication.

## 5. Current baseline and immediate work

The repository currently has a substantial Native Xray/tun2socks service transaction in source, including protected socket resources, TUN setup, FD handoff and an authenticated packet-path probe. However:
- Native Activity-owned VPN consent, explicit service binding, connect/retry and disconnect controls are now wired through `NativeVpnConnectionSession`; the UI reports Connected only after the authenticated packet-path probe succeeds.
- NativeXrayVpnService.ACTION_START intentionally fails closed.
- Flutter remains the active production VPN/TUN owner.
- The Native runtime still uses the transitional Flutter-derived Xray Android AAR and has not passed full feature-parity or broad real-device acceptance.
- Source-level integration, a successful APK build, and even a single-device packet probe do not replace lifecycle, leak, network-handover and migration acceptance.

**Immediate next implementation slice:** Phase B runtime migration spike. Audit the exact Flutter-derived Xray AAR/API and its source/provenance; define and independently implement the Nexo-owned Xray Core Android binding contract with pinned upstream build inputs; verify ABI, config validation, protection callbacks, stop semantics and traffic diagnostics; then replace the transitional artifact only after parity tests pass. Do not remove Flutter's production VPN ownership before the replacement passes runtime and device acceptance.

## 6. Non-negotiable safety and delivery rules

1. One VPN service, one TUN owner.
2. No fork or copied v2rayNG implementation; use its public architecture as a reference and independently implement.
3. No Flutter removal before Native feature parity and device acceptance.
4. Xray Core is the sole supported engine; no second-engine or multi-engine implementation is in scope.
5. Unsupported profile/config options fail closed and are surfaced to the user.
6. No release publishing from implementation PRs; user merges and runs manual builds.
7. Every phase has explicit tests and acceptance evidence; a green APK build alone does not complete a phase.
