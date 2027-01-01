# Official libXray Android runtime provenance

**Status:** upstream source and AAR inspection completed; Nexo packaged-runtime and device acceptance remain pending.  
**Reviewed:** 2027-01-01

## Pinned artifact and source identity

| Item | Recorded value |
|---|---|
| Upstream project | https://github.com/XTLS/libXray |
| Release tag | `v26.12.31` |
| Tag target commit | `3f1c73736080fa14e483725f863cb11ff28effac` |
| Release archive | `libxray-android.zip` |
| Embedded AAR SHA-256 | `7a598b78d872576d9ce41cf0e5ec8ed5a7f10084328bef83cd55abe5d8ffc0da` |
| Upstream Android build run | `52933619714` (success; Android build and release jobs) |
| Embedded Xray-core module | `github.com/xtls/xray-core` |
| Xray-core source commit | `b1ed35bdafa1625a8764fe8df95009fc66df0841` |
| Runtime API | `Invoke`, API version 3 |
| Expected runtime version | `26.12.31` |

The release archive is downloaded into the Gradle build directory. The build verifies the SHA-256 of the embedded `libXray.aar` before extraction, then validates its class and ABI contents. Pinning the inner AAR makes the integrity check independent of ZIP container metadata.

## AAR and ABI packaging checks

The Gradle preparation task currently verifies that the extracted AAR contains:

- `classes.jar` with `libXray/LibXray.class`, `libXray/DialerController.class` and `go/Seq.class`.
- `jni/<abi>/libgojni.so` for `armeabi-v7a`, `arm64-v8a`, `x86` and `x86_64`.

The Android APK ABI split configuration includes the same four ABIs and also builds a universal APK. A direct `readelf -l` inspection of the four extracted `libgojni.so` files in the v26.12.31 AAR found every `PT_LOAD` segment aligned to `0x4000` (16 KiB). This is static evidence for the upstream AAR only; it does not verify final APK packaging, the app's other native libraries or runtime loading. The exact packaged gomobile surface and JNI load are covered by `NativeLibXrayRuntimeAbiTest`, including an assertion that the generated binding reports Invoke API version 3. The test is authored but has **not** been executed.

The Gradle task `:app:auditNativeXrayElfAlignment` now parses ELF program headers and checks every JNI `.so` in the official libXray AAR and legacy Xray AAR resolved by both debug and release classpaths. It writes `app/build/reports/native-xray-elf-alignment.txt` and fails on any PT_LOAD segment alignment below 16 KiB. This audit task has been added but deliberately has not been run. Per-ABI install/launch on physical devices and real TUN traffic remain unestablished. Archive-entry presence is not equivalent to an ABI runtime smoke test.

## Verified upstream Android API contract

Reviewed against the pinned `android_wrapper.go`, `invoke.go`, `xray/xray.go`, `go.mod`, and `README.md` at libXray `v26.12.31`:

- The structured entry point is `LibXray.invoke(String): String`; requests use `apiVersion: 3`.
- The complete UTF-8 request and response JSON envelopes are each limited to 16 MiB. The Kotlin adapter now enforces the same limit before JNI invocation and before JSON parsing, and rejects a successful envelope without an object-valued `data`.
- `runXray` loads the JSON and starts the managed Core synchronously. `stopXray` closes the managed instance. `getXrayState` reports the managed instance state.
- `testXray` and `pingBatch` use the managed lifecycle lock and reject an active managed `runXray` instance. The UI latency workflow must therefore remain disconnected while using `pingBatch`.
- Android TUN FD is supplied in the Xray config root `env` as `xray.tun.fd`; a top-level Invoke envelope `env` is ignored.
- The pinned Xray Android TUN implementation sets the supplied descriptor non-blocking, duplicates it with `F_DUPFD_CLOEXEC`, and closes only the duplicate. Nexo retains ownership of the original `ParcelFileDescriptor`.
- `RegisterDialerController` and `RegisterListenerController` receive the `DialerController.ProtectFd(int)` callback. `SetDNS(controller, numericEndpoint)` must be called before `runXray`; `ResetDNS` must be called after stopping the Core.
- The Android wrapper's DNS resolver and socket-controller registrations are process-wide. Nexo's resource group registers protection/DNS before runtime startup, stops Xray before resetting DNS and detaching the service owner, and fails socket protection closed if no service owns the callback.
- Upstream explicitly warns that only one independently built Go runtime may be loaded into a process. Nexo's active official libXray AAR is loaded in the app process. The retained legacy Xray/tun2socks executables are launched only as child processes; do not load their Go JNI/native runtime into the app process alongside libXray.

Nexo now requires an exact `xrayVersion() == 26.12.31` match at both the service startup boundary and the session runtime resource. Prefix-only matches are not accepted. The packaged API test also asserts `LibXrayAPIVersion == 3`.

## Licensing and redistribution notes

- libXray source: **MIT**, copyright XTLS; upstream license: https://github.com/XTLS/libXray/blob/v26.12.31/LICENSE
- Embedded Xray-core: **MPL-2.0**; pinned source license: https://github.com/XTLS/Xray-core/blob/b1ed35bdafa1625a8764fe8df95009fc66df0841/LICENSE
- Xray-core source is publicly available at the exact pinned commit above. MPL executable redistribution/source-availability and notice obligations must be satisfied for each release.
- The complete transitive Go module license inventory, bundled GeoIP/Geosite data terms, and full SBOM are **not** certified by this focused review. Complete those checks before production redistribution.

## Validation evidence and remaining exit gates

Completed at source/binary inspection level:
- Official upstream Android build run verified successful; the extracted AAR SHA-256, required gomobile classes and all four ABI entries were inspected.
- The Gradle release bootstrap now validates the embedded AAR SHA-256 and AAR class/ABI entries before it is added to the app.
- Pinned libXray API and Xray-core TUN FD behavior reviewed from tagged upstream source.
- Kotlin Invoke request/response size bounds added.
- Exact runtime version comparison added.
- Instrumentation smoke tests added for the packaged gomobile API, JNI bridge loading and exact Xray version.

Still required:
1. Execute JVM tests and the ABI instrumentation test on supported Android ABIs.
2. Run the Gradle ELF audit and inspect the final APK's native libraries; the four libXray AAR binaries already show 16 KiB PT_LOAD alignment, but APK packaging and other native libraries remain unverified.
3. Run real-device connect/disconnect, TUN traffic, DNS and socket-protection tests against the exact archive.
4. Complete transitive license/SBOM and vulnerability review. Current direct dependencies and the two Xray artifacts are inventoried in `docs/DEPENDENCIES.md`; Gradle's broad trusted-artifact exception means the complete resolved graph is not yet hash-verified.
5. Decide separately when the legacy child-process dependency and its geodata/config-validation consumers can be removed. Do not delete that path piecemeal.

No Nexo build, unit test, instrumentation test or device test was run as part of this Phase 1 update.
