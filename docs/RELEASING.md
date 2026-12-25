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

## Optional Beta pre-release

The current requested beta candidate is `5.3.0-beta.2`. Confirm the exact `## [5.3.0-beta.2]` entry exists in `CHANGELOG.md`, validate the latest `main` revision first, then run the workflow manually, enable `publish_release`, choose the `beta` channel, and enter the matching tag `v5.3.0-beta.2`. The workflow marks the GitHub Release as a pre-release; nothing is published unless `publish_release` is explicitly enabled. The workflow validates the beta tag and changelog entry, then marks the GitHub Release as a pre-release. Nothing is published unless `publish_release` is explicitly enabled.

## Final Stable release

1. Update `CHANGELOG.md` with a reviewed version section and merge to `main`. The final release requires an exact `## [X.Y.Z]` entry.
2. Run the workflow manually, enable `publish_release`, keep the `stable` channel selected, and enter the final stable tag `vX.Y.Z`.
3. Ensure the four permanent signing secrets are configured. The workflow fails before packaging if signing is absent or invalid.
4. The workflow builds signed ABI-specific APKs (`arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`) plus a signed universal APK with production package ID `com.nexo.nexo_vpn`. It verifies the runtime in every output, uploads all APKs and their SHA-256 checksums directly to a draft GitHub Release, and then publishes it. The historical generic `Nexo-vX.Y.Z.apk` filename remains an alias of the `arm64-v8a` APK; choose `-universal.apk` for broad compatibility.

## App identity, version and upgrade compatibility

- Keep `applicationId` equal to `com.nexo.nexo_vpn` for production releases. Android treats a changed ID as a different app.
- Release builds must use the same permanent signing key as prior production installs to update in place and preserve app data.
- Release version name comes from the tag. The previous Native release workflow used the offset `GITHUB_RUN_NUMBER + 29`. The current workflow advances that offset to `GITHUB_RUN_NUMBER + 30`, so the same workflow run number produces a strictly higher versionCode; subsequent runs increase it further. Native debug/local builds default to 31. Confirm the installed production versionCode before publishing, because a higher workflow-generated value is still required for an in-place update. Do not publish from an old source snapshot or reuse a tag for different source.
- Debug uses the `.native` application ID suffix; do not remove it before the Native app is explicitly approved as the production replacement.
- The workflow has no preselected release tag or version. Stable is the default channel; Beta must be selected deliberately. Choose versions only after acceptance and changelog review; the publish switch remains disabled by default.

## Build toolchain

The workflow uses the checked-in Gradle Wrapper (Gradle 9.8.1, with the official distribution SHA-256 pinned) and Java 17. Local builds use the same Wrapper. The Wrapper version is maintained in `native-android/gradle/wrapper/gradle-wrapper.properties`; review Kotlin/AGP compatibility before changing it.

## Release acceptance

A successful Actions run proves compilation, unit tests and packaged runtime asset presence—not live VPN operation. Before the final public Stable release, test on physical devices: VPN consent and connection lifecycle, routed traffic, DNS, IPv4/IPv6, split tunneling, routing rules, network handover, revoke/restart, long sessions, notifications, profile import/export, subscriptions, and no-leak behavior. Confirm update/signing identity and profile data continuity separately.

## Safety

- Release publishing is gated behind explicit manual `publish_release=true`.
- Missing signing secrets, invalid tag/channel or changelog mismatch must fail the workflow.
- Validation APKs and test reports are not uploaded as Actions artifacts; signed APKs are distributed through GitHub Release assets.
- Never uninstall an existing production app as a casual workaround; uninstalling may erase local profiles/settings.
