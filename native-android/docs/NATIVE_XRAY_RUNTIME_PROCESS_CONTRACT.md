# Native Xray Runtime — Pinned Android Process and Socket Contract

**Status:** source-level integration specification; not a production VPN implementation.  
**Reviewed runtime:** `dev.tfox.fluttervless:xray-android:26.11.9-protect1`  
**Runtime producer revision:** `XIIIFOX/flutter_vless@a56429a73d0229ffd5ac5223bfabdcd6a7c19724`  
**Review date:** 2026-12-23

## Why this document exists

The Native Android module already packages and probes the Xray executable, but a version probe and `-test -config` invocation do not establish a working VPN. The actual Android integration uses a coordinated process, socket-protection broker, TUN owner, and a separate tun2socks forwarder. This document records the source-level contract before any of those components are ported into Nexo.

## Pinned artifact evidence

- Gradle coordinate in `native-android/app/build.gradle.kts`: `dev.tfox.fluttervless:xray-android:26.11.9-protect1`.
- Gradle dependency verification pins the AAR SHA-256 to `bd3aaa2015e4afe4b7e8b4ac0f03cd71a0d6cce2091ef95fee35fac7a5ec6a1d`; the POM is pinned separately.
- Runtime executables expected by the Android integration: `libxray.so` and `libtun2socks.so` in `ApplicationInfo.nativeLibraryDir`.
- The Native Android app explicitly enables `jniLibs.useLegacyPackaging = true`, because these `.so` files are launched as child executables with `ProcessBuilder`; loading them only from an unextracted APK entry is insufficient. Confirm the installed paths and executable permissions on the final APK/device acceptance matrix.
- The upstream Android Gradle source declares ABI filters `armeabi-v7a`, `arm64-v8a`, `x86`, and `x86_64`. This is producer build configuration, not proof that every ABI is present and loadable in the published AAR; inspect the resolved artifact before release.
- The producer source revision records Xray Core commit `676eaf66f8f05d4d558ee7a74b4736623d3feeb9` in its runtime build metadata.
- The producer AAR module explicitly packages `libxray.so` and `libtun2socks.so` for all four ABI directories, plus `geoip.dat` and `geosite.dat`; its `verifyRuntimeInputs` task requires those eight native-library files and two assets before packaging. This is source-level packaging evidence; still inspect the resolved AAR and final APK contents in CI.
- The producer's `build_tun2socks.sh` builds tun2socks from the upstream `xjasonlyu/tun2socks` repository. Its exact source commit and per-ABI binary hashes must be recorded independently in the runtime provenance/SBOM; do not treat the Xray Core commit as tun2socks provenance.
- License, SBOM, transitive native libraries, reproducibility and vulnerability review remain explicit release gates. Do not infer them from the Maven coordinate or checksum alone.

## Process and socket-protection protocol observed in the producer source

The Xray process is started directly from the packaged executable. Its session-scoped environment includes `FLUTTER_VLESS_PROTECT_SOCKET`, which points to a local Unix-domain socket broker hosted by the VPN service.

The `FLUTTER_VLESS_PROTECT_SOCKET` key is part of this pinned binary's compiled process ABI. A Native Kotlin host must preserve that exact key unless it deliberately rebuilds and re-verifies the runtime with a renamed contract; using it does not introduce a Flutter method channel or make Flutter the Xray host.

The producer also binds both `xray.location.asset` and `XRAY_LOCATION_ASSET` to a private geodata directory. When no caller-managed directory is selected, it seeds missing `geoip.dat` and `geosite.dat` from packaged Android assets using staged, synced files and create-only symlink publication so an existing or concurrently updated data file is not overwritten. Nexo now has a NativeXrayAssetInstaller that follows this create-only staging model, preserves existing files, bounds each asset to 128 MiB, and supplies both environment keys to the bounded config-test process. This is config-validation preparation only; it does not establish a VPN session, and the live Xray process owner must use the same installer/environment contract. The config compatibility gate rejects the pinned runtime's Xdrive managed transport and scheduled geodata updater because Nexo does not yet own those service lifetimes; ordinary GeoIP/GeoSite rules are eligible for config testing because their static assets are prepared. `NativeXrayConfigAssembler` now adds the loopback-only password-authenticated SOCKS inbound and matching tun2socks YAML for config tests and future session ownership; it does not launch Xray or tun2socks, and the chosen local port must be retried if the eventual bind races. `NativeTun2SocksController` now implements the forwarder process arguments, private YAML staging, bounded Unix-domain SCM_RIGHTS TUN-FD transfer retries, process-exit monitoring, and stop/cleanup for a TUN descriptor supplied by the existing service owner.

The producer's Go integration registers Xray dialer and listener controllers. For non-Unix sockets it sends the actual socket descriptor to the broker with Unix `SCM_RIGHTS`; passing an integer FD number in an environment variable is not equivalent and is incorrect across processes.

The observed protocol commands are:

| Command | Purpose |
|---|---|
| `H` | Startup handshake: transfer a real datagram socket and prove the broker can protect it before TUN installation. |
| `P` | Protect a real outbound socket; broker must call Android `VpnService.protect(fd)` and acknowledge success. |
| `D` | Resolver handoff: forward a bounded DNS wire query to the selected physical network and return the response over the broker stream. |

