# Releasing Nexo

Nexo is a Native Android Kotlin + Jetpack Compose application. Releases are created only through the manual **Nexo Android Release** workflow on `main`.

## Current release baseline

The latest published stable release is **v6.2.0**. The next prepared candidate is **v6.3.0-beta.5**; its tag has not been created or published. It is a pre-release for focused compatibility and physical-device acceptance, not a stable-readiness claim.

For the prepared beta candidate:

1. Merge the focused `6.3.0-beta.5` preparation PR into `main`.
2. Build and install that exact merged revision manually; run the beta smoke checks in `RELEASE_CANDIDATE_CHECKLIST.md`.
3. Exercise the changed import, subscription, editor and Settings paths, then record device/runtime limitations rather than promoting unverified compatibility claims.
4. When explicitly approved, open **Actions → Nexo Android Release → Run workflow** on `main`, select `release_channel=beta`, and use the unique tag `v6.3.0-beta.5`. Use `publish_release=false` for a validation-only workflow run; this does not publish a GitHub Release.
5. Publish the beta only after reviewing the signed APKs, package identity, signing identity, versionCode and checksums. Beta publication does not waive the remaining stable-release gates.

For a future stable release, complete the full device acceptance, dependency/SBOM, security and licensing gates before selecting `release_channel=stable`. The release workflow is not a dry run when `publish_release=true`.

The workflow derives the release version name from the tag. Its generated versionCode is `GITHUB_RUN_NUMBER + 1000`; verify that it is greater than every versionCode already published before release. Never reuse a published tag for a different commit.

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
