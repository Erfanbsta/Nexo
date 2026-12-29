# Nexo — Xray Full Compatibility & Development Plan

**Single source of truth · Replaces the previous master development roadmap**  
**Audit baseline:** `main` after PRs #337–#345; source review refreshed 2026-12-30  
**Pinned engine:** official libXray `v26.12.22`, embedding Xray-core commit `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`  
**Status:** audit and execution roadmap. No capability is considered complete without the evidence defined below.  
**Capability ledger:** [XRAY_COMPATIBILITY_MATRIX.md](XRAY_COMPATIBILITY_MATRIX.md)

---

## 1. Product objective

Make Nexo a dependable Android client that exposes the maximum useful, safe and maintainable set of **client-side capabilities actually supported by the pinned Xray runtime**. Compatibility must be real end-to-end: import, normalize, validate, build canonical Xray JSON, execute through the pinned libXray runtime, and behave correctly in Android's VPN service.

This is not a goal to maximize protocol names in a menu. A feature that is silently dropped, only accepted by a parser, rejected by the runtime resolver, or not correctly bound to the TUN is not complete.

### Fixed scope and constraints

- Native Android: Kotlin + Jetpack Compose; English-only UI.
- Preserve application ID `com.nexo.nexo_vpn`, permanent signing identity, update compatibility and existing encrypted user data.
- Xray/libXray is the only engine in current scope.
- One Android `VpnService`, one authoritative TUN and one managed runtime session.
- No Flutter, sing-box, v2fly, SSH, MasterDNS, root/iptables mode or second engine.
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

The current Gradle pin is libXray `v26.12.22`, archive SHA-256 `7625550ef0fae72b5687caf4966bb85341fd0f040c70b51d1e3aadbaac300c00`; the embedded Xray-core source commit is `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`. Keep `docs/NATIVE_LIBXRAY_RUNTIME_PROVENANCE.md` synchronized with any pin change.

Audit against the exact pinned source and schema, not against memory, third-party URI conventions, or the latest unpinned online documentation. Primary references:
- Xray-core pinned source: https://github.com/XTLS/Xray-core/tree/cb0b20ee851d7fd68a903756b0c6ae3cd6486349
- libXray pinned source: https://github.com/XTLS/libXray/tree/v26.12.22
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

The following status is tied to the pinned engine and the exact repository commits listed here. The compatibility matrix in `docs/XRAY_COMPATIBILITY_MATRIX.md` is the capability ledger; this section records only current findings and open gates.

