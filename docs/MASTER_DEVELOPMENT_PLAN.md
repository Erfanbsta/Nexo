# Nexo — Xray Full Compatibility & Development Plan

**Single source of truth · Replaces the previous master development roadmap**  
**Current roadmap baseline:** `main` at `be6af0b7415e03f7cf997972f884fa792396d081`; stable release `v6.2.0`. PRs #432–#434, #439–#442, #444–#445, #450 and #452–#457 are merged. Validation run [#718](https://github.com/Erfanbsta/Nexo/actions/runs/53163441439) passed on the earlier code baseline before PRs #452–#457; it is not validation evidence for this current main commit. PR #452 hardens DNS/routing preflight; #453–#454 refine the existing editor and fix its Kotlin padding call; #455 adds import/subscription result feedback; #456 adds beta smoke checks; #457 adds reviewable Select failed behavior. The v26.12.31 engine pin and provenance are merged. Packaged-runtime config-test/instrumentation and physical-device acceptance remain pending. The advanced source audit is `XRAY_ADVANCED_CAPABILITIES_SOURCE_AUDIT_2026-12-31.md`; the project-wide static review is `PROJECT_OVERHAUL_REVIEW_2026-12-31.md`; the legacy process runtime retirement is tracked in `LEGACY_XRAY_RUNTIME_CONSUMER_MAP_2026-12-31.md`; source/runtime/device evidence is tracked separately  
**Pinned engine:** official libXray `v26.12.31`, embedding Xray-core commit `b1ed35bdafa1625a8764fe8df95009fc66df0841`  
**Status:** audit and execution roadmap. No capability is considered complete without the evidence defined below.  
**Capability ledger:** [XRAY_COMPATIBILITY_MATRIX.md](XRAY_COMPATIBILITY_MATRIX.md)

---

## Current execution order (2027-01-01; refreshed after PR #457)

The current source review, stable/pre-release v2rayNG comparison, blockers and prioritized tasks are in [NEXO_FULL_CLIENT_AUDIT.md](NEXO_FULL_CLIENT_AUDIT.md). The latest beta-facing UI/import work is merged through PR #457; no new build, test or CI run has been performed on `be6af0b`. Phase 2 source implementation details are in [PHASE_2_PROTOCOL_COMPLETENESS.md](PHASE_2_PROTOCOL_COMPLETENESS.md); runtime/device evidence remains in [XRAY_COMPATIBILITY_MATRIX.md](XRAY_COMPATIBILITY_MATRIX.md).

## Current roadmap phase status (owner-approved roadmap, 2027-01-01)

