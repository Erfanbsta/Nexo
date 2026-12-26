# Native Protected Socket Broker — Source-Matched Protocol Notes

> **Historical implementation note:** This document captures the broker protocol and service wiring at its reviewed baseline. Its Flutter production-owner and outstanding Activity-flow statements predate later Native-only changes; do not treat them as current app status. Consult the current Native-only audit and cleanup review.

**Reviewed upstream revision:** `XIIIFOX/flutter_vless` commit `ace2452c3ede2b1d707714eb1d8bbb1686eedb1b`  
**Runtime artifact:** `dev.tfox.fluttervless:xray-android:26.11.9-protect1`  
**Nexo status:** protocol audit, bounded broker and physical-Network DNS resolver are wired into the Native service-owned startup transaction. Activity consent/binding/connect UI and real-device traffic acceptance remain outstanding; Flutter is still the active production tunnel owner.

## Files reviewed

- `packages/flutter_vless_android/android/src/main/kotlin/com/github/tfox/flutter_vless/xray/service/XraySocketProtector.kt`
- `packages/flutter_vless_android/android/src/main/kotlin/com/github/tfox/flutter_vless/xray/service/XrayVPNService.kt`
- `packages/flutter_vless_android/android/XRAY_SETUP.md`

These upstream files are a protocol reference only. Nexo implements its own Native Kotlin ownership/lifecycle and must not import the Flutter plugin's service or create a competing VPN owner.

## Observed tun2socks startup contract

Upstream launches the packaged tun2socks executable with:

```text
libtun2socks.so -sock-path <private-filesystem-socket> -config <private-yaml>
```

It creates unique socket/config paths in app-private no-backup storage, applies restrictive config permissions before writing credentials, launches and owns the child, and monitors process exit. The socket endpoint is a filesystem Unix socket.

The native worker connects to that socket, sends the TUN descriptor using Android LocalSocket ancillary FD passing / Linux SCM_RIGHTS, writes the protocol command byte, clears pending descriptors, and closes its output side. A numeric FD from one process must never be sent as ordinary text; the receiver needs the actual transferred descriptor.

## Observed protector behavior

The reviewed upstream broker:

- accepts a local Unix socket and uses bounded request workers;
- verifies peer UID equals the Android app UID;
- receives actual ancillary descriptors and duplicates them into owned ParcelFileDescriptors;
- invokes `VpnService.protect(fd)` and positively acknowledges only successful protection;
- supports `H` and `P` with exactly one descriptor, and `D` without descriptors;
- closes received descriptors and client sockets, and shuts down sockets before closing them so blocked operations wake;
- delegates DNS to a physical, non-VPN Android Network and preserves Android Private DNS rather than using a process-global resolver.

The source-matched framing is: one command byte first; `H`/`P` require exactly one SCM_RIGHTS descriptor and return a single `1`/`0` byte after protection; `D` requires zero descriptors, then an unsigned 16-bit big-endian payload length (12..4096) and exactly that many DNS query bytes. DNS returns an unsigned 16-bit big-endian answer length followed by answer bytes on the same socket; failed/rejected DNS intentionally gets no answer. `H` is verified only after successful protection.

The pinned overlay `xray-protect/apply.py` and `protect.go` were also inspected at the same upstream revision. Standard runtime transport sockets use `P`; before TUN establishment it performs an `H` handshake with a temporary UDP socket FD. The resolver is delegated through a Unix stream using `D` and DNS-over-TCP framing, with a 12-second deadline. Controller errors propagate rather than being logged and ignored.

## Nexo implementation status

