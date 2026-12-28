# Pre-Master-Plan Project Review

**Review date:** 2026-12-29  
**Baseline:** `main` at the time of review  
**Purpose:** Establish a safe maintenance baseline before implementation of the newly agreed master development plan.

This is a repository and source-structure review, not a penetration test, exhaustive line-by-line audit, or device acceptance report. Findings must be distinguished from verified runtime behavior.

## Current project shape

- Native Android application: Kotlin + Jetpack Compose; Flutter/Dart build and application sources are absent.
- Product identity remains `com.nexo.nexo_vpn`; debug builds use a separate suffix.
- Current engine path is in-process libXray, with Android-owned VPN/TUN and protected sockets.
- Room-backed profile storage, encrypted profile data, migration/backup, profile import/export, subscription parsing, DNS/routing and app exclusions are active product responsibilities.
- A transitional legacy executable Xray/tun2socks/protected-socket implementation remains in the tree. It is not the current direct libXray engine path and must not be deleted piecemeal.
- The repo contains automated JVM tests, instrumentation tests, runtime/manifest verification scripts, Gradle dependency verification, release workflows and license notices.

## Verification evidence available at review time

- Latest GitHub Actions run inspected: run **#641**, commit `a7656d30f854f239cae7a983c83547b663515bb9`, completed successfully on 2026-12-28.
- This confirms the workflow's debug build, repository/runtime checks and unit-test job passed for that commit.
- It does **not** establish physical-device traffic, DNS correctness, IPv4/IPv6 behavior, long-run stability, battery behavior, Always-on/Lockdown recovery or leak-free network handover.
- No new build or device test was run as part of this review.

## Cleanup decisions

### Safe to keep; do not remove as “extra”

- Gradle wrapper and verification metadata: reproducible builds and dependency integrity.
- CI scripts and workflow validation: checks app identity, manifest/deep links, packaged runtime and tests.
- Database entities, migrations, migration fixtures, encrypted profile vault and backup code: installed-user data compatibility and recovery.
- Protocol/profile parsers, converters, validators and tests: different input formats and engine constraints require separate compatibility coverage.
- Runtime lifecycle, resource-owner, TUN FD, socket protection and DNS components: these are safety-critical ownership boundaries, not disposable boilerplate.
- Drawable/font assets and license/third-party notices: retain unless resource/source reachability and licensing review proves removal safe.
- Historical audit/provenance documents: retain for context but clearly label dated snapshots; current status belongs in README and the current review documents.

### Known maintenance risk

The legacy runtime/validator dependency cluster is still present. A safe retirement should be one cohesive change only after:
1. Identifying all remaining production consumers of the legacy AAR, executable and GeoIP/GeoSite assets.
2. Replacing executable-based config validation and legacy asset access with tested equivalents, or explicitly deciding to retain that contract.
3. Removing obsolete runtime classes, service wiring, assets, tests and contracts together—not deleting isolated files based on names.
4. Confirming the direct libXray path still passes startup, config validation, ping, TUN traffic and socket-protection tests on supported ABIs and a physical device.
5. Preserving app signing identity, Room migrations, encrypted profile compatibility and existing user data.

## Review conclusions / next maintenance gates

- No additional file was deleted solely because it looked old or large; this avoids breaking profile migration, VPN lifecycle or validation behavior.
- The next code-cleanup pass should use compiler/test feedback and repository-wide symbol/reference checks to remove proven unreachable declarations, redundant abstractions and stale imports in small batches.
- Bug-fix priority should be: VPN session start/stop/recovery and leak prevention; profile import/subscription correctness and secret handling; update/release/signing safety; then UI lifecycle and polish.
- Before the master plan starts adding capabilities, establish evidence for: clean build + unit tests, migration compatibility, supported-profile/config acceptance, physical-device connectivity and DNS/routing, reconnect/network handover, and release APK signing/ABI integrity.
- Keep the product scope explicit: Kotlin/Compose, Xray/libXray, one VPN service/TUN/session owner. No Flutter, second engine, SSH or MasterDNS is introduced by this maintenance review.

## Scope of this PR

This PR adds the dated review as a maintenance checkpoint. It does not delete uncertain legacy files, alter runtime behavior, change package/signing identity, migrate user data, or claim device acceptance. Follow-up code cleanup should be based on concrete findings and validated in separate reviewable changes.
