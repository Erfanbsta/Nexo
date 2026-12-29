# Nexo Xray Compatibility Matrix

**Engine pin:** official libXray `v26.12.22`  
**Embedded Xray-core:** `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`  
**Last source review:** 2026-12-30  
**Authority:** this matrix describes evidence found in Nexo source and tests. It is not a marketing feature list.

## How to read this matrix

The project uses the status definitions in `MASTER_DEVELOPMENT_PLAN.md`:

- **Runtime-supported:** the exact canonical configuration passes the pinned Xray runtime config-test.
- **Import-supported:** Nexo can parse/convert the representation, but exact runtime config-test evidence is not recorded here.
- **Device-verified:** a dated physical-device traffic test exists for the exact capability.
- **Unsupported / intentionally rejected:** Nexo deliberately rejects the capability.
- **Not audited:** source/schema/runtime behavior has not been established sufficiently.

A check in one column never implies a check in another. A resolver unit test is not a runtime config test. A runtime config test is not a live connection test. PR #353 adds Android instrumentation tests for the packaged libXray config-test API; until they are run on a device/emulator, no Runtime-supported claim is made from those fixtures.

## Share-link protocol inventory

| Protocol / input | Import and resolver implementation | Current evidence status | Runtime config-test evidence | Physical-device evidence |
|---|---|---|---|---|
| VLESS | `ProfileLinkParser`, `NativeVlessConfigConverter`, `NativeProfileConfigResolver` | Import-supported; ML-KEM PR #346 and mKCP PR #347 are pending merge in this stacked work | Not recorded per golden fixture | Not recorded |
| VMess | `NativeVmessConfigConverter`, resolver dispatch | Import-supported; PR #350 extends Xray mKCP ranges/aliases and rejects removed non-zero `alterId` | Not recorded per golden fixture | Not recorded |
| Trojan | `NativeTrojanConfigConverter`, resolver dispatch | Import-supported; PR #352 hardens query aliases, WebSocket alias and insecure-TLS flags | Not recorded per golden fixture | Not recorded |
| Shadowsocks | `NativeShadowsocksConfigConverter`, resolver dispatch | Import-supported; PR #351 adds XChaCha20 and Shadowsocks 2022 cipher/key validation | Not recorded per golden fixture | Not recorded |
| SOCKS5 | `NativeSocksConfigConverter`, resolver dispatch | Import-supported | Not recorded per golden fixture | Not recorded |
| HTTP proxy | `NativeHttpConfigConverter`, resolver dispatch | Import-supported | Not recorded per golden fixture | Not recorded |
| HTTPS proxy | TLS-capable HTTP converter and resolver dispatch (PR #344) | Import-supported | Not recorded per golden fixture | Not recorded |
| Hysteria2 / hy2 | `NativeHysteria2ConfigConverter`, resolver dispatch (PR #344) | Import-supported; PR #349 hardens alias/numeric/port-hopping option validation | Not recorded per golden fixture | Not recorded |
| Raw Xray JSON | bounded payload parser and resolver pass-through | Import-supported only; pass-through is not schema validation | Runtime validator exists in app path; per-feature results not recorded | Not recorded |
| WireGuard outbound in raw Xray JSON | outbound protocol allow-list and proxy-outbound selection include `wireguard` | Import-supported (raw JSON only); no WireGuard URI/file importer | libXray config-test runs during session preparation; no dedicated golden result recorded | Not recorded |
| MASQUE outbound/transport in raw Xray JSON | outbound protocol allow-list and proxy-outbound selection include `masque`; stream config passes through | Import-supported (raw JSON only); no MASQUE URI importer | libXray config-test runs during session preparation; no dedicated golden result recorded | Not recorded |
| SOCKS4 / SOCKS4a | no converter; deliberately rejected | Unsupported / intentionally rejected | N/A | N/A |
| WireGuard URI | no complete Nexo share-link converter | Not audited | Not recorded | Not recorded |
| MASQUE URI | no complete Nexo share-link converter | Not audited | Not recorded | Not recorded |

## Transport inventory

This table is scoped to the URI converters and the pinned Xray schema. It does not claim that a transport is valid with every protocol or security layer.

| Transport | Nexo implementation evidence | Current status | Notes / constraints |
|---|---|---|---|
| RAW / TCP | VLESS and VMess converters emit pinned-core RAW stream settings | Import-supported | Xray maps `tcp` and `raw` to protocol name `raw`. Validate each protocol/security combination independently. |
| WebSocket | VLESS and VMess converter settings; PRs #347/#350 add the `websocket` alias, and #352 adds it for Trojan | Import-supported; alias changes pending merge | Host/path mapping is converter-specific; runtime config fixture still required. |
| gRPC | VLESS and VMess converters; authority/serviceName/multiMode mapping | Import-supported | Pinned schema supports authority, serviceName and multiMode; not every field is exposed by every importer. |
| HTTPUpgrade | VLESS and VMess converters | Import-supported | Path/host mapping is implemented; runtime fixture required. |
| XHTTP / SplitHTTP | VLESS and VMess converters | Import-supported | Modes and `extra` JSON are accepted with local bounds; complete upstream field coverage is not established. |
| mKCP | VMess converter; PR #350 aligns VMess settings to pinned schema; PR #347 adds VLESS settings | VMess/VLESS improvements pending merge | Pinned Xray maps `kcp`/`mkcp` to `mkcp`. Schema fields include `mtu`, `tti`, `uplinkCapacity`, `downlinkCapacity`, `cwndMultiplier` and `maxSendingWindow`. Legacy `headerType`/`seed` are mapped through the pinned `finalmask.udp` `mkcp-legacy` schema, not the KCP transport settings object. Unsupported legacy congestion/read/write buffer options must not be silently mapped. |
| Hysteria2 outbound protocol | Hysteria2 converter emits the standalone `hysteria` outbound; PR #349 hardens URI option parsing | Import-supported; PR #349 pending merge | UDP, QUIC and Android traffic behavior still need dedicated runtime/device fixtures. |
| Hysteria stream transport | Pinned Xray maps `network: hysteria` and exposes `hysteriaSettings`; raw JSON passes through the VLESS outbound session path, but URI conversion does not map this settings object | Import-supported (raw JSON only) | Do not confuse the standalone Hysteria2 outbound with VLESS-over-Hysteria transport. Dedicated golden config and device UDP test remain open. |
| MASQUE stream transport | Pinned Xray maps `network: masque` and exposes `masqueSettings`; raw JSON can pass through the active config-test path | Import-supported (raw JSON only); share-link conversion not implemented | Dedicated golden config and Android UDP/TUN traffic evidence are still required. |
| XDRIVE transport | Upstream pinned-core transport exists; Nexo compatibility gate rejects it | Unsupported / intentionally rejected | Keep rejected until the managed network/session lifecycle is audited and verified. |

## Security and protocol-specific capabilities

| Capability | Implementation evidence | Status | Open validation |
|---|---|---|---|
| TLS | VLESS/VMess/Hysteria2 converter fields | Import-supported | Exact config fixtures, certificate/SNI/ALPN behavior and device traffic |
| REALITY | VLESS converter fields and unit tests | Import-supported | Exact pinned config test and live REALITY connection |
| VLESS Vision flow | VLESS converter validates flow and transport/security constraints | Import-supported | Valid-combination matrix and device test |
| VLESS ML-KEM encryption | PR #346 adds pinned outbound grammar validation and case-preserving conversion | Pending merge; then Import-supported until runtime-tested | Verify emitted config against pinned libXray and physical server |
| VLESS mKCP | PR #347 adds pinned schema-backed fields | Pending merge; then Import-supported until runtime-tested | Verify emitted config against pinned libXray and physical server |
| VMess mKCP and legacy options | PR #350 adds full pinned KCP uint32 settings and `mkcp-legacy` FinalMask mapping | Pending merge; then Import-supported until runtime-tested | Verify emitted config against pinned libXray; device UDP test |
| VMess non-zero alterId | Pinned outbound schema has no `alterId`; PR #350 rejects it in imports and raw JSON | Unsupported / intentionally rejected | Confirm raw-config policy rejects before libXray; preserve zero as legacy compatibility only |
| Shadowsocks XChaCha20 and 2022 | PR #351 maps Xray cipher aliases and 2022 PSK rules | Pending merge; then Import-supported until runtime-tested | Test exact key lengths, AES multi-key and ChaCha single-key with pinned config-test |
| Trojan TLS bypass/query aliases | PR #352 rejects malformed/truthy insecure flags and normalizes transport aliases | Pending merge; then Import-supported | Runtime fixture and TLS/device verification |
| Hysteria2 URI aliases | PR #349 rejects conflicting aliases and malformed/blank numeric options | Pending merge; then Import-supported | Runtime fixture for UDP hopping and bandwidth options |
| TLS insecure bypass | rejected by VLESS converter | Unsupported / intentionally rejected | This is a deliberate security policy, not a missing feature |
| XDRIVE | compatibility validator explicitly rejects managed transport | Unsupported / intentionally rejected | Requires separate architecture/security review |

## Advanced Xray capabilities — not yet audited to completion

The following areas are in the master-plan backlog. Do not advertise them as fully supported based on raw JSON acceptance or the presence of an upstream protobuf/config type.

- VLESS/VMess Mux, XUDP, concurrency, padding and reuse limits.
- FinalMask types and protocol-specific interactions.
- Hysteria congestion control, QUIC parameters, UDP port hopping, bandwidth limits and Salamander obfuscation.
- Socket options, interface binding, marks, TCP Fast Open, Happy Eyeballs and Android underlay policy.
- DNS servers, DoH/DoT, bootstrap resolution, hosts, query strategy and fallback behavior.
- Routing rules, rule precedence, balancers, observatory and health checks.
- GeoIP/Geosite asset versions, checksums, update/rollback and offline behavior.
- IPv4/IPv6, app inclusion/exclusion and DNS/no-leak boundaries.
- WireGuard outbound schema and device-level UDP/TUN behavior.
- Hysteria/MASQUE as VLESS stream transports, including settings mapping and device-level UDP behavior.

## Required evidence before changing a row to Runtime-supported

1. Identify the exact source/schema path in the pinned Xray-core commit.
2. Add a synthetic golden input and expected canonical JSON fixture.
3. Test import, conversion, resolver dispatch and rejection of invalid combinations.
4. Run the exact packaged libXray config-test against that fixture; record the engine version/checksum and exact commit.
5. Verify no supported field is silently dropped during normalization/session assembly.
6. Keep device verification separate. Record Android version, device/ABI, network, profile fixture ID, test date and sanitized result before marking Device-verified.

## Source paths reviewed

- `infra/conf/transport_internet.go`: `TransportProtocol.Build` and `StreamConfig`.
- `infra/conf/transport_method.go`: `KCPConfig.Build` and transport settings builders.
- `infra/conf/vless.go`: `VLessOutboundConfig.Build` and `parseVLESSEncryption`.
- `infra/conf/wireguard.go`: WireGuard outbound schema and key parsing.
- `infra/conf/transport_method.go`: MASQUE transport schema and validation.
- Nexo: `NativeProfilePayloadParser.kt`, `NativeProfileConfigResolver.kt`, `NativeXrayConfigAssembler.kt`, `NativeVlessConfigConverter.kt`, `NativeVmessConfigConverter.kt`, `NativeHysteria2ConfigConverter.kt`, `NativeHttpConfigConverter.kt`, `NativeXrayConfigCompatibilityValidator.kt`.
