# Nexo Infrastructure & Dependency Audit — Corrective Baseline\n\n> Historical corrective record. Its initial CI failure analysis and baseline table describe the earlier PR #168–#170 mismatch; use the 2026-12-22 refresh below for current repository state.

Audit / corrective PR: 2026-12-21. Repository: `Erfanbsta/Nexo`.

This audit covers repository configuration and hosted CI logs. It is not a device test, VPN runtime certification, penetration test, or full supply-chain security audit.

## Root cause confirmed from main CI

Dependabot PRs #168–#170 were merged as separate changes:

- #168 updated Kotlin and Compose plugin 2.2.21 → 2.5.0, KSP 2.2.21-2.0.4 → 2.3.16, and several libraries.
- #169 updated Compose BOM 2025.11.00 → 2026.12.00.
- #170 updated AGP 8.13.2 → 9.5.3.
- Native Foundation workflow still installs Gradle 8.13 and uses JDK 17.

Native CI #8–#11 fails during AGP's Gradle version check. AGP 9.5.3 requires Gradle 9.6.0, while the workflow supplies 8.13. This is a toolchain configuration failure before app compilation; the concurrent Flutter Build #547–#550 runs passed.

## Corrective baseline in this PR

Restore the last CI-successful native toolchain/dependency baseline from Native Foundation #6:

| Component | Baseline |
|---|---|
| JDK | Temurin 17 |
| Gradle | 8.13 (explicitly installed by setup-gradle) |
| AGP | 8.13.2 |
| Kotlin Android plugin | 2.2.21 |
| Kotlin Compose plugin | 2.2.21 |
| KSP | 2.2.21-2.0.4 |
| Compose BOM | 2025.11.00 |
| Navigation Compose | 2.9.6 |
| Room runtime / KTX / compiler | 2.8.4 |
| Coroutines test | 1.10.2 |
| Android SDK levels | compileSdk 36 / targetSdk 35 / minSdk 23 |
| Java/Kotlin bytecode target | 17 |

This baseline was previously validated by Native Foundation run #6 on commit `760a2c30310529bac9461fb00e9790df5bc0ed05`. The current corrective PR must still be validated by fresh post-merge main CI before declaring the failure resolved.

## Dependabot guardrails

- Continue weekly monitoring for Flutter pub, native Gradle and GitHub Actions.
- Group compatible minor/patch Gradle updates.
- Ignore Gradle ecosystem major updates by default; a major toolchain change must be a manually coordinated upgrade PR with matching Gradle/JDK/AGP/Kotlin/KSP/Compose versions and green Native CI.
- Also ignore minor updates for Kotlin Android, Kotlin Compose plugin and KSP because compiler/plugin version changes need explicit compatibility validation.
- Dependabot only proposes PRs; do not auto-merge toolchain changes based on an individual dependency's green check.

## Release workflow safety

- Main push runs analysis/tests and builds/uploads the smoke-test APK artifact; it does not publish a GitHub Release.
- The manual Stable/Beta release workflow is preserved: choose `release_channel` (`stable` or `beta`), provide the appropriate `release_tag`, and explicitly set `publish_release: true` to build APKs with the permanent signing keystore and publish the GitHub Release.
- With the default `publish_release: false`, manual dispatch stays validation-only: it does not configure release signing, build production-signed APKs, upload release APKs, or publish a GitHub Release.
- The dedicated publish job also requires the same explicit input and receives `contents: write` only for that job.
- Main push CI never publishes a GitHub Release. No release was triggered by this corrective PR.

## Remaining technical debt (not claimed fixed)

1. Native Android project has no committed Gradle Wrapper; CI installs Gradle 8.13 explicitly. A real generated wrapper can improve local/CI reproducibility, but must be created and tested rather than hand-written.
2. Android SDK / Build Tools are not independently pinned to exact package revisions; AGP resolves tooling on the hosted runner.
3. Flutter is pinned in CI to stable 3.50.3, but local Flutter version consistency is not enforced by FVM or another developer setup manifest.
4. Main workflow still uses `subosito/flutter-action@v2`; monitor upstream and migrate deliberately if needed.
5. Xray PoC dependency verification is scoped to the Xray runtime and is not a complete verification policy for every dependency.
6. Full vulnerability/license scanning and SBOM generation are not yet integrated; choose tools and scope before adding to CI.
7. This work does not prove Native Xray is integrated into a live VPN, profile migration is complete, or VPN behavior is device-tested.

