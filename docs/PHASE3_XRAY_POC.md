# Nexo Phase 3 — Native Android Xray Proof of Concept

> **Historical record:** This Phase 3 proof of concept targeted the generated Flutter Android project. The generated `android/` tree, installer and standalone verifier were removed during the Native-only migration. The active implementation and current checks live under `native-android/` and `scripts/verify_native_android_runtime.py`; this document is retained only for provenance and design history.

**Branch:** `phase3/native-xray-runtime-poc`  
**Baseline:** `main` after Phase 2 PR #146 (commit `017ae2a149c6cb68aba71344407d1bdab3f6079d`)  
**Scope:** Verify and isolate the native Xray runtime on Android without replacing the current VPN engine.

## Phase 3 goals

1. Identify the exact native runtime resolved by the locked Flutter dependency graph.
2. Pin the Maven AAR and POM with strict Gradle dependency verification.
3. Confirm the upstream runtime packaging contract: ABIs, native executables, geodata and 16 KiB ELF alignment.
4. Establish the actual Android execution contract from the matching published wrapper source.
5. Add a small Kotlin-only process probe that can execute the packaged Xray binary and report its version.
6. Keep the current Flutter VPN implementation intact until a later phase owns the complete VPN service lifecycle.

## Resolved runtime identity

The Nexo lockfile pins:

| Component | Locked value |
|---|---|
| `flutter_vless` | `1.1.8+1` |
| `flutter_vless_android` | `1.1.8` |
| Xray-core | `v26.11.9` |
| Maven group | `dev.tfox.fluttervless` |
| Maven artifact | `xray-android` |
| Runtime revision | `26.11.9-protect1` |

The matching upstream release note identifies Xray-core commit `676eaf66f8f05d4d558ee7a74b4736623d3feeb9`, and identifies the source-bound Android runtime producer commit as `a56429a73d0229ffd5ac5223bfabdcd6a7c19724`.

### Immutable artifact pins

The Gradle verification metadata pins the exact Maven bytes:

| Artifact | SHA-256 |
|---|---|
| `xray-android-26.11.9-protect1.aar` | `bd3aaa2015e4afe4b7e8b4ac0f03cd71a0d6cce2091ef95fee35fac7a5ec6a1d` |
| `xray-android-26.11.9-protect1.pom` | `327efc52105efee1be9fec5169f263f21bf0aafd400e9bfda3e77633df9a92e0` |
| Sources JAR | `c6deada2fac53b8ea6523dbda77597b128006674616f140f04df23264c6d1aa3` |
| Javadoc JAR | `c6deada2fac53b8ea6523dbda77597b128006674616f140f04df23264c6d1aa3` |

The AAR and POM checksums come from the upstream signed Maven publication record and source-bound producer documentation. Gradle strict dependency verification is enabled in the generated Android project. Any byte change under the same coordinates fails the build instead of silently accepting a replacement.

The verification policy is intentionally scoped to `dev.tfox.fluttervless:xray-android:26.11.9-protect1`; it does not grant a wildcard trust exception to other artifacts in that Maven group. Other dependency groups retain the generated project's normal trust policy.

## Runtime contents and packaging requirements

The upstream runtime release documentation specifies:

- `libxray.so` and `libtun2socks.so` for `armeabi-v7a`, `arm64-v8a`, `x86` and `x86_64`.
- `geoip.dat` and `geosite.dat`.
- 16 KiB ELF load-segment alignment for Android 15+ compatibility.

The upstream AAR carries all four ABIs. The main-branch universal APK check covers the three Flutter Android target ABIs used by this build (`armeabi-v7a`, `arm64-v8a`, and `x86_64`), both native workers, both non-empty geodata files, and 16 KiB alignment of every `PT_LOAD` segment. The upstream `x86` emulator binary remains available in the AAR but is not assumed to be included in Flutter's default APK target set. This checks the bytes actually packaged in the app, not just the declared dependency coordinate.

## What the official Android wrapper actually does

The matching `flutter_vless_android 1.1.8` source shows that the runtime is consumed as native executable processes:

- Xray is resolved from the app's `nativeLibraryDir` as `libxray.so`.
- The ordinary Core process is launched with `run -config <private-config-file>`; validation uses `run -test -config <private-config-file>`.
- Runtime capability commands are also invoked as child processes.
- `libtun2socks.so` is a separate worker process.
- In VPN mode, the wrapper owns Android `VpnService`, creates the TUN interface, and passes its file descriptor to the tun2socks worker through an Android local socket using file-descriptor passing (SCM_RIGHTS).
- The protected-socket bridge is session-scoped. The wrapper passes its socket endpoint through `FLUTTER_VLESS_PROTECT_SOCKET`; the broker must call Android `VpnService.protect()` for the runtime's physical transport sockets and acknowledge the transfer.

This means the AAR must not be treated as a ready-made public Kotlin SDK. The published integration's process commands, configuration preparation, socket broker, TUN ownership, recovery and cleanup are implemented in the wrapper source. Nexo must own and test any future bridge rather than depending on the wrapper's private Kotlin classes as a stable API.

