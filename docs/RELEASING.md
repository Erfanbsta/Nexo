# Releasing Nexo

Nexo Android APKs are built by GitHub Actions. Release metadata and notes are maintained in English.

## 4.1.1 signed test-build acceptance (pre-release)

The `4.1.1+30` version bump prepares a signed test APK only. Before accepting this build for wider testing, verify:

- Pull request CI passes Flutter analyze, all Flutter tests, Android VPN setup/doctor, merged manifest/package visibility checks, deep-link verification, and unsigned Release APK compilation.
- Confirm `pubspec.lock` is committed and matches the pinned Flutter 3.50.3 dependency graph. A lockfile-refresh run that crashes during coverage collection must not be counted as a passing test run.
- Run the release workflow manually against the merged `main` commit with the permanent signing secrets available; confirm signed ARM64 and universal APK artifacts are generated.
- Install the arm64-v8a and universal APKs over the previous signed Nexo build and verify application ID, signing identity, encrypted storage, and saved profile/settings continuity remain unchanged.
- On the Samsung Galaxy A55 running Android 17, verify connect/disconnect, reconnect after network changes, long sessions and screen sleep/wake, DNS and routing, split tunneling, real delay, notifications, deep-link imports, profile import/export, and subscription refresh.
- Verify Secure Storage 10.3.4 reads pre-upgrade user data and recovers normally after process/app restart. CI alone cannot certify storage migration.
- Confirm Android VPN status and actual routed traffic for the selected profile. CI alone does not prove network routing or leak behavior.
- Check APK architecture assets, version name 4.1.1/build number 30, app metadata, changelog and permanent signing. This test build must not be treated as a public Stable release.
- Do not publish a public release as part of test acceptance. A separate explicit Stable/Beta release workflow run is required.

## Permanent Android signing (required once)

Every installable APK must use the same permanent upload key. CI deliberately refuses to create an installable APK when the signing secrets are missing. Pull requests still run analysis, tests, Android VPN setup, and doctor checks, but do not publish an APK.

In the repository, open **Settings → Secrets and variables → Actions** and add these four repository secrets:

| Secret | Value |
| --- | --- |
| `NEXO_UPLOAD_KEYSTORE_BASE64` | Base64-encoded contents of the permanent upload keystore |
| `NEXO_KEYSTORE_PASSWORD` | Keystore password |
| `NEXO_KEY_ALIAS` | Signing key alias |
| `NEXO_KEY_PASSWORD` | Signing key password |

Keep the keystore and passwords in at least two secure backups. Never commit them or `android/key.properties` to the repository, and never paste them into issues or pull requests. The same keystore must be retained for every future update. Losing it prevents updates signed with that key.

## Versioning

Use `MAJOR.MINOR.PATCH+BUILD` in `pubspec.yaml`. The number after `+` is Android's monotonically increasing versionCode and must increase for every published APK. The Git tag must match the version before `+` (for example, `2.0.1+3` pairs with `v2.0.1`).

Before a release:
1. Merge the intended changes into `main`.
2. Increase both the app version and Android build number.
3. Move completed items from `[Unreleased]` into a dated changelog section such as `## [2.0.1] - YYYY-MM-DD`.
4. Merge the version and changelog update into `main`.

## Dependency reproducibility

Commit `pubspec.lock` for every application release so CI resolves the same dependency versions that were tested. The Android build workflow uses `flutter pub get --enforce-lockfile`; it fails instead of silently resolving a different dependency graph when `pubspec.yaml` and the committed lockfile drift apart. If the lockfile is missing or needs to be refreshed, run **Actions → Refresh Flutter lockfile**. The refresh workflow validates the resolved dependencies, analysis, tests and Android setup before committing the refreshed lockfile to `main`. For dependency changes, include the refreshed lockfile in the same pull request whenever possible so PR validation tests the exact graph intended for merge.

## Build and publish

After the four signing secrets are configured:
- Pull requests run analysis, tests, Android VPN setup/doctor checks and the unsigned Release-variant compile; they do not publish a GitHub Release.
- A push to `main` runs the main-only validation pipeline and uploads an unsigned/debug-signed smoke APK artifact. It does not publish a GitHub Release.
- A manual workflow run with both `publish_release` and `build_test_apk` disabled performs validation only.
- A manual workflow run with `build_test_apk=true` and `publish_release=false` builds APKs signed with the permanent key and uploads a short-lived installable workflow artifact. It does not create or publish a GitHub Release.
- A manual workflow run with `publish_release=true` requires a matching `release_channel` and `release_tag`, builds signed split-ABI and universal APKs, and publishes the GitHub Release. Stable tags use `vX.Y.Z`; Beta tags use `vX.Y.Z-beta.N`. The release includes architecture-specific APKs (`-arm64-v8a`, `-armeabi-v7a`, `-x86_64`), a larger `-universal.apk`, the legacy short ARM64 filename, and SHA-256 checksums.
- The workflow is triggered by main pushes or manual dispatch; pushing a tag alone does not trigger this workflow.

The workflow verifies the keystore and asserts the stable Android application ID `com.nexo.nexo_vpn` before building. Do not change that ID for an update; Android treats a different application ID as a separate app.

## Important

- Do not publish releases as part of ordinary CI or test-artifact builds. GitHub Release publishing requires the explicit manual `publish_release=true` path.
- A missing signing secret, tag mismatch, changelog mismatch, or build failure must never publish a release.
- CI artifacts expire; use the GitHub Release asset as the permanent download.
- The first install of a build signed with the new permanent key may require uninstalling an older build signed with a different temporary key. This can erase local app data. Once the permanent key is established, later updates should install over the previous version without removing app data.