The broker must authenticate the peer UID, validate command/descriptor count, bound reads and deadlines, close received descriptors on every path, and reject requests after shutdown. A failed protection acknowledgement must fail closed; it must never silently allow the socket to route back into the VPN. Physical DNS policy must be explicit: the Nexo broker denies DNS by default, allows config-mode DNS only when the owner explicitly sets a null policy, and can restrict proxy-mode DNS to pinned endpoint names.

Nexo now has a standalone NativeXraySocketProtector implementing this broker contract: it is constructed with an already-owned VpnService, uses an abstract LocalServerSocket, checks peer UID, bounds client concurrency and reads, handles H/P descriptor protection and D physical-network DNS, and has bounded shutdown observation. It does not instantiate VpnService, create a TUN, or launch Xray. It also exposes physical-Network-only proxy endpoint bootstrap (bounded to 16 addresses) so endpoint resolution can occur before TUN routing. It is not yet wired into a production service/session owner; the future owner must resolve/pin endpoint addresses, set the explicit DNS policy, start it before Xray, call configureXrayEnvironment, awaitVerified, and close it on every partial-start/stop/revoke path.

The environment variable must be absent from standalone probes and config validators. It is set only for the owned VPN engine process while the matching broker is alive.

## TUN data path observed in the producer service

The producer service creates a TUN with Android `VpnService.Builder.establish()`. It then starts a distinct `libtun2socks.so` worker and transfers the TUN descriptor to that worker over a Unix filesystem socket using descriptor passing. The forwarder connects the captured packets to the local SOCKS inbound exposed by Xray. The producer AAR build module declares both `libxray.so` and `libtun2socks.so` as required packaged files for each supported ABI, so both are shipped in the same runtime artifact; they remain separate processes with separate source/provenance concerns.

Nexo now has an automated APK verifier for all four ABI directories, both native libraries, ELF type/version/machine and 16 KiB PT_LOAD alignment, plus GeoIP/GeoSite assets. CI must run it against the assembled APK, and the final acceptance artifact still needs independent inspection. Record tun2socks' exact source commit, build recipe, per-ABI hashes, licensing, invocation arguments and FD protocol independently; do not attribute the forwarder binary to the Xray Core commit.

The service's production start ordering is materially important:

1. Validate profile and construct the final Xray runtime configuration.
2. Create the socket-protection broker and launch Xray with the broker endpoint.
3. Wait for a positive protection handshake.
4. Establish or safely replace the TUN interface.
5. Start the tun2socks worker and transfer the TUN descriptor.
6. Probe actual readiness/traffic before publishing Connected.
7. On stop/failure, stop workers, close descriptors and broker, remove temporary files, and update foreground-service state without leaving an unowned TUN.

This sequence is a source-level observation, not permission to copy the upstream service wholesale. Nexo must port only the required Android-native integration, remove Flutter/method-channel coupling, review every helper it depends on, and add Nexo-owned tests.

## Nexo implementation rules

- Keep Flutter as the sole active production VPN/TUN owner until Native passes end-to-end acceptance and the user approves a reversible cutover.
- Do not register or start a second production service during the implementation phase.
- Do not report Connected when only the Xray process or config validator succeeds.
- Do not pass a TUN FD by its numeric descriptor value; use the documented descriptor-transfer mechanism and prove ownership/closure.
- Treat Xray and tun2socks as separate native processes shipped by the pinned AAR; retain separate source provenance and per-ABI integrity evidence for each.
- Keep profile JSON, credentials, server names, UUIDs, broker paths and process output out of logs and user-visible exception text.
- Make stop idempotent and bounded. On cancellation, timeout, service revoke, process death or partial startup, close every resource owned by that session.
- Any missing runtime capability, unsupported profile option, ABI mismatch or failed socket-protection handshake must fail closed.

## Source references

These references identify the producer revision reviewed above:

- Producer commit: https://github.com/XIIIFOX/flutter_vless/commit/a56429a73d0229ffd5ac5223bfabdcd6a7c19724
- Go socket-protection integration: https://github.com/XIIIFOX/flutter_vless/blob/a56429a73d0229ffd5ac5223bfabdcd6a7c19724/packages/flutter_vless_android/android/xray-protect/protect.go
- Android socket broker: https://github.com/XIIIFOX/flutter_vless/blob/a56429a73d0229ffd5ac5223bfabdcd6a7c19724/packages/flutter_vless_android/android/src/main/kotlin/com/github/tfox/flutter_vless/xray/service/XraySocketProtector.kt
- Android VPN service: https://github.com/XIIIFOX/flutter_vless/blob/a56429a73d0229ffd5ac5223bfabdcd6a7c19724/packages/flutter_vless_android/android/src/main/kotlin/com/github/tfox/flutter_vless/xray/service/XrayVPNService.kt
- Android Xray process owner: https://github.com/XIIIFOX/flutter_vless/blob/a56429a73d0229ffd5ac5223bfabdcd6a7c19724/packages/flutter_vless_android/android/src/main/kotlin/com/github/tfox/flutter_vless/xray/core/XrayCoreManager.kt

**Acceptance still outstanding:** run CI and inspect the resolved AAR/final APK and forwarding binary; integrate the broker helper into the single Nexo-owned session lifecycle; implement Xray process ownership and the tun2socks/TUN descriptor handoff; test FD lifecycle, protection failures, cancellation and process death; prove real traffic, DNS, IPv4/IPv6, routes and split tunnel on devices; complete SBOM/CVE/license review.