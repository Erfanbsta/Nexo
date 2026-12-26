# Official libXray Android runtime provenance

**Status:** source-level provenance and contract review completed; binary/device acceptance remains pending.  
**Reviewed:** 2026-12-27

## Pinned artifact and source identity

| Item | Recorded value |
|---|---|
| Upstream project | https://github.com/XTLS/libXray |
| Release tag | `v26.12.22` |
| Tag object | `fd973d968027101c6e38d9cb8d561790905319cd` |
| Tag target commit | `6088b4e52f1e65f3e708c4db1ab9998d23fe2d2e` |
| Release archive | `libxray-android.zip` |
| Archive SHA-256 | `7625550ef0fae72b5687caf4966bb85341fd0f040c70b51d1e3aadbaac300c00` |
| Embedded Xray-core module | `github.com/xtls/xray-core` |
| Xray-core pseudo-version | `v1.260327.1-0.20261222153708-cb0b20ee851d` |
| Xray-core source commit | `cb0b20ee851d7fd68a903756b0c6ae3cd6486349` |
| Runtime API | `Invoke`, API version 3 |
| Expected runtime version | `26.12.22` |

The release tag is **unsigned** according to GitHub's tag verification metadata. Nexo therefore does not treat the tag signature as an authenticity proof. The downloaded release archive is instead pinned by the SHA-256 recorded above in `native-android/app/build.gradle.kts`. The build downloads into the Gradle build directory, verifies the complete archive before extraction, then validates the AAR contents.

## AAR and ABI packaging checks

The Gradle preparation task currently verifies that the extracted AAR contains:

- `classes.jar` with `libXray/LibXray.class`, `libXray/DialerController.class` and `go/Seq.class`.
- `jni/<abi>/libgojni.so` for `armeabi-v7a`, `arm64-v8a`, `x86` and `x86_64`.

The Android APK ABI split configuration includes the same four ABIs and also builds a universal APK. The exact packaged gomobile surface and JNI load are covered by the new `NativeLibXrayRuntimeAbiTest` instrumentation test. The test is authored but has **not** been executed.

The Gradle task `:app:auditNativeXrayElfAlignment` now parses ELF program headers and checks every JNI `.so` in the official libXray AAR and legacy Xray AAR resolved by both debug and release classpaths. It writes `app/build/reports/native-xray-elf-alignment.txt` and fails on any PT_LOAD segment alignment below 16 KiB. This audit task has been added but deliberately has not been run. Per-ABI install/launch on physical devices and real TUN traffic remain unestablished. Archive-entry presence is not equivalent to an ABI runtime smoke test.

## Verified upstream Android API contract

Reviewed against the pinned `android_wrapper.go`, `invoke.go`, `xray/xray.go`, `go.mod`, and `README.md` at the release tag:

- The structured entry point is `LibXray.invoke(String): String`; requests use `apiVersion: 3`.
- The complete UTF-8 request and response JSON envelopes are each limited to 16 MiB. The Kotlin adapter now enforces the same limit before JNI invocation and before JSON parsing, and rejects a successful envelope without an object-valued `data`.
- `runXray` loads the JSON and starts the managed Core synchronously. `stopXray` closes the managed instance. `getXrayState` reports the managed instance state.
- `testXray` and `pingBatch` use the managed lifecycle lock and reject an active managed `runXray` instance. The UI latency workflow must therefore remain disconnected while using `pingBatch`.
- Android TUN FD is supplied in the Xray config root `env` as `xray.tun.fd`; a top-level Invoke envelope `env` is ignored.
- The pinned Xray Android TUN implementation sets the supplied descriptor non-blocking, duplicates it with `F_DUPFD_CLOEXEC`, and closes only the duplicate. Nexo retains ownership of the original `ParcelFileDescriptor`.
- `RegisterDialerController` and `RegisterListenerController` receive the `DialerController.ProtectFd(int)` callback. `SetDNS(controller, numericEndpoint)` must be called before `runXray`; `ResetDNS` must be called after stopping the Core.
- The Android wrapper's DNS resolver and socket-controller registrations are process-wide. Nexo's resource group registers protection/DNS before runtime startup, stops Xray before resetting DNS and detaching the service owner, and fails socket protection closed if no service owns the callback.
- Upstream explicitly warns that only one independently built Go runtime may be loaded into a process. Nexo's active official libXray AAR is loaded in the app process. The retained legacy Xray/tun2socks executables are launched only as child processes; do not load their Go JNI/native runtime into the app process alongside libXray.

Nexo now requires an exact `xrayVersion() == 26.12.22` match at both the service startup boundary and the session runtime resource. Prefix-only matches are not accepted.

## Licensing and redistribution notes

- libXray source: **MIT**, copyright XTLS; upstream license: https://github.com/XTLS/libXray/blob/v26.12.22/LICENSE
- Embedded Xray-core: **MPL-2.0**; pinned source license: https://github.com/XTLS/Xray-core/blob/cb0b20ee851d7fd68a903756b0c6ae3cd6486349/LICENSE
- Xray-core source is publicly available at the exact pinned commit above. MPL executable redistribution/source-availability and notice obligations must be satisfied for each release.
- The complete transitive Go module license inventory, bundled GeoIP/Geosite data terms, and full SBOM are **not** certified by this focused review. Complete those checks before production redistribution.

## Validation evidence and remaining exit gates

Completed at source level:
- Release archive SHA-256 pin and AAR class/ABI-entry checks reviewed.
- Pinned libXray API and Xray-core TUN FD behavior reviewed from tagged upstream source.
- Kotlin Invoke request/response size bounds added.
- Exact runtime version comparison added.
- Instrumentation smoke tests added for the packaged gomobile API, JNI bridge loading and exact Xray version.

Still required:
1. Execute JVM tests and the ABI instrumentation test on supported Android ABIs.
2. Inspect ELF load-segment alignment for every packaged ABI, including the 16 KiB page-size requirement.
3. Run real-device connect/disconnect, TUN traffic, DNS and socket-protection tests against the exact archive.
4. Complete transitive license/SBOM and vulnerability review. Current direct dependencies and the two Xray artifacts are inventoried in `docs/DEPENDENCIES.md`; Gradle's broad trusted-artifact exception means the complete resolved graph is not yet hash-verified.
5. Decide separately when the legacy child-process dependency and its geodata/config-validation consumers can be removed. Do not delete that path piecemeal.

No build, unit test, instrumentation test or device test was run as part of this source review.
