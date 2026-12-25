# Releasing Nexo

Nexo is built as a Native Android Kotlin + Jetpack Compose application. The manual **Nexo Android** workflow validates the debug app and optionally builds and publishes a signed Native release.

## Permanent Android signing

Configure these repository secrets once under **Settings → Secrets and variables → Actions**:

| Secret | Value |
| --- | --- |
| `NEXO_UPLOAD_KEYSTORE_BASE64` | Base64-encoded permanent keystore bytes |
| `NEXO_KEYSTORE_PASSWORD` | Keystore password |
| `NEXO_KEY_ALIAS` | Alias of the signing key |
| `NEXO_KEY_PASSWORD` | Key password |

Keep the keystore and passwords in at least two secure backups. Never commit the keystore or `key.properties`, and never share secrets in issues or pull requests. The same key is required for every future update. Losing it prevents updates signed with that key.

## Validation build

1. Merge reviewed changes into `main`.
2. Open **Actions → Nexo Android → Run workflow** and leave `publish_release` disabled.
3. The workflow compiles Native Kotlin/Compose, checks packaged Xray and tun2socks assets, and runs Native unit tests.
4. The debug APK and JUnit reports remain on the ephemeral runner. The workflow does not upload Actions artifacts or consume artifact storage.

## Signed Stable/Beta release

1. Update `CHANGELOG.md` with a reviewed version section and merge to `main`. Stable releases require an exact `## [X.Y.Z]` entry; Beta may use that entry or `## [Unreleased]`.
2. Run the workflow manually, enable `publish_release`, select `stable` or `beta`, and enter a matching tag: `vX.Y.Z` or `vX.Y.Z-beta.N`.
3. Ensure the four permanent signing secrets are configured. The workflow fails before packaging if signing is absent or invalid.
4. The workflow builds a signed release APK with production package ID `com.nexo.nexo_vpn`, verifies the packaged Xray runtime, uploads the APK and SHA-256 checksum directly to a draft GitHub Release, and then publishes it.

## App identity, version and upgrade compatibility

- Keep `applicationId` equal to `com.nexo.nexo_vpn` for production releases. Android treats a changed ID as a different app.
- Release builds must use the same permanent signing key as prior production installs to update in place and preserve app data.
- Release version name comes from the tag. Android versionCode is increased by the workflow run number plus the current Native baseline (29). Do not publish from an old source snapshot or reuse a tag for different source.
- Debug uses the `.native` application ID suffix; do not remove it before the Native app is explicitly approved as the production replacement.
- The workflow's default release tag is `v5.1.0-beta.2`, but publishing remains disabled by default. Verify the intended version and channel every time before enabling publication.

## Build toolchain

The workflow installs Gradle 9.8.1 and Java 17. Local builds must use the same Gradle version. This repository currently invokes the installed Gradle CLI and does not commit a Gradle Wrapper. Toolchain pins are maintained in `native-android/build.gradle.kts` and `.github/workflows/build.yml`; update them together and review Kotlin/AGP compatibility before changing versions.

## Release acceptance

A successful Actions run proves compilation, unit tests and packaged runtime asset presence—not live VPN operation. Before public Stable release, test on physical devices: VPN consent and connection lifecycle, routed traffic, DNS, IPv4/IPv6, split tunneling, routing rules, network handover, revoke/restart, long sessions, notifications, profile import/export, subscriptions, and no-leak behavior. Confirm update/signing identity and profile data continuity separately.

## Safety

- Release publishing is gated behind explicit manual `publish_release=true`.
- Missing signing secrets, invalid tag/channel or changelog mismatch must fail the workflow.
- Validation APKs and test reports are not uploaded as Actions artifacts; signed APKs are distributed through GitHub Release assets.
- Never uninstall an existing production app as a casual workaround; uninstalling may erase local profiles/settings.
