# Legacy Xray Runtime Consumer Map — 2026-12-31

**Baseline:** current `main` tree at review time (recursive Git tree: `16b15a9458ae16fa9c915c91c80de60fa1d104d4`).
**Review type:** GitHub source/tree and repository text-reference analysis. No Gradle dependency resolution, compiler/dead-code analysis, build, test, CI, emulator or physical-device execution was performed.
**Goal:** identify remaining legacy Xray/tun2socks consumers and safe retirement boundaries. This is a static map, not a deletion authorization.

## Architecture status

The production connection path is the pinned official libXray in-process API with an Android-owned TUN descriptor. The legacy AAR `dev.tfox.fluttervless:xray-android:26.11.9-protect1` is still directly declared in `native-android/app/build.gradle.kts` and is required by the build's runtime-artifact verification task. It must not be removed until the validator/geodata contract and the packaging guard are migrated.

## Consumer matrix

| Consumer / surface | Legacy dependency or behavior | Evidence / current classification | Retirement requirement |
|---|---|---|---|
| Gradle direct dependency | Legacy producer AAR, including Xray/tun2socks executables and GeoIP/GeoSite assets | `native-android/app/build.gradle.kts`: direct `implementation`; verification task expects legacy AAR by exact filename and checks four ABI Xray/tun2socks libraries plus `assets/geoip.dat`, `assets/geosite.dat`. **Build/package consumer confirmed.** | Replace every required asset and executable consumer; revise verification and ELF audit tasks; prove release/debug packaging no longer requires it. |
| Legacy executable config validator | Calls packaged `libxray.so` in child-process `-test` mode and uses legacy asset installer/environment | `NativeXrayConfigValidator.kt`, `NativeXrayRuntimeLauncher.kt`, `NativeXrayAssetInstaller.kt`. The validator itself remains in source and launcher has a validator dependency. **Implementation consumer confirmed; exact active call sites must be rechecked before deletion.** | Make official in-process `testXray` authoritative for all user-facing validation paths; confirm no remaining CLI-only callers and define safe behavior for unavailable API. |
| Profile validation use case | User-facing validation now requires the in-process libXray API and asset installer; no nullable CLI fallback remains | Follow-up branch changes `NativeProfileConfigValidationUseCase.kt` and `NativeXraySessionConfigPreparer.kt` to non-null dependencies; tests no longer create shell-backed validator fixtures. **Migration merged in PR #382; tests were updated but not run.** | Keep the deprecated validator only for any separately proven legacy launcher use; replace the AAR geodata source before removing the asset dependency. |
| Asset provisioning | Installer copies GeoIP/GeoSite assets into private runtime/config-test directory and provides Xray asset env keys | `NativeXrayAssetInstaller.kt`; Gradle legacy AAR includes both asset files; config-validator and session-preparation tests exercise asset setup. **Geodata consumer confirmed; upstream libXray runtime may still need these assets.** | Establish a trusted, versioned source for exact geodata files independent of legacy AAR; checksum/provenance/license and size checks; verify active libXray config/routing behavior using the replacement source. |
| Deprecated process launchers | Xray child process and tun2socks process launch/stop, config file, socket/FD handoff and resource ownership | Source classes include `NativeRuntimeChildProcess.kt`, `NativeRuntimeProcessResource.kt`, `NativeXrayRuntimeLauncher.kt`, `NativeTun2SocksRuntimeLauncher.kt`, `NativeTun2SocksFdHandoff.kt`, `NativeRuntimeConfigFile.kt`, `NativeTunInterfaceResource.kt` and legacy service startup/cleanup entry points. **Legacy implementation surface confirmed; prior cleanup records say it is not the active direct-TUN path.** | Retire as one cohesive unit only after exhaustive production call graph confirms no reachable entry points, then remove associated tests/contracts/docs/assets and update packaging guards. Do not remove classes one by one. |
| Legacy protected-socket broker / SCM_RIGHTS | LocalSocket protocol and descriptor transfer used by process-based runtime | `NativeProtectedSocketBroker*`, `NativeProtectedSocketClient*`, `NativeTun2SocksFdHandoff.kt`; tests and `docs/NATIVE_PROTECTED_SOCKET_BROKER_PROTOCOL.md` document protocol contracts. **Legacy test/contract surface confirmed.** | Remove only with all process launchers/FD handoff; keep the active libXray Android socket-protection API and its independent tests. |
| Tests | Unit/instrumentation tests for child process, process resource, tun2socks launch, TUN FD handoff, broker/client framing and legacy config validation | `NativeRuntimeChildProcessTest.kt`, `NativeRuntimeProcessResourceTest.kt`, `NativeTun2SocksRuntimeLauncherTest.kt`, `NativeTun2SocksFdHandoffTest.kt`, `NativeProtectedSocketBrokerTest.kt`, `NativeProtectedSocketClientTest.kt`, `NativeTunInterfaceResourceTest.kt`, `NativeXrayConfigValidatorTest.kt`, `NativeProfileConfigValidationUseCaseTest.kt` and related contracts. **Named legacy test coverage confirmed from tree/search.** | Retain active-runtime regression coverage; delete or rewrite legacy-specific tests in the same retirement PR. Do not leave stale test fixtures that imply old runtime remains supported. |
| Documentation and provenance | Legacy AAR, process startup, broker protocol and asset provenance descriptions | `docs/DEPENDENCIES.md`, `docs/NATIVE_XRAY_RUNTIME_PROVENANCE_AUDIT.md`, `docs/NATIVE_PROTECTED_SOCKET_BROKER_PROTOCOL.md`, `native-android/docs/NATIVE_XRAY_RUNTIME_PROCESS_CONTRACT.md`, cleanup and architecture audits. **Docs consumer confirmed.** | Update current architecture/dependency docs after implementation; clearly label historical records and preserve license/provenance evidence. |

