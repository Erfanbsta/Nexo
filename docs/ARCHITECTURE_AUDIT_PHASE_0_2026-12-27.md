# Nexo Native VPN Architecture — Phase 0 Audit
**Baseline:** `3040fc3ae9b74764604498f4c40f832a7a4a4aab`  
**Date:** 2026-12-27  
**Scope:** Profile resolution, Xray config preparation/validation, libXray runtime, Android VpnService ownership and connection error reporting.

## Executive summary

The active Nexo VPN path is the in-process libXray integration with an Android-owned TUN descriptor. A deprecated child-process Xray/tun2socks path remains in the service and must be treated as legacy, not as the active architecture.

Two important contracts were audited before broader refactoring:

1. Config validation and live runtime now derive from the same canonical native-TUN builder; source parity is covered by an authored regression test, but execution evidence remains pending.
2. Profile resolution and preparation already preserve typed, redacted failure categories; remaining work is to validate category coverage and close only gaps confirmed by tests.

The earlier baseline notes describing these as current defects were stale and have been corrected in Sections 2 and 3 below.

This audit is source-level only. It does not prove that a VPN session successfully carries traffic on a physical device.

## 1. Active runtime path

Source evidence:
- `NativeXrayVpnService.startLibXrayRuntimeTransport` establishes the TUN, constructs `NativeLibXrayRuntimeResource`, and starts it.
- `NativeLibXrayRuntimeResource.start` obtains the service-owned file descriptor and calls `sessionConfig.libXrayTunJson(fd, assetDirectory)`.
- The resource group owns the TUN and runtime resource; the runtime is stopped before the TUN descriptor is closed.
- The service checks the pinned Xray version before startup.
- `NativeVpnSessionCoordinator` accepts Connected only after the adapter returns authenticated packet-path readiness, not merely process startup.

The deprecated `startRuntimeTransport` child-process path starts Xray + tun2socks and performs FD handoff. It is explicitly marked Deprecated. It must not be used as the basis for new work.

## 2. Config validation/runtime parity — source-level implementation present

The current source no longer has the mismatch described in the original baseline notes:
1. `NativeXrayConfigAssembler.assemble` retains the generated private SOCKS ingress as the stable identity/tag used by the legacy config model.
2. `xrayTestJson`, `libXrayTestJson` and `libXrayTunJson` all call the shared `buildLibXrayTunConfig` builder.
3. That builder replaces the generated ingress with the native `tun` inbound for both libXray config-test and live runtime.
4. The runtime variant adds the service-owned `xray.tun.fd`; the libXray test variant omits only that FD and retains the same private asset paths and routing/outbound structure.
5. `NativeXrayConfigAssemblerTest.configTestAndRuntimeShareIdenticalTunInboundAndRoutingStructure` compares the complete JSON documents after removing the documented runtime-only FD field.

**Assessment:** the old SOCKS-vs-TUN parity defect is fixed at source level and has a regression test authored. The original baseline description below was stale and must not be used as evidence of a current defect.

Still required:
- Execute the unit-test suite and confirm the pinned packaged libXray `testXray` accepts the native-TUN test config.
- Verify on a real device that live runtime starts and routes traffic.
- Retire the old SOCKS/tun2socks config path only after legacy references are audited.

## 3. Profile-resolution diagnostics — typed categories present, residual generic fallbacks remain

The current resolver defines `NativeProfileResolutionFailure` categories for invalid IDs, missing profiles, invalid stored payloads, repository failures, decryption, malformed UTF-8, legacy metadata and invalid profile formats. `NativeProfileConfigResolver` wraps expected failures in `NativeProfileResolutionException`; cancellation is propagated.

Both `NativeProfileConfigValidationUseCase` and `NativeVpnSessionPreparationUseCase` preserve typed resolver categories and distinguish unsupported protocols. The connection UI has safe mappings for the typed categories. Untyped/unexpected exceptions still map to an internal-error category, and broad exceptions from libXray config-test still map to the safe `EngineRejectedConfig` outcome.

**Assessment:** the original claim that all profile-resolution failures collapse into one generic result is stale. The remaining work is to audit category coverage against every resolver/converter boundary and ensure tests prove safe UI mapping and secret redaction.

Required evidence:
- Execute resolver/preparation/UI mapping tests.
- Add or refine fixtures only for any uncovered failure category found by source audit.
- Do not expose raw exception text, native output, endpoints or credentials.

## 4. Profile resolver coverage observed

`NativeProfileConfigResolver` currently routes:
- VLESS
- Trojan
- VMess
- Shadowsocks
- SOCKS / SOCKS5
- Raw Xray JSON

Observed URI-converter boundaries:
- VLESS: TCP, WebSocket and gRPC; TLS/REALITY options; Vision flow only where security is TLS or REALITY.
- VMess: TCP, WebSocket and gRPC; supported cipher allowlist; optional TLS.
- Trojan: TCP, WebSocket and gRPC with TLS.
- Shadowsocks: AES-128-GCM, AES-256-GCM and ChaCha20-Poly1305; plugin transports are rejected.
- SOCKS/SOCKS5: basic server URI with optional username/password.
- Raw Xray JSON: structurally parsed, then subject to engine config-test.

There is no dedicated HTTP share-URI converter; HTTP outbound can be represented through raw Xray JSON where accepted by the pinned engine. XHTTP, HTTPUpgrade, KCP and Hysteria2 URI conversion are not currently supported by these converters. Hysteria2 is explicitly rejected because the product is Xray-only. Do not add v2fly or another engine to bypass this. Add real-world fixtures before advertising any additional combinations.

## 5. Recommended first implementation sequence

1. Audit typed profile-resolution category coverage and safe UI mappings; close only gaps confirmed by source review.
2. Execute the existing resolver, preparation and config-parity regression tests.
3. Verify the pinned libXray behavior against the shared canonical native-TUN config.
4. Perform device acceptance for traffic, DNS, IPv4/IPv6, disconnect and network handover.

## 6. Explicit non-goals

- No v2fly engine integration.
- No sing-box integration.
- No reactivation of tun2socks.
- No broad mass deletion of legacy files before reference and migration audits.
- No merge, release, tag, signing-key rotation or artifact upload as part of this phase.

## Evidence limitations

This audit is based on source inspection at the stated baseline commit. It does not include a local Android build, CI run, live profile test, or physical-device packet capture. Those remain required validation steps.
