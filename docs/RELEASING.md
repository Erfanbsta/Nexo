# Releasing Nexo 6.1.1

Nexo is a Native Android Kotlin + Jetpack Compose application. The manual **Nexo Android Release** workflow validates the repository, builds signed APKs, verifies them, and publishes the selected GitHub Release. For a beta, it publishes a GitHub pre-release.

## Permanent Android signing

Configure these repository secrets once under **Settings → Secrets and variables → Actions**:

| Secret | Value |
| --- | --- |
| `NEXO_UPLOAD_KEYSTORE_BASE64` | Base64-encoded permanent keystore bytes |
| `NEXO_KEYSTORE_PASSWORD` | Keystore password |
| `NEXO_KEY_ALIAS` | Alias of the signing key |
| `NEXO_KEY_PASSWORD` | Key password |

Use the same permanent signing key as previous production Nexo releases. Back up the keystore and passwords securely in at least two places. Never commit the keystore or `key.properties`, and never put secrets in issues or pull requests. Losing the key prevents in-place updates signed with it.

## Stable release: 6.1.1

1. Confirm the 6.1.1 overhaul, beta fixes and final release-preparation PRs are merged into `main`.
2. Confirm the exact `main` commit includes all accepted beta fixes and release metadata updates.
3. Open **Actions → Nexo Android Release → Run workflow** on `main`.
4. Select `release_channel=stable`.
5. Set `release_tag=v6.1.1`.
6. Set `stable_device_acceptance_confirmed=true` only after physical-device VPN, DNS, network-handover and leak-prevention acceptance has been completed.
7. Start the workflow only when the four permanent signing secrets are configured and the exact `main` commit is the one you intend to release.

The workflow first runs the reusable Android validation workflow (Native-only guard, debug APK assembly, packaged runtime and manifest verification, and JVM unit tests). It then signs release APKs for `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` and a universal package, verifies signatures and packaged runtime assets, creates SHA-256 checksums, and publishes the stable GitHub Release. **This workflow publishes automatically after validation succeeds; it is not a dry run.**

The release workflow derives the version name from the tag and generates a versionCode as `GITHUB_RUN_NUMBER + 66`, above the checked-in beta fallback of 66. Confirm the installed beta's actual versionCode before distributing the stable update; the generated stable code must be greater.

The generic `Nexo-v6.1.1.apk` is the ARM64 APK. Use `Nexo-v6.1.1-universal.apk` when a universal package is needed. The release also includes all ABI-specific APKs and `SHA256SUMS.txt`.

## Physical-device stable acceptance

A green build is not proof of VPN reliability or leak prevention. Before wider distribution, verify:

- Install/update over the existing Nexo installation using the same signing key; profiles, subscriptions and settings remain intact.
- VPN consent, connect/disconnect, repeated cycles, foreground notification and process/activity lifecycle.
- Real routed traffic and DNS behavior; check IPv4 and IPv6, custom DNS, routing rules and per-app exclusions.
- Wi-Fi ↔ mobile handover, airplane mode, offline/online, sleep/wake, revoke/restart and long-running sessions.
- Recovery behavior after repeated health failures and cleanup of previous TUN sessions.
- Haptic feedback, navigation direction, Back behavior, Animations preference and performance on a lower-powered device.
- Android Always-on VPN and Lockdown behavior. If unsupported, document that limitation clearly and do not imply support.

## App identity and versioning

- Production `applicationId` must remain `com.nexo.nexo_vpn`.
- Debug builds use `com.nexo.nexo_vpn.native` and are separate from the production install.
- Android 12 (API 31) or newer is the minimum supported version.
- The checked-in stable fallback is `6.1.1` / versionCode `67`; the release workflow supplies a higher versionCode derived from its run number.
- Never reuse a published beta tag for a different source commit.

## Scope and limitations

Nexo currently uses Xray/libXray as its sole VPN engine. Import/converter regression tests and a successful packaged libXray config-test do not prove a live VPN tunnel. Real-device traffic, DNS, IPv4/IPv6, routing, network handover and no-leak behavior still require physical-device acceptance before describing the release as production-ready.