- Engine pin: official libXray `v26.12.22`, embedded Xray-core commit `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`.
- PRs #342–#345 are merged. GitHub Actions run #664 passed on merge commit `6aee66c0750eaaa78ea863753001363d4950757a`: Native APK assembly, manifest verification and Native unit tests. This is the current green automated baseline; it is not physical-device acceptance.
- PR #344 closed Hysteria2/hy2 and HTTPS resolver dispatch gaps. Resolver regression tests now exercise VLESS, Trojan, VMess, Shadowsocks, SOCKS5, HTTP, HTTPS and Hysteria2. HTTPS still needs an exact pinned-runtime config fixture and physical traffic verification.
- PR #346 is open and not merged as of this plan revision. It adds the pinned Xray VLESS ML-KEM outbound encryption grammar to both import validation and URI conversion. Its parser/converter tests are present on that branch, but merge, CI and actual pinned-runtime config-test evidence remain gates.
- This PR is stacked on #346 and adds VLESS mKCP URI conversion. The pinned Xray source maps `kcp`/`mkcp` to `mkcp`; its `KCPConfig` schema includes `mtu`, `tti`, `uplinkCapacity`, `downlinkCapacity`, `cwndMultiplier` and `maxSendingWindow`. The implementation maps these schema-backed values and maps legacy `headerType`/`seed` through the pinned `finalmask.udp` `mkcp-legacy` config type; invalid ranges, unsupported header types and misplaced KCP-only options are rejected. It does not claim device verification.
- VLESS converter coverage still needs a systematic cross-product audit for transport × TLS/REALITY × flow × encryption. A supported individual field does not imply every combination is valid.
- PR #349 is open and hardens Hysteria2 URI option validation: conflicting aliases, malformed/blank numeric values and hop intervals without `mport` are rejected instead of silently ignored. Its tests are not yet run.
- PR #350 is open and aligns VMess mKCP ranges/aliases with the pinned schema, adds `cwndMultiplier`/`maxSendingWindow`, and rejects non-zero `alterId` in both share-link conversion and raw JSON before libXray validation. Its converter, session-assembly and session-preparer tests are not yet run.
- PR #351 is open and adds XChaCha20-Poly1305 plus Shadowsocks 2022 AES/ChaCha methods, with exact PSK length, standard Base64 and multi-key validation. Its tests are not yet run.
- PR #352 is open and hardens Trojan query alias normalization, WebSocket alias handling and fail-closed TLS bypass parsing. Its tests are not yet run.
- PR #353 is open and adds Android instrumentation golden-config tests that call the exact packaged libXray `testXray` API for VLESS, VMess TCP/mKCP, Trojan, Shadowsocks AEAD, SOCKS5, HTTP/HTTPS and Hysteria2. These tests validate config parsing only; they are not yet run and do not prove live traffic.
- XDRIVE exists in the pinned core as a transport and has a config builder, but Nexo intentionally rejects it in `NativeXrayConfigCompatibilityValidator` until its Android managed-network/session lifecycle is reviewed. Do not remove this guard based only on upstream availability.
- Raw Xray JSON accepts a bounded payload and passes through Nexo's resolver, but this is not equivalent to full schema validation. The packaged pinned Xray config-test is a separate validation gate.
- WireGuard and MASQUE are accepted by the bounded raw-JSON protocol allow-list and included in the session assembler's proxy-outbound set. The active session preparer invokes the pinned `libXray.testXray` before starting a session, so each imported config is runtime-schema checked on-device; however, no dedicated golden fixture/result or physical traffic test is recorded for either capability. They remain Import-supported, not Device-verified.
- No protocol/transport combination is currently labeled Device-verified in the compatibility ledger unless a dated physical-device record is added. A green JVM/Gradle run is not device evidence.

Pinned-source evidence for transport mapping is `infra/conf/transport_internet.go` (`TransportProtocol.Build`, `StreamConfig`) and `infra/conf/transport_method.go` (`KCPConfig.Build`). VLESS encryption evidence is `infra/conf/vless.go` (`VLessOutboundConfig.Build`, `parseVLESSEncryption`). The exact commit is recorded above.

## 8. Implementation roadmap and PR sequencing

### Phase 0 — Trustworthy automated baseline (P0; baseline established)
- [x] Merge PRs #342–#345.
- [x] Run Native Android validation on exact main commit `6aee66c0750eaaa78ea863753001363d4950757a`.
- [x] Confirm APK assembly, manifest verification and Native unit tests passed in Actions run #664.
- [ ] Consider adding automatic pull-request validation only as a separate workflow-policy change; the current build workflow is manually dispatched by design.

**Exit:** achieved for the current main baseline. Any later merge must be validated on its own exact commit before release.

