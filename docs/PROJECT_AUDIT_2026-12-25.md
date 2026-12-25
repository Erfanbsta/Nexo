# Nexo Repository Audit — 2026-12-25

> Historical snapshot. This audit predates the Native-only cutover and subsequent workflow consolidation; its repository shape, runtime ownership and workflow findings are not the current source of truth. See the current README, Native-only boundary and infrastructure audit addendum.

**Reviewed baseline:** `main` at `2d2162048c075dbb146d0ab95ec5a576963f33cf` (PR #225 merge).  
**Review scope:** repository layout, Flutter/Native ownership boundary, Native VPN startup path, profile/subscription foundations, Android manifest/build identity, dependency/build workflows, and recent workflow outcomes.  
**Limit:** this is a source and workflow audit, not a physical-device VPN test, full transitive dependency/SBOM review, penetration test, or certification of live traffic.

## Repository shape

- Flutter/Dart remains the production app and the only accepted active VPN/TUN owner.
- `native-android/` contains the separate Kotlin + Jetpack Compose foundation, Room/DataStore storage, encrypted profile handling, migration, parsers, Xray configuration and process/TUN integration components, plus JVM and instrumentation tests.
- `native/` and `scripts/install_native_xray_poc.py` retain the original Xray process POC. The build workflow still invokes the installer, and historical documentation describes the POC. It is therefore not safe to delete as unused.
- `.github/workflows/native-android-foundation.yml` is manual-only. `build.yml` keeps stable/beta publication behind the explicit `publish_release` input.

## Confirmed findings

1. **Native service is not the production connection path.** `NativeXrayVpnService.onStartCommand(ACTION_START)` deliberately fails closed. The typed connection-session factory exists in `NexoAppContainer`, but the Native `MainActivity` does not yet expose the consent/bind/connect/disconnect flow. This is a deliberate safety gate, not a dead branch to remove or bypass.
2. **Do not remove Flutter yet.** The active Flutter UI, profile source of truth and VPN plugin remain necessary until Native traffic, DNS, IPv4/IPv6, routing, split tunneling, lifecycle recovery and no-leak behavior pass acceptance.
3. **Debug app identity needed isolation.** Before this audit, the Native debug APK used the production Flutter application ID `com.nexo.nexo_vpn`. That prevents side-by-side installation and risks replacing the installed Flutter app during testing. The current PR changes only the Native debug application ID to `com.nexo.nexo_vpn.native`; the production ID remains unchanged.
4. **Version identities still differ.** Flutter is `4.1.1+30`; Native is `4.0.0+29`. Do not align them speculatively: signing identity, update compatibility and the eventual cutover version need an explicit release decision.
5. **Room schema snapshots are absent.** KSP schema export is configured, but no committed `native-android/app/schemas` directory was present in the reviewed tree. Add reviewed snapshots before relying on future Room migrations.
6. **Native Gradle Wrapper is absent.** The manual Native workflow currently installs Gradle 8.13 explicitly. Do not hand-author wrapper files; generate and validate a real wrapper if the project adopts one.
7. **Supply-chain work remains open.** Existing Xray artifact hash/content checks are useful but do not replace full runtime provenance, tun2socks source/build provenance, SBOM/CVE review and complete redistribution/license review.
8. **No safe bulk deletion was established.** The old POC, scripts, docs, Flutter modules and migration code have live build, compatibility, rollback or documentation references. Removing them now would increase risk rather than simplify the project.

## Workflow evidence at the reviewed baseline

- Native Foundation run **#248** on `2d2162048c075dbb146d0ab95ec5a576963f33cf` completed successfully: Native debug compile, packaged Xray/tun2socks verification and Native JVM unit tests passed.
- Nexo Android Build run **#573** stopped at the intended stable-release guard because tag `v5.0.0` had no matching `CHANGELOG.md` section. It did not reach Flutter analysis, tests or APK compilation. The guard should not be bypassed by inventing release notes; add a reviewed version section only when a release candidate is actually prepared.
- Later Native Foundation runs #249/#250 were associated with non-main experimental commits, not the reviewed main snapshot. Their outcomes are not evidence of a main-branch regression.

## Changes in this audit PR

- Apply `.native` application ID suffix to Native debug builds, preserving the production application ID for a future approved cutover.
- Add a JVM regression test asserting the debug APK's application ID.
- Remove the superseded unreferenced Xray/tun2socks controller prototype stack and its obsolete tests.
- Refresh the runtime-contract, broker-protocol and feature-parity documentation to match the service-owned source path.
- Keep the existing safety boundary, Flutter production path, migration sources and POC tooling intact.

## Remaining acceptance gates

- Wire Activity-owned VPN consent, explicit service binding, session coordinator and user-visible connect/disconnect controls without creating a second VPN owner.
- Prove authenticated packet flow on real devices, including DNS, IPv4/IPv6, routes, per-app exclusions, network handover, stop/revoke, restart and no-leak behavior.
- Complete feature parity, Room schema snapshots, reproducible build entrypoint, version/update compatibility and supply-chain/license review.
- Keep Flutter and its source data until Native acceptance and an explicit cutover approval.