## Recommended migration order

1. **Call-site inventory:** scan all production Kotlin references to the legacy validator, launcher, child-process classes, asset installer, broker and service legacy methods. Distinguish reachable production calls from DI construction, deprecated entry points, tests and docs. Compiler-backed reachability/dead-code evidence is still pending.
2. **Validation authority:** finish migration to official libXray `testXray` API. The test suite already contains a proof that active libXray can accept a config without invoking the legacy CLI, but that one test is not proof that every production call path has migrated.
3. **Geodata ownership:** define exact source, version, SHA-256, license/notice and update policy for GeoIP/GeoSite data; replace AAR asset extraction and validate bounded/atomic install behavior.
4. **Build checks:** remove the legacy AAR from debug/release runtime graphs and rewrite `verifyNativeXrayRuntimeArtifact` / `auditNativeXrayElfAlignment` to inspect only actual packaged runtime assets and any remaining first-party native libraries.
5. **Cohesive removal:** in a dedicated code PR, remove old Xray/tun2socks process launch, process-resource classes, old config-file handling, broker/SCM_RIGHTS/FD-handoff code, deprecated service path and its tests/contracts only after the production reference map is empty.
6. **Validation gates:** authorized JVM/Gradle tests and APK inspection; then physical-device connect/traffic/DNS/IPv4+IPv6/revoke/stop/reconnect/sleep-wake/network-handover/no-leak acceptance. Static map alone does not certify removal or tunnel reliability.

## Non-goals / invariants

- Do not replace or change the active pinned libXray `v26.12.22` binding.
- Do not introduce another engine, alter profile converters/compatibility claims, Room schema, encrypted profile/subscription data, app ID, signing, UI or animations in this mapping task.
- Do not run CI/build/tests/device tests without explicit user authorization.
- Do not delete the legacy AAR, geodata, or process/broker classes based only on their deprecated labels or filename search.

## Review limitation

