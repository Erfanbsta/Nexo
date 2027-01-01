# Nexo Development Workflow

This document defines the repeatable engineering process for Nexo. The compatibility ledger is `XRAY_COMPATIBILITY_MATRIX.md`; the technical roadmap and release gates live in `MASTER_DEVELOPMENT_PLAN.md`.

## 1. Fixed project constraints

- Native Android only: Kotlin + Jetpack Compose; English-only application UI.
- Xray/libXray is the only engine in scope.
- Preserve `com.nexo.nexo_vpn`, the permanent signing identity, in-place update compatibility, encrypted profile data and database migration history.
- Do not add Flutter, sing-box, v2fly, SSH, root/iptables mode or another engine without a separately approved scope change. MasterDNS is already approved as a companion fallback transport and must retain the existing single VPN/TUN owner.
- Do not remove or revive legacy runtime components without a complete reference, lifecycle and migration audit.
- Do not change existing UI animations or unrelated behavior as part of protocol work.

## 2. Start-of-work preflight

Before opening a feature branch:

1. Read the latest `main` SHA and inspect open PRs that touch the same files.
2. Check the most recent successful Native Android workflow run and confirm it tested the exact main SHA.
3. If the baseline is red or stale, fix/validate the baseline before feature expansion.
4. Confirm the pinned libXray version, archive checksum and embedded Xray-core commit from `docs/NATIVE_LIBXRAY_RUNTIME_PROVENANCE.md`.
5. Review the relevant upstream config/parser/schema at that exact Xray-core commit. Never infer support from a different version or from another client's URI conventions.

The current `Nexo Android` workflow is manually dispatched. A PR does not automatically run the build workflow. Record this accurately; do not claim a build or test ran unless a corresponding result exists.

## 3. Capability implementation path

Every imported capability must be traced through the full path:

1. **Import:** URI/raw-config parsing, bounds, duplicate handling and secret-safe errors.
2. **Domain:** typed representation or intentionally preserved raw payload.
3. **Conversion:** exact pinned Xray JSON schema; no silently dropped fields.
4. **Resolution:** every accepted share-link scheme reaches the intended converter.
5. **Assembly:** canonical session config, routing, DNS, TUN and local policy.
6. **Runtime config-test:** the exact packaged libXray `testXray` call accepts the prepared config.
7. **Android runtime:** socket protection, TUN ownership, start/stop, readiness and recovery.
8. **Device acceptance:** real traffic, DNS, IPv4/IPv6, UDP and leak-boundary tests.

A parser or converter unit test does not prove runtime support. A successful config-test does not prove a live connection. A live connection does not prove DNS, IPv6, routing or no-leak behavior.

## 4. Evidence and compatibility status

Use only the status taxonomy in `MASTER_DEVELOPMENT_PLAN.md`:

- **Not audited:** pinned source/schema behavior has not been established.
- **Import-supported:** the representation is parsed/converted, but exact pinned runtime config-test evidence is not recorded.
- **Runtime-supported:** the exact canonical fixture passes the pinned Xray runtime config-test.
- **Device-verified:** the exact capability has passed a dated physical-device test.
- **Unsupported / intentionally rejected:** Nexo deliberately rejects it with a clear reason.

For every changed matrix row, record:

- exact pinned upstream source/schema path;
- Nexo import/converter/resolver/assembly paths;
- positive and negative tests;
- canonical fixture ID and runtime config-test result;
- device/Android version/ABI/network/date/result when device-tested;
- any security, persistence, migration or rollback impact.

Never mark a capability Device-verified based on CI, emulator-only parsing, or a successful config-test.

## 5. Pull-request rules

- One PR should solve one coherent engineering problem.
- Keep protocol/converter work separate from runtime lifecycle, UI, release and cleanup changes.
- Prefer independent PRs. If a dependency requires stacking, set the dependent PR's base to the prerequisite branch, document merge order, and retarget it to `main` after the prerequisite merges.
- Update `docs/XRAY_COMPATIBILITY_MATRIX.md` and `docs/MASTER_DEVELOPMENT_PLAN.md` when evidence or phase status changes.
- Include source evidence, positive/negative tests, exact commands actually run, exact commit SHA, config-test status and device-test status.
- Do not add secrets, credentials, full subscription URLs or production profile JSON to code, fixtures, logs, screenshots or PR discussions.
- Never disable a failing test to make CI green. Fix the root cause or document a justified unsupported case.
- Do not claim a PR has passed CI when the workflow was not run.

## 6. Validation sequence

For the final Native Android validation run, use the repository workflow so the checks remain consistent:

1. Repository Native-only guard.
2. Java 17 / Gradle setup.
3. Debug APK assembly.
4. APK runtime and merged-manifest verification.
5. Deep-link and package-visibility verification.
6. All Native JVM unit tests, with failure details retained in the job log.
7. For converter, config-assembly or engine-schema changes, run `./gradlew :app:connectedDebugAndroidTest` on an Android device/emulator. The pinned libXray golden tests call the packaged `testXray` API; they validate config parsing only, not VPN traffic.

The manual workflow does not upload debug APKs or test reports as Actions artifacts. The user may run the final build after the planned PRs are merged. Until then, do not trigger or claim a final build.

When a PR changes engine configuration, require the exact packaged libXray config-test in the active app path. The connected instrumentation suite is separate from the current manually dispatched build workflow and must be run on a device/emulator. When a PR changes Android runtime/TUN behavior, require physical-device traffic testing before any Device-verified or release claim.

## 7. Merge and release ownership

- The assistant may prepare branches, code, tests, documentation and PRs.
- The repository owner reviews and merges PRs.
- Never merge a PR, create a release tag, sign, publish a GitHub Release or distribute an APK without explicit user approval.
- The final release must pass the device checks in `docs/RELEASING.md`, preserve the permanent signing key and installed user data, and satisfy its Stable/Beta gates.
- A green build is necessary but not sufficient for a stable VPN release.

## 8. Completion definition

The development plan is not complete merely because every protocol name appears in a menu or matrix. Completion requires:

- every relevant Xray outbound, transport, security layer and advanced setting audited against the pinned source;
- every accepted import format resolved or explicitly rejected;
- golden fixtures and positive/negative tests;
- exact pinned libXray config-test evidence;
- no silent loss of provider settings;
- verified Android socket/TUN/session ownership;
- physical-device traffic, DNS, routing, IPv4/IPv6, handover and no-leak evidence;
- signed in-place update and data-preservation acceptance;
- explicit release approval.

The compatibility matrix must remain honest about gaps. Unsupported or unaudited capabilities are not failures of documentation; they are explicit work items that prevent false support claims.
