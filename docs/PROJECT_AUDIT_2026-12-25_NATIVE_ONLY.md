# Nexo Native Android Repository Review — 2026-12-25

**Reviewed baseline:** `main` at `8fad13a165d7c89d5642207875477d49552b5e65`.  
**Review result:** Repository-wide inventory and targeted static review of the Native app, VPN lifecycle, Xray/tun2socks process ownership, profile and subscription pipelines, migration/backup, manifest, build workflows, dependency metadata, scripts and automated tests. This is not a formal penetration test, a complete line-by-line certification, a resolved-dependency SBOM, or physical-device acceptance.

## Static inventory

- Inspected the current repository tree and scanned all 92 production Kotlin source files and all 67 Kotlin unit/instrumentation test files for common unsafe or stale patterns.
- Manually reviewed the key cross-component paths for Activity/session ownership, VPN service lifecycle, Xray/tun2socks startup and teardown, protected sockets, TUN descriptor handoff, DNS/routing, profile encryption, subscription fetching and migration backups.

## Corrections committed during this review

- Replaced deprecated `createTempDir()` calls in the three Native VPN/config unit-test files with `kotlin.io.path.createTempDirectory()`.
- Fixed the dependency inventory's Compose BOM version to match the actual Gradle declaration (`2026.09.00`).
- Added the supported `socks5://` deep-link scheme to the Native launcher Activity manifest.
- Reworked the deep-link and package-visibility verifiers to inspect the merged Native Android debug manifest under `native-android/app/build/intermediates`, rather than the removed Flutter `build/app` tree.
- Corrected package-visibility verification: the delegated Google Code Scanner must not require the app's CAMERA permission; broad package visibility permissions remain forbidden.
- Added unit tests for the manifest-verification rules and wired those tests plus both verifiers into the manual Native Android build workflow.
- Removed the obsolete Flutter-generated Android manifest patcher scripts and the superseded Flutter-era Xray POC installer, verifier and duplicate source/verification files; retained the POC document as clearly marked historical provenance.
- Added a recoverable cleanup action to the Home screen when a failed session still has an engine coordinator, plus a Disconnect action in the foreground notification as a fallback if the Activity is no longer available.
- Updated the foreground notification after the authenticated packet-path probe succeeds, so it no longer remains stuck on a preparation status.
- Fixed Activity/session closure so a pre-runtime preparation failure, or a service process that Android has already terminated, does not incorrectly block release of the service binding. A still-owned engine coordinator must continue to confirm teardown before unbinding.

## Architecture and safety observations

- The Native app now wires Activity-owned VPN consent, explicit service binding, profile preparation, the session coordinator and the service-owned Xray/tun2socks transaction.
- The app reports Connected only after the authenticated packet-path readiness probe succeeds; process launch, protection handshake and TUN-FD transfer alone are not treated as a successful tunnel.
- Startup, stop, revoke and service destruction use a single resource owner. The implicit service start action remains fail-closed; the bound, consent-checked coordinator is the intended startup path.
- Subscription fetching is HTTPS-only, rejects redirects, bounds response size and avoids persisting raw transport exception text that could contain URL tokens.
- Profile and subscription-source credentials are encrypted before persistence. The native runtime uses a pinned Xray AAR and explicit dependency verification for that artifact.
- Static searches did not surface active TODO/FIXME markers, GlobalScope usage, trust-all TLS implementations or application logging of profile credentials in the reviewed Native source.

## Remaining acceptance gates

1. **Build/test confirmation:** no GitHub Actions workflow was triggered as part of this review. Run the manual `Nexo Android` validation workflow on the latest `main`; keep `publish_release=false`. The new Python manifest tests, merged-manifest checks, APK runtime checks and Kotlin unit tests have not yet been executed against this commit.
2. **Device acceptance:** test VPN consent, real traffic, IPv4/IPv6, DNS, custom routing, app exclusions, network handover, automatic recovery, revoke/stop, process death and no-leak behavior on supported physical devices. A green build is not proof of a working or leak-free VPN.
3. **Room schema history:** schema export is configured, but reviewed Room schema snapshots are not yet committed. Generate them from the actual KSP/Room build and add migration tests before relying on future database upgrades.
4. **Supply chain:** current dependency verification intentionally trusts non-Xray artifacts broadly. Generate and review checksums for the exact resolved debug/release dependency graphs; complete transitive SBOM, vulnerability and license review before a production release.
5. **Runtime provenance:** the pinned Xray/tun2socks artifact has explicit hashes and ABI/package checks, but independent byte-for-byte download verification, complete notices review and reproducible producer build remain separate gates.
6. **Release compatibility:** preserve the production application ID and signing key. Validate upgrade behavior and versionCode against the currently installed production package before any public beta/stable publication.

## Build policy

The `Nexo Android` and Actions-storage cleanup workflows remain manual-only. This review did not start a build, create a release, upload artifacts or change signing material.


## Follow-up database migration guard — 2026-12-26

- Added a JVM regression test for the explicit Room 1→2 migration contract. It verifies the migration version boundary and the exact durable migration-record table columns/primary key emitted by the migration.
- This test guards the handwritten migration SQL against accidental drift, but it is not a substitute for a real SQLite/Room migration test or exported Room schema snapshots. Those remain required before a production release.
- The Room KSP schema export location is configured in `native-android/app/build.gradle.kts`; snapshots must be generated from the actual Gradle/KSP build rather than hand-authored.
