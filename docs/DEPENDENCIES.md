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
| `dev.tfox.fluttervless:xray-android` | 26.11.9-protect1 | Transitional native Xray/tun2socks AAR retained for deprecated child-process runtime classes only; its GeoData entries are no longer required or used as the app's bootstrap source. User-facing profile validation uses the official in-process libXray API. Its historical Maven group name does not mean Flutter is part of the app. |
| Official XTLS/libXray Android AAR | libXray `v26.12.22` / Xray `26.12.22` | Official release archive SHA-256 pinned in `app/build.gradle.kts` (`7625550e…ac300c00`); embedded Xray-core commit `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`. The extracted AAR is checked for required gomobile classes and `libgojni.so` across four ABIs. Active in-process Xray VPN runtime, socket-protection API and pingBatch. See `NATIVE_LIBXRAY_RUNTIME_PROVENANCE.md`. |
| Loyalsoldier GeoIP/GeoSite assets | `202610162206` bootstrap | Generated into Android assets from fixed release URLs and verified against exact SHA-256 values; manual updates use the latest Loyalsoldier release with category compatibility guards. The legacy AAR is no longer the GeoData source. See `XRAY_GEODATA_SOURCE_AUDIT_2026-12-31.md`. |

### Runtime architecture note

The active connection path uses the official in-process libXray binding and Android's TUN file descriptor directly. The adapter enforces upstream API v3's 16 MiB UTF-8 request/response envelope limits and requires an exact Xray version match. An instrumentation smoke test covers the packaged gomobile API and JNI bridge, but has not yet been run. The legacy Xray/tun2socks AAR, subprocess launchers, SCM_RIGHTS broker and child-process resource wrappers are still present as deprecated/transitional code. The user-facing profile validation paths now require the in-process libXray API. These remaining components are **not automatically safe to delete**: the deprecated process launcher still references the legacy validator, and existing tests/contracts cover the child-process and FD-handoff code. GeoData has been separated from the AAR; a future dependency/call-graph cleanup must remove the entire obsolete launcher path and its tests together. Do not remove only the AAR or individual runtime files in isolation.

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
- Keep both Xray runtime inputs pinned until the upstream source, binary provenance, ABI coverage and protection-hook contracts are re-reviewed.
- Keep the app signing identity and release package IDs unchanged during dependency maintenance.
- The libXray release tag is unsigned; the archive checksum is the current artifact integrity pin, not a signed-tag assertion. A dedicated `:app:auditNativeXrayElfAlignment` task now parses PT_LOAD alignment in every JNI shared object from the official libXray and legacy Xray AARs across both debug and release runtime classpaths. It emits `app/build/reports/native-xray-elf-alignment.txt` and fails if any segment is below 16 KiB. The task has not been run; all-ABI device smoke tests remain open. Build validation and device-level VPN acceptance are separate gates. A successful dependency update or compile does not prove live VPN operation.

## Dependency verification status

Gradle dependency verification is enabled with metadata verification. The legacy Xray runtime AAR and POM have explicit SHA-256 entries, and the separately downloaded official libXray archive has a SHA-256 pin in the build script. However, the current metadata also contains a broad trusted-artifacts rule for non-Xray dependencies, and the Google Code Scanner artifact is individually trusted rather than hash-pinned. Therefore the repository does **not yet enforce per-artifact SHA-256 verification for the entire dependency graph**.

Do not remove that trust rule until complete SHA-256 metadata has been generated from the exact resolved debug and release dependency graphs on a controlled Gradle environment and reviewed. Do not invent or copy hashes from unrelated versions. Signature verification is currently disabled; enabling it requires a reviewed signer/trust-key policy.

## Scope and limitations

This inventory is a reconciliation of declared direct dependencies and the two runtime artifacts, not a complete transitive SBOM, license audit or vulnerability scan. Gradle dependency verification still has a broad trusted-artifact exception for non-legacy-Xray components, so exact per-artifact checksums for the entire resolved graph must be generated and reviewed before release. Re-run an OSV/SCA scan against the resolved dependency graph before a production release. Device acceptance remains necessary for QR scanning, VPN routing, DNS, network handover and recovery.