- `NativeDnsWire` validates standard query flags, exactly one IN question, bounded uncompressed labels and complete QTYPE/QCLASS. Response validation checks QR/opcode, transaction ID, echoed question and rejects truncated answers.
- `NativeProtectedSocketProtocol` provides bounded DNS framing and validates response correlation before encoding or accepting a frame.
- `NativeProtectedSocketBroker` enforces same-app UID, exact H/P descriptor cardinality, descriptor duplication/cleanup, `VpnService.protect(fd)`-gated ACKs, bounded workers/timeouts, shutdown behavior and a positive H verification latch. For D it rejects descriptor-bearing requests, reads and validates the bounded query, invokes only the explicitly injected resolver, validates the answer again and writes the exact length-prefixed response. A missing resolver or any error returns no DNS answer.
- `NativeProtectedSocketClient` provides a Kotlin-side protocol client for integration tests and adapter diagnostics: each H/P/D request uses a fresh abstract LocalSocket, H/P attaches exactly one `FileDescriptor` to the command write and accepts only the positive ACK, while D sends a bounded query and validates the correlated response. The packaged Xray/tun2socks processes still use their own native protocol implementation; this helper does not itself wire or launch either executable. Android instrumentation coverage now exercises H descriptor transfer/positive ACK and D length-prefix/query/response framing against real LocalSocket endpoints. Broker-level instrumentation also exercises H/P through the broker with an injected protector, verifies the H latch, checks D resolver framing, confirms protect-false is never acknowledged, rejects H requests with zero or multiple descriptors without calling the protector, verifies D fails closed when no resolver is installed, and confirms broker close interrupts a client blocked on a partial DNS frame. These tests are added but have not yet been run on a device/emulator.
- `AndroidPhysicalNetworkDnsResolver` selects a non-VPN Network with both INTERNET and VALIDATED capabilities, calls that Network's `getAllByName()` API (not process-global DNS), answers A/AAAA only, applies a finite timeout and uses a fixed worker pool with a bounded queue. Unsupported record types receive an empty NOERROR answer. The implementation still needs real-device verification of network selection and Android Private DNS behavior.
- `NativeProtectedRuntimeResources` now constructs the resolver/Broker pair atomically, owns both, exposes the positive H-handshake gate and closes broker admission before resolver workers. Its bounded close check waits for both groups; the broker now shares one shutdown deadline across worker termination and accept-thread join, including the sub-millisecond case (avoiding Java's unbounded `Thread.join(0)` behavior). `NativeXrayVpnService.createAndOwnProtectedRuntimeResources()` now instantiates this resource pair and registers it in the session resource group. The service-owned Xray/TUN/tun2socks startup transaction is implemented at source level; the Activity-owned consent/binding/connect UI and device acceptance remain outstanding.
- `NativeRuntimeChildProcess` now forcibly stops and reaps a child if any post-launch startup step fails, including pipe-drainer setup or interruption during the startup grace period. `NativeRuntimeConfigFile` rejects a session target that resolves through a symlink, preventing accidental overwrite of another in-directory file.

## Remaining integration and test gates

1. Obtain exact AAR source/provenance and prove the pinned artifact contains the expected protect patch.
2. Wire `NativeProtectedRuntimeResources` into the Native service lifecycle after consent and at the correct TUN ownership boundary. Do not start Xray before the H handshake succeeds.
3. Complete VPN consent, TUN establishment, SCM_RIGHTS TUN handoff, Xray/tun2socks startup and readiness.
4. Add Android instrumentation tests for LocalSocket/SCM_RIGHTS, wrong UID, timeout, broker close and descriptor leaks. Missing/multiple H descriptors, protect-false, missing-resolver DNS fail-closed and close-unblocks-partial-frame cases are now covered by added tests.
5. Test DNS with real Android Private DNS, Wi-Fi/mobile transitions, A/AAAA, unsupported types, malformed requests and network loss.
6. Do not report Connected until actual routed packet checks pass. Keep Flutter as the shipping VPN owner until Native end-to-end acceptance.

## Security cautions

- Never log raw DNS payloads, Xray config, server credentials, FD values or child output.
- Never ACK a socket before successful `protect(fd)`.
- Never resolve DNS through process-global APIs while VPN routing is active if it can re-enter the tunnel.
- Never leave TUN active without the owned runtime/forwarder servicing it.
- Never create a second Android VPN service in the currently shipping Flutter runtime.
