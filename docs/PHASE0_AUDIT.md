# Nexo Phase 0 — Repository Audit

**Audit date:** 2026-12-21  
**Audited baseline:** `main` at `1fcddb7bf42dcee18bff8bfe6aa0a51eacc73358` (Nexo `4.0.0+29`)  
**Scope:** GitHub source/tree inspection, current dependency manifests, project documentation and recent CI history. This is a static repository audit, not a penetration test, local Flutter build, traffic-leak test, or physical-device acceptance test.

## Executive summary

The current repository remains a Flutter/Dart Android VPN client. The latest main commit includes the settings-theme consistency and stale selected-profile reconciliation fixes merged in PR #138. The latest Android Build workflow for that exact commit completed successfully (run 515).

The repository has meaningful safety and regression guardrails: encrypted profile/settings persistence, malformed-data preservation, bounded subscription fetching, conservative subscription reconciliation, explicit VPN lifecycle states, and focused tests. No confirmed release-blocking defect was established by this bounded static review.

The highest-value remaining risks are device-dependent VPN lifecycle/network behavior, recoverability of encrypted storage backups, parser/subscription edge cases, and the size/responsibility concentration in the Home screen. These should be handled with focused tests and explicit acceptance criteria rather than broad rewrites.

## Repository baseline

- Repository: [Erfanbsta/Nexo](https://github.com/Erfanbsta/Nexo)
- Default branch: `main`
- Audited commit: `1fcddb7bf42dcee18bff8bfe6aa0a51eacc73358`
- App version: `4.0.0+29`
- Latest Android Build: [run 515](https://github.com/Erfanbsta/Nexo/actions/runs/50678911844) — completed successfully for the audited commit.
- Flutter Android project files are generated in CI; review therefore includes the generation and patch scripts plus their manifest/build verification rather than assuming a committed generated Android project is canonical.
- No branch cleanup, release creation, signing change, or runtime dependency upgrade is part of this audit refresh.

## Review coverage

- App entry point, Home screen and Settings navigation/presentation.
- VPN service/controller lifecycle and engine integration boundaries.
- Profile models, parser/import pathways and deep-link queue.
- Encrypted storage, settings repository and profile repository.
- Subscription download safeguards and profile reconciliation.
- DNS/routing customization and split-tunnel package discovery.
- Theme extension, shared settings widgets and Light/Dark semantic colors.
- `pubspec.yaml`, `pubspec.lock`, dependency inventory and relevant CI workflows/scripts.
- Existing service, parser, storage, reconciliation, routing and widget test inventory.
- Recent maintenance review and merged PR #138.

## Confirmed strengths

- Direct dependency constraints and resolved package versions are committed; CI uses lockfile enforcement.
- Profile/settings secrets are stored through `flutter_secure_storage`; non-secret preferences use `shared_preferences`.
- Storage migration verifies secure persistence before deleting legacy plaintext data. Unreadable/partially malformed profile payloads are preserved separately in encrypted storage rather than logged as plaintext.
- Subscription retrieval applies HTTPS-by-default policy, explicit HTTP consent, URL userinfo rejection, bounded response size, timeouts, redirect limits and host-scoped certificate-bypass consent.
- Reconciliation protects against empty refresh results and unexpectedly large profile shrinkage, while retaining local identity/metadata when matching is unambiguous.
- VPN state is represented explicitly and service/controller layers have operation guards and lifecycle regression tests.
- CI generates and validates Android build/manifest state; release publication is separated from ordinary main-branch changes.
- PR #138 unified remaining legacy Settings color usage with semantic theme tokens and fixed stale selected-profile ID handling during reconciliation. Its Android Build workflow passed on the resulting main commit.

## Findings and priorities

### High — VPN behavior requires physical-device validation

Unit/widget tests and CI cannot prove native Android VPN permission behavior, process/service recreation, event ordering, or actual traffic routing.

**Required manual matrix:** Android 17 on the target Samsung device; connect/disconnect and repeated reconnect; long-running sessions; screen-off/sleep/wake; app/activity/process recreation; Wi-Fi/mobile transitions; Always-on and lockdown VPN; DNS; IPv4/IPv6; split tunneling; delay measurement and notification consistency.

### High — Home screen remains a maintenance hotspot

`lib/screens/nexo_home_page.dart` still concentrates UI composition and orchestration across imports, deep links, profile persistence, subscriptions, VPN actions and delay probes. Existing repositories/services provide seams, but further extraction should be incremental and protected by behavior tests.

**Recommendation:** extract one cohesive responsibility at a time; avoid a large rewrite during the stabilization phase.

### Medium — Storage recovery needs explicit UX and failure-path coverage

Encrypted backup preservation is a good safeguard, but recovery and backup replacement behavior need tests for backup-write failure, restore failure, corrupt backup, repeated recovery, and interrupted saves involving profiles and selected ID. Decide explicitly how users can inspect/export/restore preserved data before changing storage semantics.

### Medium — Parser and subscription edge cases

Add fixtures for malformed and partially valid bulk imports, duplicate identities, encoding edge cases, redirect loops and cross-host certificate behavior. Verify provider failures never cause unintended deletion. Keep the current conservative reconciliation safeguards.

### Medium — Generated Android project and patch scripts

Because Android project files are generated in CI, Flutter/AGP/plugin upgrades must validate script idempotence, expected source markers, generated Gradle output and merged manifest. Keep scripts fail-closed when expected markers change.

### Low/Medium — Test quality

The repository already has broad unit/widget coverage. Prioritize race/disposal/failure-path cases, narrow-screen and large-text accessibility, and theme interaction rather than increasing test count without risk reduction.

### No confirmed blocker

No confirmed release-blocking defect was established in the static review. This is not evidence that no defects exist and does not replace device/network testing or a full security scan.

## Phase 0 exit assessment

| Area | Assessment |
|---|---|
| Repository structure and current baseline | Reviewed |
| Dependency manifest vs lockfile | Reconciled in this PR |
| Recent CI evidence | Latest main Android Build passed |
| Core source/service boundaries | Reviewed at a static level |
| Existing tests and guardrails | Reviewed |
| Local analyze/test/build in this session | Not run |
| Android 17 physical-device matrix | Not run; owner validation required |
| Full CVE/OSV scan and network leak test | Not run |

## Recommended next steps

1. Complete the Phase 0 documentation refresh and merge this docs-only PR.
2. Run the Phase 1 stabilization work as one coherent PR: targeted storage recovery tests, logging/privacy review, parser/reconciliation edge coverage, and quality/documentation cleanup.
3. Keep UI redesign and any engine migration out of Phase 1 unless a concrete blocker is discovered.
4. Before any engine or storage-format change, require compatibility fixtures and physical-device acceptance tests.

## Changes in this audit refresh

- Corrects the stale baseline from Nexo 3.2.0+25 to current main Nexo 4.0.0+29.
- Reconciles dependency inventory against the current manifest and lockfile.
- Records the current successful CI run and merged maintenance work.
- Documentation only: no application code, runtime dependency, lockfile, storage schema, application ID, signing configuration or release version is changed.
