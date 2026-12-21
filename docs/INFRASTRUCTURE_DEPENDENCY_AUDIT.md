# Nexo Infrastructure & Dependency Audit — Corrective Baseline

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
