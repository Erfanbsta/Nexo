# Nexo 5.0.0 — Consolidated Native Migration Audit & Work Plan

**Audit date:** 2026-12-22  
**Repository:** `Erfanbsta/Nexo`  
**Target:** Native Android Kotlin + Jetpack Compose app with production Xray connectivity, safe user-data migration, and a controlled Flutter retirement path.

> This is a source/workflow audit and implementation plan. It is not a device test, live VPN certification, penetration test, full dependency CVE/SBOM audit, or release approval.

## Non-negotiable architecture and release constraints

- Preserve `applicationId com.nexo.nexo_vpn`, signing identity, update compatibility, encrypted data, profile IDs, selected profile, and user settings.
- The existing Flutter/plugin implementation remains the only active Android `VpnService`/TUN owner until a Native replacement is fully integrated and accepted. Never start a second competing VPN service.
- Native Xray must be integrated directly through a supported Android native interface (JNI/AAR/gomobile/maintained equivalent), not Flutter as the runtime bridge.
- A packaged Xray executable, version probe, Kotlin UI, or successful CI build is not a live VPN. Require real TUN traffic, DNS/routing, lifecycle, recovery, and no-leak acceptance.
- Preserve Flutter and original user data until parity, verified backup/restore, rollback/recovery, and final acceptance are proven.
- Merge does not publish a release. Production release remains explicit and manual; ordinary CI builds test artifacts only.
- Device testing is deferred during implementation by user request, but remains a final required acceptance gate.

## Audit snapshot

### Current Flutter production path

- Flutter `pubspec.yaml` version: **4.1.1+30**.
- Flutter currently owns the app UI, profile/config parsing and VPN lifecycle via the existing `flutter_vless` integration.
- `VpnConnectionController` delegates lifecycle and metrics to `VpnService`; the service/plugin remains the actual tunnel owner.
- `ConfigurationParserService` delegates share-link and multi-format parsing/config generation to `FlutterVless`. Native cannot assume the existing Dart-generated configuration can be used unchanged until the format contract and compatibility tests are ported.
- Existing functionality to inventory and port: Home/connection state, profile list and import/export, subscriptions and refresh, settings/theme/localization, DNS, routing, split tunneling, delay tests, quick tile, deep links/share intents, QR scan, notifications, backup/recovery and storage behavior.

### Current Native Android foundation

- Kotlin + Jetpack Compose shell, navigation, settings/theme basics, Room profile metadata, DataStore preferences, encrypted profile payloads, profile CRUD/import/export/editor, subscription source management and bounded HTTPS fetch/review/import exist.
- Native legacy snapshot import has versioned parsing, preview/preflight, explicit consent, encrypted backup verification and Room transaction groundwork. It is not yet a complete Flutter-to-Native settings/subscription migration with durable cross-restart recovery.
- Xray Android runtime dependency is pinned and checksum verification metadata exists; `NativeXrayRuntimeProbe` only runs `libxray.so version`. It explicitly does not create a VpnService/TUN, run user configs, or carry traffic.
- Native Home explicitly states that Native VPN connection is not available and Flutter remains the active owner.
- Native feature parity matrix is intentionally conservative and should be kept current as features are added.

### Version/build/infrastructure findings

- Native `native-android/app/build.gradle.kts`: `versionName 4.0.0`, `versionCode 29`; Flutter is `4.1.1+30`. This drift must be resolved in the Native release-readiness stage, not by prematurely publishing a Native release.
- Native uses compileSdk 36, targetSdk 35, minSdk 23 and Java/Kotlin bytecode target 17.
- Native CI installs Gradle 8.13 and Java 17 explicitly. No committed Gradle Wrapper is present; do not hand-author wrapper files. Generate and validate a real wrapper if adopting it.
- Android SDK/Build Tools package revisions are not independently pinned.
- Xray artifacts have targeted strict checksum verification; that is not complete verification of all dependency families.
- Full SBOM, CVE, license and native binary provenance/ABI review remain open.
- Main CI builds a smoke/test APK; release signing/publishing is gated behind explicit manual workflow input.
- Artifact retention and manual Actions cache cleanup workflows already exist; do not recreate them. Cache cleanup does not delete workflow runs or automatically clear on each build.
- Latest workflow runs and failures must be rechecked before PR readiness; historical green runs only validate the code/toolchain at their specific SHA.

