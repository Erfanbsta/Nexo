# Native Android dependency and toolchain inventory

This is the reconciled dependency inventory for the Native Android application. Flutter/Dart is no longer part of the app build. Historical migration notes belong in dated audit records, not in the active dependency inventory.

## Build toolchain

| Component | Pinned version | Notes |
| --- | ---: | --- |
| JDK | 17 | Used by local and GitHub Actions builds. |
| Gradle | 9.8.1 | Checked-in Wrapper; official distribution SHA-256 pinned in `gradle-wrapper.properties`. |
| Android Gradle Plugin | 9.4.1 | Keep pinned while Kotlin Gradle Plugin is 2.5.0. |
| Kotlin Gradle Plugin | 2.5.0 | Fully supported Gradle range ends at 9.8.1; fully supported AGP range ends at 9.4.1. |
| Compose compiler plugin | 2.5.0 | Must remain aligned with Kotlin. |
| KSP | 2.3.16 | Used for Room schema/code generation. |
| compileSdk / targetSdk / minSdk | 37 / 35 / 31 | targetSdk is intentionally held at 35 pending platform/device acceptance. |

The checked-in Wrapper JAR is sourced from the official Gradle `v9.8.1` tag and has the published SHA-256 `3b8a25775a69158b5ad2b1d17a80a88dc7b40a352a73eb27d06c612a7ce68e98`. The Wrapper distribution URL is pinned to the official Gradle host and `distributionSha256Sum` verifies the `9.8.1-bin.zip` checksum. `gradle/actions/setup-gradle@v6` performs Wrapper validation in the workflow.

The AGP 9.5.3 Dependabot proposal is not accepted as a standalone update: it exceeds the fully supported AGP range published for Kotlin 2.5.0. Upgrade AGP, Kotlin, Compose compiler and KSP as a coordinated toolchain change, then validate them together before merging.

## Application dependencies

Versions below are the direct declarations in `native-android/app/build.gradle.kts`. Compose UI libraries without an explicit version are managed by the Compose BOM.

| Dependency | Version | Purpose |
| --- | ---: | --- |
| androidx.compose:compose-bom | 2026.09.00 | Compose version alignment. |
| androidx.activity:activity-compose | 1.13.1 | Activity integration for Compose. |
| androidx.compose.ui:ui | BOM-managed | Compose UI runtime. |
| androidx.compose.ui:ui-tooling-preview | BOM-managed | Preview support. |
| androidx.compose.material3:material3 | BOM-managed | Material 3 UI components. |
| androidx.navigation:navigation-compose | 2.10.2 | Compose navigation. |
| com.google.android.gms:play-services-code-scanner | 16.1.0 | Delegated QR scanning through Google Play services. |
| androidx.lifecycle:lifecycle-runtime-compose | 2.11.1 | Lifecycle-aware Compose integration. |
| androidx.lifecycle:lifecycle-viewmodel-compose | 2.11.1 | ViewModel integration. |
| androidx.datastore:datastore-preferences | 1.3.0 | App preferences. |
| androidx.room:room-runtime / room-ktx / room-compiler | 2.8.5 | Local database and KSP generation. |
| kotlinx-coroutines-android | 1.11.0 | Android coroutine dispatching. |
| Official XTLS/libXray Android AAR | libXray `v26.12.31` / Xray `26.12.31` | Embedded AAR SHA-256 pinned in `app/build.gradle.kts` (`7a598b78…d8ffc0da`); embedded Xray-core commit `b1ed35bdafa1625a8764fe8df95009fc66df0841`. The extracted AAR is checked for required gomobile classes and `libgojni.so` across four ABIs. Active in-process Xray VPN runtime, socket-protection API and pingBatch. See `NATIVE_LIBXRAY_RUNTIME_PROVENANCE.md`. |
| Loyalsoldier GeoIP/GeoSite assets | `202610162206` bootstrap | Generated into Android assets from fixed release URLs and verified against exact SHA-256 values; manual updates use the latest Loyalsoldier release with category compatibility guards. No legacy Xray/tun2socks AAR is included in the current dependency graph; GeoData is generated directly from the pinned release. See `XRAY_GEODATA_SOURCE_AUDIT_2026-12-31.md`. |

### Runtime architecture note