This map is based on repository tree, Gradle declarations, documented contracts and targeted code search. It is not a complete call graph, Gradle-resolved dependency report or proof of runtime reachability. Exact remaining call sites and generated packaging contents must be checked before a removal PR.


## Follow-up production call-site verification (2026-12-31)

Targeted source search and inspection was performed after the original map, against `main` and the merged ping-response hardening baseline. This is still static evidence; no compiler-backed reachability or execution was performed.

### Confirmed production wiring

- `NexoAppContainer` creates one process-wide `NativeLibXrayApi` instance and shares it with config preparation, manual profile validation, outbound latency/ping, and the active VPN engine adapter.
- In the PR #382 follow-up branch, `NativeXraySessionConfigPreparer` and `NativeProfileConfigValidationUseCase` require the official `NativeLibXrayApi` and `NativeXrayAssetInstaller`; neither contains a nullable CLI fallback.
- `NexoAppContainer` shares the process-wide libXray binding with both validation paths, pingBatch and the active VPN adapter; it no longer constructs or passes the legacy validator to those use cases.
- `NativeXrayConfigValidator` remains in source because the deprecated `NativeXrayRuntimeLauncher` still has a validator dependency. That launcher’s reachability and the AAR packaging/geodata dependencies remain separate blockers.

### Decision / next safe code change (now implemented on the follow-up branch)

PR #382 implements the focused validation-authority migration: production-owned use cases require non-null official API and asset installer dependencies, test fixtures no longer create shell-backed validator instances, and tests cover native rejection plus missing-geodata preflight. Do **not** delete the legacy validator or AAR yet. The deprecated process launcher still references the validator, while geodata replacement and packaging-guard migration remain separate workstreams.

### Verified source locations

- `native-android/app/src/main/java/com/nexo/nativeapp/NexoAppContainer.kt`
- `native-android/app/src/main/java/com/nexo/nativeapp/nativeengine/NativeXraySessionConfigPreparer.kt`
- `native-android/app/src/main/java/com/nexo/nativeapp/nativeengine/NativeProfileConfigValidationUseCase.kt`
- `native-android/app/src/main/java/com/nexo/nativeapp/nativeengine/NativeXrayConfigValidator.kt`


## Follow-up implementation candidate — authoritative validation boundary

The current follow-up branch makes both user-facing config-validation use cases require non-null `NativeLibXrayApi` and `NativeXrayAssetInstaller`. Their nullable CLI fallback branches and the legacy validator parameter have been removed, and the app container no longer constructs/passes `NativeXrayConfigValidator` to those use cases. Their tests now exercise the pinned in-process API and typed asset/native failures rather than shell-backed validator fixtures.

This does **not** retire `NativeXrayConfigValidator`, `NativeXrayRuntimeLauncher`, the legacy AAR, or geodata extraction. The validator remains referenced by the deprecated process launcher; the remaining launcher reachability and build/package dependencies still require a separate complete audit. This candidate has not been compiled or tested; no build/CI/device execution was run.


## Geodata source audit follow-up (2026-12-31)

PR #382 is merged. Both user-facing config-validation paths now require the in-process libXray API and installer; the old validator remains because the deprecated child-process launcher still references it. The current AAR geodata dependency is now the isolated next migration candidate.

The official XTLS/Xray-rules-dat source was reviewed and documented in [XRAY_GEODATA_SOURCE_AUDIT_2026-12-31.md](XRAY_GEODATA_SOURCE_AUDIT_2026-12-31.md). It is the Project X-documented source and publishes immutable dated releases with per-asset checksums. However, GeoIP Lite and Full have different `ir` semantics (Lite compatibility alias to `in-ir`; Full country geolocation). The existing AAR data has not yet been extracted and compared, so no file swap or AAR removal is authorized by this review.

Next safe step: inspect the exact AAR geodata bytes and category inventory against the pinned XTLS release, then select a compatibility-preserving dataset and migrate the Gradle asset verifier independently from the native executable checks. No build, test, CI or device validation was run.
