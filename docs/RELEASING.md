# Releasing Nexo

Nexo is now built as a Native Android Kotlin + Jetpack Compose application. The manual **Nexo Android Build** workflow validates the debug app and optionally builds and publishes a signed Native release.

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

1. Merge the reviewed changes into `main`.
2. Open **Actions → Nexo Android Build → Run workflow** and leave `publish_release` disabled.
3. The workflow compiles Native Kotlin/Compose, checks packaged Xray and tun2socks assets, runs Native unit tests, and uploads a short-retention debug APK.
4. Debug package ID is `com.nexo.nexo_vpn.native`, allowing side-by-side installation with a legacy app. This is a validation build, not a production update.

## Signed Stable/Beta release

1. Update `CHANGELOG.md` with a reviewed version section and merge to `main`. Stable releases require an exact `## [X.Y.Z]` entry; Beta may use that entry or `## [Unreleased]`.
2. Run the workflow manually, enable `publish_release`, select `stable` or `beta`, and enter a matching tag: `vX.Y.Z` or `vX.Y.Z-beta.N`.
3. Ensure the four permanent signing secrets are configured. The workflow fails before packaging if signing is absent or invalid.
4. The workflow builds a signed release APK with production package ID `com.nexo.nexo_vpn`, verifies the packaged Xray runtime, uploads the artifact and publishes a GitHub Release with SHA-256 checksums.

## App identity, version and upgrade compatibility

- Keep `applicationId` equal to `com.nexo.nexo_vpn` for production releases. Android treats a changed ID as a different app.
- Release builds must use the same permanent signing key as prior production installs to update in place and preserve app data.
- Release version name comes from the tag. Android versionCode is increased by the workflow run number plus the current Native baseline (29). Do not publish from an old source snapshot or reuse a tag for different source.
- Debug uses the `.native` application ID suffix; do not remove it before the Native app is explicitly approved as the production replacement.

## Release acceptance

A successful CI run proves compilation, unit tests and packaged runtime asset presence—not live VPN operation. Before public Stable release, test on physical devices: VPN consent and connection lifecycle, routed traffic, DNS, IPv4/IPv6, split tunneling, routing rules, network handover, revoke/restart, long sessions, notifications, profile import/export, subscriptions, and no-leak behavior. Confirm update/signing identity and profile data continuity separately.

## Safety

- Release publishing is gated behind explicit manual `publish_release=true`.
- Missing signing secrets, invalid tag/channel or changelog mismatch must fail the workflow.
- Workflow artifacts expire; use GitHub Release assets for permanent distribution.
- Never uninstall an existing production app as a casual workaround; uninstalling may erase local profiles/settings.