The active connection path uses the official in-process libXray binding and Android's TUN file descriptor directly. The adapter enforces upstream API v3's 16 MiB UTF-8 request/response envelope limits and requires an exact Xray version match. The deprecated child-process Xray/tun2socks path, SCM_RIGHTS broker, legacy config validator and their runtime wrappers have been retired; the legacy AAR is no longer a dependency. GeoData remains independently generated from the pinned Loyalsoldier release and installed into app-private storage. The active socket-protection and physical-network DNS path is the in-process libXray API plus Android's `VpnService.protect()` and `NativeLibXrayDnsProxy`.

### Test and debug dependencies

| Dependency | Version | Purpose |
| --- | ---: | --- |
| junit:junit | 4.13.2 | JVM unit tests. |
| org.json:json | 20261213 | Android-compatible JSON API for JVM tests. |
| kotlinx-coroutines-test | 1.11.0 | Coroutine tests. |
| androidx.test.ext:junit | 1.3.0 | Instrumentation test support. |
| androidx.test.espresso:espresso-core | 3.7.0 | Instrumentation UI test support. |
| Compose UI test libraries | BOM-managed | Compose instrumentation tests. |
| Compose tooling | BOM-managed | Debug-only tooling. |

## Dependency update policy

- Dependabot checks the Gradle project under `/native-android` and GitHub Actions definitions weekly.
- Review toolchain updates as a coordinated set. Do not accept an AGP-only or Kotlin-only major/minor update based solely on a Dependabot compatibility score. AGP versions `>= 9.5.0` are currently ignored because the pinned Kotlin 2.5.0 compatibility range ends at AGP 9.4.1; remove this guard only after a coordinated toolchain upgrade.
- Keep the official libXray runtime and GeoData bootstrap pinned independently; do not reintroduce the retired child-process AAR or its protection-hook contract.
- Keep the app signing identity and release package IDs unchanged during dependency maintenance.
- The embedded libXray AAR checksum is the artifact integrity pin; this record makes no claim about tag-signature status. A dedicated `:app:auditNativeXrayElfAlignment` task now parses PT_LOAD alignment in every JNI shared object from the official libXray AAR across both debug and release runtime classpaths. It emits `app/build/reports/native-xray-elf-alignment.txt` and fails if any segment is below 16 KiB. The task has not been run; all-ABI device smoke tests remain open. Build validation and device-level VPN acceptance are separate gates. A successful dependency update or compile does not prove live VPN operation.

## Phase Eight supply-chain status

**Reviewed main baseline:** `39d26df3d598d178ce0863b9accd989f3c08d62e` (PRs #439–#442, #444 and #445 are merged; static source/documentation review only. No Gradle resolution, build or scan was run for this baseline).

- Direct dependencies and toolchain pins are inventoried above.
- The complete resolved debug/release dependency graph is not available in this static review.
- Broad trusted-artifacts metadata remains enabled for non-libXray dependencies; the Google Code Scanner artifact is separately trusted rather than SHA-256 pinned.
- No complete transitive SBOM, OSV/SCA vulnerability scan or comprehensive transitive license review is recorded.
- The official libXray AAR checksum and generated GeoData hashes are pinned, but they do not establish whole-graph integrity.
- The Gradle ELF audit task is authored but not executed; final APK ELF alignment and all-ABI device smoke tests remain pending.

These are explicit Phase Eight blockers, not assumed-complete tasks.

## Dependency verification status

Gradle dependency verification is enabled with metadata verification. The retired legacy Xray AAR has been removed from the dependency graph and its component verification entries have been deleted. The embedded official libXray AAR has a SHA-256 pin in the build script, and the two generated GeoData assets have independent SHA-256 pins. However, the current metadata also contains a broad trusted-artifacts rule for dependencies outside the official libXray AAR, and the Google Code Scanner artifact is individually trusted rather than hash-pinned. Therefore the repository does **not yet enforce per-artifact SHA-256 verification for the entire dependency graph**.

Do not remove that trust rule until complete SHA-256 metadata has been generated from the exact resolved debug and release dependency graphs on a controlled Gradle environment and reviewed. Do not invent or copy hashes from unrelated versions. Signature verification is currently disabled; enabling it requires a reviewed signer/trust-key policy.

## Scope and limitations

This inventory is a reconciliation of declared direct dependencies, the official libXray runtime archive and the pinned GeoData assets, not a complete transitive SBOM, license audit or vulnerability scan. Gradle dependency verification still has a broad trusted-artifact exception for non-libXray dependencies, so exact per-artifact checksums for the entire resolved graph must be generated and reviewed before release. Re-run an OSV/SCA scan against the resolved dependency graph before a production release. Device acceptance remains necessary for QR scanning, VPN routing, DNS, network handover and recovery.
