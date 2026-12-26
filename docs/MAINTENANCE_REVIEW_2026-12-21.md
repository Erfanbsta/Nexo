# Nexo Repository Maintenance Review

> Historical snapshot from the earlier Flutter-era baseline. Its phase gates, active runtime and workflow descriptions are not current. Use [README](../README.md), [Native dependency inventory](DEPENDENCIES.md), and [current cleanup review](REPOSITORY_CLEANUP_REVIEW_2026-12-26.md) instead.

> Historical snapshot from the earlier 4.0.0+29 / PR #140 baseline. Its phase-gate and workflow descriptions are not current after PRs #161–#172. See [current roadmap and 4.1.1 pre-test audit](ROADMAP_AND_4.1.1_PRETEST_AUDIT.md) for the latest code, CI, migration and release-workflow status.

**Review baseline:** `main` at `a6ff2c47a745f7be290a9fb212194dca7c0b5d7a`  
**Review date:** 2026-12-21  
**Scope:** Flutter/Dart source, service boundaries, persistence, parser/subscription logic, VPN lifecycle, tests, generated Android integration, CI/release workflow and migration readiness.  
**Limitations:** Static GitHub source/workflow review. No local Flutter SDK execution, physical Android device, traffic-leak test, current OSV/CVE scan or native binary audit was available in this review.

## Current baseline and CI evidence

- App version: `4.0.0+29`.
- Current main commit includes merged PRs #139 and #140 (Phase 0 audit/dependency documentation refresh and audit completion).
- Main Android Build run 519 completed successfully after PR #140 was merged. It passed analysis, Flutter tests, Android generation/configuration, manifest checks and VPN doctor; as a push run it did not build an APK or publish a release.
- [PR validation run 516](https://github.com/Erfanbsta/Nexo/actions/runs/50681651844) also passed, including the unsigned Release-variant APK build.
- The repository has 35 test files and no dedicated `integration_test/` directory.
- No generated Android project files or Kotlin app sources are tracked; CI creates the Android project from Flutter 3.50.3.

## Architecture observations

### Home screen responsibility

`lib/screens/nexo_home_page.dart` still combines lifecycle setup, deep-link queue processing, profile persistence/recovery, import, subscription refresh, VPN actions, delay probes, settings callbacks and UI composition.

**Recommendation:** In stabilization, avoid moving code without first adding behavior tests. Extract cohesive use cases and state owners in small slices; preserve the public behavior and storage model.

### VPN lifecycle and engine boundary

`VpnService` wraps the pinned `flutter_vless` engine behind `VpnEngine` and `VpnConnectionPort`. It waits for native CONNECTED/DISCONNECTED events, serializes operations and does not treat a stop command or timeout as proof the tunnel has stopped.

**Still needs:** physical validation of long sessions, process/activity recreation, sleep/wake, network transitions, Always-on/lockdown, DNS, IPv4/IPv6, real traffic routing and leak behavior.

### Native migration readiness

The current Android VPN service and Xray runtime are supplied by `flutter_vless 1.1.8+1`; the README identifies the native Xray core as v26.11.9. The repository has no checked-in Android/Kotlin app implementation. The migration must therefore establish whether the exact native artifacts expose a supported API for starting Xray, obtaining/owning the TUN file descriptor, stopping cleanly and packaging all required ABIs. This must be proven with a small Kotlin PoC before replacing the engine or removing Flutter.

## Storage and data safety

Encrypted storage and legacy migration verification are present. Unreadable profile payloads are preserved in an encrypted backup before the app returns an empty/partial list.

**Still needs:** backup-write failure, corrupt backup, repeated restore, interrupted save and selected-ID write failure tests. The profile list and selected profile ID are written separately; verify rollback/consistency when the second write fails. Keep existing data compatibility as a release blocker for any storage change.

## Parser, subscription and network safety

The parser validates supported formats and generated Xray JSON shape. Subscription fetches apply HTTPS-by-default, explicit HTTP consent, redirect constraints, URL userinfo rejection, bounded response size, timeouts and host-scoped certificate bypass. Reconciliation rejects empty/large-shrink results and preserves local metadata conservatively.

**Still needs:** partially valid bulk-import fixtures, encoding boundaries, duplicate canonical identities, redirect loops and cross-host certificate behavior. Verify provider failures cannot cause unintended deletion.

## Android build and repository automation

- The Android project is generated in CI, then scripts configure deep links, package visibility, app branding and plugin integration.
- Deep-link and File Picker patch idempotence are checked in CI. The File Picker workaround is pinned to version 11.0.3 and expected source text; notification patching is also dependent on upstream source markers.
- The merged manifest is checked for narrow launcher package visibility and camera permission.
- Branch protection is currently disabled and no required status checks are configured.
- The lockfile refresh workflow has a write-enabled job that commits directly to `main` after validation instead of opening a PR.
- Every PR currently runs the full validation pipeline even for documentation-only changes. This is robust but may be more CI than needed for docs-only edits.

No workflow, repository setting, dependency, signing or runtime code was changed in this review.

## Security review boundary

Source review covered secure storage/migration, Android backup disabling, subscription transport policy, logging/error sanitization, package visibility and release secret handling. This is not a complete security audit: no current OSV/CVE scan, Dependabot alert review, third-party native binary audit, penetration test or traffic-leak test was run. The native dependency's own logging and binary behavior remain external to the reviewed Dart source.

## Phase 0 status

**Static source and CI review: complete. Phase 0 gate: still open.**

Outstanding before Phase 0 closure:
1. Owner-run target-device VPN and upgrade matrix.
2. Current dependency advisory and pinned native Xray/plugin artifact review.
3. Documented native Xray/TUN-FD integration feasibility and PoC acceptance criteria.
4. An agreed plan for branch protection and the lockfile workflow's direct-to-main write.

Phase 1 must not start solely because the documentation PR has merged.


## Closeout follow-up — 2026-12-21

- PR #140 is merged. Post-merge main run 519 completed successfully for analysis, tests, Android generation/configuration, manifest checks and VPN doctor; it did not build an APK or publish a release.
- A targeted public-advisory spot-check found Xray-core 26.11.9 is beyond the fixed floor 26.7.11 for GHSA-5wf9-h793-w73c, and file_picker 11.0.3 is beyond CVE-2026-38093's affected range through 10.3.10.
- mobile_scanner upstream GitHub has a v7.5.2 CameraX stop/dispose fix, but Pub.dev still listed 7.5.1 as latest stable at the time checked. Do not force an unpublished package version into the lockfile; revisit when published.
- Upstream flutter_vless documentation describes the separate Xray Android Maven AAR, native libraries, and socket-based TUN-FD transfer. This supports a Kotlin PoC investigation but does not yet prove a supported standalone Kotlin API.
- The advisory review is targeted only; no full lockfile/SBOM scan, native binary checksum audit, physical-device test or traffic-leak test is claimed.

Phase 0 remains open pending the owner device matrix, full dependency/native artifact review, and an explicit decision on branch protection plus direct-to-main lockfile automation. Recommended governance: require successful code CI on main and make lockfile refresh propose a PR rather than pushing directly.
