# Legacy Xray Runtime Retirement Record — 2026-12-31

**Reviewed base:** `main` at `4c9700dc0a08ef244d859b280b91bb4ac7fce2a6` (PR #401 merged).  
**Change branch:** `refactor/retire-legacy-xray-process-runtime`  
**Review type:** repository tree, production call-site search, Gradle and APK-verifier source review.  
**Validation:** no Gradle dependency resolution, build, unit/instrumentation test, CI, emulator, APK inspection or physical-device execution was performed.

## Decision

The old child-process Xray/tun2socks implementation is retired from the application source and dependency graph in this change. It is not the active VPN runtime.

The active connection path is:
1. `NativeXrayVpnEngineAdapter.start(prepared)`
2. `NativeXrayVpnService.startRuntimeSession(...)`
3. `NativeXrayVpnService.startLibXrayRuntimeTransport(...)`
4. Android-owned `NativeTunInterfaceResource` passed directly to official libXray through `NativeLibXrayRuntimeResource`
5. Authenticated packet-path probe before the session reports Connected.

The adapter and service call-site search found no production caller for the deprecated `startRuntimeTransport(..., NativeXrayRuntimeLauncher, NativeTun2SocksRuntimeLauncher)` entry point. Its only source match was the deprecated implementation itself; the live adapter uses `startRuntimeSession`.

## Retired application components

- Legacy Maven AAR `dev.tfox.fluttervless:xray-android:26.11.9-protect1`.
- Child-process supervisor, process resource wrapper and environment builder.
- Legacy executable `-test` config validator and runtime probe.
- Legacy Xray and tun2socks launchers and private config-file wrappers.
- SCM_RIGHTS tun2socks FD handoff.
- Legacy protected-socket broker/client/protocol and their service-owned resource wrapper.
- Deprecated service startup/config/handoff entry points and state fields.
- Temporary loopback SOCKS credentials/port allocation and tun2socks YAML generation; the assembler now emits the native TUN inbound directly.
- Unit/instrumentation tests that exclusively exercised those retired process/broker contracts.

The APK verification script now requires only official `libgojni.so` for each supported ABI, checks both GeoData assets, and rejects packaged `libxray.so` / `libtun2socks.so` child-process binaries. The Gradle runtime verification task checks the official libXray AAR and exact pinned GeoData bootstrap hashes, and rejects the retired Maven AAR in debug/release runtime classpaths.

## Preserved active components

These are not legacy process-runtime code and remain in place:
- `NativeLibXrayApi` and the pinned official libXray `v26.12.31` AAR.
- `NativeLibXrayRuntimeResource`, `NativeLibXraySocketProtectionResource` and direct `VpnService.protect()` callback integration.
- `NativeTunInterfaceResource` and the Android-owned TUN FD lifecycle.
- `NativeLibXrayDnsProxy`, `AndroidPhysicalNetworkDnsResolver` and `NativeDnsWire`.
- `NativeAuthenticatedPacketPathProbe`, session resource ownership, connection coordinator and recovery gates.
- `NativeXrayAssetInstaller`, pinned Loyalsoldier GeoData and transactional manual updater. Its process-only environment setup was removed; the active session config supplies the app-private GeoData directory.
- `NativeXrayConfigAssembler` now emits the native TUN inbound directly, so there is no transient SOCKS inbound, generated username/password, loopback port allocation or tun2socks YAML in session config.
- The existing ABI/JNI integration checks and active libXray tests.

## Why the AAR could be removed

The AAR's Xray/tun2socks executables were used only by the retired process path. Its GeoIP/GeoSite assets are no longer needed: the build generates Android assets from the independently pinned Loyalsoldier release `202610162206`, verifies both SHA-256 values, and installs them through `NativeXrayAssetInstaller`. The official libXray AAR supplies the active gomobile JNI binding and `libgojni.so`.

## Remaining gates

- This is static evidence only. The changed Kotlin, Gradle and APK verifier sources have not been compiled or executed.
- The APK verifier source was updated but no APK was inspected.
- Do not mark the runtime as device-verified; no physical-device acceptance was performed.
- The existing GeoData licensing review remains open.
- Full resolved dependency graph verification/SBOM and Room schema/migration evidence remain separate work.
- The pinned official libXray runtime and all active socket-protection, DNS, TUN and packet-path behavior remain unchanged.

## Historical references

`NATIVE_XRAY_RUNTIME_PROVENANCE_AUDIT.md`, `NATIVE_XRAY_RUNTIME_PROCESS_CONTRACT.md` and `NATIVE_PROTECTED_SOCKET_BROKER_PROTOCOL.md` are retained as historical research records. Their process startup and broker descriptions do not describe the current shipped application.
