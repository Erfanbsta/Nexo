# Releasing Nexo 6.0.0

Nexo is a Native Android Kotlin + Jetpack Compose application. The manual **Nexo Android** workflow validates the debug app and optionally builds and publishes a signed release.

## Permanent Android signing

Configure these repository secrets once under **Settings → Secrets and variables → Actions**:

| Secret | Value |
| --- | --- |
| `NEXO_UPLOAD_KEYSTORE_BASE64` | Base64-encoded permanent keystore bytes |
| `NEXO_KEYSTORE_PASSWORD` | Keystore password |
| `NEXO_KEY_ALIAS` | Alias of the signing key |
| `NEXO_KEY_PASSWORD` | Key password |

Use the same permanent signing key as previous production Nexo releases. Back up the keystore and passwords securely in at least two places. Never commit the keystore or `key.properties`, and never put secrets in issues or pull requests. Losing the key prevents in-place updates signed with it.

## Validation build (required first)

1. Merge the reviewed stable-preparation PR into `main`.
2. Open **Actions → Nexo Android → Run workflow** on the exact `main` commit.
3. Keep `publish_release=false`. The default channel and tag are `stable` and `v6.0.0`, but no release is published in this mode.
4. Confirm the debug build, repository/runtime checks, manifest checks and Native unit tests all pass.

The validation workflow does not upload APKs or test reports as Actions artifacts.

## Physical-device acceptance (required before Stable publishing)

A green build is not proof of VPN reliability or leak prevention. Test the exact candidate on a physical device and record the result for:

- Install/upgrade over the existing production app using the same signing key; verify profiles, subscriptions and settings remain intact.
- VPN consent, connect/disconnect, repeated cycles, foreground notification and process/activity lifecycle.
- Real routed traffic and DNS behavior; check IPv4 and IPv6, custom DNS, routing rules and per-app exclusions.
- Wi-Fi ↔ mobile handover, airplane mode, offline/online, sleep/wake, revoke/restart and long-running sessions.
- Recovery behavior: verify traffic cannot bypass the VPN while the TUN/session is being rebuilt. Use a controlled leak test or packet capture; app logs alone are insufficient.
- Always-on VPN and Android Lockdown behavior. If unsupported, document that limitation clearly and do not imply support.

The workflow now requires the explicit `stable_device_acceptance_confirmed=true` input before it will publish a Stable release. Set it only after these checks have actually been completed and accepted.

## Publish Stable 6.0.0

Only after validation and device acceptance:

1. Run **Nexo Android** on the exact reviewed `main` commit.
2. Set `publish_release=true`, `release_channel=stable`, and `release_tag=v6.0.0`.
3. Set `stable_device_acceptance_confirmed=true` only after completing the device checklist.
4. The release job verifies the tag format and `## 6.0.0` changelog heading, checks the four signing secrets, and validates the keystore alias.
5. It builds signed APKs for `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`, plus a universal APK; verifies each packaged runtime; creates SHA-256 checksums; and publishes the GitHub Release.

The generic `Nexo-v6.0.0.apk` is the ARM64 APK. Use `Nexo-v6.0.0-universal.apk` when a universal package is needed.

## App identity and versioning

- Production `applicationId` must remain `com.nexo.nexo_vpn`.
- Debug builds use `com.nexo.nexo_vpn.native` and are separate from the production install.
- The release workflow derives the version name from the tag and sets `versionCode = GITHUB_RUN_NUMBER + 35`. Android requires a strictly higher versionCode for an in-place update; confirm it exceeds the versionCode installed on the target device before publishing.
- The Gradle fallback version for this stable candidate is `6.0.0` / `58`; the release workflow's explicit versionCode overrides this fallback.
- Never reuse `v6.0.0` for a different source commit.

## Scope and limitations

Nexo currently uses Xray/libXray as its sole VPN engine. A successful build validates compilation, automated tests and packaged runtime assets; it does not establish production VPN acceptance. The recovery/TUN teardown path and Always-on/Lockdown behavior require explicit device-level verification before describing the release as leak-resistant or fully supported.
