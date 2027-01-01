# Releasing Nexo

Nexo is a Native Android Kotlin + Jetpack Compose application. Releases are created only through the manual **Nexo Android Release** workflow on `main`.

## Current release baseline

The latest published stable release is **v6.2.0**. The previous `v6.2.0-beta.2` candidate was superseded by that stable release; it is not the active candidate. No next beta candidate is declared in this document.

For the next release:

1. Prepare and merge a focused release-preparation PR into `main`.
2. Build and install the exact merged `main` revision manually.
3. Validate the changed features plus VPN connect/disconnect, existing profiles/settings, and relevant GeoData behavior.
4. After the required device acceptance passes, open **Actions → Nexo Android Release → Run workflow** on `main`, choose `release_channel=beta` or `stable`, and provide the new, unique `release_tag` (for example, `vX.Y.Z-beta.N` or `vX.Y.Z`).
5. The workflow runs repository validation, signs ABI-specific and universal APKs, verifies packaged runtime assets and signatures, calculates SHA-256 checksums, and publishes the selected release. It is not a dry run.

The workflow derives the version name from the tag. Its generated versionCode is `GITHUB_RUN_NUMBER + 1000`; verify that it is greater than every versionCode already published before release. Never reuse a published tag for a different commit.

## Permanent Android signing

Configure these repository secrets under **Settings → Secrets and variables → Actions**:

| Secret | Value |
| --- | --- |
| `NEXO_UPLOAD_KEYSTORE_BASE64` | Base64-encoded permanent keystore bytes |
| `NEXO_KEYSTORE_PASSWORD` | Keystore password |
| `NEXO_KEY_ALIAS` | Alias of the signing key |
| `NEXO_KEY_PASSWORD` | Key password |

Use the same permanent signing key as previous Nexo releases. Back up the keystore and passwords securely. Never commit the keystore or `key.properties`.

## APK assets

The release includes `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`, a universal APK, and `SHA256SUMS.txt`. The generic `Nexo-vX.Y.Z.apk` asset is the ARM64 APK.

## App identity and platform

- Production `applicationId`: `com.nexo.nexo_vpn` (must not change).
- Debug builds use `com.nexo.nexo_vpn.native`.
- Android 12 (API 31) or newer is required.
- Preserve the existing production signing identity for in-place updates.

## Stable publishing

Stable publication is separate from beta validation. Select `release_channel=stable` and confirm physical-device VPN, DNS, network-handover and no-leak acceptance only after those checks have actually passed. The workflow publishes automatically after validation succeeds; it is not a dry run.

A green build is not proof of VPN reliability or leak prevention. Real-device traffic, DNS, IPv4/IPv6, routing, network handover and no-leak behavior require physical-device acceptance.
