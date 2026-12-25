# Contributing to Nexo

Thanks for helping improve Nexo. The repository is Native Android-only: Kotlin, Jetpack Compose and Gradle. Flutter/Dart application sources, manifests and build tooling are not part of the current project.

## Before opening a pull request

1. Search existing issues and pull requests to avoid duplicate work.
2. For substantial changes, open an issue or discussion first.
3. Create a topic branch from the latest main (for example, fix/..., feat/..., or chore/...).
4. Keep unrelated refactors out of behavior changes.
5. Never include real VPN profiles, subscription URLs, credentials, private keys, signing files, or generated secrets.

## Protected compatibility requirements

- Keep the production Android application ID `com.nexo.nexo_vpn`.
- Native debug builds use the `.native` application ID suffix so they can coexist with production installs.
- Do not change the permanent signing identity or release-signing workflow without maintainer approval.
- Keep durable Android source under `native-android/`; do not add a second root-level generated `android/` project.
- Do not reintroduce Dart files, Flutter manifests, Flutter-generated project metadata, or Flutter/Dart build commands.
- Keep user-facing app strings in English.
- Do not claim a connection, route, latency, speed, or traffic statistic unless it comes from the actual runtime.
- Do not copy code from v2rayNG or other projects with incompatible licenses.
- Do not add dependencies or perform major dependency upgrades without explaining the need and compatibility impact.
- Do not add a repository license file or change licensing without an explicit decision from the owner.

## Local validation

Requirements: Java 17, Android SDK/build tools and Gradle 9.8.1. The repository currently uses the installed Gradle CLI and does not commit a Gradle Wrapper. No Flutter or Dart SDK is required.

```bash
python3 scripts/verify_native_only_repository.py
cd native-android
gradle :app:assembleDebug --no-daemon
gradle :app:testDebugUnitTest --no-daemon
```

The Native debug APK uses application ID `com.nexo.nexo_vpn.native`. Release uses `com.nexo.nexo_vpn` and must be signed with the same permanent key to update an existing production installation. Keep that key safe; never replace it casually.

The manual **Nexo Android** GitHub Actions workflow is the canonical integrated build path. It checks the Native-only repository boundary, compiles Kotlin/Compose, verifies packaged Xray/tun2socks assets, runs JVM unit tests and only builds/publishes a signed release when the explicit release input is enabled.

## Phase-level integration and CI

- Develop a complete phase on one topic branch; do not create a pull request for every small commit or intermediate task.
- The repository build workflow is manual-only. Do not assume a push or PR update triggers a build.
- Before requesting review, run focused local checks that are practical and report exact results. Do not describe unrun commands as passing.
- If a manual integrated build fails, fix related failures together on a follow-up branch and validate the integrated result again.
- Keep manual release builds separate from ordinary development and do not publish a release without explicit approval.

## Pull request expectations

- Explain the user-visible or internal behavior changed and why.
- Include focused regression tests for bug fixes.
- Report the exact commands run and their actual outcomes.
- State whether a physical Android device was tested; include Android version and device when applicable.
- Call out migration, security, compatibility, and performance risks.
- Keep one coherent PR where practical; split only when reviewability or risk requires it.
- Wait for maintainer review. Do not merge, tag, or publish a release yourself unless explicitly authorized.
