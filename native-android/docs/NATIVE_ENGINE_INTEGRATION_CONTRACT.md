# Native Xray and Android VPN integration contract

> **Legacy planning contract:** This file records an earlier integration/acceptance plan. Its statement that Flutter is the active tunnel owner is outdated after the Native-only cutover. Treat technical requirements as historical reference, not a current architecture status report.

Status: implementation contract, not a production VPN implementation.

## Single owner and lifecycle

- Flutter remains the only active VPN/TUN owner until the Native path passes end-to-end acceptance and an explicit cutover.
- Native production implementation must expose one Android `VpnService` and one engine session owner. Never run a second service in parallel to test migration.
- `NativeVpnSessionCoordinator` serializes lifecycle calls; a production adapter must report actual service/engine readiness rather than treating process launch as connected.
- `Connected` may only be emitted after the engine is attached to the established TUN descriptor and the service receives a real readiness signal. Process creation or Xray config-test success is not readiness.

## Required start sequence

1. Validate/decode the selected encrypted profile in memory; reject unsupported protocol or options explicitly.
2. Obtain Android VPN consent and establish the service foreground notification before starting long-lived work.
3. Build the TUN interface with reviewed address, route, DNS, MTU, IPv4/IPv6, and per-app exclusion/inclusion policy.
4. Protect the engine's outbound sockets from routing back into the VPN and verify the protect result.
5. Transfer the TUN file descriptor using the runtime's documented Android-compatible IPC/socket handoff; do not assume ordinary child-process FD inheritance works.
6. Start Xray with a private config and bounded output; wait for explicit engine and service readiness.
7. Publish Connected only after readiness, and retain service ownership until stop/revoke/crash cleanup.

## Required stop and recovery sequence

- Cancel pending startup, stop the Xray process and helper runtime, close transferred and local descriptors, remove the TUN interface, stop foreground notification, and clear temporary files.
- Serialize stop with start; repeated stop is idempotent.
- On process death, permission revocation, network change, or partial startup, publish an accurate failure/disconnected state and release all owned resources.
- Never silently reconnect using stale profile data or claim success after a partial startup.

## Blockers before production implementation

- Verify exact pinned AAR API, Xray/Tun2socks process contract, FD socket protocol, ABI list, provenance, license and version compatibility.
- Port and review required upstream helper classes rather than copying one service file in isolation.
- Implement the service, runtime adapter, route/DNS policy, socket protection, cancellation, crash cleanup and integration tests.
- Validate real packet flow, DNS, IPv4/IPv6, split tunnel, reconnect, process death, network switching, no-leak and endurance on devices before Native cutover.

This contract intentionally does not register a `VpnService` or alter the existing Flutter service. It is a safety gate for the implementation that follows.
