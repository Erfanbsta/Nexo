# Nexo Native Architecture Roadmap — v2rayNG-inspired, independently implemented

**Status:** active Native-only implementation roadmap; current-state audit updated 2026-12-25  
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

- **Only supported engine:** Xray Core, currently executed as packaged Android native binaries (`libxray.so` and `libtun2socks.so`) from the pinned `dev.tfox.fluttervless:xray-android:26.11.9-protect1` AAR. The app invokes these executables directly; no Flutter engine, Dart runtime, Flutter plugin API or Flutter lifecycle is present in the active Android source path. The artifact is still published under a Flutter-branded Maven coordinate and uses a Flutter-branded protection environment variable, so provenance, build inputs, license notices, exact source revision and redistribution terms remain a supply-chain audit item. Do not replace the AAR until an independently reproducible alternative passes binary, protection, config, FD-handoff and device-parity tests.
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
- Complete a provenance and license audit of the current native AAR. Decide whether to retain it as a native-binary dependency or replace it with a Nexo-owned reproducible build of a pinned Xray Core revision. If replacing it, verify ABI, protection callbacks, traffic stats, delay probes, stop semantics and real-device parity before cutover.
- Keep persistence and migration behavior backward-compatible.
- Acceptance: JVM tests prove layer boundaries and existing import/profile behavior remains unchanged.

### Phase C — Single service lifecycle and Android consent
- [x] Activity-owned VPN consent, explicit service binding and Native connect/disconnect orchestration are wired through `NativeVpnConnectionSession`.
- [x] `NativeXrayVpnService` is the sole Native TUN owner; implicit `ACTION_START` remains fail-closed.
- [x] Startup is transactional: config validation, protected-socket handshake, Xray launch, TUN establishment, tun2socks launch, FD handoff and authenticated packet-path probe.
- [ ] Device acceptance for consent revocation, process death, cancellation, retry, cleanup and long-running sessions remains open.
- Acceptance: complete the device lifecycle matrix and retain evidence for each scenario.

### Phase D — Profile and subscription parity
- Complete supported URI/JSON import, QR/share, duplicate handling, group selection and subscription update flows.
- Preserve unsupported fields as explicit validation failures; never silently rewrite user configs.
- Add compatibility fixtures and round-trip tests against representative real-world configs.
- Acceptance: profile and subscription behavior matches the required Nexo feature matrix.

### Phase E — DNS, routing and per-app policy (partially implemented)
- [x] Full-tunnel IPv4/IPv6 routes, a virtual DNS address and Android disallowed-application exclusions are applied to the TUN.
- [x] Imported Xray routing rules are preserved and ordered before the Native SOCKS fallback; system DNS A/AAAA traffic is handled through the generated Xray DNS outbound.
- [ ] Map the persisted Native DNS mode and custom DoH endpoint/bootstrap preferences into a validated, explicit Xray DNS policy.
- [ ] Define a typed user-routing rule model with explicit Proxy/Direct/Block actions, validation, precedence and safe interaction with imported profile rules.
- [ ] Add advanced per-app include/allow policy only if product requirements call for it; current implementation supports exclusions.
- Acceptance: deterministic config tests plus device packet/ DNS leak checks across IPv4 and IPv6.

### Phase F — Reliability, diagnostics and Android integration (partially implemented)
- [x] Bounded process output, session resource ownership, reverse-order teardown, protected socket handshake and authenticated packet-path readiness gate.
- [ ] Verify and complete network handover, reconnect/backoff, Always-on/Lockdown compatibility, boot behavior and notification actions.
- [ ] Provide actionable diagnostics without exposing credentials or server details.
- [ ] Run endurance, airplane-mode, Wi-Fi/mobile handover, revoke, process-death and force-stop recovery tests.

### Phase G — Security, supply chain and release readiness (partially implemented)
- [x] Pinned AAR dependency verification and packaged executable/geodata/ABI checks are present in the build.
- [ ] Complete source provenance, SBOM, CVE and license/redistribution review for the exact AAR and bundled native components.
- [ ] Verify Room schema snapshots and all migration paths.
- [ ] Review backup/restore, encrypted secrets, app identity, signing and update compatibility.
- Acceptance: reproducible manual builds and documented security/release gates.

### Phase H — Native-only product acceptance
- [x] Flutter/Dart source, manifests, active workflows and legacy Flutter app directories have been removed from the tracked repository; the Native Android app is the only active app implementation.
- [ ] Run feature and real-device acceptance across supported Android versions/devices.
- [ ] Measure connection success, throughput, latency, battery and memory under representative conditions.
- [ ] Verify upgrade/migration compatibility for users of earlier releases.
- Acceptance: a signed release candidate passes the full device/security checklist; no automatic release publication.

## 5. Current baseline and immediate work

The repository is now a Native Android-only application at source/workflow level. The active connection path is implemented in Kotlin and owns consent, the service, Xray/tun2socks child processes, TUN and packet-path readiness. This does not mean all production acceptance is complete:
- `NativeXrayVpnService.ACTION_START` intentionally fails closed; the supported entry is the explicit consent-checked bound session.
- The runtime dependency is a native-binary AAR published under the Flutter-branded Maven coordinate `dev.tfox.fluttervless:xray-android:26.11.9-protect1`. The app consumes its Android executables directly; this is not evidence that Flutter or Dart is part of the active runtime. The artifact's exact source/build provenance, binary license notices and long-term ownership still need review.
- Full device feature acceptance remains open, especially DNS policy, custom routing, network handover, process/service death, Always-on/Lockdown, leak checks and endurance.
- A green APK build proves packaging/compilation only. It does not prove real-world VPN reliability or no-leak behavior.

**Immediate next implementation slices:** (1) audit the exact AAR source revision, build recipe, protection hook, hashes and redistribution terms; (2) implement the persisted DNS preferences as an explicit, tested Xray policy; (3) define typed custom routing semantics before applying user rules; (4) execute the real-device lifecycle and traffic acceptance matrix. Do not replace the current runtime until a candidate passes parity and device tests.

## 6. Non-negotiable safety and delivery rules

1. One VPN service, one TUN owner.
2. No fork or copied v2rayNG implementation; use its public architecture as a reference and independently implement.
3. The active app must remain Flutter/Dart-free; the separately packaged native Xray AAR must be audited as a binary supply-chain dependency.
4. Xray Core is the sole supported engine; no second-engine or multi-engine implementation is in scope.
5. Unsupported profile/config options fail closed and are surfaced to the user.
6. No release publishing from implementation PRs; user merges and runs manual builds.
7. Every phase has explicit tests and acceptance evidence; a green APK build alone does not complete a phase.