## Work already completed — do not duplicate

- Phases 0–4 initial Flutter stabilization, architecture boundaries and current-engine lifecycle encapsulation (not Native VPN cutover).
- Phase 5 Native module foundation: Compose, Room, DataStore, encrypted profile storage, navigation and Native test workflow.
- Phase 6 groundwork: profile snapshot codec/preflight, encrypted backup verification, migration screen/executor, Native import/export/edit, subscription source repository and fetch/review/import, Xray dependency and process probe.
- CI/toolchain coordination baseline and dependency verification for Xray runtime.
- Main APK and Native test artifact retention reduction, Gradle caching setup, manual Actions cache cleanup workflow.
- Documentation baseline and parity matrix; update rather than replace them.

## Consolidated Nexo 5.0.0 implementation sequence

### A. Complete source audit and contracts
- Produce a concrete Dart-to-Kotlin inventory mapping screens, models, storage, parser/config, subscription, settings, DNS/routing/split tunnel, VPN lifecycle, QR/share/deep-link, delay/metrics and release functions.
- Compare existing implementations and tests before creating new abstractions.
- Define typed Native engine/config/lifecycle interfaces, single-owner state machine, error/cancellation/timeout semantics, logging redaction and persistence ownership.
- Review v2rayNG and Happ architecture patterns for design reference only; do not copy unlicensed code.

### B. Real Native Xray integration
- Confirm exact packaged runtime API, source/provenance, ABI support, license, version, config schema, tun2socks/TUN handoff and required socket protection behavior.
- Implement Kotlin config conversion and validation from the existing app's supported profile formats; reject unsupported fields explicitly rather than silently losing them.
- Implement runtime start/stop/status/errors with bounded output, cancellation, serialized lifecycle, cleanup and repeat-run/crash tests.
- Establish a real Android VpnService/TUN integration with foreground notification, consent, routes, DNS, MTU, IPv4/IPv6, per-app split tunnel and network-change handling.
- Maintain one active service owner and a reversible cutover plan; no dual service.

### C. Native feature parity and user experience
- Port Home/connection controls only when backed by real engine state; accurate connected/connecting/disconnecting/error states, latency, traffic counters and diagnostics.
- Port profile list, protocol-aware import/export, QR/file/share intents, editing, grouping, selection, duplicate prevention and ordering.
- Port subscription source storage, bounded secure fetch, refresh/reconciliation, preserving local metadata, error/status and cancellation.
- Port settings/theme/localization, DNS, routing, split tunnel, quick tile, delay test, about/licenses and accessibility.
- Keep UI state in ViewModels/use cases and engine/persistence behind tested contracts; avoid an unnecessary full rewrite of Flutter Home or speculative abstractions.

### D. Safe data migration and recovery
- Export the exact current Flutter persisted schema (profiles, selected ID, settings, subscription metadata and supported fields) into a versioned DTO with fixtures from real serialization.
- Preview counts/selection/unsupported fields and hash; require explicit user consent.
- Create and verify encrypted backup before any write; use staged durable journal/transaction, restart recovery, idempotency, abort/restore and explicit completion state.
- Test malformed/empty/large data, duplicate IDs, unsupported profiles, key loss, storage failure, interruption/restart and rollback.
- Never delete or mutate Flutter data or its active connection before approved cutover.

### E. Security, build and release readiness
- Verify native runtime origin, license, hashes, symbols and ABI packaging; add dependency SBOM/CVE/license scan with manageable policy and pinned tool versions.
- Review Android manifest/exported components/permissions, backup rules, deep links, network security, secret handling and logs.
- Decide and test Gradle Wrapper generation, SDK/build-tools reproducibility, local Flutter version manifest and CI workflow consolidation.
- Align Native version/app artifact identity with the intended 5.0.0 rollout only after compatibility and upgrade strategy is clear.
- Keep signing/release workflows manual; no release-on-merge.

### F. Acceptance gates before Flutter retirement
- Automated Kotlin unit/integration tests, Flutter regression tests during coexistence, config golden tests, migration fixtures/rollback tests, CI build/package verification and static security checks.
- User-run device acceptance later: connect/disconnect, actual packet flow, DNS, IPv4/IPv6, routing/split tunnel, app background/foreground, permission denial, process death, network switch, repeated connections, endurance, leak checks and upgrade/data preservation.
- Flutter removal only after all feature parity and acceptance gates pass; preserve a rollback path until stable.