| Phase | Status | Exit evidence / remaining gate |
|---|---|---|
| 0 — Full repository and competitor audit | Audit baseline complete; targeted reviews remain iterative | Nexo screens/navigation, service lifecycle, FinalMask/Sockopt/DNS-routing policies, v2rayNG 2.3.15 stable vs 2.4.10 pre-release, pinned Xray and gap ledger documented. Happ/Hiddify/NekoBox, performance, battery, accessibility, vulnerability/SBOM and full licensing reviews are deferred to the relevant later phases. |
| 1 — Xray engine/version maturity | Engine pin and provenance complete | PR #427 merged: official libXray/Xray 26.12.31, AAR checksum, ABI/API inspection and schema updates. Owner reports a green post-merge build. Packaged-runtime golden tests and physical-device acceptance remain pending; do not infer them from a build. |
| 2 — Protocol completeness | Source implementation slice complete; runtime/device evidence pending | PR #429 adds MASQUE/WARP URI import, standalone Custom Outbound JSON preservation/wrapping, WireGuard remoteDNS mapping and positive/negative parser/resolver fixtures. See PHASE_2_PROTOCOL_COMPLETENESS.md. Exhaustive cross-product/fuzz coverage, packaged-runtime tests and physical-device acceptance remain gates; XDRIVE stays rejected. |
| 3 — Transport and security completeness | In progress; import compatibility remains evidence-tiered | Continue valid protocol × transport × security combinations, ML-KEM/Vision/REALITY constraints and pinned schema fixtures. No packaged-runtime or device promotion without evidence. |
| 4 — Advanced Xray features | In progress | Merged PR #432 adds guided VLESS/VMess Multiplex/XUDP controls; #434 adds Hysteria2 hop-interval and bandwidth controls; #441 composes generated mKCP and custom FinalMask safely; #442 corrects the pinned SocketConfig schema; #444 adds typed Fragment controls; #445 adds Hysteria2 QUIC congestion/BBR controls. Remaining FinalMask registries, guided Sockopt/Dialer UI, DNS/routing and observatory lifecycle remain open; packaged-runtime/device evidence is pending. |
| 5 — Configuration editor and import/export | In progress; import feedback improved | Guided editors cover core share-link fields, VLESS/VMess Multiplex (merged #432), Hysteria2 hop/bandwidth (#434), typed Fragment (#444) and Hysteria2 QUIC congestion/BBR (#445). PR #455 shows imported/skipped counts and subscription refresh summaries while preserving existing profiles when entries are skipped. Raw JSON remains the escape hatch; per-entry reason detail and full schema-aware/lossless advanced editing remain open. |
| 6 — Nexo UI completion | Incremental beta UX improvements merged; no redesign planned | PR #453 groups advanced editor sections and clarifies Settings; #454 fixes the editor header padding overload; #455 improves import/subscription feedback; #457 adds a reviewable Select failed action after ping. Existing Nexo visual identity is preserved. Structured diagnostics, invalid-profile cleanup and other missing advanced controls remain. Extend existing components only. |
| 7 — Nexo-exclusive features | In progress | GeoData lifecycle, Iran routing presets, subscription ownership/cleanup, batch ping, traffic, recovery, notifications and preferences exist in source; complete UX, edge-case and device acceptance review remains. |
| 8 — Security, reliability and performance | Static review partly complete; exit not met | Source review covers VPN/TUN ownership, protected sockets, bounded imports/subscriptions, encrypted profile storage, redacted logs and transactional GeoData. Merged PR #439 now rejects imported Xray inbounds, API/metrics listeners, observatory probes and unsafe access/file logging; its regression fixtures are authored but have not been executed in this review. Full dependency checksums, SBOM, vulnerability scan, licensing review, performance/battery measurements and physical-network tests remain open. |
| 9 — Final validation and release maturity | Not complete | Packaged libXray config-test, instrumentation, physical-device traffic, DNS/IPv4/IPv6/routing/leak, handover/recovery and exact-release evidence remain pending. |

## 1. Product objective

Make Nexo a dependable Android client that exposes the maximum useful, safe and maintainable set of **client-side capabilities actually supported by the pinned Xray runtime**. Compatibility must be real end-to-end: import, normalize, validate, build canonical Xray JSON, execute through the pinned libXray runtime, and behave correctly in Android's VPN service.

This is not a goal to maximize protocol names in a menu. A feature that is silently dropped, only accepted by a parser, rejected by the runtime resolver, or not correctly bound to the TUN is not complete.

### Fixed scope and constraints

- Native Android: Kotlin + Jetpack Compose; English-only UI.
- Preserve application ID `com.nexo.nexo_vpn`, permanent signing identity, update compatibility and existing encrypted user data.
- Xray/libXray is the only engine in current scope.
- One Android `VpnService`, one authoritative TUN and one managed runtime session.
- No Flutter, sing-box, v2fly, SSH, root/iptables mode or second engine. MasterDNS is an explicitly approved fallback integration documented in `MASTERDNS.md`; it remains a companion transport inside the existing VPN/TUN lifecycle, not a second engine.
- Use v2rayNG, Happ, Hiddify and NekoBox only as product/behavior references; do not fork or copy their source.
- Preserve existing animations and unrelated UI behavior.
- Reject unsupported or ambiguous options explicitly. Never silently downgrade, discard security options, or claim runtime support based on parser acceptance.

## 2. Compatibility status model

Every capability must have one of these explicit statuses in the living matrix:

1. **Runtime-supported** — represented correctly in the canonical config and accepted by the pinned Xray runtime's config test.
2. **Import-supported** — its share-link/raw-config representation is parsed and preserved, but the runtime path or validation is not yet complete.
3. **Device-verified** — the exact capability has passed a documented physical-device connection/traffic test on the pinned runtime.
4. **Unsupported / intentionally rejected** — not safely representable or not supported by the pinned runtime; import must fail with a clear reason.
5. **Not audited** — source behavior has not yet been established. Never infer support.

A parser test is not a runtime test. A successful Xray config test is not a live connection test. A live connection is not proof of DNS, IPv6, routing or no-leak behavior.

Every matrix row must record: upstream Xray config path, URI/import format (if applicable), Nexo converter/resolver path, canonical JSON fixture, automated test, exact runtime config-test result, and device evidence.

## 3. Engine baseline and authoritative references

The current Gradle pin is libXray `v26.12.31`, with embedded AAR SHA-256 `7a598b78d872576d9ce41cf0e5ec8ed5a7f10084328bef83cd55abe5d8ffc0da`; the embedded Xray-core source commit is `b1ed35bdafa1625a8764fe8df95009fc66df0841`. Keep `docs/NATIVE_LIBXRAY_RUNTIME_PROVENANCE.md` synchronized with any pin change.

Audit against the exact pinned source and schema, not against memory, third-party URI conventions, or the latest unpinned online documentation. Primary references:
- Xray-core pinned source: https://github.com/XTLS/Xray-core/tree/b1ed35bdafa1625a8764fe8df95009fc66df0841
- libXray pinned source: https://github.com/XTLS/libXray/tree/v26.12.31
- Xray configuration reference: https://xtls.github.io/config/
- Xray transport reference: https://xtls.github.io/config/transports/
- Nexo runtime provenance: `docs/NATIVE_LIBXRAY_RUNTIME_PROVENANCE.md`

Upstream version changes require a fresh schema/capability diff, checksum update, ABI/provenance review and full regression run. Do not automatically chase a newer tag without checking compatibility and release integrity.

## 4. Audit scope: protocols and outbound types

Audit all client-usable outbound types in the pinned Xray core, including (but not limited to):

- VLESS
- VMess
- Trojan
- Shadowsocks
- SOCKS (Xray SOCKS outbound is SOCKS5; SOCKS4/4a must remain rejected)
- HTTP proxy, including TLS-secured HTTP outbound where the pinned core supports it
- WireGuard
- Hysteria v2 outbound (Xray config protocol name and URI naming are not necessarily identical)
- MASQUE
- Built-in utility outbounds: Freedom, Blackhole, DNS and Loopback

For every outbound, record:
- required and optional fields, credential encoding and validation;
- supported address forms, ports and UDP/TCP behavior;
- TLS/REALITY, ALPN, SNI, fingerprint and certificate policy where relevant;
- protocol-specific fields, congestion/obfuscation and packet behavior;
- whether a share-link format is standardized or Nexo-specific;
- config-test and actual device test requirements.

Built-in utility outbounds are not automatically selectable proxy profiles. Document their correct role in full raw configs and routing.

## 5. Audit scope: transports and security layers

Treat transport, security and protocol as separate dimensions. Inventory all pinned-core stream/network types and valid combinations, including:

- Raw/TCP
- WebSocket
- gRPC
- HTTPUpgrade
- XHTTP (including the pinned version's supported modes and `extra` schema)
- mKCP
- Hysteria transport where applicable
- MASQUE transport/path where applicable
- XDRIVE where supported by the pinned VLESS implementation

For each transport, capture exact JSON keys, defaults, required fields, URI aliases, path/host/authority/service-name mapping, multi-mode behavior, UDP implications and invalid combinations.

Security inventory:
- TLS and its server name, ALPN, fingerprint and certificate verification settings;
- REALITY and its public key, short ID, server name, fingerprint and spider path;
- VLESS Encryption, including the exact pinned-core supported mode/parameter schema;
- protocol-specific flow such as Vision and its valid transport/security constraints;
- any additional security layer present in the pinned source.

Do not assume that a parameter used by another client or a third-party share-link dialect has the same meaning in Xray. Unknown values must be rejected or preserved only in raw JSON when the runtime schema supports them.

## 6. Advanced engine capabilities

Audit the full pinned-core schema for these areas, and implement only fields that have a concrete client use case and correct ownership:

### Multiplexing and packet behavior
- Mux configuration and protocol-specific limits;
- XUDP and packet encoding options;
- concurrency, padding, reuse and protocol compatibility;
- fragmentation or related packet shaping only where the pinned core supports it and the security/operational implications are understood.

### FinalMask and UDP
- FinalMask configuration and supported mask types;
- QUIC parameters, congestion algorithms and their valid ranges;
- UDP port hopping and interval validation;
- bandwidth controls and Salamander obfuscation;
- interaction with Hysteria and other relevant transports.

### Socket and network controls
- sockopt fields supported by the pinned version;
- domain strategy, mark, interface binding, TCP fast-open, happy-eyeballs and other available dialer controls;
- Android socket protection and underlay selection must remain authoritative; imported settings must never bypass `VpnService.protect` or weaken local safety policy.

### DNS and routing
- DNS servers, query strategy, hosts, client IP, cache and fallback behavior;
- DoH/DoT and bootstrap resolution supported by the pinned core;
- routing rules, domain/IP/process/network matching and rule precedence;
- GeoIP/Geosite asset versioning, update, checksum, rollback and offline behavior;
- balancers, observatory/health checks and routing strategies where supported;
- IPv4/IPv6, app inclusion/exclusion and DNS leak boundaries.

Provider-supplied JSON or subscription options must be schema-validated, bounded and unable to override local safety/security invariants without explicit user consent.

## 7. Current source-level findings and verified baseline

- PRs #405/#406 add the static Multiplex/XUDP policy and optional packaged-libXray golden instrumentation fixtures. The current follow-up adds guided VLESS/VMess editor controls and the explicitly Nexo-namespaced `nexo-mux-*` URI extension, translated into Xray's `settings.multiplex` object. This extension is Nexo-owned, not a third-party URI convention. Source/JVM fixtures are authored but not executed; packaged-runtime config-test and device evidence remain absent. Keep the matrix status Import-supported until those gates pass.

The following status is tied to the pinned engine and the exact repository commits listed here. The compatibility matrix in `docs/XRAY_COMPATIBILITY_MATRIX.md` is the capability ledger; this section records only current findings and open gates.

- Engine pin: official libXray `v26.12.31`, embedded Xray-core commit `b1ed35bdafa1625a8764fe8df95009fc66df0841`.
- PRs #342–#345 and #346, #348–#354 are merged into `main`. PR #347 was merged into its feature dependency branch; PR #354 subsequently brought its VLESS mKCP work into `main`.
- Historical source-audit baseline: `b509e1ae86c3605dfdd0cf070738ac0847ebc5bc`. Historical main baseline was `210d2c46b444f9059f190d8f9b8bc4f6d5902b96`; Actions run #694 on that exact commit passed APK assembly, APK/manifest verification and Native JVM tests. PR #401 and #402 merged after that run, so it does not validate current main. This run did not execute Android instrumentation or physical-device acceptance.
- At that historical baseline, Actions run #52623543500: APK assembly and Android manifest/runtime verification passed; Native JVM unit tests failed because `NativeProfilePayloadParserTest.rejectsVlessLinkWithUnsupportedTransportDuringImport` still expected `type=kcp` to be rejected after VLESS mKCP support was merged. This is a stale negative test, not a compile/APK assembly failure. The corresponding follow-up changed the negative fixture to an actually unknown transport (`made-up`).
- The earlier green run #52613852114 belonged to older commit `6aee66c0750eaaa78ea863753001363d4950757a`; it is not evidence that the current main commit is green.
- PR #344 closed Hysteria2/hy2 and HTTPS resolver dispatch gaps. PR #349 is merged and hardens Hysteria2 URI aliases, numeric values, obfuscation and port-hopping validation.
- This share-link compatibility PR addresses raw spaces in URI display-name fragments, VMess legacy gRPC `mode=gun`, and legacy TLS bypass flags that otherwise generate invalid pinned-Xray JSON. It also changes VMess conversion to emit the pinned flat `settings.address/port/id/security` schema instead of the retired nested `vnext/users` form, and mirrors Xray's `none`/`zero`-to-`auto` cipher default. The pinned source `infra/conf/transport_security.go` explicitly rejects `allowInsecure`; legacy `insecure=1` / `allowInsecure=1` is accepted for import compatibility but certificate verification remains enabled. Do not claim insecure-certificate bypass support.
- PR #346 added VLESS ML-KEM/X25519 encryption parsing and conversion with case-preserving key material. PR #354 brought VLESS mKCP transport support and the compatibility matrix into `main`. Both remain Import-supported until the packaged pinned-runtime golden tests pass.
- PR #350 aligned VMess mKCP settings with the pinned schema and rejects non-zero `alterId`; PR #352 hardened Trojan transport aliases and insecure-TLS option handling; PR #351 added XChaCha20-Poly1305 and Shadowsocks 2022 ciphers with key validation. These are merged, but no per-feature runtime/device acceptance is recorded yet.
- PR #353 added Android instrumentation tests calling the packaged libXray `testXray` API. The suite includes VLESS ML-KEM, VLESS mKCP, Shadowsocks XChaCha and Shadowsocks 2022 fixtures. These tests remain available for optional execution on a developer-provided Android device; they are not part of the standard CI workflow and do not prove live VPN traffic, DNS behavior, UDP reachability or production-device reliability.
- The standard manual validation workflow intentionally avoids booting an Android emulator. It runs Native APK assembly, APK/manifest/runtime checks and JVM unit tests to keep feedback fast and deterministic. Packaged-runtime instrumentation can be run separately on a physical Android device when needed.
- XDRIVE exists in the pinned core as a transport but remains intentionally rejected by Nexo until Android managed-network/session lifecycle integration is designed and tested. This is a deliberate safety boundary, not a missing parser alias.
- WireGuard and MASQUE are only accepted as bounded raw-JSON protocol/transport candidates. Their exact schema combinations, Android UDP/TUN behavior and physical-device traffic are not yet evidenced; they must not be advertised as fully supported.
- The matrix contains no Device-verified claims. Device verification requires dated physical-device evidence for the exact protocol/transport/security combination.
- PR #409 adds a bounded FinalMask registry/container and QUIC parameter compatibility gate. PR #410 adds Fragment/Noise/UDPHop settings validation, corrects Hysteria2 UDP port-hopping conversion, validates QUIC rate semantics and rejects the XHTTP `brutal` pairing. JVM fixtures are authored but not executed. Other mask schemas and all valid transport pairings remain in the audit backlog; no Runtime-supported or Device-verified status is claimed.
- Advanced capabilities including Mux/XUDP, full FinalMask variants, Hysteria congestion/QUIC options, sockopt/dialer controls, DNS/DoH/DoT, routing/balancers, IPv4/IPv6 and app-level routing remain explicitly in the audit backlog. GeoIP/GeoSite bootstrap and manual update now have pinned source hashes, category compatibility checks, transactional publication and passing JVM coverage; physical-device routing behavior and licensing review remain open.

Pinned-source evidence for transport mapping is `infra/conf/transport_internet.go` (`TransportProtocol.Build`, `StreamConfig`) and `infra/conf/transport_method.go` (`KCPConfig.Build`). VLESS encryption evidence is `infra/conf/vless.go` (`VLessOutboundConfig.Build`, `parseVLESSEncryption`). The exact commit is recorded above.

## 8. Implementation roadmap and PR sequencing

### Phase 0 — Trustworthy automated baseline (P0; baseline established)
- [x] Merge PRs #342–#345.
- [x] Run Native Android validation on exact main commit `6aee66c0750eaaa78ea863753001363d4950757a`.
- [x] Confirm APK assembly, manifest verification and Native unit tests passed in Actions run #664.
- [ ] The build workflow remains manually dispatched by design; automatic PR validation is a separate workflow-policy decision.

**Exit:** achieved for the current main baseline. Any later merge must be validated on its own exact commit before release.

### Phase 1 — Close import-to-runtime dispatch gaps (P0/P1)
- [x] Hysteria2/hy2 and HTTPS dispatch through their converters (PR #344).
- [x] Add resolver-level regression coverage for the currently supported share-link families (PRs #344/#345 and current tests).
- [x] Merge Hysteria2 option hardening (PR #349).
- [ ] Run the expanded packaged-runtime golden suite on a developer-provided physical Android device when runtime evidence is needed; it is intentionally excluded from standard CI.
- [ ] Record precise failure categories and user-facing unsupported-option behavior across all converter paths.

**Exit:** resolver dispatch gaps closed for known converter-backed schemes; runtime config evidence remains open.

### Phase 2 — Compatibility inventory and reproducible test harness (P0/P1)
- [x] Establish a single status taxonomy and source-of-truth development plan.
- [x] Add the initial compatibility ledger in `docs/XRAY_COMPATIBILITY_MATRIX.md`, explicitly separating import, conversion, runtime-config, and device evidence.
- [ ] Complete field-level mapping from upstream schema to parser, domain model, converter, canonical config builder, resolver and libXray.
- [x] Add initial converter-generated Android golden config fixtures for VLESS, VMess, Trojan, Shadowsocks, SOCKS5, HTTP/HTTPS and Hysteria2 (PR #353 and this PR).
- [ ] Expand fixtures to every valid protocol × transport × security combination; this is a source/schema cross-product, not a finite checkbox that can be inferred from protocol support.
- [ ] Run the exact packaged libXray config-test suite and record results by engine checksum.
- [ ] Add round-trip tests for supported settings and negative tests for unknown, duplicate, malformed and oversized inputs.
- [ ] Re-run the reported 18 real-link corpus as sanitized regression fixtures; the exact 18 inputs were not included in the report, so only the named cases can be reproduced in this PR.
- [ ] Add property/fuzz tests for URI parsing, JSON bounds and secret redaction.

**Exit:** no capability is described as complete without a matrix row, source evidence, reproducible runtime-config result and (where relevant) physical-device record.

### Phase 3 — Protocol and transport completion (P1)
1. [x] Merge VLESS ML-KEM encryption (PR #346); [ ] validate its emitted JSON using the pinned runtime.
2. [x] Merge VLESS mKCP transport (PR #354); [ ] validate `mkcp` and `mkcp-legacy` configs using the pinned runtime.
3. [x] Merge VMess mKCP/alias parity and non-zero `alterId` rejection (PR #350); [ ] validate configs using the pinned runtime.
4. [x] Merge Shadowsocks XChaCha/2022 cipher support (PR #351); [ ] validate PSK key and multi-key cases using the pinned runtime.
5. [x] Merge Trojan query/security hardening (PR #352); [ ] validate transport/security combinations using the pinned runtime.
6. Audit all remaining VLESS combinations and complete only those proven valid by the pinned source.
7. Audit SOCKS5, HTTP/HTTPS and remaining Hysteria2 fields against the same pinned source; close only evidenced gaps.
8. WireGuard and MASQUE: establish exact outbound schema, profile UX, resolver behavior, UDP/TUN ownership and runtime/device behavior before advertising support.
9. Keep XDRIVE rejected until the Android managed transport lifecycle is designed and verified.
10. Complete TLS/REALITY/ALPN/fingerprint and protocol-specific constraints without insecure silent fallback.

**Exit:** every advertised combination has positive and negative tests plus exact pinned-core config-test evidence. Device claims remain separate.

### Phase 4 — Advanced Xray controls (P1/P2)
1. Audit and implement Mux/XUDP settings and protocol compatibility.
2. Continue auditing remaining FinalMask settings (header-custom, filter, XMC, TURN, UDP hopping, Salamander and other registries), Hysteria QUIC parameters, congestion and obfuscation settings.
3. Audit sockopt and dialer/network controls while preserving Android socket protection and underlay ownership.
4. Audit DNS/DoH/DoT, hosts, routing, GeoIP/Geosite asset lifecycle, IPv4/IPv6 and per-app policy.
5. Audit balancers, observatory/health checks, routing strategies and diagnostics.
6. Reject or clearly report every unsupported option; prove no silent field loss.

**Exit:** deterministic tests, local-policy precedence, no socket-protection regression and device packet/DNS/routing tests for each advertised feature.

### Phase 5 — Complete configuration editor and import/export

Extend the existing guided editor rather than replacing it. Current protocol forms expose common VLESS, VMess, Trojan, Shadowsocks, SOCKS/HTTP, Hysteria2 and WireGuard fields; PR #432 adds VLESS/VMess Multiplex/XUDP controls, and PR #434 adds Hysteria2 hopping/bandwidth controls. Remaining work:
- Add schema-aware controls for safely supported FinalMask, QUIC and Sockopt options, with explicit Android-safe boundaries.
- Complete protocol × transport × security dynamic sections and validation messages.
- Preserve unknown valid JSON fields; reject unsupported/lossy URI fields with precise per-entry reasons.
- Complete raw JSON editing, canonical round-trip fixtures and import/export/QR/file/URL coverage.
- Complete subscription actions, optional post-update testing, invalid-profile handling, safe headers/redirects and usage metadata only where source behavior is proven.

**Exit:** every safely supported field is accessible in the existing editor or deliberately retained in raw JSON, with no silent field loss and positive/negative round-trip tests.

### Phase 6 — Nexo UI completion without redesign

Keep the current Nexo colors, cards, typography, icons, navigation, blur and animations. Audit feature discoverability and add only missing controls in the established UI:
- Profile search, bulk selection/actions and health/latency presentation.
- Network DNS/routing/rule-set/app-policy controls that match existing settings patterns.
- Tools for real connection latency, config testing and batch result sorting.
- Structured diagnostics (runtime/libXray version, ABI, TUN, DNS, socket protection, network handover and recovery) with redaction.
- About/update center channel and release information consistent with the current About screen.

**Exit:** all completed capabilities have an appropriate, usable entry point without changing Nexo's visual identity.

### Phase 7 — Nexo-exclusive feature completion

Complete the existing Nexo-specific feature set rather than removing it:
- GeoData source/version/checksum/update/rollback/offline and Iran routing behavior.
- Subscription lifecycle, ownership, refresh history and safe cleanup.
- Batch ping/cancellation, traffic monitoring, notifications and connection recovery.
- Haptics, animation preferences, diagnostics export and encrypted-profile migration safeguards.

**Exit:** each Nexo-exclusive capability has consistent UI, persistence, error handling and documented evidence; device-dependent behavior remains explicitly unverified until tested.

### Phase 8 — Security, reliability and performance

Continue the source-level audit and fix demonstrated defects without weakening existing invariants:
- Re-audit TUN ownership, socket protection, DNS/leak boundaries, IPv4/IPv6, UDP and underlay handover.
- Review all import/subscription/GeoData network paths for HTTPS, redirect host policy, timeouts, byte/depth limits, checksum verification and cancellation cleanup.
- Review encrypted storage, backup/export, secret lifetime and diagnostic redaction.
- Complete resolved debug/release dependency SHA-256 verification, SBOM, vulnerability/SCA and third-party license review. This requires an authorized controlled Gradle dependency resolution; do not fabricate hashes or claim completion from the direct dependency list.
- Measure CPU, memory, battery, ping concurrency, large subscriptions and UI responsiveness on representative hardware.
- Resolve or explicitly contain the remaining local-loopback inbound exposure before claiming a hardened client.

**Current static-review limits:** dependency verification still has a broad trusted-artifacts exception; no complete transitive SBOM or vulnerability scan is recorded; performance/battery measurements and physical-device security tests have not been run. PR #439 is merged and rejects imported Xray inbound services and unmanaged listener/probe/logging features. Its authored regression tests and the resulting runtime behavior still require execution and verification; do not describe those tests as passed.

**Exit:** demonstrated security/reliability defects fixed, supply-chain evidence complete, and performance/device results documented. No claim of leak prevention without packet-level device evidence.

### Phase 9 — Final validation and capability publication (P0 release gate)
Test representative configurations on physical devices and supported ABIs:
- each advertised protocol and transport family, including UDP where supported;
- TLS, REALITY and VLESS encryption modes;
- DNS, IPv4/IPv6, split routing and leak boundaries;
- Wi-Fi↔mobile handover, offline/online, sleep/wake and process death;
- repeated connect/disconnect, profile switch, service restart and recovery;
- Always-on/Lockdown and app inclusion/exclusion behavior.

Every record must include Android version, device/ABI, exact libXray version and checksum, profile fixture ID, network type, test date, result and sanitized diagnostics. Publish only the evidence-backed status.

## 9. Test architecture and evidence requirements

Required automated layers:
- Parser tests: syntax, limits, duplicate/unknown options, canonicalization and credential handling.
- Converter tests: exact JSON shape, required/optional fields and negative combinations.
- Resolver tests: every parser-accepted scheme reaches the intended converter; no stale deny-list.
- Golden fixture tests: stable expected canonical config with secrets synthetic and non-production.
- Pinned runtime config tests: invoke the exact libXray `testXray` contract; record returned error safely.
- Runtime integration tests: lifecycle, TUN FD ownership, protected sockets, DNS registration/reset, start/stop/readiness.
- Instrumentation/device tests: real traffic and failure behavior.
- Regression/security tests: secret redaction, malformed UTF-8, URI/JSON limits, cancellation, duplicate actions and no silent fallback.

For every PR, report exact commands/tasks and exact commit SHA. CI green proves only the checks that ran. Never describe a profile as device-verified without a physical-device result.

## 10. Architecture and product invariants

Retain the existing ownership boundaries:
- Compose/ViewModels own UI and user intent.
- Domain owns typed profiles, compatibility states and session states.
- Repositories own Room/DataStore and encrypted persistence.
- Import/compatibility owns URI/JSON parsing and capability validation.
- One canonical config builder owns inbound, outbounds, DNS and routing composition.
- Xray adapter owns pinned libXray API and runtime operations.
- Android VPN adapter owns one VpnService, TUN, foreground lifecycle and socket protection.
- Session coordinator owns serialized lifecycle, health and recovery.

Hard invariants:
1. One authoritative TUN and one active runtime session.
2. Start/stop/restart/profile switch/recovery are serialized, idempotent and bounded.
3. Stop runtime before closing its TUN/FD and dependent resources.
4. Protect all required sockets; imported config cannot bypass Android protection.
5. Connected means verified usable packet path, not process launch.
6. Config test and runtime use the same canonical config except documented runtime-only bindings.
7. Running sessions use immutable prepared snapshots.
8. No silent fallback, unsupported-option dropping or engine substitution.
9. Preserve cancellation and bounded non-cancellable cleanup.
10. Never log UUIDs, passwords, keys, full subscription URLs or raw secret profile JSON.
11. Preserve package ID, signing identity, database migrations and encrypted user data.
12. The deprecated child-process/tun2socks path and AAR were retired in the 2026-12-31 follow-up cleanup after source-level production call-site review. Do not reintroduce them; see `LEGACY_XRAY_RUNTIME_CONSUMER_MAP_2026-12-31.md`.

## 11. PR policy, priorities and release gate

One PR should solve one coherent problem. Separate docs, converter changes, runtime lifecycle changes and UI work. Each PR must include:
- source evidence and exact pinned-core schema reference;
- affected compatibility matrix rows and status changes;
- positive and negative tests;
- config-test evidence or an explicit reason it cannot yet run;
- device-test requirement and whether it was performed;
- migration/security/rollback impact.

Priority rule: CI failures and P0 runtime correctness block feature expansion. After Phase 0, Phase 1 import-to-runtime gaps take precedence over adding new share-link syntaxes. Do not start broad feature work while the baseline is red.

Stable release requires exact-commit green CI, runtime provenance and ABI checks, protocol/config tests, device acceptance, DNS/IPv4/IPv6/routing/no-leak evidence, repeated lifecycle/recovery tests, signed upgrade compatibility over the installed production app, data/profile preservation, security/license/SBOM review and explicit manual release approval. Never merge, tag, sign or publish automatically without the user's approval.

## 12. Deferred scope

Remain out of scope unless separately approved: sing-box, v2fly, SSH, root/iptables mode, second engine, multi-platform ports, proxy chaining, cloud sync and experimental Xray features without a validated client use case. MasterDNS remains a separately documented fallback integration, not part of Xray protocol-parity claims.

---

**Plan maintenance:** update this file and the compatibility matrix from source and test evidence after each audit/feature PR. This document is a roadmap, not a statement that the listed features are already implemented or verified.


## 12. Post-6.1.1 maintenance and project maturity phase

After the 6.1.1 stable release is accepted, development proceeds through a separate audit-led maintenance PR series. This is not a license for broad speculative refactoring or mass deletion.

### Phase A — repository-wide source audit and safe cleanup
- Review the complete current source tree, build scripts, Android manifests, Gradle dependencies, native assets, workflows, docs and test fixtures against the merged baseline.
- Preserve a reference/consumer map for any future runtime, asset, validator, generated-file or migration retirement; the legacy process-runtime map is now a completed historical record.
- Identify duplicate abstractions, dead code, stale comments, unused dependencies and outdated documentation; classify each finding as confirmed, suspected or historical.
- Preserve user data, encrypted profile/subscription storage, Room schema/migrations, application ID, signing identity, VPN lifecycle contracts and existing animations.
- Make only narrowly scoped, evidence-backed cleanup changes in each PR; document removed paths and the replacement/test evidence.

### Phase B — error handling, security and reliability
- Trace errors end-to-end from import/profile storage through config resolution, runtime startup, VPN service and UI; ensure typed categories, safe user messages and redacted diagnostics.
- Audit secrets, subscription URL/token handling, import size/depth bounds, redirect and parser behavior, local safety policy and Android socket protection.
- Review cancellation, lifecycle ownership, reconnect/recovery, concurrent operations, resource disposal and state persistence; add regression tests only for demonstrated gaps.

### Phase C — validation and release maturity
- Review existing test coverage and test naming/claims; separate JVM unit, packaged-runtime config-test, manifest/build verification and physical-device acceptance.
- Generate and review Room schema snapshots from the real KSP/Room build before any schema changes.
- Complete resolved dependency inventory, SBOM, license and vulnerability review; keep pinned libXray checksum/provenance authoritative.
- Simplify workflows only where a concrete failure or maintenance cost is shown. No emulator dependency or Actions artifact uploads are to be reintroduced.
- Update the living compatibility matrix and docs index with exact commit/evidence and honest unsupported/not-tested statuses.

### Phase D — legacy process runtime retirement
The deprecated Xray/tun2socks child-process path, SCM_RIGHTS broker/client, CLI config validator, process resource wrappers and legacy AAR have been removed in the follow-up retirement change after source-level production call-site review. The active official libXray in-process TUN, socket-protection, physical DNS and packet-path components remain. Gradle and APK verifier sources now require only the official libXray JNI library plus independently pinned GeoData assets. This retirement is source-reviewed only; build/package verification and device acceptance remain unperformed and must not be claimed until separately executed.

**Execution policy:** PR-based, reviewable, incremental; no CI/build/tests/device validation or release publishing unless explicitly requested by the user.