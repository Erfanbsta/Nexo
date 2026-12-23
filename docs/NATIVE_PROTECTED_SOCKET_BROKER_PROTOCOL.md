# Native Protected Socket Broker — Source-Matched Protocol Notes

**Reviewed upstream revision:** `XIIIFOX/flutter_vless` commit `ace2452c3ede2b1d707714eb1d8bbb1686eedb1b`  
**Runtime artifact:** `dev.tfox.fluttervless:xray-android:26.11.9-protect1`  
**Nexo status:** protocol audit and bounded broker implementation are in progress; DNS remains fail-closed and no live tunnel is implemented.

## Files reviewed

- `packages/flutter_vless_android/android/src/main/kotlin/com/github/tfox/flutter_vless/xray/service/XraySocketProtector.kt`
- `packages/flutter_vless_android/android/src/main/kotlin/com/github/tfox/flutter_vless/xray/service/XrayVPNService.kt`
- `packages/flutter_vless_android/android/XRAY_SETUP.md`

These upstream files are a protocol reference only. Nexo must implement and test its own Native Kotlin ownership/lifecycle and must not import the Flutter plugin's service or create a competing VPN owner.

## Observed tun2socks startup contract

Upstream launches the packaged tun2socks executable with:

```text
libtun2socks.so -sock-path <private-filesystem-socket> -config <private-yaml>
```

It creates a unique socket/config filename in app-private no-backup storage, writes restrictive config permissions before credentials, launches and owns the child, and monitors process exit. The socket endpoint is a filesystem Unix socket (not an abstract namespace socket).

The native worker connects to that socket, sends the TUN descriptor using Android LocalSocket ancillary FD passing / Linux SCM_RIGHTS, writes the protocol command byte (upstream uses decimal 32 for TUN handoff), clears the pending descriptors, and closes its output side. A numeric FD from one process must never be sent as ordinary text; the receiving process needs the actual transferred descriptor.

## Observed protector behavior

The reviewed upstream broker:

- accepts a local Unix socket and uses a bounded request executor;
- verifies peer UID equals the Android app UID before handling requests;
- receives actual ancillary descriptors and duplicates them into owned ParcelFileDescriptors;
- invokes `VpnService.protect(fd)` on the received socket FD and writes a positive acknowledgement only on success;
- supports request bytes `H` and `P` with exactly one descriptor for protected socket operations, and `D` for DNS payloads without descriptors;
- does not positively acknowledge malformed, unauthorized, timed-out or failed protection requests;
- closes received descriptors and client sockets, and shuts down sockets before closing them so blocked accept/read operations wake;
- isolates physical-network DNS work from protection request workers, validates query names and re-checks policy before returning an answer;
- selects a physical, non-VPN Internet Network and uses that Network's DNS API, preserving Private DNS rather than falling back to a public/cleartext resolver.

The upstream Kotlin handler's request framing is now source-confirmed: one command byte is read first; `H`/`P` requests require exactly one SCM_RIGHTS descriptor and return a single `1`/`0` byte after protection; `D` requires zero descriptors, then an unsigned 16-bit big-endian payload length (12..4096) and exactly that many DNS query bytes. DNS returns an unsigned 16-bit big-endian answer length followed by answer bytes on the same socket; failed/rejected DNS intentionally gets no answer. `H` counts as verified only after successful protection; the service's tun2socks startup uses its separate `S` verification flow in the upstream numeric-preview path, which is not a production shortcut to copy.\n\nThe pinned overlay `xray-protect/apply.py` and `protect.go` were also inspected at the same upstream revision. The standard runtime registers dialer and listener socket controllers, skips Unix sockets, sends `P` with the live socket FD for each transport, and waits for one byte `1` acknowledgement (2-second exchange deadline). Before TUN establishment it performs a `H` handshake with a temporary UDP socket FD and requires `1`. Its resolver is delegated through a Unix stream using `D` and DNS-over-TCP framing, with a 12-second deadline. The overlay also propagates controller errors rather than logging and continuing, and adjusts specific direct dialers so they use the protection controller.\n\nNexo's pure Kotlin DNS wire validator now checks standard query flags, exactly one IN question, bounded uncompressed labels and complete QTYPE/QCLASS. Response validation checks QR/opcode, transaction ID, echoed question and rejects truncated answers. JVM tests cover malformed queries and mismatched/truncated responses. These checks are defensive protocol validation only; they do not implement the physical-Network resolver, DNS policy or answer delivery. `NativeProtectedSocketProtocol.encodeDnsResponse(query, response)` validates an answer against its query and emits the exact unsigned 16-bit big-endian length plus answer bytes. `readDnsResponse(query, input)` now bounds the incoming frame before allocation, reads it fully and applies the same correlation validation. JVM tests cover successful framing/parsing, mismatched IDs, oversized frames and truncated payloads. This helper is not called by the broker yet, so D remains fail-closed.\n\nThis confirms the source-level expected protocol for the pinned overlay; Nexo still needs artifact provenance/hash verification and a test proving the exact AAR contains this patch. It must not enable the runtime before those checks.

## Nexo implementation gates

1. Obtain the exact AAR source/provenance and inspect the patch that emits each broker request.
2. Document command bytes, descriptor count, message framing, response byte, timeout and reconnect behavior for every request type.
3. Implement a single service-owned broker with UID check, descriptor duplication/close discipline, bounded workers and shutdown behavior. Nexo includes `NativeProtectedSocketBroker.kt`: an Android LocalServerSocket listener, peer UID gate, exact one-FD H/P validation, duplicated descriptor ownership, `VpnService.protect(fd)` positive ACK, bounded request workers/timeouts, close/shutdown cleanup and a verified H handshake latch. D is now gated by an explicit nullable `NativePhysicalNetworkDnsResolver` interface: absent resolver or invalid descriptor count returns no answer; if supplied, the broker parses and validates the query, calls the resolver, independently validates response correlation, then writes the exact length-prefixed response. The interface contract requires a selected physical Android Network, Private DNS preservation, query policy and finite deadline; no concrete resolver is wired or supplied yet. Do not use global `InetAddress`/default resolver APIs. Broker remains unwired to the service/runtime and production D stays fail-closed.
4. Unit/instrumentation-test valid, malformed, wrong-UID, missing/multiple FD, protect-false, timeout, broker-close, DNS denial and descriptor leak cases.
5. Start tun2socks only after broker admission is ready; establish TUN only as part of a lifecycle that can atomically stop both workers and close the FD on failure.
6. Do not report Connected until actual authenticated local path and routed packet checks pass.
7. Keep the shipping Flutter service as connection owner until Native end-to-end acceptance.

## Security cautions

- Never log raw DNS payloads, Xray config, server credentials, FD values or child output.
- Never ACK a socket before successful `protect(fd)`.
- Never resolve DNS through process-global APIs while VPN routing is active if it can re-enter the tunnel.
- Never leave the TUN active without the owned runtime/forwarder that services it.
- Never create a second Android VPN service in the currently shipping Flutter runtime.
