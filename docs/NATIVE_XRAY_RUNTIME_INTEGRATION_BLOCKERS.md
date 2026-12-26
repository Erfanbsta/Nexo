# Native Xray Runtime Integration — Evidence and Blocking Checklist

> **Dated design gate (2026-12-22):** This document predates the current libXray in-process/direct-TUN path and contains historical process/tun2socks integration blockers. Use it as acceptance-risk background only; do not treat its implementation-status bullets as current. See [current dependency/runtime review](DEPENDENCIES.md) and [cleanup review](REPOSITORY_CLEANUP_REVIEW_2026-12-26.md).

**Status:** implementation blocker / design gate, updated 2026-12-22  
**Scope:** Nexo Native Kotlin/Compose migration in PR #188

This document separates code already present from the evidence and implementation needed to make Native VPN production-capable. It prevents a process probe or config-test result from being mistaken for a working tunnel.

## Present in the branch

- Native Android module and Compose shell; encrypted profile storage, profile import/export/editing and subscription-source groundwork.
- Tested share-link-to-Xray JSON conversion for VLESS, VMess, Trojan, SIP002 Shadowsocks and basic SOCKS5.
- Bounded encrypted profile resolver and raw Xray JSON structural checks.
- Packaged runtime version probe and bounded Xray `-test -config` validator.
- Serialized `NativeVpnSessionCoordinator` contract and tests for state transitions, timeouts, cancellation/failure cleanup and retry.
- The repository is Native Kotlin/Compose only; Flutter is no longer present in the active application.
- `NativeXrayVpnService` is the sole VPN/TUN owner and the bound connection session invokes the Xray/tun2socks startup transaction.
- The transaction includes protected-socket handshake, TUN establishment, tun2socks FD handoff and an authenticated packet-path gate. These code paths still require device-level traffic acceptance; their presence is not proof of a working tunnel.

## Production runtime integration — blocked until evidence is obtained

### 1. Confirm runtime API and binary provenance

- Identify the exact source repository, upstream release/commit, build recipe and license for the packaged Android `libxray.so`.
- Confirm supported ABIs (at minimum the app's declared Android ABI set), Android API range, required shared libraries and symbol/API stability.
- Determine whether the binary exposes a supported JNI/C ABI to start Xray with a config and receive/transfer a TUN file descriptor, or whether a maintained Android wrapper is required.
- Confirm how TUN FD ownership is transferred, whether the engine duplicates/closes it, how socket protection is exposed, and what shutdown signal is supported.
- Record checksums, provenance, license notices and ABI inspection evidence. A `version` process invocation is not sufficient evidence.

### 2. Implement one Android VPN owner

- Implement a single `VpnService` with explicit user consent, foreground notification/channel, revoke handling and service lifecycle.
- Establish TUN only after consent; configure MTU, IPv4/IPv6 addresses, DNS, routes and per-app allow/disallow lists from validated settings.
- Pass the TUN descriptor to the runtime using the verified supported API. Protect outbound engine sockets from VPN routing loops.
- Keep engine process/runtime and service lifecycle under one owner; do not run a second service alongside Flutter's existing owner.
- Handle start/stop serialization, timeout, cancellation, process death, FD close, permission revoke, network change, app background/foreground and repeated connect/disconnect.
- Report Connected only after the runtime and TUN are ready; config-test success or process launch is not readiness.

### 3. Security and failure behavior

- Redact server addresses, UUIDs, passwords, Reality keys and raw configs from logs, exceptions and UI state.
- Use private temporary files only where unavoidable; ensure deletion on success, failure, timeout and cancellation.
- Fail closed for unsupported profile modes, DNS/routing features and runtime ABI/API mismatches.
- Preserve the existing app ID, signing identity, encrypted profile data and user settings while completing the Native runtime; do not introduce a second VPN owner.

## Acceptance evidence required

- Automated tests: service state machine, consent/revoke, FD ownership/cleanup, startup failure, timeout/cancel, process death, network change, route/DNS config, socket protect and repeated lifecycle.
- Native engine integration test proving config execution and TUN handoff against the exact packaged runtime.
- Later user-run device acceptance (deferred during implementation): real traffic, DNS, IPv4/IPv6, split tunnel, no leaks, reconnect/network switch, endurance, crash recovery and upgrade/data preservation.
- CI green on the final PR head and dependency/native-binary provenance + SBOM/CVE/license review.

## Current disposition

**Do not treat the current implementation as production-ready or publish a release based only on build/config-test success.** Native is already the active application and sole VPN owner, but real packet-flow acceptance, device lifecycle tests and the verified runtime upgrade remain open.
