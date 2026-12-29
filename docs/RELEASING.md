# Releasing Nexo 6.1.0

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

## Second beta: 6.1.0-beta.2

1. Merge the reviewed beta-preparation PR into `main`.
2. Open **Actions → Nexo Android → Run workflow** on that exact `main` commit.
3. For validation only, keep `publish_release=false`, select `release_channel=beta`, and set `release_tag=v6.1.0-beta.2`.
4. Confirm the debug build, repository/runtime checks, manifest checks and Native unit tests all pass.
5. Test the candidate on a physical Android 12+ device before distributing the beta.

The validation workflow does not upload APKs or test reports as Actions artifacts.

## Publish beta

After validation, run the same workflow on the exact reviewed commit with:

- `publish_release=true`
- `release_channel=beta`
- `release_tag=v6.1.0-beta.2`
- `stable_device_acceptance_confirmed=false` (the Stable-only gate does not apply to beta)

The workflow verifies the beta tag format and the matching `## 6.1.0-beta.2` changelog heading, checks the four signing secrets, validates the keystore alias, builds signed APKs for `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` plus a universal APK, verifies packaged runtime assets, creates SHA-256 checksums, and publishes the GitHub pre-release.

The generic `Nexo-v6.1.0-beta.2.apk` is the ARM64 APK. Use `Nexo-v6.1.0-beta.2-universal.apk` when a universal package is needed.

## Physical-device acceptance

A green build is not proof of VPN reliability or leak prevention. For beta acceptance, verify:

- Install/update over the existing Nexo installation using the same signing key; profiles, subscriptions and settings remain intact.
- VPN consent, connect/disconnect, repeated cycles, foreground notification and process/activity lifecycle.
- Real routed traffic and DNS behavior; check IPv4 and IPv6, custom DNS, routing rules and per-app exclusions.
- Wi-Fi ↔ mobile handover, airplane mode, offline/online, sleep/wake, revoke/restart and long-running sessions.
- Recovery behavior after repeated health failures: the TUN is retained, the app reports interruption, and explicit reconnect cleans up the old session before starting a new one. Use a controlled leak test or packet capture; app logs alone are insufficient.
- Haptic feedback occurs once after the full ping batch—not once per config—and once after successful VPN connection.
- Navigation direction, Back behavior, Animations preference and performance on a lower-powered device.
- Android Always-on VPN and Lockdown behavior. If unsupported, document that limitation clearly and do not imply support.

The Stable workflow still requires `stable_device_acceptance_confirmed=true` before publishing Stable. Set it only after the complete physical-device VPN, DNS, network-handover and no-leak checklist has actually been completed and accepted.

## App identity and versioning

- Production `applicationId` must remain `com.nexo.nexo_vpn`.
- Debug builds use `com.nexo.nexo_vpn.native` and are separate from the production install.
- Android 12 (API 31) is the minimum supported version; Android 11 and older cannot install or update this version.
- The beta Gradle fallback is `6.1.0-beta.2` / versionCode `60`.
- The release workflow derives the version name from the tag and sets `versionCode = GITHUB_RUN_NUMBER + 35`. Android requires a strictly higher versionCode for an in-place update; confirm it exceeds the versionCode installed on the target device before publishing.
- Never reuse `v6.1.0-beta.2` for a different source commit.

## Scope and limitations

Nexo currently uses Xray/libXray as its sole VPN engine. A successful build validates compilation, automated tests and packaged runtime assets; it does not establish production VPN acceptance. The recovery/TUN behavior, real-device no-leak behavior and Always-on/Lockdown support require explicit device-level verification before describing the release as leak-resistant or fully supported.
