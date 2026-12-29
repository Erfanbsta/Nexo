# Nexo — Xray Full Compatibility & Development Plan

**Single source of truth · Replaces the previous master development roadmap**  
**Audit baseline:** `main` after PRs #337–#345; source review refreshed 2026-12-30  
**Pinned engine:** official libXray `v26.12.22`, embedding Xray-core commit `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`  
**Status:** audit and execution roadmap. No capability is considered complete without the evidence defined below.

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

## 7. Current source-level findings to verify and close

These are confirmed starting observations from the current source, not a complete compatibility verdict:

- The libXray/Xray pin is `v26.12.22` / Xray-core commit `cb0b20ee851d`.
- Hysteria2/hy2 and HTTPS proxy import-to-runtime resolver gaps were closed by PR #344. PR #345 refreshed stale Hysteria2/unsupported-protocol tests; CI run #664 on merge commit `6aee66c0750eaaa78ea863753001363d4950757a` passed APK assembly, manifest verification and all Native unit tests.
- HTTPS proxy share links are now dispatched through the TLS-capable converter by PR #344; they still require pinned-runtime config-test fixtures and physical-device traffic validation.
- VLESS share-link conversion supports a subset of transports and TLS/REALITY. The pinned outbound parser in `infra/conf/vless.go` confirms `none` plus `mlkem768x25519plus` modes (`native`, `xorpub`, `random`) and RTT selectors (`1rtt`, `0rtt`); Nexo's previous `none`-only restriction is addressed by PR #346; merge/CI and pinned-runtime config-test evidence remain required before marking the feature Runtime-supported. Preserve the encryption value exactly because key segments are case-sensitive Base64URL.
- The VLESS converter's accepted transport set and Xray's full transport schema are not identical; XDRIVE and all pinned-core combinations still require source audit.
- Raw Xray JSON protocol allow-list currently includes WireGuard and MASQUE, but this is only importer-level protocol-name acceptance; schema validation, runtime acceptance and Android traffic behavior remain unproven.
- Share-link converters are protocol-specific and do not yet provide complete WireGuard/MASQUE URI ingestion.
- VMess mKCP, gRPC authority, Hysteria2 URI conversion, HTTPS proxy conversion and several import paths have recent changes; they must be revalidated against the exact runtime, not assumed correct because their PRs merged.
- PRs #342–#345 are merged. The latest main workflow run #664 is green on the exact merge commit; this is the current automated baseline, not device-acceptance evidence.

Pinned-source review also confirms XDRIVE is implemented as a transport in `transport/internet/xdrive` and has a JSON config builder in `infra/conf/transport_method.go`; Nexo intentionally rejects it in `NativeXrayConfigCompatibilityValidator` because transport availability alone does not prove that its managed network/session lifecycle is safely integrated. Keep it rejected until that integration is audited. MASQUE likewise has upstream implementation, but Nexo's raw JSON allow-list is not proof of Android TUN/runtime support. Update the matrix only with exact config-test and device evidence.

Before expanding features, rerun a fresh source audit on the merge base and update this section with file/line evidence. If a finding has changed, update the matrix rather than retaining stale status.

## 8. Implementation roadmap and PR sequencing

### Phase 0 — Restore trustworthy CI (P0; blocker)
1. Merge only after PR #342's exact-head CI passes.
2. Run the full Native Android build, manifest/APK checks and unit tests on the exact main commit.
3. Record test count, failures and workflow SHA. Do not start a feature PR on a failing baseline.
4. Add a CI guard ensuring all test tasks fail the workflow and reports identify failing cases.

**Exit:** exact main commit has green build, APK verification, manifest validation and all unit tests.

### Phase 1 — Close import-to-runtime gaps (P0/P1)
1. Hysteria2/hy2: remove the resolver rejection and dispatch through the existing converter; add resolver-level regression tests and exact pinned-core config-test.
2. HTTPS proxy: route `https://` through the TLS-capable HTTP converter; test profile save → resolve → config test.
3. Add shared resolver dispatch tests for every URI protocol accepted by the parser. Parser acceptance must never exceed runtime resolution capability.
4. Ensure typed failures distinguish unsupported protocol, malformed profile, invalid config and runtime rejection.

**Exit:** every imported share link is either resolvable to its canonical config or rejected at import with a precise explanation. No saved-but-unstartable profiles for known converter-backed schemes.

### Phase 2 — Build the compatibility inventory and test harness (P0/P1)
1. Extract the pinned Xray config schema and source-level capability list into a versioned machine-readable fixture/matrix.
2. Map each field to parser, domain model, converter, canonical config builder, resolver and libXray.
3. Create golden JSON fixtures for each protocol × transport × security combination that is valid in the pinned core.
4. Run config tests through the actual pinned libXray API, not only mocks or hand-written JSON assertions.
5. Add negative fixtures for unsupported/invalid combinations, unknown options, duplicate parameters, malformed values and oversized inputs.
6. Add round-trip tests proving supported settings are not silently lost during import/normalization/export.
7. Add fuzz/property tests for URI parsing, JSON bounds and secret redaction.

**Exit:** a published compatibility matrix with no unclassified feature path and reproducible config-test results tied to the pinned runtime.

### Phase 3 — Protocol and transport completion (P1)
Implement in small independent PRs, ordered by audit evidence:
1. VLESS Encryption with exact upstream schema, strict validation and positive/negative fixtures.
2. XDRIVE support if confirmed available and usable in the pinned Xray VLESS client path; otherwise mark unsupported with upstream evidence.
3. WireGuard: raw JSON schema validation, profile UX, safe import/export format if a stable share-link convention is selected, resolver and runtime tests.
4. MASQUE: same staged approach; establish exact outbound schema and Android UDP/TUN behavior before advertising support.
5. Complete missing transport converters and valid combinations: XHTTP modes/extra, HTTPUpgrade, gRPC authority/multi-mode, mKCP options, Raw/TCP, WebSocket and any other pinned supported transport.
6. Complete TLS/REALITY/ALPN/fingerprint mapping and protocol-specific field validation.

**Exit:** all supported combinations in the matrix have golden fixtures and pinned-core config-test evidence. Device claims remain separate.

### Phase 4 — Advanced Xray controls (P1/P2)
1. Mux/XUDP settings and compatibility matrix.
2. FinalMask and Hysteria-specific QUIC, congestion, UDP hopping, bandwidth and obfuscation settings.
3. Sockopt and dialer/network controls with Android protect/underlay invariants.
4. DNS and routing schema coverage, Geo assets lifecycle, IPv4/IPv6 and app policy.
5. Routing explain/test diagnostics and user-visible unsupported-setting reasons.

**Exit:** deterministic unit/config tests, no silent field loss, safe local policy precedence, and device packet/DNS/routing tests for each feature.

### Phase 5 — Device acceptance and capability publication (P0 release gate)
Test representative configurations on physical devices and supported ABIs:
- each major protocol and transport family;
- TLS and REALITY, DNS, IPv4/IPv6 and UDP;
- WireGuard/MASQUE if retained as supported;
- Wi-Fi↔mobile handover, offline/online, sleep/wake and process death;
- repeated connect/disconnect, profile switch and recovery;
- Always-on/Lockdown and DNS/no-leak behavior.

Publish capability labels in-app/help/docs using only the status model in section 2. Keep unsupported or experimental features visibly distinct. A device result must name Android version, ABI/device class, exact libXray version, profile fixture and test date.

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
