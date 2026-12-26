# Nexo Native VPN Architecture — Phase 0 Audit
**Baseline:** `3040fc3ae9b74764604498f4c40f832a7a4a4aab`  
**Date:** 2026-12-27  
**Scope:** Profile resolution, Xray config preparation/validation, libXray runtime, Android VpnService ownership and connection error reporting.

## Executive summary

The active Nexo VPN path is the in-process libXray integration with an Android-owned TUN descriptor. A deprecated child-process Xray/tun2socks path remains in the service and must be treated as legacy, not as the active architecture.

Two defects should be addressed before broader refactoring:

1. Validation and runtime do not use the same inbound structure.
2. Broad exception catches hide the actual profile-resolution failure category.

This audit is source-level only. It does not prove that a VPN session successfully carries traffic on a physical device.

## 1. Active runtime path

Source evidence:
- `NativeXrayVpnService.startLibXrayRuntimeTransport` establishes the TUN, constructs `NativeLibXrayRuntimeResource`, and starts it.
- `NativeLibXrayRuntimeResource.start` obtains the service-owned file descriptor and calls `sessionConfig.libXrayTunJson(fd, assetDirectory)`.
- The resource group owns the TUN and runtime resource; the runtime is stopped before the TUN descriptor is closed.
- The service checks the pinned Xray version before startup.
- `NativeVpnSessionCoordinator` accepts Connected only after the adapter returns authenticated packet-path readiness, not merely process startup.

The deprecated `startRuntimeTransport` child-process path starts Xray + tun2socks and performs FD handoff. It is explicitly marked Deprecated. It must not be used as the basis for new work.

## 2. Confirmed config validation/runtime mismatch

Current preparation:
1. `NativeXrayConfigAssembler.assemble` adds a generated loopback SOCKS inbound with ephemeral credentials.
2. `NativeXraySessionConfigPreparer.prepare` validates `sessionConfig.json` with the packaged Xray binary.
3. It also calls `libXray.testXray(sessionConfig.libXrayTestJson(assetDirectory))`.
4. `libXrayTestJson` adds the private asset directory but preserves the SOCKS inbound.
5. Live runtime calls `libXrayTunJson`, which replaces the generated SOCKS inbound with a native `tun` inbound and injects `xray.tun.fd`.

Therefore, the inbound structure accepted during config testing is not the same inbound structure executed by libXray. This is a concrete architectural inconsistency. It is not yet proven to be the direct cause of the user's observed profile errors.

Implementation started in this PR:
- Added a shared native-TUN config builder used by `xrayTestJson`, `libXrayTestJson` and `libXrayTunJson`.
- Both packaged-binary config-test and libXray config-test now receive the native-TUN inbound structure.
- Live runtime uses the same builder and adds only the service-owned TUN FD (plus the same private asset paths).
- Added a parity test that removes the documented runtime FD binding and compares the complete JSON documents.

Still required:
- Run the Android unit-test suite and confirm the pinned runtime accepts the TUN config in config-test mode.
- Verify on a real device that live runtime starts and routes traffic.
- Retire the old SOCKS/tun2socks config path only after legacy references are audited.

## 3. Confirmed diagnostic collapse

- `NativeProfileConfigValidationUseCase.validate` catches every resolver exception (except coroutine cancellation) and returns `ProfileResolutionFailed`.
- `NativeVpnSessionPreparationUseCase.prepare` does the same, except for the explicitly unsupported-protocol exception.
- `ConnectionController` maps this to one generic UI message.
- `NativeXraySessionConfigPreparer` also maps broad exceptions from `libXray.testXray` to `EngineRejectedConfig`.

Consequently, failures such as missing stored profile, decryption failure, malformed UTF-8, invalid legacy metadata, URI parsing failure and unsupported protocol can be indistinguishable to the user and diagnostics.

Required correction:
- Add typed, non-sensitive failure categories.
- Preserve cancellation.
- Preserve root cause internally without forwarding raw exception text or native output to UI/logs.
- Add tests for each category and for secret redaction.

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

1. Add typed profile-resolution diagnostics and update validation/connection outcomes.
2. Add deterministic tests for resolver failure categories and safe UI mapping.
3. Refactor `NativeXraySessionConfig` so active libXray validation and runtime share one canonical TUN-based config builder.
4. Add golden tests comparing libXray test config and runtime config, permitting only documented FD/asset environment differences.
5. Verify pinned libXray behavior and run the native Android unit/build workflows.
6. Perform device acceptance for traffic, DNS, IPv4/IPv6, disconnect and network handover.

## 6. Explicit non-goals

- No v2fly engine integration.
- No sing-box integration.
- No reactivation of tun2socks.
- No broad mass deletion of legacy files before reference and migration audits.
- No merge, release, tag, signing-key rotation or artifact upload as part of this phase.

## Evidence limitations

This audit is based on source inspection at the stated baseline commit. It does not include a local Android build, CI run, live profile test, or physical-device packet capture. Those remain required validation steps.
