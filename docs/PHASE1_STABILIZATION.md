# Nexo Phase 1 — Stabilization

**Branch:** `phase1/stabilization` plus corrective test-only PR #143  
**Final main commit:** `6764815eaca3c886f0ab0e72f5be51bc7e9b320c`  
**Status:** <strong>Closed for roadmap progression.</strong>

## Delivery and integration result

- PR #142 delivered the stabilization changes and phase-level CI policy.
- The post-merge run initially exposed one test-fixture issue in secure-storage migration verification. PR #143 corrected the fake secure store so it simulates a mismatch only after the encrypted write.
- [Main integration run #50688181726](https://github.com/Erfanbsta/Nexo/actions/runs/50688181726) passed.
- Dart analysis, Flutter tests, generated Android setup, manifest/package visibility checks, VPN doctor, integrated APK compilation and artifact upload succeeded.
- The GitHub Release job was skipped. No public release was created.
- The uploaded APK is a short-lived integration artifact, not a production-signed release.

## Stabilization outcomes

- Profile repository saves capture the previous profile/selection snapshot and attempt rollback if either persistence write fails.
- Stale selected-profile IDs are normalized to `null`.
- Regression tests cover partial profile-save rollback, stale selection IDs, secure migration verification failure, recovery-backup write failure, and subscription consent not transferring to regenerated configurations.
- Home screen persistence handling relies on the repository rollback boundary.
- The lockfile refresh workflow that wrote directly to `main` was removed; dependency changes must update `pubspec.yaml` and `pubspec.lock` together in a reviewed phase branch.
- Full CI remains limited to pushes to `main` and manual workflow dispatch, per the agreed workflow.

## Deferred risks (not Phase 1 blockers)

- Physical-device testing is intentionally deferred by owner decision.
- Full lockfile/SBOM advisory review remains outstanding.
- Native Xray AAR/API/checksum verification remains a prerequisite for the native-engine proof of concept.
- Branch-protection and repository-governance choices remain a documented follow-up.

These deferred items do not prevent proceeding to Phase 2. Phase 1 is considered closed for the current roadmap; its successful main integration run is the technical closeout evidence.