## Required validation after merge

- Native Foundation: `:app:assembleDebug` and `:app:testDebugUnitTest` pass.
- Main Flutter Build: analysis, Flutter tests, Android config, Xray verification and integrated smoke APK build pass.
- Confirm no GitHub Release is published.
- If either CI fails, inspect the exact failing step before another dependency/toolchain change.

## Audit status

The toolchain mismatch and automatic-major-update hazard are addressed by the changes in this PR. The audit is not considered validated until both post-merge workflows pass. The listed technical debt remains open and must not be represented as completed.
\n\n## Current repository refresh — 2026-12-22 (after PR #185)\n\nThis addendum supersedes historical version snapshots above where they differ. It is a GitHub source/workflow review, not a local build, device test, complete supply-chain scan or release certification.\n\n### Current checked-in Native baseline\n\n| Component | Current declaration | Note |\n|---|---|---|\n| JDK | 17 | CI toolchain baseline |\n| Gradle | 8.13 | Installed by Native Foundation workflow; no committed Gradle Wrapper |\n| AGP | 8.13.2 | Coordinated with Gradle 8.13 |\n| Kotlin Android / Compose | 2.2.21 | Keep paired and CI-tested |\n| KSP | 2.2.21-2.0.5 | Current value differs from historical 2.2.21-2.0.4 table |\n| Compose BOM | 2025.11.00 | Current value; do not update blindly |\n| Room runtime / KTX / compiler | 2.8.5 | Current value differs from historical 2.8.4 table |\n| Xray Android runtime | 26.11.9-protect1 | Maven artifact verification metadata records SHA-256 for AAR/POM/source/javadoc artifacts |\n| Android SDK levels | compileSdk 36 / targetSdk 35 / minSdk 23 | Current Native app config |\n| Bytecode target | Java/Kotlin 17 | Current Native app config |\n\n### App version metadata drift\n\n- Flutter `pubspec.yaml` declares `4.1.1+30`.\n- `native-android/app/build.gradle.kts` declares `versionName 4.0.0` and `versionCode 29`.\n- Native Foundation currently builds a test/foundation artifact, not a public production release. Do not silently adjust version metadata here; align it in a dedicated Native release/parity readiness change after artifact identity and upgrade policy are decided.\n\n### Low-risk infrastructure debt disposition\n\n1. **Gradle Wrapper:** still absent. A wrapper improves reproducibility, but must be generated using the selected Gradle distribution and validated in CI; do not hand-author wrapper files.\n2. **Exact Android SDK/Build Tools revisions:** not independently pinned. Review whether deterministic package revision pinning is practical with current AGP/runner; make it a separate tested infrastructure change.\n3. **Local Flutter toolchain:** CI pins Flutter 3.50.3, but repository has no FVM/toolchain manifest. A local setup file is a candidate follow-up, not included in this refresh.\n4. **GitHub Actions cache:** PR #184 introduced `gradle/actions/setup-gradle@v6` for Gradle cache handling; PR #185 added a manually dispatched Actions-cache cleanup workflow. Cleanup has to be explicitly run and is not part of ordinary build CI.\n5. **Artifact retention:** PR #183 reduced main APK artifact retention to 7 days and Native test APK retention to 3 days. This reduces future artifact storage; it does not clear existing artifacts or Actions cache.\n6. **Dependency security:** Xray artifacts have targeted checksum verification; all other dependency families are not covered by a complete SBOM/CVE/license scan. Do not claim full supply-chain validation.\n7. **Release safety:** ordinary main CI validates/builds test artifacts only; release signing/publishing remains behind explicit manual workflow input. This refresh does not dispatch a release.\n\n### Validation boundary\n\n- No dependency versions, lockfiles, Gradle/AGP/Kotlin settings, Android SDK levels, app runtime, VPN service, TUN ownership, release configuration or CI workflow behavior were changed by this documentation refresh.\n- Current Native Foundation and Main Build green runs are evidence of automated build/test status only; they do not establish live Native VPN operation, migration parity or device traffic correctness.\n- The manual Actions-cache cleanup workflow itself remains separately user-triggered and should be verified by its own run log.\n