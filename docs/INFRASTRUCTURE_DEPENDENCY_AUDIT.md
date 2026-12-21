# Nexo Infrastructure & Dependency Audit

## Purpose
Establish a documented, repeatable compatibility and maintenance baseline before continuing major feature migration. This checklist is a tracked audit plan, not a claim that every toolchain component has already been exhaustively verified or upgraded.

## Current known baseline (from repository workflows/configuration)

- Native Android foundation CI uses Temurin JDK 17 and Gradle 8.13; preserve these until the AGP/Kotlin/Compose/Gradle compatibility matrix is checked and CI validates any proposed change.
- GitHub Actions in the Native Foundation workflow are being upgraded from v4 to v6 in PR #165. This updates action packages/runtime compatibility, not the app's Node dependency or Android toolchain.
- Flutter/Dart versions and dependency constraints are declared in project/workflow files and lockfile; verify exact resolved versions and supported ranges during audit rather than assuming latest is compatible.
- CI is the validation environment; developer/phone-side installation is not required for hosted workflow toolchain updates.

## Audit checklist

### Flutter / Dart
- Record Flutter channel/version and Dart SDK version used by CI and local project constraints.
- Check `pubspec.yaml`, `pubspec.lock`, outdated packages, discontinued packages, known advisories and minimum SDK constraints.
- Run format check, analyzer, unit/widget tests and the existing Android integration/build workflow.
- Upgrade dependencies in coherent batches; retain lockfile and test before merging.

### Native Android
- Record JDK, Gradle Wrapper/distribution, Android Gradle Plugin (AGP), Kotlin plugin, Compose compiler/plugin, Android compile/target/min SDK, Build Tools and NDK/CMake only where actually used.
- Validate official compatibility requirements across Gradle ↔ AGP ↔ JDK ↔ Kotlin ↔ Compose.
- Check repositories, dependency locking/verification options, plugin/dependency versions and Android manifest/build configuration.
- Run native assembleDebug and unit tests; verify any native Xray ABI assets and existing checks if relevant to changed build configuration.

### GitHub Actions / supply chain
- Review every workflow's action versions, Node runtime deprecation notices, permissions, triggers, secrets exposure, checkout persistence, artifact handling and release/publish behavior.
- Pin third-party actions to immutable commit SHAs where appropriate, with readable version comments and a deliberate update process; assess first-party actions and maintenance burden pragmatically.
- Keep CI workflows from publishing a public release unless explicitly approved. Confirm PR/main CI does not sign or publish release artifacts.
- Enable/verify Dependabot (or equivalent) for GitHub Actions and supported package ecosystems; review update PRs rather than auto-merging toolchain upgrades blindly.
- Consider dependency vulnerability/license checks and SBOM generation as a separate follow-up if compatible with project scope and CI cost.

### Security / reproducibility
- Review repository permissions and branch protections, workflow least privilege, dependency source integrity, secrets, signing credentials and build artifact provenance.
- Ensure lockfiles and wrapper configuration are committed where appropriate; document any CI-generated Android project or generated files that must remain untracked.
- Record known warnings and deferred technical debt with owner/next action.

## Completion gates

1. Capture actual versions and compatibility constraints in a version matrix.
2. Classify findings as urgent security, compatibility/build risk, maintenance warning, or optional modernization.
3. Apply only justified compatible updates in focused commits/PRs; avoid broad latest-version upgrades without evidence.
4. Run the applicable full CI checks after changes; no release publication.
5. Update this document with verified results, exact versions, test run links, and deferred items before calling the audit complete.

## Explicitly not covered by the current PR

This PR updates the Native Foundation workflow actions and adds this audit plan. It does not itself upgrade Flutter/Dart, Kotlin, AGP, Gradle, JDK, Android SDK, app dependencies, or conduct a full security audit. Those require inventory, compatibility review and test-backed follow-up changes.
