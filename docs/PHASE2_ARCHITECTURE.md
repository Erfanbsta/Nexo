# Nexo Phase 2 — Architecture and Boundaries

**Branch:** `phase2/architecture-boundaries`  
**Intent:** Establish safe, incremental boundaries in the existing Flutter application before native Android migration. This phase is not a UI redesign and does not replace the VPN runtime.

## Why this phase exists

The Home screen remains a large stateful orchestration widget. It coordinates UI state, profile persistence, imports, subscriptions, VPN lifecycle, DNS/routing settings and delay checks. Rewriting it in one step would combine too many behavioral changes and make regressions difficult to isolate.

Phase 2 therefore introduces dependency seams first, preserves current behavior, and records the target architecture for later extractions.

## Dependency direction

The intended direction is:

```text
Presentation (screens/widgets)
        ↓
Application / domain contracts and models
        ↑
Data adapters (secure storage, preferences, parsers, subscription sources)
        ↓
Platform adapters (Flutter plugins / Android VPN bridge)
```

Rules:

1. Presentation code should depend on application-facing contracts, not storage implementation details.
2. Data adapters implement contracts and own serialization, secure-storage keys, migrations and rollback.
3. Platform-specific types should not leak into domain contracts. Existing `VlessOptions` usage is legacy integration debt and must be wrapped in an engine-neutral settings model before the native engine phase.
4. Do not move or rewrite parser, subscription or VPN lifecycle behavior unless a focused test protects the existing contract.
5. The app composition root is the only place that should select concrete persistence/platform adapters for injected dependencies.

## Delivered in this phase

- Added `ProfileRepository` and `ProfileSnapshot` under `lib/domain/repositories/`.
- Made `ServerProfileRepository` the data adapter implementing that contract; secure storage and rollback behavior remain in the adapter.
- Injected the profile contract into `NexoHomePage`; the app root constructs the concrete adapter.
- Moved `AppSettingsRepository` construction to the app composition root and injects the shared instance into `NexoHomePage`, avoiding screen-owned persistence adapter construction while preserving the existing settings snapshot and save semantics.
- Added a contract assertion to the profile repository test suite.
- Updated Phase 0/1 closeout records to reflect the agreed deferral of physical-device checks and remaining security/governance risks.

## Current boundaries and known debt

| Area | Current owner | Phase 2 status |
|---|---|---|
| Profile persistence | `ServerProfileRepository` | Contract introduced and injected |
| App settings | `AppSettingsRepository` | Composition-root injected; still contains legacy `VlessOptions` dependency |
| VPN lifecycle | `VpnConnectionController` / `VpnService` | Existing service seam; native adapter remains later work |
| Configuration parsing | `ConfigurationParserService` | Service boundary exists; parser behavior remains unchanged |
| Subscription reconciliation | `SubscriptionReconciler` | Pure-ish service boundary; identity rules remain unchanged |
| Home orchestration | `NexoHomePage` | Still oversized; incremental extraction remains required |
| UI state | Stateful widgets | Not yet moved to view models/controllers |

## Explicit non-goals

- No UI redesign, visual changes or feature removals.
- No change to profile formats, import support, subscription matching or VPN connection semantics.
- No Flutter-to-Kotlin migration in this phase.
- No new dependencies or state-management framework introduced merely for architectural fashion.
- No native Xray AAR integration before its separate artifact/API/license/checksum review.

## Validation and exit criteria

- Dart analysis and the full existing Flutter test suite pass in the post-merge main CI run.
- The profile repository contract is implemented by the production adapter and consumed through injection.
- The app settings adapter is constructed once at the composition root and injected into the Home screen.
- No public GitHub Release is created by this phase.
- The Home screen is not considered fully decomposed; the next phase should continue with a focused extraction only where it creates a reusable, testable boundary without changing behavior. The current `AppSettingsRepository` still exposes the legacy engine-specific `VlessOptions` snapshot; that type must not be promoted into a domain contract and remains to be isolated behind the future engine adapter.

## Deferred follow-up

The full dependency advisory/SBOM review, native Xray artifact verification and repository governance decision remain tracked risks from Phase 0. They are prerequisites for their corresponding later gates, not silently considered complete by this architecture work.
