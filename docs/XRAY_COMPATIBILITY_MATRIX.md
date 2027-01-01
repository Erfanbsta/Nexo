# Nexo Xray Compatibility Matrix

**Engine pin:** official libXray `v26.12.31`  
**Embedded Xray-core:** `b1ed35bdafa1625a8764fe8df95009fc66df0841`  
**Last source review:** 2027-01-01  
**Reviewed repository baseline:** `be6af0b7415e03f7cf997972f884fa792396d081` (main after PRs #452–#457; validation run [#718](https://github.com/Erfanbsta/Nexo/actions/runs/53163441439) predates these changes and is not evidence for this exact baseline; no instrumentation or physical-device acceptance was run)  
**Authority:** this matrix describes evidence found in Nexo source and tests. It is not a marketing feature list.
**Phase 1 note:** The v26.12.31 engine pin and source-level Tsudoku/`userLevel` schema updates are merged in PR #427. The owner reported a successful post-merge build (later reaffirmed after PR #431); no packaged-runtime or device evidence is recorded, so capability states remain conservative.

**Phase 2 source update:** MASQUE/WARP URI conversion and Android deep-link dispatch, standalone Custom Outbound JSON preservation/resolution, and WireGuard remoteDNS mapping are implemented in the Phase 2 PR. These remain Import-supported until packaged libXray config-test evidence exists; no physical-device verification is claimed.


## Audit update (2027-01-01)

Repository baseline: `0822632192dbb1e96cb5b51b184f4d4ef5658d47`. Validation run [#718](https://github.com/Erfanbsta/Nexo/actions/runs/53163441439) passed the standard APK/manifest/runtime and Native JVM checks on its code-identical parent `5c67cc0` after PR #450; PR #451 changed documentation only. PR #450 prevents absent VMess `nexo-mux-*` extensions from being materialized as empty params; explicit non-empty Multiplex/XUDP options remain preserved. This green workflow does not run the optional packaged-libXray instrumentation suite and does not provide device traffic evidence.

### DNS/routing preflight follow-up (PR #452)

The native compatibility preflight now rejects non-object top-level `dns` and `routing` sections rather than treating malformed containers as absent. DNS nameservers are checked against the pinned v26.12.31 JSON envelope: string shorthand or advanced objects with a required address, correctly typed optional fields, bounded unsigned port/timeout/TTL values, and valid string-list shapes. DNS host mappings are restricted to a single address string or an array of address strings. This is early structural validation only; Xray remains authoritative for address, domain, resolver and runtime semantics. Regression fixtures cover malformed containers, nameservers, host mappings, fractional numeric fields and the full uint64 timeout upper bound. Tests are authored but have not been executed; no runtime/device status is promoted.

Static review at `a2aefd01`; details in [NEXO_FULL_CLIENT_AUDIT.md](NEXO_FULL_CLIENT_AUDIT.md). The TUN inbound now sniffs HTTP/TLS/QUIC (`routeOnly`) so domain rules can match, imported inbounds are bound to loopback, and a disabled legacy `mux` block is accepted. None of this is runtime- or device-verified, and no row below changes status.

### Beta UX and preflight update (PRs #452–#457; 2027-01-01)\n\n- PR #452 adds structural preflight checks for malformed DNS/routing containers, DNS nameserver envelopes and host mappings. Regression fixtures are authored but have not been executed; this does not promote any DNS/routing capability to Runtime-supported.\n- PR #453 groups advanced editor sections and reorganizes Settings using existing Nexo components; #454 fixes the Kotlin padding overload identified in workflow #720. These are UI/compile-source changes, not runtime evidence.\n- PR #455 reports manual import and subscription refresh counts. Skipped entries are surfaced as invalid/unsupported counts; detailed per-entry diagnostic reasons remain a gap. Existing subscription profiles are preserved when entries are skipped.\n- PR #456 adds a beta functional smoke checklist; #457 adds a reviewable Select failed action scoped to the active profile tab.\n- No build, JVM tests, packaged-runtime instrumentation, emulator or device test was run for PRs #452–#457. Existing Import-supported / Runtime-supported / Device-verified classifications are unchanged.\n\n## How to read this matrix

The project uses the status definitions in `MASTER_DEVELOPMENT_PLAN.md`:

- **Runtime-supported:** the exact canonical configuration passes the pinned Xray runtime config-test.
- **Import-supported:** Nexo can parse/convert the representation, but exact runtime config-test evidence is not recorded here.
- **Device-verified:** a dated physical-device traffic test exists for the exact capability.
- **Unsupported / intentionally rejected:** Nexo deliberately rejects the capability.
- **Not audited:** source/schema/runtime behavior has not been established sufficiently.

A check in one column never implies a check in another. A resolver unit test is not a runtime config test. A runtime config test is not a live connection test. The manual validation workflow validates APK assembly, merged manifest/runtime checks and Native JVM unit tests only. Android instrumentation golden-config tests remain in the source tree for optional execution on a developer-provided physical device; CI does not provision an emulator. PR #369 added guided config editing and WireGuard import; PR #371 added ping cancellation/batching and subscription/scroll UX refinements. These additions do not upgrade their compatibility evidence status by themselves. No newly added fixture is Runtime-supported until the packaged pinned-libXray config-test suite is executed successfully on a real Android device.

## Share-link protocol inventory

| Protocol / input | Import and resolver implementation | Current evidence status | Runtime config-test evidence | Physical-device evidence |
|---|---|---|---|---|
| VLESS | `ProfileLinkParser`, `NativeVlessConfigConverter`, `NativeProfileConfigResolver` | Import-supported: ML-KEM (PR #346) and mKCP/transport fixes (PR #354) are merged; legacy `allowInsecure=1` is accepted without disabling TLS verification | PR #353 covers baseline TCP/TLS; the share-link compatibility follow-up adds ML-KEM/mKCP and legacy-flag fixtures, golden fixture authored; packaged-runtime execution not yet verified | No physical-device evidence |
| VMess | `NativeVmessConfigConverter`, resolver dispatch | Import-supported; emits pinned Xray's flat `settings.address/port/id/security` schema (not removed `vnext/users`); PR #350 extends Xray mKCP ranges/aliases and rejects non-zero `alterId`; the share-link compatibility follow-up accepts gRPC `mode=gun`, maps legacy `none/zero` cipher aliases to Xray `auto`, and handles `allowInsecure=1` without disabling TLS verification | New gRPC-gun + strict-TLS golden fixture authored; packaged-runtime execution not yet verified | No physical-device evidence |
| Trojan | `NativeTrojanConfigConverter`, resolver dispatch | Import-supported; PR #352 hardens query aliases and WebSocket alias; legacy `allowInsecure=1/true` is accepted without disabling TLS verification | PR #353 covers TLS baseline; the share-link compatibility follow-up adds a legacy-flag fixture, golden fixture authored; packaged-runtime execution not yet verified | No physical-device evidence |
| Shadowsocks | `NativeShadowsocksConfigConverter`, resolver dispatch | Import-supported; PR #351 adds XChaCha20 and Shadowsocks 2022 cipher/key validation | PR #353 covers AEAD; the share-link compatibility follow-up adds XChaCha and 2022 AES-128 fixtures, golden fixture authored; packaged-runtime execution not yet verified | No physical-device evidence |
| SOCKS5 | `NativeSocksConfigConverter`, resolver dispatch | Import-supported | PR #353 baseline fixture; golden fixture authored; packaged-runtime execution not yet verified | No physical-device evidence |
| HTTP proxy | `NativeHttpConfigConverter`, resolver dispatch | Import-supported | PR #353 baseline fixture; golden fixture authored; packaged-runtime execution not yet verified | No physical-device evidence |
| HTTPS proxy | TLS-capable HTTP converter and resolver dispatch (PR #344) | Import-supported | PR #353 baseline fixture; golden fixture authored; packaged-runtime execution not yet verified | No physical-device evidence |
| Hysteria2 / hy2 | `NativeHysteria2ConfigConverter`, resolver dispatch (PR #344); URI hardening in PR #349; the share-link compatibility follow-up accepts legacy `insecure=1` without emitting removed `allowInsecure` | Import-supported; TLS certificate verification remains enabled even when the legacy bypass flag is present | New `insecure=1` pinned-runtime golden fixture golden fixture authored; packaged-runtime execution not yet verified | No physical-device evidence |
| Raw Xray JSON | bounded payload parser and resolver pass-through | Import-supported only; pass-through is not schema validation | Runtime validator exists in app path; per-feature results not recorded | Not recorded |
| Standalone Custom Outbound JSON | `NativeCustomOutboundConfigConverter`; one outbound object is wrapped at resolve time, while the original JSON remains encrypted/stored/exported unchanged | Import-supported; protocol allowlist and compatibility-policy checks apply | Positive/negative parser, converter and resolver fixtures plus optional packaged libXray golden fixture authored; not executed | No physical-device evidence |
| WireGuard link / wg-quick `.conf` | `NativeWireGuardConfigConverter`, resolver dispatch; share-link dns and wg-quick Interface DNS map to Xray settings.remoteDNS | Import-supported | Desktop Xray `run -test` of a generated config passed; remoteDNS regression and optional packaged libXray golden fixtures authored, not executed | No physical-device evidence |
| WireGuard outbound in raw Xray JSON | outbound protocol allow-list and proxy-outbound selection include `wireguard` | Import-supported | libXray config-test runs during session preparation; no dedicated golden result recorded | Not recorded |
| MASQUE outbound in raw Xray JSON | outbound protocol allow-list and proxy-outbound selection include `masque`; raw stream settings pass through | Import-supported | No dedicated packaged-runtime golden result recorded | No physical-device evidence |
| SOCKS4 / SOCKS4a | no converter; deliberately rejected | Unsupported / intentionally rejected | N/A | N/A |
| WireGuard URI / wg-quick `.conf` | `NativeWireGuardConfigConverter`, `NativeProfilePayloadParser`, `NativeProfileConfigResolver` | Import-supported; share-link DNS and wg-quick DNS map to Xray `remoteDNS`. Unsupported wg-quick OS routing/firewall hooks are rejected. | Unit and optional packaged-runtime golden fixtures authored; not executed | No physical-device evidence |
| MASQUE URI | `NativeMasqueConfigConverter`, `NativeProfilePayloadParser`, `NativeProfileConfigResolver`, Android VIEW intent/manifest | Import-supported; supports h2/h3 and optional WARP fields in v2rayNG URI format | Converter/parser/resolver and optional packaged libXray golden fixtures authored; not executed | No physical-device evidence |

## Transport inventory

This table is scoped to the URI converters and the pinned Xray schema. It does not claim that a transport is valid with every protocol or security layer.

| Transport | Nexo implementation evidence | Current status | Notes / constraints |
|---|---|---|---|
| RAW / TCP | VLESS and VMess converters emit pinned-core RAW stream settings | Import-supported | Xray maps `tcp` and `raw` to protocol name `raw`. Validate each protocol/security combination independently. |
| WebSocket | VLESS/VMess converter settings (PR #347/#350); Trojan alias (PR #352) | Import-supported | Host/path mapping is converter-specific; runtime config fixture still required. |
| gRPC | VLESS and VMess converters; authority/serviceName/multiMode mapping | Import-supported | Pinned schema supports authority, serviceName and multiMode; VMess legacy `mode=gun` maps to `multiMode=false`, while `mode=multi` maps to `true`. Runtime fixture pending. |
| HTTPUpgrade | VLESS and VMess converters | Import-supported | Path/host mapping is implemented; runtime fixture required. |
| XHTTP / SplitHTTP | VLESS and VMess converters | Import-supported | Modes and `extra` JSON are accepted with local bounds; complete upstream field coverage is not established. |
| mKCP | VMess converter (PR #350) and VLESS converter (PR #354) | Import-supported for VLESS and VMess | Pinned Xray maps `kcp`/`mkcp` to `mkcp`. Schema fields include `mtu`, `tti`, `uplinkCapacity`, `downlinkCapacity`, `cwndMultiplier` and `maxSendingWindow`. Legacy `headerType`/`seed` are mapped through the pinned `finalmask.udp` `mkcp-legacy` schema, not the KCP transport settings object. Unsupported legacy congestion/read/write buffer options must not be silently mapped. |
| Hysteria2 outbound protocol | Hysteria2 converter emits the standalone `hysteria` outbound; guided editor exposes Salamander, port hopping, hop interval, upload/download bandwidth, QUIC congestion and BBR profile controls (merged PRs #434/#445); URI hardening merged in PR #349; invalid brutal combinations are rejected | Import-supported | Converter/editor/JVM fixtures authored but not executed in this review; packaged pinned-runtime config-test and UDP/device behavior remain unverified. |
| Hysteria stream transport | Pinned Xray maps `network: hysteria` and exposes `hysteriaSettings`; raw JSON passes through the VLESS outbound session path, but URI conversion does not map this settings object | Import-supported (raw JSON only) | Do not confuse the standalone Hysteria2 outbound with VLESS-over-Hysteria transport. Dedicated golden config and device UDP test remain open. |
| MASQUE stream transport | Pinned Xray maps `network: masque` and exposes `masqueSettings`; raw JSON can pass through the active config-test path | Import-supported (raw JSON only); share-link conversion not implemented | Dedicated golden config and Android UDP/TUN traffic evidence are still required. |
| XDRIVE transport | Upstream pinned-core transport exists; Nexo compatibility gate rejects it | Unsupported / intentionally rejected | Keep rejected until the managed network/session lifecycle is audited and verified. |

## Security and protocol-specific capabilities

| Capability | Implementation evidence | Status | Open validation |
|---|---|---|---|
| TLS | VLESS/VMess/Hysteria2 converter fields | Import-supported | Exact config fixtures, certificate/SNI/ALPN behavior and device traffic |
| REALITY | VLESS converter fields and unit tests | Import-supported | Exact pinned config test and live REALITY connection |
| VLESS Vision flow | VLESS converter validates flow and transport/security constraints | Import-supported | Valid-combination matrix and device test |
| VLESS ML-KEM encryption | PR #346 merged; pinned outbound grammar validation and case-preserving conversion are on `main` | Import-supported; Android golden fixture added in the share-link compatibility follow-up, golden fixture authored; packaged-runtime execution not yet verified | Verify emitted config against pinned libXray and physical server |
| VLESS mKCP | PR #354 merged into `main`; converter emits pinned `mkcp` schema and legacy FinalMask mapping | Import-supported; Android golden fixture added in the share-link compatibility follow-up, golden fixture authored; packaged-runtime execution not yet verified | Verify emitted config against pinned libXray and physical server |
| VMess mKCP and legacy options | PR #350 merged; adds pinned KCP uint32 settings and `mkcp-legacy` FinalMask mapping | Import-supported | Verify emitted config against pinned libXray; device UDP test |
| VMess non-zero alterId | Pinned outbound schema has no `alterId`; PR #350 rejects it in imports and raw JSON | Unsupported / intentionally rejected | Preserve zero only as legacy compatibility; non-zero values are rejected |
| Shadowsocks XChaCha20 and 2022 | PR #351 merged; maps Xray cipher aliases and 2022 PSK rules | Import-supported; XChaCha and AES-128 2022 Android golden fixtures added in the share-link compatibility follow-up, golden fixture authored; packaged-runtime execution not yet verified | Test exact key lengths, AES multi-key and ChaCha single-key with pinned config-test |
| Trojan TLS bypass/query aliases | PR #352 merged; rejects malformed/truthy insecure flags and normalizes transport aliases | Import-supported | Runtime fixture and TLS/device verification |
| Hysteria2 URI aliases | PR #349 merged; rejects conflicting aliases and malformed/blank numeric options | Import-supported | Runtime fixture for UDP hopping and bandwidth options |
| TLS insecure bypass | Pinned `infra/conf/transport_security.go` explicitly removes/rejects `allowInsecure`; the share-link compatibility follow-up accepts legacy Hysteria2/VMess flags for import compatibility but never emits the removed field | Unsupported / intentionally rejected (bypass itself) | Generated config keeps normal certificate-chain and hostname verification enabled; self-signed/invalid certificates will still fail. Runtime golden fixtures pending. |
| XDRIVE | compatibility validator explicitly rejects managed transport | Unsupported / intentionally rejected | Requires separate architecture/security review |

## GeoData lifecycle evidence

| Area | Current implementation | Automated evidence | Remaining status |
|---|---|---|---|
| Bootstrap assets | Gradle pins Loyalsoldier release `202610162206`, downloads raw `geoip.dat` / `geosite.dat`, and verifies exact SHA-256 values before packaging | APK assembly and runtime/manifest verification passed in Actions #694 | Source-pinned; no physical-device routing claim |
| Manual update | Fetches latest release metadata, verifies asset SHA-256 digests and protobuf/category structure, and bounds metadata/download sizes | Native JVM tests cover checksum, malformed data, required categories and large-collapse rejection | JVM-validated on #694; live upstream update not device-verified |
| Compatibility guard | Preserves every installed category and rejects a large category losing more than half its members; also requires built-in and saved custom routing categories | Native JVM regression tests | Ordinary upstream reductions are accepted |
| Publication safety | Staged pair + durable recovery journal + shared VPN runtime gate; publication is rejected if VPN starts during download | Native JVM tests cover active runtime and runtime-start-during-download | Source/JVM evidence only; no crash/power-loss or device test recorded |
| Licensing and attribution | MaxMind GeoLite attribution and use restriction recorded in third-party notices; source provenance recorded in GeoData audit | Documentation/source review | GPL-3.0 / CC-BY-SA-4.0 applicability to compiled data, GeoSite source licenses and redistribution obligations remain for qualified legal review |

Validation run #694 on commit `210d2c46b444f9059f190d8f9b8bc4f6d5902b96` passed APK assembly, APK/manifest verification and Native JVM tests. It did not run Android instrumentation or physical-device traffic tests.

## Advanced Xray capabilities — source audit and implementation in progress

Pinned-source findings are recorded in `XRAY_ADVANCED_CAPABILITIES_SOURCE_AUDIT_2026-12-31.md`. These are schema facts, not runtime/device acceptance. PR #405 adds a Nexo-side static policy for raw-JSON VLESS/VMess `settings.multiplex`; PR #406 adds optional packaged-libXray golden instrumentation fixtures. This follow-up adds guided VLESS/VMess editor controls and a Nexo-namespaced `nexo-mux-*` share-link extension, translated explicitly into the pinned Xray `settings.multiplex` object. The extension is not presented as a third-party URI standard. Positive/negative converter and editor round-trip fixtures are authored; none have been executed. Multiplex/XUDP therefore remains Import-supported only.

| Advanced capability | Nexo path | Status | Runtime config-test evidence | Physical-device evidence |
|---|---|---|---|---|
| VLESS/VMess Multiplex + XUDP | Guided VLESS/VMess editor; Nexo-namespaced `nexo-mux-*` extension translated to `settings.multiplex`; raw Xray JSON policy remains active | Import-supported | Converter/editor round-trip positive and negative fixtures plus PR #406 packaged libXray golden fixtures authored, not executed | No physical-device evidence |
| FinalMask TCP/UDP registries + selected settings/QUIC semantic gate | `NativeXrayFinalMaskPolicy` checks pinned registries, Fragment/Noise/UDPHop settings, QUIC rates/bounds and XHTTP congestion restriction; merged PR #444 adds typed Fragment packet/length/delay/maxSplit fields while preserving other masks | Import-supported (partial schema gate; not full mask support) | JVM fixtures authored in PRs #409/#410 and lossless editor fixtures in merged PR #444; not executed in this review; packaged libXray config-test not recorded | No physical-device evidence |
| mKCP legacy FinalMask + custom FinalMask composition | `NativeStreamSettings.mergeFinalMask` combines generated `mkcp-legacy` UDP masks with user TCP/UDP/QUIC masks and rejects malformed/conflicting containers (merged PR #441) | Import-supported | VLESS/VMess positive and negative converter fixtures authored, not executed in this review | No physical-device evidence |
| Xray SocketConfig preflight | `NativeXraySocketPolicy` validates pinned protobuf JSON fields including int32 `tfo`, `receiveOriginalDestAddress`, Android-sensitive socket settings, customSockopt and Happy Eyeballs; merged PR #442 corrects the preflight schema | Import-supported (preflight only; no guided controls or Android runtime acceptance) | Pinned source cross-check and positive/negative JVM fixtures authored, not executed in this review | No physical-device evidence |
| Hysteria2 QUIC congestion controls | Merged PR #445 exposes Nexo-namespaced congestion and BBR profile fields mapped to pinned Xray FinalMask `quicParams`; brutal bandwidth remains mapped from standard Hysteria2 fields | Import-supported | Positive/negative converter fixtures authored, not executed in this review; packaged config-test not recorded | No physical-device evidence |

FinalMask has a bounded registry/container/QUIC gate from PR #409, extended by PR #410 with Fragment/Noise settings, QUIC rate checks and the UDP `udphop` mask schema. The Hysteria2 converter now emits Salamander and port hopping under `finalmask.udp` (`udphop` with `intervalRemote` and `remotePorts`), while bandwidth remains in `quicParams`; it rejects download-only force-brutal configuration. Other mask schemas and transport-specific pairings remain incomplete. All these paths remain Import-supported until packaged libXray config-test evidence exists. Sockopt, DNS and routing remain incomplete; see the audit for exact upstream fields and Nexo boundaries.

- VLESS/VMess Mux, XUDP, concurrency, padding and reuse limits.
- FinalMask types and protocol-specific interactions.
- Hysteria congestion control, QUIC parameters, UDP port hopping, bandwidth limits and Salamander obfuscation.
- Socket options, interface binding, marks, TCP Fast Open, Happy Eyeballs and Android underlay policy.
- DNS servers, DoH/DoT, bootstrap resolution, hosts, query strategy and fallback behavior.
- Routing rules, rule precedence, balancers, observatory and health checks.
- GeoIP/Geosite asset versions, checksums, update/rollback and offline behavior.
- IPv4/IPv6, app inclusion/exclusion and DNS/no-leak boundaries.
- WireGuard device-level UDP/TUN behavior.
- Hysteria/MASQUE as VLESS stream transports, including settings mapping and device-level UDP behavior.

## Share-link compatibility notes

- Raw spaces in URI display-name fragments are percent-encoded only for URI parsing; the original share link remains the stored payload. Applied across the native URI converters and import metadata parser.
- VMess `mode=gun` is accepted as the legacy single-mode spelling and emits `grpcSettings.multiMode=false`; `mode=multi` remains `true`.
- Legacy Hysteria2 `insecure=1` and VMess `allowInsecure=1/true` no longer cause Xray startup failure because the removed `tlsSettings.allowInsecure` field is not emitted. This intentionally does **not** disable certificate verification. The user must still use a certificate trusted by Android/Xray.
- The user-reported 18-link corpus was not supplied as fixtures in this repository. The new tests cover the named regressions, not a claim that all 18 external links have been reproduced.
- The same safe legacy TLS-flag handling is applied to VLESS and Trojan `allowInsecure=1/true`; the bypass remains unavailable in the pinned Xray runtime.

## Client-only inbound boundary

Merged PR #439 removes the imported-inbound loopback rewrite and rejects imported inbounds, API/metrics listeners, observatory probes and unsafe access/file logging. Pinned Xray source confirms API/metrics can create direct listeners and metrics exposes debug/pprof handlers. Regression fixtures are authored but not executed in this review; packaged-runtime and device evidence remain pending.

## Required evidence before changing a row to Runtime-supported

1. Identify the exact source/schema path in the pinned Xray-core commit.
2. Add a synthetic golden input and expected canonical JSON fixture.
3. Test import, conversion, resolver dispatch and rejection of invalid combinations.
4. Run the exact packaged libXray config-test against that fixture; record the engine version/checksum and exact commit.
5. Verify no supported field is silently dropped during normalization/session assembly.
6. Keep device verification separate. Record Android version, device/ABI, network, profile fixture ID, test date and sanitized result before marking Device-verified.

## Source paths reviewed

- `infra/conf/transport_internet.go`: `TransportProtocol.Build` and `StreamConfig`.
- `infra/conf/vmess.go`: current flat `VMessOutboundConfig`, removed legacy `settings.vnext`, and `VMessAccount.Build` cipher defaults.
- `infra/conf/transport_security.go`: removed TLS `allowInsecure` handling.
- `infra/conf/transport_method.go`: `GRPCConfig` (`authority`, `serviceName`, `multiMode`) and `HysteriaConfig`.
- `infra/conf/transport_method.go`: `KCPConfig.Build` and transport settings builders.
- `infra/conf/vless.go`: `VLessOutboundConfig.Build` and `parseVLESSEncryption`.
- `infra/conf/wireguard.go`: WireGuard outbound schema and key parsing.
- `infra/conf/transport_method.go`: MASQUE transport schema and validation.
- Nexo: `NativeProfilePayloadParser.kt`, `NativeProfileConfigResolver.kt`, `NativeXrayConfigAssembler.kt`, `NativeVlessConfigConverter.kt`, `NativeVmessConfigConverter.kt`, `NativeHysteria2ConfigConverter.kt`, `NativeHttpConfigConverter.kt`, `NativeXrayConfigCompatibilityValidator.kt`.
