# ADR 0001: v2rayNG-inspired Native Android architecture

- Status: Accepted
- Date: 2026-12-25
- Reference: 2dust/v2rayNG architecture and public project documentation
- Decision owner: Nexo project

## Context

Nexo has a growing Kotlin/Compose Native module alongside the production Flutter application. The Native code already contains profile persistence, encrypted profile payloads, import/subscription parsing, Xray config conversion, process launchers, protected socket handling, TUN ownership, and session coordination. These responsibilities are present, but some are grouped by implementation history rather than a consistent application architecture.

The Native MainActivity currently coordinates navigation and also reaches into repositories, preferences, import/export and migration components. NexoAppContainer is a composition root, while NativeVpnSessionPreparationUseCase and NativeXrayVpnEngineAdapter are currently coupled to Xray-specific configuration/runtime types. The nativeengine package also contains both engine/core concerns and Android VpnService/session lifecycle concerns.

The v2rayNG project documents a separation between core, handler, service and UI, with persistence/configuration ownership kept out of screens. Nexo adopts those responsibility boundaries, not its source code or exact package names.

## Decision

Adopt a layered architecture with explicit dependency direction:

1. UI: Compose screens, navigation, ViewModels and UI state.
2. Handler/application: profile, subscription, settings and connection use cases; orchestration over repository and service/core interfaces.
3. Data: Room/DataStore repositories, encrypted secret storage, migration and persistence adapters.
4. Core: engine-neutral contracts and engine-specific implementations. Xray remains the first/initial engine.
5. Service: one Android VpnService and one TUN owner; foreground lifecycle, VPN consent/binding, protected sockets, network callbacks and rollback.
6. Platform: Android framework adapters used by application/service layers.

Dependency direction is UI -> application -> domain contracts; data/core/service implement or are invoked through those contracts. UI must not launch child processes, assemble raw engine JSON, own file descriptors or directly control TUN.

## Engine policy

The initial engine remains upstream Xray Core, but the current Flutter-derived Xray Android artifact is transitional. Nexo will build and own a standalone Android binding around a pinned upstream Xray Core revision, with its own narrow Kotlin manager/adapter and no Flutter plugin lifecycle dependency. This follows the CoreNativeManager-style responsibility boundary visible in v2rayNG without copying its source or consuming its generated AAR. Do not replace Xray with sing-box in this architecture baseline. A second engine is permitted only after a documented capability gap and comparative runtime, protocol, license, provenance and device-test evidence. SSH and MasterDNS remain future extensions, not part of this first implementation increment.

Engine interfaces must stay narrow: supported capabilities, config preparation/validation, start, readiness, stop and diagnostics. Do not build a generic plugin framework or speculative multi-engine registry before a second engine is approved.

## Service and traffic ownership

There is exactly one Native VpnService and one TUN descriptor owner. Engines receive the service-owned protected-socket and TUN integration through adapters; engines must not create their own VPN service or tunnel. The service startup is transactional and Connected is reported only after authenticated packet-path readiness.

NativeXrayVpnService.ACTION_START remains fail-closed until Activity-owned VPN consent, explicit service binding, connection commands and lifecycle handling are wired and tested. Flutter remains the only production VPN/TUN owner until Native real-device acceptance and explicit cutover approval.

## Current class ownership map

| Existing component | Target owner | Refactoring direction |
|---|---|---|
| MainActivity and Compose screens | UI | Keep navigation/rendering; move repository calls, import workflows and connection orchestration into ViewModels/use cases incrementally. |
| NexoAppContainer | composition root | Keep dependency construction only; avoid adding business behavior. |
| ProfileRepository, RoomProfileRepository, AppPreferencesRepository | data | Preserve repository contracts; add tests around storage and migrations. |
| NativeProfileImporter/Exporter, subscription parsers/fetcher | application + data adapters | Expose through use cases; keep parsing independent of Activity lifecycle. |
| NativeVpnSessionPreparationUseCase | application/core boundary | Split profile/policy preparation from Xray-specific config assembly as the first meaningful engine-boundary change. |
| NativeXrayConfigAssembler, NativeXrayConfigValidator, Nexo-owned Xray Core binding/manager and NativeXrayRuntimeLauncher | core/xray | Keep all Xray JSON, runtime ABI and process details here. |
| NativeXrayVpnEngineAdapter | core adapter | Implement the engine contract while delegating Android service ownership to the service layer. |
| NativeXrayVpnService, NativeVpnServiceBinding, NativeVpnSessionCoordinator | service | Own consent/binding lifecycle, TUN, foreground entry, transaction, readiness and teardown. |
| NativeProtectedSocketBroker, NativeTun2SocksFdHandoff, NativeTunInterfaceResource | service/platform runtime | Keep Android FD/protection/TUN operations out of UI and profile domain. |

This is an ownership map, not an instruction to move every file immediately. Package moves are deferred until tests and dependencies permit safe, reviewable changes.

## Consequences

- Existing Flutter production behavior and stored user data remain untouched.
- Xray remains the initial engine; no runtime replacement is bundled into this ADR.
- The architecture can admit another engine later without making the UI or profile store engine-specific.
- A green compile is not proof of VPN readiness; service, packet path, DNS, routing and device acceptance remain separate gates.
- The first code increment will audit the current Flutter-derived Xray AAR and pin a standalone upstream Xray Core Android binding strategy, then extract UI-owned profile/subscription orchestration into testable application use cases and separate engine-neutral session preparation from Xray config generation.