## Open blockers / unknowns requiring evidence

1. Exact native Xray Android API and TUN handoff capability are not yet proven by the current process probe.
2. Full Native config conversion/execution and live packet flow are not implemented.
3. Native VpnService/TUN lifecycle and one-owner cutover are not implemented.
4. Full feature parity and production migration of settings/subscription records are incomplete.
5. Device/no-leak/endurance acceptance is intentionally deferred.
6. Complete dependency/native binary SBOM, CVE, license and provenance audit is outstanding.
7. Native production version/signing/update strategy must be confirmed before release.

## PR validation checklist

- [ ] Review all changed files and ensure no duplicated existing feature.
- [ ] Native Kotlin/Compose compile and unit tests pass.
- [ ] Flutter analyze/tests and integrated Android build pass where Flutter source is touched.
- [ ] Xray artifact verification and ABI checks pass.
- [ ] Migration fixtures, backup restore, interruption/restart and rollback tests pass.
- [ ] Manifest/security checks pass; no secrets or raw credentials in logs.
- [ ] Confirm no second VPN service/TUN owner is introduced.
- [ ] Confirm no release is published or triggered.
- [ ] Update parity matrix, roadmap, changelog and audit with actual implemented scope.
- [ ] Clearly document any remaining acceptance/device test not run.


## Native Xray/TUN feasibility evidence (source review, 2026-12-22)

The feasibility review found concrete implementation references rather than just the version probe:

