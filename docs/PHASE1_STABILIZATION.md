# Nexo Phase 1 — Stabilization

**Branch:** `phase1/stabilization`  
**Base:** `main` at `b07947bfbe93ca5b059f68d57e4f7ea281203e14`  
**Status:** In progress; not yet locally validated or ready for merge.

## Phase-level delivery workflow

- The full Android validation workflow is triggered by pushes to `main` and manual workflow dispatch, not pull-request updates.
- A successful phase merge runs Dart analysis, Flutter tests, generated Android setup, manifest/deep-link/package-visibility checks, VPN doctor, and one unsigned/debug-signed Release-variant APK compile.
- The integrated APK is uploaded as a short-lived smoke-test artifact; it is not production-signed and is not published as a release.
- The direct-to-main lockfile refresh workflow has been removed. Dependency changes must update `pubspec.yaml` and `pubspec.lock` together in the reviewed phase branch.
- This policy intentionally trades automatic pre-merge CI for a complete human review and focused local checks. The post-merge main run is the integration gate.

## Existing safeguards confirmed in the baseline

The source already contains several planned stabilization foundations:

- `NexoColors` is a `ThemeExtension` with light/dark tokens.
- Session duration formatting is centralized and emits `HH:MM:SS`.
- Share-link parsing preserves the original input in `rawInput`.
- Subscription reconciliation preserves profile identity only through exact generated configuration or a unique canonical share-link identity.
- Insecure HTTP/TLS consent is scoped to the exact unchanged generated configuration.
- QR scanning has a permission-denied state and an Android settings action.
- Secure-storage migration verifies the encrypted value before deleting legacy plaintext, and malformed profile payloads are retained in an encrypted recovery key.

## Changes in this phase branch

- Profile repository saves now capture the previous profile/selection snapshot and attempt to restore it if either persistence write fails.
- Stale selected-profile IDs are normalized to `null` rather than persisted alongside a profile list that does not contain them.
- Added regression tests for partial profile-save rollback, stale selection IDs, secure migration verification failure, and recovery-backup write failure.
- Added a subscription regression test ensuring insecure-consent flags do not transfer to a regenerated configuration.
- Updated repository guidance and README to describe phase-level CI and reviewed lockfile updates.
- Recorded owner authorization to proceed with Phase 1 while the Phase 0 device/security checks remain outstanding.

## Validation boundary and remaining work

- No local Flutter/Dart SDK test or Android build is claimed for this branch yet.
- The newly added regression tests must be run in the single integrated validation after the phase is merged.
- Before the phase is declared complete, review the full diff for formatting, analyzer warnings, test coverage, workflow syntax and dependency lockfile consistency.
- The Samsung / Android 17 device matrix, full lockfile/SBOM advisory scan and exact native Xray AAR/API review remain open risks. They are still required before native engine replacement and production release.
