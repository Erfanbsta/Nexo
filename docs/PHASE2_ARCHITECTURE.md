# Nexo Phase 2 — Architecture and Boundaries

**Branch:** `phase2/engine-neutral-settings-boundary` (final completion PR)  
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
- Moved `AppSettingsRepository` construction to the app composition root and injects the shared instance into `NexoHomePage`.
- Added a domain-facing settings repository contract and moved the settings snapshot into the domain layer; the contract contains only engine-neutral app preferences.
- Extracted `VlessOptions` persistence into a separate `VpnEngineOptionsRepository`, keeping the plugin type behind an engine-specific adapter and out of the app-settings domain contract.
- Kept secure-storage keys, serialized payloads, defaults and Nexo notification branding unchanged during the split.
- Added a contract assertion to the profile repository test suite.
- Updated Phase 0/1 closeout records to reflect the agreed deferral of physical-device checks and remaining security/governance risks.

## Current boundaries and known debt

| Area | Current owner | Phase 2 status |
|---|---|---|
| Profile persistence | `ServerProfileRepository` | Contract introduced and injected |
| App settings | `AppSettingsRepository` | Domain contract + injected data adapter; engine-neutral |
| Legacy VPN engine options | `VpnEngineOptionsRepository` | Isolated engine-specific adapter; `VlessOptions` stays outside domain |
| VPN lifecycle | `VpnConnectionController` / `VpnService` | Existing service seam; native adapter remains later work |
| Configuration parsing | `ConfigurationParserService` | Service boundary exists; parser behavior remains unchanged |
| Subscription reconciliation | `SubscriptionReconciler` | Pure-ish service boundary; identity rules remain unchanged |
| Home orchestration | `NexoHomePage` | Still coordinates feature flows; persistence and pure list/reconciliation logic are behind tested seams |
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
- The app settings adapter is constructed once at the composition root and injected through the domain contract.
- The domain app-settings contract and snapshot do not import Flutter or `flutter_vless` types.
- Legacy `VlessOptions` persistence is isolated behind `VpnEngineOptionsRepository`.
- No public GitHub Release is created by this phase.
- The Home screen remains an orchestration widget and is intentionally not rewritten wholesale in this phase. Its profile persistence, app settings, engine options, list filtering, parsing, subscription reconciliation and VPN lifecycle already have explicit seams. Further screen decomposition can proceed incrementally alongside feature work without blocking the native engine proof of concept.

## Deferred follow-up

The full dependency advisory/SBOM review, native Xray artifact verification and repository governance decision remain tracked risks from Phase 0. They are prerequisites for their corresponding later gates, not silently considered complete by this architecture work.
