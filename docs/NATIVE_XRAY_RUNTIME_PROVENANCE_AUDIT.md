# Native Xray Runtime Provenance Audit

> **Historical artifact record (2026-12-25):** This audit covers the former Flutter-branded Xray/tun2socks AAR. That AAR and its child-process integration have been retired from the current app. This document is retained only as historical provenance research; it is not a current dependency or the provenance record for official XTLS/libXray v26.12.22. See [DEPENDENCIES.md](DEPENDENCIES.md) for current runtime references.

**Audited:** 2026-12-25  
**Consumer coordinate:** `dev.tfox.fluttervless:xray-android:26.11.9-protect1`  
**Consumer pin:** `native-android/app/build.gradle.kts`

## Findings

The Maven coordinate is published from the `XIIIFOX/flutter_vless` project and has a Flutter-branded group/artifact name. That branding describes the producer ecosystem; it does **not**, by itself, mean the AAR requires a Flutter engine or Dart runtime.

The producer's version-specific release record identifies:

- Upstream Xray Core: `v26.11.9`
- Upstream Xray Core commit: `676eaf66f8f05d4d558ee7a74b4736623d3feeb9`
- Producer repository commit: `a56429a73d0229ffd5ac5223bfabdcd6a7c19724`
- Signed AAR SHA-256: `bd3aaa2015e4afe4b7e8b4ac0f03cd71a0d6cce2091ef95fee35fac7a5ec6a1d`
- Published ABIs: `armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`
- Packaged native components: `libxray.so`, `libtun2socks.so`, `geoip.dat`, `geosite.dat`

The producer's Android setup documentation describes building native Go binaries and packaging them in the Maven AAR. The consumer Nexo app launches the two packaged executables directly through Android `ProcessBuilder`; it does not instantiate a Flutter engine, call a Flutter plugin API, or depend on a Dart runtime in its active connection path.

## Important compatibility detail

The producer's Xray protection overlay uses the environment key:

```text
FLUTTER_VLESS_PROTECT_SOCKET
```

The name is historical/producer-branded. The value is a private Unix-domain socket path used by the native Xray protection hook to pass transport file descriptors to Nexo's Android `VpnService.protect()` broker and receive an acknowledgement. Renaming or removing this key without rebuilding the runtime would break the protection handshake. Nexo must keep it until a replacement runtime with a separately versioned, tested contract is available.

The protection hook is security-critical: the producer documents that transport sockets are transferred using `SCM_RIGHTS`, protection is acknowledged, and the Core fails startup if the broker is unavailable. At the time of this audit, Nexo's service correspondingly waited for a positive handshake before establishing the TUN.

## What this audit does and does not establish

Established from the producer's versioned source/release documentation:

- The AAR is intended to carry native Android executables and geodata.
- The runtime is built from a pinned Xray Core revision and published as a signed Maven artifact.
- The protection environment key is part of the native runtime contract.
- The producer documents four ABI builds and 16 KiB ELF alignment checks.

Still required before treating the dependency as fully supply-chain-approved:

1. Independently download the exact AAR from Maven Central and compare its SHA-256 to the producer's signed release record and Nexo's Gradle verification metadata.
2. Inspect every AAR entry and ELF header on all four ABIs, including 16 KiB load-segment alignment.
3. Preserve and verify the MIT license and all applicable notices for Xray Core, HEV/tun2socks, geodata and producer overlays.
4. Review the exact source-bound build manifest and generated binary provenance, not only the producer's README.
5. Run the current Nexo protected-socket, config validation, FD handoff and real-device traffic tests against the exact pinned bytes.
6. Decide whether to keep consuming this AAR or create a Nexo-owned reproducible native build. Do not make the replacement solely to remove the Flutter-branded Maven coordinate or environment variable.

## Source references

- Producer Android build guide: https://github.com/XIIIFOX/flutter_vless/blob/ace2452c3ede2b1d707714eb1d8bbb1686eedb1b/packages/flutter_vless_android/android/XRAY_SETUP.md
- Version-specific release record: https://github.com/XIIIFOX/flutter_vless/blob/ace2452c3ede2b1d707714eb1d8bbb1686eedb1b/doc/release/xray-android-v26.11.9-protect1.md
- Native protection overlay: https://github.com/XIIIFOX/flutter_vless/blob/ace2452c3ede2b1d707714eb1d8bbb1686eedb1b/packages/flutter_vless_android/android/xray-protect/protect.go
- Maven Central coordinate: https://central.sonatype.com/artifact/dev.tfox.fluttervless/xray-android/26.11.9-protect1

## Decision

**Historical decision at the time of this audit:** do not replace the AAR solely to remove its producer-branded coordinate. Subsequent architecture work migrated Nexo to official in-process libXray and an independently pinned GeoData source. The legacy AAR and its process-based consumers have now been removed from the current application; the historical provenance and licensing findings remain useful for audit traceability.


## Latest upstream Xray status (2026-12-26)

The upstream Xray Core release is now **v26.12.22** (published 2026-12-22), and the upstream **XTLS/libXray v26.12.22** Android release is available. The current Nexo Maven dependency remains `26.11.9-protect1`; it is **not** the latest Core.

The upstream libXray Android binding was not a drop-in replacement for the then-current executable-based integration. Its documented Android API uses managed `runXray`/`stopXray` calls, Android dialer-controller callbacks (`RegisterDialerController` / `SetDNS`), and a TUN FD supplied through the Xray config environment (`xray.tun.fd`). At that time, Nexo instead launched `libxray.so` as a CLI child, started a separate `libtun2socks.so`, and expected the producer-specific `FLUTTER_VLESS_PROTECT_SOCKET` SCM_RIGHTS handshake.

Therefore, changing only the Maven version or the `EXPECTED_XRAY_VERSION` constant would be unsafe and would not upgrade the actual runtime. A proper v26.12.22 upgrade must either:
1. migrate the Kotlin engine to the upstream libXray Android binding and its managed TUN/dialer-controller lifecycle; or
2. produce a new source-pinned Android runtime build with the existing protection overlay ported, audited and tested against Core v26.12.22.

Until one of those paths is complete, keep the exact currently verified dependency pin rather than silently substituting an incompatible binary. The immediate protected-socket environment allowlist defect is tracked separately in the Native startup fix PR. The app must not report the runtime as upgraded to v26.12.22 yet.

Sources:
- Xray Core v26.12.22: https://github.com/XTLS/Xray-core/releases/tag/v26.12.22
- libXray v26.12.22: https://github.com/XTLS/libXray/releases/tag/v26.12.22
- libXray Android wrapper API: https://github.com/XTLS/libXray/blob/v26.12.22/android_wrapper.go
- libXray Android TUN FD and managed lifecycle documentation: https://github.com/XTLS/libXray/blob/v26.12.22/README.md


## Current disposition (2026-12-31)

The legacy AAR is no longer a dependency of the current app. Its Xray/tun2socks executables, broker protocol integration and CLI validator were retired after source-level call-site review. The official libXray `v26.12.22` AAR is the only active Xray runtime; GeoIP/GeoSite data comes from the separately pinned Loyalsoldier release. This disposition is source-reviewed only; no new build, APK inspection or device test was performed in the retirement change.