### Phase 1 — Close import-to-runtime dispatch gaps (P0/P1)
- [x] Hysteria2/hy2 and HTTPS dispatch through their converters (PR #344).
- [x] Add resolver-level regression coverage for the currently supported share-link families (PRs #344/#345 and current tests).
- [ ] Merge and validate Hysteria2 option hardening (PR #349).
- [ ] Run pinned-runtime config tests for every golden profile. Current resolver tests assert dispatch and JSON shape; they do not prove the packaged Xray parser accepts every generated config.
- [ ] Record precise failure categories and user-facing unsupported-option behavior across all converter paths.

**Exit:** resolver dispatch gaps closed for known converter-backed schemes; runtime config evidence remains open.

### Phase 2 — Compatibility inventory and reproducible test harness (P0/P1)
- [x] Establish a single status taxonomy and source-of-truth development plan.
- [x] Add the initial compatibility ledger in `docs/XRAY_COMPATIBILITY_MATRIX.md`, explicitly separating import, conversion, runtime-config, and device evidence.
- [ ] Complete field-level mapping from upstream schema to parser, domain model, converter, canonical config builder, resolver and libXray.
- [x] Add initial converter-generated Android golden-config tests for current protocol families (PR #353).
- [ ] Expand fixtures to every valid protocol × transport × security combination, including the pending PR #346/#347/#350/#351 changes.
- [ ] Run the connected Android instrumentation suite against the exact packaged libXray config-test API and record results by engine checksum.
- [ ] Add round-trip tests for supported settings and negative tests for unknown, duplicate, malformed and oversized inputs.
- [ ] Add property/fuzz tests for URI parsing, JSON bounds and secret redaction.

**Exit:** no capability is described as complete without a matrix row, source evidence, reproducible runtime-config result and (where relevant) physical-device record.

### Phase 3 — Protocol and transport completion (P1)
1. Merge and validate VLESS ML-KEM encryption (PR #346), then validate its emitted JSON using the pinned runtime.
2. Merge and validate VLESS mKCP transport (PR #347), including the exact `mkcp` and `mkcp-legacy` FinalMask schemas.
3. Merge and validate VMess mKCP/alias parity and non-zero `alterId` rejection (PR #350).
4. Merge and validate Shadowsocks XChaCha/2022 cipher support (PR #351), including PSK key and multi-key cases.
5. Merge and validate Trojan query/security hardening (PR #352).
6. Audit all remaining VLESS combinations and complete only those proven valid by the pinned source.
7. Audit SOCKS5, HTTP/HTTPS and remaining Hysteria2 fields against the same pinned source; close only evidenced gaps.
8. WireGuard and MASQUE: establish exact outbound schema, profile UX, resolver behavior, UDP/TUN ownership and runtime/device behavior before advertising support.
9. Keep XDRIVE rejected until the Android managed transport lifecycle is designed and verified.
10. Complete TLS/REALITY/ALPN/fingerprint and protocol-specific constraints without insecure silent fallback.

**Exit:** every advertised combination has positive and negative tests plus exact pinned-core config-test evidence. Device claims remain separate.

### Phase 4 — Advanced Xray controls (P1/P2)
1. Audit and implement Mux/XUDP settings and protocol compatibility.
2. Audit FinalMask, Hysteria QUIC parameters, congestion, UDP hopping, bandwidth and obfuscation settings.
3. Audit sockopt and dialer/network controls while preserving Android socket protection and underlay ownership.
4. Audit DNS/DoH/DoT, hosts, routing, GeoIP/Geosite asset lifecycle, IPv4/IPv6 and per-app policy.
5. Audit balancers, observatory/health checks, routing strategies and diagnostics.
6. Reject or clearly report every unsupported option; prove no silent field loss.

**Exit:** deterministic tests, local-policy precedence, no socket-protection regression and device packet/DNS/routing tests for each advertised feature.

### Phase 5 — Device acceptance and capability publication (P0 release gate)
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
12. Do not revive or remove deprecated child-process/tun2socks paths without a separate provenance/reference/runtime audit.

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

Remain out of scope unless separately approved: sing-box, v2fly, SSH, MasterDNS, root/iptables mode, second engine, multi-platform ports, proxy chaining, cloud sync and experimental Xray features without a validated client use case.

---

**Plan maintenance:** update this file and the compatibility matrix from source and test evidence after each audit/feature PR. This document is a roadmap, not a statement that the listed features are already implemented or verified.
