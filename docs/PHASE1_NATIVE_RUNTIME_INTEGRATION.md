# Phase 1 — Native Xray Runtime and VPN/TUN Integration Contract

**Baseline:** Native Kotlin/Compose foundation after PR #193.  
**Current production VPN owner:** Flutter `flutter_vless` Android service.  
**Phase status:** In progress; this contract is the initial runtime integration slice, not a working Native VPN.

## Source-backed runtime facts

The pinned Maven AAR is `dev.tfox.fluttervless:xray-android:26.11.9-protect1`. Upstream runtime build documentation describes it as a package containing executable native files (`libxray.so`, `libtun2socks.so`) and geodata, not a Kotlin-facing engine API. It supports `armeabi-v7a`, `arm64-v8a`, `x86`, and `x86_64`, and documents 16 KiB page alignment.

The Xray/TUN integration uses a Unix-domain socket and SCM_RIGHTS FD transfer. The protected runtime expects the matching socket broker integration; its transport sockets must be passed through Android `VpnService.protect()` and acknowledged only after protection succeeds. It also uses the physical Network's DNS behavior and explicitly rejects certain DNS transports that bypass protection. A bare `ProcessBuilder(libxray.so, ...)` or starting tun2socks without the broker is not a valid VPN implementation.

Sources:
- Upstream runtime build and protected socket contract: [XRAY_SETUP.md](https://github.com/XIIIFOX/flutter_vless/blob/main/packages/flutter_vless_android/android/XRAY_SETUP.md)
- Xray upstream Android TUN FD guide: [Xray TUN README](https://github.com/XTLS/Xray-core/blob/main/proxy/tun/README.md)
- Nexo pins the exact AAR/POM hashes in `native-android/gradle/verification-metadata.xml`; strict Gradle dependency verification must remain enabled. The broad trusted-artifacts regex must exclude the exact `dev.tfox.fluttervless` group (a malformed escape can silently defeat that exclusion).

## Android TUN API constraints

The Android VPN guide requires the interface address and route policy to be configured before VpnService.Builder.establish(); establish() returns the packet ParcelFileDescriptor and can return null when the service is not prepared or permission has been revoked. Builder use is scoped to the owning VpnService. Consequently, the Native service must treat a null descriptor as a startup failure, retain ownership of the returned descriptor, and close it on every rollback/revoke/stop path. The service now exposes an internal `beginSessionResourceGroup()` hook. It installs one session-wide resource group before TUN creation; subsequently registered resources (TUN descriptor, broker/resolver pair, child processes) are closed in reverse registration order. A late resource is immediately closed, and cleanup failures are retained. `establishAndOwnTun()` re-checks `VpnService.prepare(this)` immediately before establishment, treats a null result as failure, and adds the returned `ParcelFileDescriptor` to this group. These hooks are intentionally not invoked by the current service start path or UI; callers must first complete user consent and foreground-service startup. Instrumentation tests cover descriptor ownership, idempotent close and access-after-close rejection; JVM tests cover resource ordering, late registration and cleanup failures.

Reference: [Android VPN guide](https://developer.android.com/develop/connectivity/vpn) and [VpnService.Builder API](https://developer.android.com/reference/android/net/VpnService.Builder).

## Phase 1 design invariants

1. There is one Native-owned `VpnService`/TUN owner in the Native app, and no parallel service is introduced in the currently shipping Flutter app.
2. The existing Flutter service remains the production connection owner until Native runtime readiness, live traffic, DNS/routing, stop/revoke, and no-leak acceptance are demonstrated.
3. Native `VpnService` must own consent, foreground notification, established TUN descriptor, revoke callback, service restart/stop and cleanup. The runtime adapter owns Xray/tun2socks child processes, protected socket broker, config files, FD handoff and readiness.
4. `NativeVpnSessionCoordinator` may report Connected only after the adapter proves the tunnel is ready and live traffic has passed a readiness probe. Process launch or Xray config-test success alone is not readiness.
5. Xray config, generated SOCKS credentials, tun2socks YAML and server secrets stay in app-private no-backup storage. Never log raw config, command arguments containing credentials, broker payloads or process output without redaction.
6. Any startup failure or timeout must stop both children, close socket endpoints, close the TUN descriptor and remove transient config files. Cleanup failure leaves a safe failed/disconnecting state; it must not permit another tunnel owner.
7. TUN routes, DNS, MTU, IPv4/IPv6, app exclusions and socket protection are explicit config decisions. No silent cleartext DNS fallback, host UID bypass, or permissive “connected” state.
8. Preserve existing application ID and signing/update path; Native version metadata must be aligned in the release-readiness phase, not by an unreviewed change now.

## Implementation order

- **1A — Runtime contract/provenance:** validate exact AAR layout, native process entry points, ABI set, runtime version, geodata, source/license notices and protected-socket contract. Keep checksum verification strict.

  **Build-time artifact gate added:** the Native debug build now inspects the resolved pinned AAR and fails if any of the four declared ABIs lacks `libxray.so`/`libtun2socks.so`, or if either `geoip.dat`/`geosite.dat` asset is absent or empty. Gradle's strict SHA-256 verification remains a separate integrity check. This archive-content check has not yet been executed in CI and does not prove 16 KiB ELF alignment, source provenance, exported runtime behavior or live tunnel readiness.

  **Upstream-source evidence now recorded:** the runtime maintainer's Android build guide identifies revision `26.11.9-protect1`, Xray-core `v26.11.9`, Go `1.27.3`, Android NDK `28.2.13676358`, the four published ABIs (`armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`), 16 KiB ELF load alignment, geodata, and the tun2socks Unix-socket/SCM_RIGHTS TUN-FD patch. It also documents protected H/P/D socket behavior and physical-Network DNS (A/AAAA on Android 23–28; other system query types require an explicit Xray DNS server). These are maintainer-published build claims, **not yet independent verification of the exact AAR bytes consumed by Nexo**. Remaining proof: download the exact Maven AAR and sources/signature or release checksum, compare its SHA-256 with Gradle verification metadata, inspect every ABI's ELF headers and exported entry points, inventory geodata/notices, and bind the artifact to the documented source/build commit.
- **1B — Process supervisor:** bounded start/stop, output handling without secrets, child reaping, cancellation and deterministic cleanup. Startup now reaps the child if pipe-drainer setup or the startup grace period fails. Stdout/stderr are drained without retention and the discard buffer is zeroed when its reader exits. The API-23-compatible process wait helper now shares one daemon reaper per Process instead of spawning a new waiter for each bounded wait request; JVM tests cover repeated waits against one live child, zero-timeout behavior and interrupt restoration. Hard termination is invoked reflectively only when the platform exposes `Process.destroyForcibly()`; on older Android versions the fallback is only `destroy()`, so the supervisor now confirms actual process exit and reports cleanup failure rather than claiming a hard kill or successful reap when a child ignores the termination request. A pipe-pressure regression test writes 10,000 lines to both stdout and stderr and waits for a child-created completion marker, proving the child can finish output beyond normal pipe capacity instead of merely checking that the process remains alive. Unit-test failure and timeout paths.
- **1C — Android VPN service owner:** guarded manifest/service scaffold is committed. A validated `NativeTunInterfaceConfiguration` requires explicit interface addresses, routes, DNS servers and MTU; it accepts numeric IP literals only, bounds entry counts, checks address-family routing, verifies that DNS endpoints are covered by configured routes, and rejects duplicate/malformed entries. The service can translate this policy into a `VpnService.Builder`. Internal adapter hooks now install one session resource group, establish and own the TUN `ParcelFileDescriptor` after a fresh `VpnService.prepare()` check, and add further session resources. The descriptor owner is close-once and refuses access after close. The group closes resources in reverse registration order; register the broker first, TUN second, and child processes last, so teardown stops children, closes TUN, then closes the broker/resolver. Group close failures propagate to the service's one-shot owner. JVM tests cover resource ordering, late registration and failure propagation; instrumentation tests cover descriptor ownership and close. Consent result flow, foreground lifecycle, real TUN address/route selection, and actual invocation of these hooks remain outstanding. No TUN is established by the current service start path and no runtime process is started.
- **1D — Protected socket broker + Xray/tun2socks:** source-matched H/P/D broker, socket protection, bounded DNS framing, physical-Network resolver and an atomic resource owner for broker/resolver lifecycle are present. The service session group now has an adapter hook to own this resource pair, but the broker is not yet instantiated or wired by the start path; SCM_RIGHTS instrumentation tests cover valid H/P and reject missing/multiple descriptors, while wrong-UID, timeout, close-race and descriptor-leak stress cases, TUN handoff, child launch and readiness remain. Broker shutdown's accept-thread join is bounded even when the remaining deadline is sub-millisecond; if the accept thread cannot start after the abstract socket is bound, constructor cleanup closes the listener and stops the worker executor rather than stranding the endpoint. Source audit notes live in `docs/NATIVE_PROTECTED_SOCKET_BROKER_PROTOCOL.md`.
- **1E — End-to-end smoke and coordinator wiring:** one profile from encrypted store through config assembly, service consent, runtime start, local packet readiness, routed traffic and safe disconnect. Coordinator JVM coverage now includes failed-stop replacement blocking, redacted failure state, retry only after cleanup, caller cancellation during startup, concurrent identical connects, and disconnect queued behind an in-flight start. The cancellation regression verifies that engine stop runs under `NonCancellable` before the coordinator exposes the failed/cancelled state; concurrency regressions verify there is only one start and disconnect stops that same session after startup completes. These are test additions, not proof of a running adapter. Keep manual device acceptance outstanding.

## Phase 1 exit criteria

- Strictly verified pinned runtime and documented source/license/provenance.
- Native service is the sole TUN owner in Native app; no Flutter service invocation/bridge in its connection path.
- All child processes and FD endpoints have bounded and tested lifecycle/cleanup.
- Real VPN consent, foreground behavior, revoke, reconnect and stop semantics work.
- Successful live packet and DNS tests through Xray/tun2socks, plus initial IPv4/IPv6/routing/split-tunnel checks.
- CI proves compilation, unit/integration tests, packaged ABI/geodata verification and config safety. CI alone does not replace real-device acceptance.
- Flutter remains in the shipping app until Phase 2/3 parity, migration, recovery and device acceptance are complete.

## Explicitly not done by this initial contract

- A guarded `NativeXrayVpnService` entry point is registered in the Native manifest. It can construct a `VpnService.Builder` only from a validated, explicit TUN policy; it intentionally does not establish TUN or launch workers yet.
- A protected-socket broker, physical-Network DNS resolver and combined lifecycle owner exist, but none is wired into the service lifecycle.
- No TUN FD is currently passed to Xray/tun2socks, and no live packet path is implemented.
- No Native connect/disconnect control is enabled in the UI.
- No device, network, DNS leak or endurance test has been run.
