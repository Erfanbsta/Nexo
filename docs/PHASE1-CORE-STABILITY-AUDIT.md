# Nexo Phase 1 — Core Stability Audit

**Baseline:** v2.7.6+21  
**Audited commit:** 9734545be963c88e2211d470273eeb178b92d3f4  
**Scope:** Dart application, VPN lifecycle, configuration parsing/customization, storage, Android build workflow, and existing automated tests.  
**Purpose:** Establish a safe refactoring baseline; this report does not claim device-level validation.

## Current architecture

- `NexoHomePage` owns presentation state and coordinates storage, parsing, subscription refresh, server actions, ping, and VPN settings. This is the clearest refactoring hotspot; split by responsibility without changing behavior.
- `VpnService` encapsulates engine interaction and state transitions; `VpnConnectionController` is a UI-facing forwarding seam. Keep this boundary and strengthen its tests before reorganizing.
- `ConfigurationParserService`, `DnsProfileCustomizer`, `RoutingProfileCustomizer`, `PingProfileBuilder`, and `SubscriptionReconciler` already separate several domain responsibilities. Prefer improving their contracts over duplicating them in a new architecture.
- `StorageService` handles local profile and preference persistence. Storage migration and corruption recovery deserve dedicated tests before changing schemas.
- Settings pages use shared iOS-style components and tokens. A visual refresh should be incremental and preserve accessibility, readable system status-bar contrast, and existing preference behavior.

## Findings and risks

### P1 — VPN lifecycle requires broader deterministic tests
The service includes connection and stop timeouts, status-event-driven state transitions, serialized operations, cleanup after connection failure, and an explicit recovery action for an unconfirmed stop. These are safety-critical behaviors. Expand fake-engine tests for event ordering and timeout/error paths before refactoring:
- CONNECTED arriving late after a failed/timed-out start.
- DISCONNECTED arriving before or after stop() throws.
- CONNECTING/DISCONNECTING/DISCONNECTED sequences and duplicate events.
- Permission denial and initialization failure.
- Concurrent connect, disconnect, and delay-probe attempts.
- Dispose while callbacks or operations are pending.
- Recovery must never imply the Android tunnel is off without user confirmation.

### P1 — Real Delay terminology and semantics need validation
The app exposes per-server and active-connection delay calls through the plugin. Dart code documents a native HTTP probe, but repository-level tests cannot prove actual route semantics, probe endpoint, timeout, or device behavior. Keep the UI label honest and validate the plugin/native implementation and on-device results before promising a particular measurement.

### P1 — Configuration safety and protocol capability matrix
The parser delegates share-link interpretation and Xray configuration generation to `flutter_vless`. A scheme being recognized is not proof that every transport/security combination is supported. Add protocol-specific fixtures and malformed-input tests; ensure generated JSON is structurally validated and sensitive input/configuration is not written to logs or surfaced in errors.

### P1 — Subscription refresh data preservation
The reconciler rejects empty responses and suspicious large profile shrinkage, preserves metadata where identity is unambiguous, and maintains selection. Extend tests for duplicate names, changed URIs, partial/invalid responses, duplicate links, subscription removal, and selected-profile retention. Do not weaken shrink protection without an explicit user-facing confirmation strategy.

### P2 — Home screen is a refactoring hotspot
Move subscription workflows, server CRUD actions, ping coordination, and VPN settings persistence into small focused collaborators/controllers. Keep UI widgets declarative. Avoid a large one-shot rewrite or introducing layers that only forward calls.

### P2 — Storage resilience
Add tests for malformed persisted JSON, partial read failures, legacy values, secure-store/preferences fallback, duplicate profile IDs, and write failures. Avoid destructive “reset to defaults” behavior on a single failed read.

### P2 — Android manifest/build scripts are generated and patched in CI
The workflow creates the Android project and applies project-specific manifest, launcher, notification, package visibility, and signing changes. Current CI validates the resulting configuration and release builds. Improve scripts with idempotence checks and focused tests; preserve the stable package ID `com.nexo.nexo_vpn`, permanent signing key, backup policy, and narrow launcher visibility.

### P2 — Automated coverage is good but not end-to-end
Existing tests cover models, parser, DNS/routing, storage, subscriptions, VPN controller/service recovery, settings, and widgets. Flutter tests do not prove Android native VPN startup, background survival, notification rendering, DNS behavior, ABI compatibility, TLS trust dialogs, or upgrade/install-signature behavior. Keep device acceptance separate from CI claims.

## Recommended implementation sequence

1. Add focused VPN service fake-engine tests for missing state/event and timeout cases; run the full Flutter suite.
2. Add parser/subscription/storage edge-case tests based on the current contract.
3. Extract Home orchestration into small services/controllers in behavior-preserving commits.
4. Establish a protocol/transport/security capability matrix from the native plugin, then build Manual Config/Edit UI only for supported combinations.
5. Review and test real delay semantics, DNS/routing, and background lifecycle on Android.
6. Unify UI tokens and screens after the core boundaries are stable.
7. Run analyze, all Flutter tests, Android doctor/config verification, signed release workflow, and a device acceptance pass.

## Guardrails

- No app ID, signing-key, data-format, or stored-profile breaking changes without a migration plan.
- No claim of native/device validation from Flutter CI alone.
- Keep changes small, testable, and reversible; preserve v2.7.6 as the known-good release baseline.
- Do not add speculative protocol toggles that the native engine cannot execute.
