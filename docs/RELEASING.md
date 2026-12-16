# Releasing Nexo VPN

This project publishes Android APK files through GitHub Actions. All release metadata and notes are maintained in English.

## One-time Android signing setup

Permanent Android signing is required before publishing the first public release. Without it, Android may reject an update because each temporary CI runner can generate a different debug signing key.

Create a dedicated upload keystore and add these repository Actions secrets under **Settings → Secrets and variables → Actions**:

| Secret | Value |
| --- | --- |
| `NEXO_UPLOAD_KEYSTORE_BASE64` | Base64-encoded contents of the upload keystore file |
| `NEXO_KEYSTORE_PASSWORD` | Keystore password |
| `NEXO_KEY_ALIAS` | Alias of the signing key |
| `NEXO_KEY_PASSWORD` | Password for the signing key |

Keep the keystore and passwords in a secure backup. Never commit the keystore, passwords, or `key.properties` to the repository. Do not send the keystore or passwords in chat.

Pull-request and manual builds use a temporary CI-only signing key to exercise the same Gradle release-signing configuration. Those test APKs are not suitable for update-over-install testing. A tag-based release build requires all four secrets and fails closed if any are missing; it will not publish an APK signed with a temporary key.

## Before creating a release

1. Merge the changes intended for the release into `main`.
2. Update the `version` value in `pubspec.yaml`.
   - Use `MAJOR.MINOR.PATCH+BUILD`, for example `2.1.0+3`.
   - The Git tag must match the version before the `+`, including the leading `v` (for example, `v2.1.0`).
3. Move the completed items from `[Unreleased]` in `CHANGELOG.md` into a new version section.
   - Use the heading format `## [2.1.0] - YYYY-MM-DD`.
   - Keep the new `[Unreleased]` section at the top.
4. Commit and merge the version and changelog update into `main`.

## Publish

Create and push an annotated tag pointing to the release commit:

```bash
git checkout main
git pull
git tag -a v2.1.0 -m "Nexo VPN v2.1.0"
git push origin v2.1.0
```

Replace `2.1.0` with the version in `pubspec.yaml`.

Pushing a `v*` tag starts the release workflow. It verifies that the tag matches the app version and that the changelog contains that version, configures the permanent signing key, then runs:

- Flutter static analysis
- Flutter tests
- Android VPN setup and doctor checks
- Signed release APK build

Only after the build succeeds, GitHub Actions creates the GitHub Release, generates release notes from merged pull requests, and attaches the APK as `Nexo-VPN-vX.Y.Z.apk`.

## Important

- Do not create the GitHub Release manually; the workflow publishes it after a successful build.
- A failed validation, missing signing secret, or failed build must never publish a release.
- Keep version numbers and changelog entries in sync.
- Pull request and manual builds continue to upload temporary workflow artifacts; only version tags publish permanent Releases.