- The pinned runtime's upstream build guide states that the Android Maven AAR packages both `libxray.so` and `libtun2socks.so`, across `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`. It documents a custom tun2socks build that receives the Android TUN file descriptor over a Unix-domain socket, not a normal inherited process FD. Source: [flutter_vless Android Xray/Tun2socks build guide](https://github.com/XIIIFOX/flutter_vless/blob/main/packages/flutter_vless_android/android/XRAY_SETUP.md).
- The upstream Android plugin contains a full `XrayVPNService` implementation and related Kotlin support classes for service lifecycle, TUN FD/socket transfer, Xray config preparation, process ownership, readiness/recovery, DNS and routing. The existing Nexo Native module currently consumes only the Xray runtime artifact and its version probe; it does not port this service integration. Source: [flutter_vless Android plugin service](https://github.com/XIIIFOX/flutter_vless/blob/main/packages/flutter_vless_android/android/src/main/kotlin/com/github/tfox/flutter_vless/xray/service/XrayVPNService.kt).
- Xray upstream documents Android TUN FD integration via `XRAY_TUN_FD` / `xray.tun.fd`, but warns that the TUN inbound is network-layer routing, has proxy-like limitations, and can create routing loops if the engine's own upstream traffic is not bypassed correctly. Source: [Xray TUN README](https://github.com/XTLS/Xray-core/blob/main/proxy/tun/README.md).
- v2rayNG and Happ are suitable architecture references for Android native service/core separation and profile/routing management, but should not be copied wholesale or used to assume Nexo's pinned Xray runtime API. Sources: [v2rayNG](https://github.com/2dust/v2rayNG), [Happ Android](https://github.com/Happ-proxy/happ-android).

### Evidence-based implementation decision

The next engineering increment should reuse the already pinned runtime and port the minimum required native service/runtime contract from the existing plugin architecture behind a Nexo-owned Kotlin interface, while keeping Flutter as the sole active owner during development. First prove the exact AAR's packaged libraries, JNI/process contract, Unix socket FD transfer, and Xray config API with an isolated Native debug-only prototype. Do not create a parallel production VPN service or switch ownership until the prototype is validated and the full lifecycle is integrated. Do not treat the upstream Xray direct TUN inbound as a drop-in replacement for the current tun2socks pipeline without routing/DNS/leak proof.

This review raises confidence that a native implementation is feasible with the currently pinned runtime, but it does **not** establish that the Nexo Native APK already has a functioning VPN or that the existing AAR exposes a simple public Kotlin API.
\n\n## PR #188 implementation update (2026-12-22)\n\n- Added `NativeVlessConfigConverter` and unit tests in the consolidated PR. The converter creates minimal Xray client JSON with VLESS proxy and direct outbounds, handles TCP/WS/gRPC plus TLS/Reality settings, bounds link/query sizes, and rejects unsupported transport/security and insecure TLS.\n- Added a bounded config-test runner and tests; the first CI attempt found incorrectly shaped test lambdas. The lambda compile error was corrected in the follow-up commit. The latest run must still confirm the fix and newly added converter tests.\n- This does not claim actual VPN service/TUN connectivity. The existing Flutter/plugin service remains sole production tunnel owner until native service integration and acceptance are complete.\n

## Latest implementation hardening (2026-12-22)

- Native profile resolution now rejects encrypted payloads above 2 MiB before JSON parsing/conversion, reducing memory/CPU abuse risk from oversized profile data.
- The serialized engine coordinator now applies configurable bounded start/stop timeouts, caps engine config size at 2 MiB, performs best-effort cleanup in a non-cancellable section after startup failure/cancellation, and keeps adapter/process output out of user-visible failure state to avoid leaking credentials or endpoint details.
- The coordinator contract explicitly requires the production adapter to return only after actual tunnel readiness; config validation or process launch alone cannot transition to Connected.
- CI full-log inspection found a literal escaped newline accidentally committed in NativeProfileConfigResolver.kt (Kotlin syntax error). It has been corrected in the branch. The latest CI reruns are still pending; earlier red runs refer to older commit SHAs and are not proof of the corrected head.
- These changes harden the control contract but do not implement or certify a production Android VpnService/TUN engine.


- Added a conservative Trojan share-link → Xray outbound converter for TCP/WS/gRPC and TLS/explicit-none security, including encoded password and transport parameters. It rejects unsupported transport/security and insecure TLS bypass; encrypted profile resolution now dispatches VLESS and Trojan links to their respective converters. Unit tests cover the supported conversion and negative cases. This does not yet provide VMess, Shadowsocks, SOCKS, Hysteria2, Clash, sing-box, or raw config runtime execution beyond structural checks.
- Native foundation workflow now uses per-PR concurrency cancellation so newer head commits supersede stale validation runs instead of stacking many expensive build jobs. The change itself awaits workflow validation.

- Extended Native encrypted profile resolution with common VMess base64-JSON and Trojan URI conversion alongside VLESS. VMess decoding is bounded and JVM/minSdk compatible; supported network/security combinations are conservative and reject malformed UUID/ports, unsupported transports and insecure TLS bypass. Converter tests cover representative TLS/WS configurations and negative inputs. This is still not full parity with the current Flutter importer; Shadowsocks, SOCKS, Clash/sing-box, Hysteria2 and advanced Xray JSON conversion/runtime acceptance remain open.

- Added a common SIP002 Shadowsocks URI converter for a small explicit AEAD cipher allowlist; URL-safe/standard Base64 credential forms are decoded, password is kept in generated JSON only, and unsupported cipher/plugin transport options fail closed. Native encrypted-profile resolver now dispatches VLESS, VMess, Trojan and Shadowsocks. Tests cover config shape and reject paths. This remains partial protocol/import parity and is not live runtime acceptance.

- Added basic SOCKS5/SOCKS URI → Xray socks outbound conversion and wired it into encrypted Native profile resolution. Optional user/password auth is supported; unsupported query/fragment options fail closed. Unit tests cover the outbound shape and rejects.
- Fixed the last known Native validator test compile failure at run #163 by updating the oversized-config test's injected runner lambda to the required four-argument signature. Run #164 is checking that change; later commits are queued/running and need validation at the final PR head.

- Native profile import/share-intent path now accepts VLESS, VMess, Trojan, SIP002 Shadowsocks, SOCKS and SOCKS5 schemes that have converter coverage; the Android manifest registers these URI schemes and parser tests cover multiple protocols. Hysteria2/Hy2 remain import-validation-only and cannot be resolved into Xray config.
- Resolver now caps the encrypted profile field before decrypting, then caps decoded UTF-8 bytes (rather than Kotlin character count) to prevent oversized stored payloads from expanding into excessive memory. Added a test proving oversized encrypted data is rejected before the cipher is called.
- SOCKS5 auth now requires both username and password when credentials are supplied; malformed/partial auth fails closed.

- Tightened insecure-TLS bypass rejection in VLESS, Trojan and VMess converters to normalize case and recognize both boolean and numeric-string forms (including True/1) rather than relying on a narrow spelling. Added regression tests for mixed-case/numeric bypass values.
- Hardened Xray config validator temporary-file handling so temp creation errors map to safe storage/runtime results and any created file is still deleted in finally. Added a test for unavailable private storage.
- Raw Xray configs in the Native resolver now pass through the existing canonical bounded profile parser (outbound type/count, proxy-outbound presence, routing limits) before returning; full engine schema acceptance still requires packaged Xray -test.

- Additional protocol safety review: VMess conversion now rejects unknown TLS/security mode values instead of silently treating them as TLS-disabled; Trojan conversion requires TLS because the share-link protocol is TLS-based. Regression tests exercise VMess Reality-as-TLS downgrade and Trojan security=none rejection.

- Tightened raw Xray JSON outbound allowlist to exclude Hysteria/Hysteria2 protocol names, which are not Xray outbound protocols; profile links can still be imported for preservation but remain explicitly unsupported for Native conversion/runtime. Added a negative parser test.

- Added resolver-level integration tests that decrypt/resolve each currently converted protocol (Trojan, VMess, Shadowsocks and SOCKS5) and assert the resulting Xray outbound protocol, in addition to the VLESS resolver test.

- Removed the Kotlin 2.2 `kotlinOptions.jvmTarget` deprecation warning in Native Gradle configuration by switching to the compilerOptions DSL with JVM 17 explicitly retained; CI must verify this Gradle/Kotlin DSL change.

- Native Foundation CI now also has a 20-minute job timeout in addition to PR-head concurrency cancellation, so stale runs are cancelled on newer commits and genuinely hung jobs cannot consume runners indefinitely. Workflow validation is pending.

- Native profile export now checks encrypted storage size before decrypting and caps decrypted UTF-8 payload bytes before parsing/returning the original share link. Added round-trip and oversized-before-decrypt tests to avoid an import/export path being less bounded than the engine resolver.

- Added a Native profile-config validation use case that combines encrypted profile resolution/conversion with Xray config-test and returns non-sensitive typed outcomes (accepted-by-engine, invalid, unavailable, timeout, etc.). It explicitly does not report VPN connected or packet flow. Tests cover engine config acceptance and unsupported-protocol failure; coroutine cancellation is propagated rather than swallowed.

- Config-test orchestration runs the blocking Xray process on Dispatchers.IO to avoid freezing UI callers. It remains a test/validation use case, not connected to a production connect button or VpnService.

- Native VPN session coordinator now enforces its 2 MiB config ceiling on UTF-8 bytes (not JVM character count), and has a regression test for multibyte payloads that exceed the byte cap while staying under the character cap.

- Native coordinator disconnect now performs bounded engine-stop cleanup inside NonCancellable so caller cancellation cannot abandon tunnel shutdown halfway through. The timeout remains enforced; engine adapter still must implement reliable process/FD teardown.

- CI run #205 reached a successful debug APK compile/package but failed unit-test Kotlin compilation because the VMess converter test referenced a private size-limit constant. Fixed by using the test's explicit expected boundary value; the subsequent head CI is running/pending. Keep the final PR-head run as the source of truth.
- Hardened VMess, Trojan, Shadowsocks and SOCKS URI parsers: malformed URI handling now returns controlled validation errors; query options are bounded/allowlisted, conflicting Trojan network parameters rejected, VMess host/security/metadata validated. These are config conversion improvements, not a live VPN engine.

- Run #211 failed at Native Kotlin compilation (APK packaging had progressed): accidental literal escaped newline sequences were inserted into the Shadowsocks, Trojan and VMess converter source while adding validation statements. Corrected all three files by restoring actual line breaks in commit series ending at 141a1bd; latest head requires a fresh CI run.

- Run #217 passed native app compilation and debug APK assembly, then failed one of 112 JVM tests: malformed VMess Base64 was thrown as IllegalStateException instead of the converter's expected IllegalArgumentException validation type. Fixed decoder to return a controlled IllegalArgumentException; removed a redundant duplicate TLS-mode validation. New head CI pending.