**Important:** Xray alone is not the complete VPN engine. Starting `libxray.so` does not establish an Android VPN. TUN creation, tun2socks, protected sockets, DNS policy, traffic routing, session recovery and teardown must be designed as one lifecycle in Phase 4.

## Runtime revision selection

Use `26.11.9-protect1` for this PoC because it is the runtime revision identified by the locked `flutter_vless 1.1.8` integration and the published Maven artifact.

The upstream repository has a newer `26.11.9-protect3` candidate/release record, but its current runtime README states that the plugin and example continue to consume `protect1` while `protect3` awaits Maven publication. Do not override the locked runtime with a GitHub release asset or a locally rebuilt AAR. A future upgrade must wait for a published immutable Maven coordinate, compare its signed candidate and public Maven bytes, review its source/overlay changes, and update the wrapper/runtime pin and checksum metadata together.

## Kotlin process probe added in this phase

`NativeXrayRuntimeProbe` is copied into the generated Android app by `scripts/install_native_xray_poc.py`. It:

- Locates only the APK-owned `libxray.so` under `ApplicationInfo.nativeLibraryDir`.
- Runs the harmless `version` command in the app's private no-backup directory.
- Removes any inherited session socket-broker environment variable.
- Uses a bounded wait and output size, and returns only the parsed Core version.
- Does not accept profile JSON, credentials, subscription URLs or arbitrary command arguments.
- Does not start `VpnService`, tun2socks or a VPN session.

The probe has JVM unit tests using a temporary executable fixture to verify version parsing and fail-closed behavior when the native binary is missing. The tests run in the post-merge main CI.

The probe is deliberately a narrow process-execution PoC. It is not wired to the user-facing Connect action and cannot change the current VPN behavior.

## Phase 3 boundaries

### Included

- Exact runtime coordinate and artifact checksum pins.
- Strict Gradle verification metadata installed into the generated Android project.
- Kotlin process-level Xray version probe.
- Universal APK ABI, geodata and ELF-alignment verification.
- Documentation of the actual wrapper execution and TUN/socket-protection contract.

### Explicitly excluded

- Replacing `flutter_vless` or changing the current VPN runtime.
- Adding a second production VPN service.
- Connecting the Xray process to a real TUN descriptor.
- Implementing DNS, routing, split tunneling, notifications, Quick Tile, reconnect or process-death recovery in Kotlin.
- Copying the upstream wrapper's private service classes wholesale.
- Updating the Xray version or changing any profile/configuration behavior.
- Creating a GitHub Release or publishing an APK.

## Validation and exit criteria

The post-merge main CI must:

1. Resolve the committed Flutter lockfile.
2. Install the Kotlin probe and runtime verification metadata into the generated Android project.
3. Resolve the pinned Maven AAR/POM under strict dependency verification.
4. Compile the Kotlin probe and run its JVM unit tests.
5. Build the integrated universal APK.
6. Verify the three Flutter APK target ABIs, both native workers, both geodata files and 16 KiB ELF alignment in the APK.
7. Upload only the existing short-lived main CI artifact; skip signed release APKs and GitHub Release publishing.

No physical-device test is required for this phase under the current owner instruction. Executing the probe on an emulator/device and verifying a real Xray session remain deferred evidence; the current PR only establishes compile-time and packaged-runtime evidence.

Phase 3 must not be declared complete until the post-merge main CI passes. Phase 4 owns the separate `VpnService` lifecycle and real TUN integration.

## Evidence and upstream references

- [flutter_vless 1.1.8+1 changelog](https://pub.dev/packages/flutter_vless/changelog)
- [Xray Android protect1 signed release](https://github.com/XIIIFOX/flutter_vless/releases/tag/xray-android-v26.11.9-protect1)
- [protect1 source-bound release notes](https://github.com/XIIIFOX/flutter_vless/blob/v1.1.8/doc/release/xray-android-v26.11.9-protect1.md)
- [Android runtime Maven verification guide](https://github.com/XIIIFOX/flutter_vless/blob/v1.1.8/doc/release/android-runtime-maven-central.md)
- [Matching XrayCoreManager implementation](https://github.com/XIIIFOX/flutter_vless/blob/v1.1.8/packages/flutter_vless_android/android/src/main/kotlin/com/github/tfox/flutter_vless/xray/core/XrayCoreManager.kt)
- [Matching XrayVPNService implementation](https://github.com/XIIIFOX/flutter_vless/blob/v1.1.8/packages/flutter_vless_android/android/src/main/kotlin/com/github/tfox/flutter_vless/xray/service/XrayVPNService.kt)
- [Upstream Xray-core v26.11.9 release](https://github.com/XTLS/Xray-core/releases/tag/v26.11.9)

The AAR has not been independently rebuilt or republished by Nexo. Its immutable Maven bytes are pinned from the upstream signed/source-bound release record, and the generated Android build must resolve those exact bytes under Gradle strict verification before Phase 3 can pass.
