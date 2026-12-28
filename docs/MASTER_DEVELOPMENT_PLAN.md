# Nexo — Master Development Plan (Native Android)

**Single source of truth | 2026-12-27**  
**Architecture reference:** 2dust/v2rayNG, reviewed for separation of profile, config, runtime, service, storage and lifecycle responsibilities. Architectural inspiration only; no source-code copying.  
**Engine decision:** Xray / libXray only for the current product. v2fly is explicitly out of scope.  
**Constraints:** Kotlin + Jetpack Compose; English UI; preserve `com.nexo.nexo_vpn`, signing identity and user data; no Flutter, sing-box, v2fly, SSH or MasterDNS in v1.

This document replaces previous roadmaps, phase plans, parity plans and consolidated master plans. It is a target plan, not a declaration of completed work. Each phase requires source, CI and/or real-device evidence.

## 1. Product goal and parity definition

Deliver an independently implemented, mature Android proxy/VPN client with v2rayNG-like core workflows, reliability, usability and compatibility—not copied source, legacy modes, or features added without value.

Nexo's product goal is **v2rayNG-level reliability and essential capability coverage, with a more modern Compose experience and a simpler, maintainable Xray-only architecture**. Do not claim parity until each capability has implementation and test evidence.

### v1 scope
- One Xray/libXray runtime; one app-owned VpnService and one authoritative Android TUN.
- VLESS, VMess, Trojan, Shadowsocks and Xray-supported SOCKS/HTTP profile forms.
- URI, QR, clipboard, deep-link, file and Xray JSON import/export.
- Profile list/groups, edit/clone/delete/search/sort, selection and safe replacement.
- Subscription sources, refresh, custom headers, background scheduling, last-good cache and atomic updates.
- VPN lifecycle, per-app policy, DNS, routing, supported GeoIP/Geosite assets.
- TCP reachability vs real proxy delay tests, traffic/health diagnostics.
- Secure persistence, upgrade compatibility, redacted logs, signed APK and release verification.

### Explicit engine decision: Xray, not v2fly
- Xray/libXray remains the only engine for v1 and the foreseeable core-redesign work.
- v2fly is a separate engine implementation, not a mode or updated name for Xray. It is not added as a fallback.
- Xray is selected because Nexo's target profile ecosystem includes Xray-specific capabilities such as REALITY and the project already integrates the Xray runtime.
- Do not introduce a multi-engine abstraction, engine selector, or v2fly compatibility layer without a separate product decision backed by real user demand.
- Unsupported protocols/features must be reported accurately; do not claim that choosing Xray makes every third-party profile format compatible.

### Deferred
No second engine (including v2fly or sing-box), SSH/MasterDNS, root/iptables transparent proxy, proxy-only mode, TV UI, WebDAV, proxy chaining, MASQUE/WARP or experimental transports unless separately justified and approved. Unsupported profiles must be reported clearly, never marked runnable.

## 2. Lessons from v2rayNG source review

Studied concepts in `CoreServiceManager`, `LauncherManager`, `CoreVpnService`, `MmkvManager`, `SettingsManager`, `SubscriptionUpdater`, `ProfileReplacement`, related ViewModels and release notes:
- Separate UI/ViewModels, application actions, profile/settings storage, config generation, runtime/core manager and Android VPN service.
- Full profile lifecycle and stable identity; groups, import/export, selection preservation and safe replacement.
- Subscription worker with per-source status, custom headers, scheduling, cancellation and optional update→test→sort→remove-invalid workflow.
- Batch tests with concurrency caps, timeouts, cancellation and individual results.
- Ordered routing rules and managed GeoIP/Geosite assets.
- Service control covering consent, foreground notification, start/stop/restart, revoke, cleanup and network change.
- ABI-aware builds, runtime provenance, license notices, release verification and reproducible CI.

Adopt principles, not code. Keep Compose and Xray-only scope. Do not multiply processes/services or create generic multi-engine abstractions without a proven need. Prefer clear ownership and smaller contracts over copying legacy complexity.

## 3. Target architecture and hard contracts

Initially retain one Android module but enforce package/API boundaries.

| Layer | Responsibility | Forbidden ownership |
|---|---|---|
| Compose UI + ViewModels | screens, navigation, state, accessibility | TUN, processes, raw engine JSON, direct storage internals |
| Application/use cases | connect/disconnect, profile/subscription/test workflows | Android service implementation |
| Domain | profile/source/rule models, capabilities, states, validation outcomes | Android, Room, Xray ABI |
| Data | Room/DataStore repositories, migrations, cache, secure secret references | UI state, service lifecycle |
| Profile compatibility | URI/JSON parsing, typed profiles, Xray conversion and capability checks | start/stop VPN |
| Xray config | canonical session config generation and exact engine validation | Android consent, service lifecycle |
| Xray runtime adapter | pinned libXray API, config test, start/readiness/health/stop, supported stats | UI, consent, profile CRUD |
| VPN/platform | one VpnService, TUN, foreground lifecycle, protect sockets, network callbacks, teardown | subscriptions/profile editor |
| Diagnostics/security | redacted errors, safe diagnostic events, secret handling, dependency/license audit | raw secret config logging |

### Non-negotiable contracts
1. One owner for TUN and session resources; start/stop/profile switch/revoke serialized, idempotent and bounded.
2. UI never launches runtime or owns descriptors. Prepared policy/config is an immutable session snapshot.
3. Connected only after runtime readiness and a real authenticated traffic-path probe.
4. Every feature has explicit runtime capability; unsupported input returns a safe, actionable reason.
5. No credentials/UUIDs/keys/full configs in logs or diagnostic exports; temporary secrets stay app-private/no-backup and are cleaned.
6. App ID, signing/update identity, DB migrations and profile data remain upgrade-compatible.
7. **Config parity:** validation and runtime must consume the same canonical Xray session configuration. Runtime-only values such as the service-owned TUN FD may be injected through a narrowly defined runtime binding, but must not cause the validated inbound/outbound/routing structure to differ.
8. **No hidden fallback:** never silently switch engine, protocol, outbound or routing behavior when a profile cannot be represented.

## 4. Phases and exit gates

### Phase 0 — Full baseline and architecture audit
Inventory every file/class, active path, dependencies, duplicated/legacy/dead code; trace UI→profile→config→libXray→TUN→readiness→stop; capture DB/app ID/signing/runtime hashes, CI and device test baseline. Distinguish the active in-process libXray path from deprecated child-process/tun2socks code. Document every place where validation JSON differs from runtime JSON.
**Gate:** all active classes have owners; known defects and reproducible CI/device matrix documented; no blind mass deletion.

### Phase 1 — Diagnostic transparency
Stop collapsing unrelated failures into generic messages. Introduce safe typed failure categories for profile lookup, decryption, payload decoding, protocol parsing, unsupported features, config assembly, engine validation, runtime startup and TUN/service startup. Preserve cancellation semantics and safe root-cause classification. Keep raw exception text, server details and secrets out of UI/logs.
**Gate:** each failed connection identifies its failing stage and a safe category; tests prove cancellation is propagated and sensitive values are not exposed.

### Phase 2 — Canonical Xray config and validation/runtime parity
Define one canonical session-config representation. Make profile conversion, policy application, config-test and libXray startup derive from that representation. Resolve the current SOCKS-inbound validation versus native-TUN runtime transformation. Verify the exact config accepted by the pinned libXray build is structurally the config used at runtime, apart from explicitly documented runtime bindings such as TUN FD and private asset paths. Add golden JSON and parity tests.
**Gate:** tests compare validation/runtime configs after permitted runtime bindings are normalized; engine validation passes; no hidden protocol/routing/DNS changes between test and execution.

### Phase 3 — Profile domain and parser compatibility
Typed models and parsers for supported protocols; URI/QR/clipboard/deep-link/file/JSON import/export; TLS, REALITY, WS, gRPC, TCP and supported options; stable metadata and IDs; capability matrix; malformed/oversized/ambiguous input and fuzz tests.
**Gate:** fixtures per format; conversion + Xray config-test + device connection evidence; no silent option loss or false success.

### Phase 4 — Runtime provenance and libXray adapter
Pin Xray/libXray version and hash; inspect AAR/binaries, ABI/API, protect socket, FD handoff, DNS, config test, readiness, logs, delay/traffic and stop contracts. Verify source provenance, build reproducibility, licenses/notices and redistribution obligations. Keep one runtime path; retire deprecated child-process/tun2socks code only after all references and compatibility needs are proven absent.
**Gate:** provenance/license record, ABI smoke tests and integration evidence; no undocumented runtime assumptions.

**Phase 4 source implementation update (2026-12-27):**
- Added `docs/NATIVE_LIBXRAY_RUNTIME_PROVENANCE.md` with the official `libXray v26.12.22` tag/commit, unsigned-tag status, pinned release-archive SHA-256, embedded Xray-core commit, API v3 contract, Android TUN FD behavior, socket-protection/DNS ordering, and licensing/redistribution boundaries.
- Confirmed the Gradle preparation task pins and verifies the complete upstream Android archive, then checks gomobile binding classes and `libgojni.so` for `armeabi-v7a`, `arm64-v8a`, `x86` and `x86_64`. APK ABI splits cover those four ABIs plus a universal APK.
- The Kotlin adapter now enforces upstream's 16 MiB UTF-8 Invoke request/response envelope limit and rejects malformed successful response envelopes. Runtime version checks now require exact equality with `26.12.22`, not a prefix match.
- Added JVM regression tests for request/response envelope limits and response shape, plus `NativeLibXrayRuntimeAbiTest` instrumentation coverage for the packaged gomobile methods, JNI bridge loading and exact runtime version.
- Added official libXray MIT and embedded Xray-core MPL-2.0 references to Native third-party notices. The legacy executable AAR remains a child-process-only compatibility dependency; do not load its Go runtime into the app process with libXray.
- Added the dedicated Gradle task `:app:auditNativeXrayElfAlignment`. It parses ELF program headers and audits every JNI `.so` in the official libXray and transitional legacy Xray AARs resolved by both debug and release classpaths. It writes `app/build/reports/native-xray-elf-alignment.txt` and fails if any PT_LOAD segment has alignment below 16 KiB. It is intentionally not wired into `preBuild` until the pinned artifacts have been audited once.
- Updated `docs/DEPENDENCIES.md` to record the current dependency verification boundary: a broad trusted-artifact rule remains for non-legacy-Xray dependencies, so the entire resolved graph is not yet SHA-256 verified and a complete transitive SBOM/license/CVE review is still required.
- **Not yet proven:** no Gradle task, JVM test or instrumentation test has been executed; ELF 16 KiB compliance, all-ABI device smoke tests, real TUN/DNS/protection traffic and complete transitive license/SBOM and vulnerability review remain open. The unsigned upstream tag is not treated as a signature; the archive checksum is the current artifact-integrity pin.

### Phase 5 — VPN lifecycle and recovery
Harden consent, foreground service, notifications, start/stop/restart, revoke, service binding, process/activity death, partial-start rollback and cleanup. Validate TUN/routes/MTU, IPv4/IPv6, socket protection, DNS, network callbacks, handover, outage recovery, health checks and backoff.
**Gate:** real-device repeated connect/disconnect, profile switch, revoke, sleep/wake, Wi-Fi↔mobile, airplane mode and offline/online tests; no stuck states, leaked TUN or orphan processes.

### Phase 6 — Profile manager and data integrity
Search, groups, sort, edit/clone/delete/bulk actions, duplicate detection, selection, safe replacement; Room transactions/migrations, backup/export, corruption handling and upgrade compatibility.
**Gate:** import/edit/reorder/update/restart/upgrade/restore preserve IDs, selection and data; no secret/profile loss.

### Phase 7 — Subscription manager
Multiple sources/groups, enabled state, custom HTTP headers, update one/all, WorkManager scheduling, network constraints, cancellation and progress. TLS validation, bounded redirects, origin/token/header protection, timeouts and size limits. Atomic snapshot, add/change/remove detection, preserve manual edits/selection, last-good cache and rollback. Optional update→test→sort→remove-invalid as separate choices.
**Gate:** 200/304, auth, redirects, TLS error, timeout, offline, empty/invalid/oversized/duplicate feeds tested; failure never destroys last-good data.

### Phase 8 — DNS, routing and app policy
Typed DNS defaults/custom supported resolvers, bootstrap/fallback; ordered direct/proxy/block rules; GeoIP/Geosite update/import/version/hash/rollback; split tunnel and IPv4/IPv6 route policy. Expose only rules actually implemented by Xray/Android.
**Gate:** DNS/packet leak tests, deterministic rule precedence, direct/proxy/block, app exclusions and malformed-policy tests.

### Phase 9 — Diagnostics and connection testing
Separate TCP reachability from proxy delay; real proxy test through runtime-supported API; batch test concurrency cap, cancellation/timeouts and per-profile outcomes; traffic/speed only if runtime supports; session health/duration; redacted diagnostics.
**Gate:** tests accurately distinguish TCP from proxy path; secrets absent from logs/exports.

### Phase 10 — Product/UI polish
English Compose dashboard, profile/group/subscription manager, routing/DNS, settings, diagnostics/about; loading/empty/error/unsupported states, accessibility, dark theme, responsive layouts, confirmations/undo. No dead or misleading controls.
**Gate:** first launch→import→select→connect→troubleshoot→refresh→disconnect walkthrough passes.

### Phase 11 — Security and release readiness
Threat review for imports, subscriptions, config files, logs, temp files, backup/export; dependency audit/SBOM/license notices/runtime hashes; signing and update identity verification; ABI packaging, changelog, CI and APK integrity; automated and manual device acceptance.
**Gate:** clean CI on exact commit, tests green, signed install/upgrade verified, device checklist passed, no critical/high issue. No release/tag/artifact upload without explicit approval.

### Phase 12 — Post-v1 decisions
Evaluate new Xray transports/protocols and advanced features only from user demand, runtime capability and maintenance cost. v2fly, sing-box, SSH/MasterDNS or another engine require separate architecture decisions; they are not v1 commitments.

## 5. Parity checklist

| Capability | Target | Proof |
|---|---|---|
| URI/QR/clipboard/deep link/file import | v1 | parser + device tests |
| Xray JSON import/export | supported subset v1 | round-trip + compatibility tests |
| Profile groups/edit/clone/delete/selection | v1 | repository/UI tests |
| Subscription update one/all, headers, schedule | v1 | HTTP fixtures |
| Atomic replacement and selection preservation | v1 | rollback/merge tests |
| Update→test→sort→remove invalid | optional v1 workflow | use-case tests |
| VLESS/VMess/Trojan/SS/SOCKS/HTTP proxy | supported Xray subset | golden configs + device tests |
| TLS/REALITY/WS/gRPC/TCP | as pinned runtime supports | fixture and device matrix |
| Config test, readiness, VPN start/stop/revoke | v1 | runtime/lifecycle tests |
| Auto-connect/recovery | opt-in v1 | reboot/network matrix |
| DNS/routing/Geo assets/split tunnel | supported subset | leak/rule tests |
| TCP + real proxy delay, traffic stats | runtime-supported | semantic/measurement tests |
| v2fly/second engine, root, proxy-only, TV, WebDAV, chaining | deferred | separate product decision |

## 6. PR quality and safety rules

Small reviewable changes; tests for logic and integration; build/manifest/app ID/ABI/runtime verification; CI green on exact commit before claiming ready; real device required for VPN/TUN/DNS/protection/recovery/signing; document migration and unsupported cases. No automatic merge, release, tag or Actions artifact upload.

Do not rewrite all layers in one PR. First establish baseline, expose diagnostics, and fix config parity. Refactor ownership boundaries only after those contracts are tested.

## 7. Current baseline findings (2026-12-27)

The following are source-level findings from baseline commit `3040fc3ae9b74764604498f4c40f832a7a4a4aab`; they are not claims of successful device operation:

- The current active service path is the in-process `libXray` runtime. `NativeXrayVpnService.startLibXrayRuntimeTransport` establishes the Android TUN and `NativeLibXrayRuntimeResource` calls `libXrayTunJson(fd, assetDirectory)`.
- The older child-process Xray + tun2socks startup method remains in the service but is marked Deprecated. It must not be reactivated or deleted until references/tests are audited.
- **Config parity status:** the shared `buildLibXrayTunConfig` builder is already used by `xrayTestJson`, `libXrayTestJson` and `libXrayTunJson`. A regression test compares the complete test/runtime JSON after removing the documented runtime-only TUN FD. Source-level parity is implemented; execution of that test and packaged-runtime acceptance remain unverified.
- **Profile diagnostics status:** resolver, validation and preparation already preserve typed profile-resolution categories and cancellation. Unexpected exceptions retain a safe internal-error fallback; config-test exceptions remain a generic safe engine-rejection outcome. Audit category coverage and tests rather than reimplementing these features.
- The resolver currently converts VLESS, Trojan, VMess, Shadowsocks, SOCKS/SOCKS5 and raw Xray JSON. Current URI transport coverage is TCP/WS/gRPC; TLS/REALITY/Vision support is protocol-specific. Shadowsocks plugins are rejected. Basic HTTP proxy share-URI conversion is implemented, including optional username/password; HTTPS proxy share URIs and advanced HTTP proxy options remain unsupported. XHTTP, HTTPUpgrade, KCP and Hysteria2 URI conversion are not currently supported. Each converter's option coverage still needs fixture-based audit.
- The pinned libXray runtime version is checked in service/runtime code. Version/hash/provenance and packaged ABI evidence must be recorded as part of Phase 4.

**Immediate execution order:** reconcile source audit with current code → validate existing Phase 1 diagnostic and Phase 2 config-parity coverage → continue Phase 5 lifecycle/TUN/network recovery work. No broad rewrite or protocol expansion before these gates.

## 8. Status

- Phase 0 source audit is documented in `docs/ARCHITECTURE_AUDIT_PHASE_0_2026-12-27.md`.
- Phase 1 typed, redacted profile-resolution failure categories are present in source, including resolver, validation and preparation outcomes; unexpected exceptions retain a safe internal-error fallback. The resolver/UI category matrix still requires execution-based validation.
- Phase 2 active profile validation and session preparation use `libXray.testXray` with the shared canonical native-TUN JSON also used by live startup. The older packaged Xray 26.11.9 CLI is not an acceptance gate for the active libXray 26.12.22 path; it remains only for deprecated child-process compatibility. Config-parity and active-libXray validator regression tests are authored but not executed.
- Phase 2 source verification: the pinned Xray-core source at `cb0b20ee851d7fd68a903756b0c6ae3cd6486349` registers the `tun` inbound and explicitly skips listener-port validation for that protocol. Its pinned TUN implementation documents Android FD handoff through root `env.xray.tun.fd`. This confirms the source-level config schema/FD contract, but does not prove the packaged libXray `testXray` call succeeds on-device.
- Phase 4 source review: the pinned libXray API is the single in-process Go runtime. Its upstream README warns against loading multiple independently built Go runtimes in one process. The deprecated legacy Xray/tun2socks executables must remain child-process-only until their full call graph and dependencies are retired; do not load them as native libraries alongside libXray.
- Additional runtime safety fix: the process-wide libXray socket-protection callback now fails closed if its owning `VpnService` is absent or `protect(fd)` fails. Regression tests were added but have not been executed.
- Phase 4 source implementation update: official libXray v26.12.22 provenance and API/FD/DNS/controller contracts are recorded in `docs/NATIVE_LIBXRAY_RUNTIME_PROVENANCE.md`. The adapter enforces the upstream 16 MiB Invoke envelope limit and exact Xray version matching; ABI/JNI instrumentation tests are authored but unrun. Four-ABI archive checks exist in Gradle, and `:app:auditNativeXrayElfAlignment` now checks PT_LOAD alignment for all JNI shared objects in both debug and release Xray AAR inputs. The ELF audit, device ABI smoke tests, real traffic, complete transitive licensing/SBOM and vulnerability review remain outstanding.
- Phase 3 source implementation now covers VLESS, VMess, Trojan, Shadowsocks, SOCKS/SOCKS5, basic HTTP proxy URIs, raw Xray JSON and subscriptions containing supported links. The resolver, import parser, subscription parser and Android share-intent allowlist recognize the same HTTP proxy URI format. HTTP supports optional basic-auth credentials; HTTPS proxy URIs and advanced HTTP proxy options remain explicitly unsupported.
- Import validation now invokes the same protocol converter used by the resolver for VLESS, VMess, Trojan, Shadowsocks, SOCKS and HTTP. This prevents metadata-only parsing from saving profiles whose transport, cipher or options would later be rejected. The direct VLESS import path uses the same validation. VLESS Vision remains TCP-only and non-`none` VLESS encryption is rejected.
- Trojan `peer` supplies TLS `serverName` when `sni` is absent; conflicting `sni`/`peer` values are rejected. Shadowsocks supports SIP002 and legacy whole-payload Base64 forms while rejecting unsupported ciphers/plugins. SOCKS preserves percent-encoded colons in passwords.

- Regression coverage now includes converter-aligned import validation, invalid VLESS IDs/transports, unsupported Trojan/VMess/Shadowsocks/SOCKS options, HTTP authenticated/unauthenticated conversion, HTTP subscription parsing, share-intent extraction and resolver dispatch. Build/tests remain intentionally unexecuted until the final validation window. Phase 3 is source-complete; its formal exit gate still awaits Xray config-test and device connection evidence.

### Phase 5 source implementation update (2026-12-27):
- Added typed, redacted startup failure categories for foreground eligibility, validated physical underlay, DNS proxy setup, socket-protection registration, runtime version, assets, TUN establishment, libXray startup, runtime ownership commit and authenticated packet-path verification.
- The connection session now preserves the coordinator's safe failure category instead of reducing every runtime exception to a generic start failure; the connection controller displays that safe stage-specific message. Raw exception messages, server endpoints, credentials and config data are not surfaced.
- The authenticated packet-path gate now distinguishes timeout, non-204 HTTP response and unavailable network as safe categories while still failing closed and rolling back the entire session. Cancellation continues to propagate.
- Corrected stale service/probe documentation: the active path is Android TUN directly attached to in-process libXray, not the deprecated tun2socks child-process path.
- Hardened Android network/foreground teardown: failed `unregisterNetworkCallback` retains the callback owner for a retry, and failed `stopForeground` retains the foreground flag; cleanup success now includes network-tracking release rather than silently discarding those failures.
- Corrected API 23 underlay selection: all-network callbacks no longer promote whichever physical network happened to emit a callback. Selection uses the actual active physical default; after the VPN becomes active it retains the last validated underlay, and only selects a replacement when exactly one eligible physical network remains.
- Hardened API 24+ default-network handover: when a callback does not provide a validated replacement, selection now prefers the active physical default, retains the previous validated underlay, and chooses a replacement only if exactly one eligible physical network remains. It no longer falls back to the first arbitrary item in `allNetworks`. Pure policy tests cover validated callback selection, retained underlay, unique replacement and ambiguous fail-closed behavior.
- Preserved coroutine timeout semantics: `TimeoutCancellationException` is now propagated as cancellation through startup wrappers, while socket-level probe timeouts remain typed packet-path failures. Regression coverage exercises both coordinator-owned timeout and caller cancellation.
- **Phase 5 source status:** startup/rollback, typed stage diagnostics, foreground and callback ownership, physical underlay selection, direct TUN/libXray ownership, authenticated packet-path gating, coordinator health checks and bounded recovery are implemented in source. The API 24+ underlay fallback correction closes another source-level lifecycle gap.
- **Not yet proven / formal exit gate open:** JVM/Android tests have not been executed; no real-device connection, DNS, routing, IPv4/IPv6, repeated connect/disconnect, profile switch, revoke, sleep/wake, Wi-Fi↔mobile handover, airplane-mode or offline/online no-leak acceptance has been performed. These source changes do not establish the root cause of the reported connection failure.
- Added `docs/PHASE_5_DEVICE_ACCEPTANCE.md` with a reproducible 14-case device checklist, evidence requirements and stop conditions. Build/test execution and device acceptance are intentionally left for the user on the exact PR head before merge.

Phase completion remains pending until its exit gate is supported by evidence. A green Android build is necessary but never sufficient proof of VPN functionality.

References: https://github.com/2dust/v2rayNG/tree/49a17b3 · https://github.com/XTLS/Xray-core · https://github.com/Erfanbsta/Nexo


## In-app connection diagnostics follow-up — 2026-12-27

- Settings → Diagnostics now includes a bounded, in-memory connection log viewer with copy and clear actions.
- The VPN service records curated milestones for physical-network selection, TUN establishment, libXray running/ownership state, packet-path probe outcome and typed startup failure stage.
- The log store mirrors only these curated messages to the `NexoVpnDiagnostics` Logcat tag. It does not persist logs to disk and does not include profile payloads, server addresses, UUIDs, credentials, DNS contents, raw exception messages or stack traces.
- UI behavior, Android compilation and real-device log capture remain unverified until the user builds and tests this PR.


## Professional diagnostics logging follow-up — 2026-12-27

- Expanded the in-app diagnostics history from 200 to 500 bounded in-memory entries, with millisecond timestamps, monotonic sequence numbers and process-relative elapsed time. Settings shows the latest 100 entries; Copy logs exports the full available history.
- Diagnostic export now includes safe environment metadata: app version, Android release/API level, device manufacturer/model, supported ABIs and capture time.
- Added a centralized redaction layer for URLs, IP addresses, UUIDs, credential assignments, long opaque tokens and serialized object fragments. Exception diagnostics include bounded cause chains and code stack frames after redaction; raw profile JSON, credentials, server endpoints, DNS payloads and subscription links remain excluded.
- libXray API diagnostics now record operation name, payload/request/response byte counts, duration, success/failure, sanitized native error details and exception cause chain.
- Profile preparation now records preference snapshot, split-tunnel/DNS/routing policy validation, selected-profile resolution, safe outbound protocol names, config sizes, compatibility-policy outcome, asset readiness and total duration.
- VPN orchestration/runtime diagnostics now record Android VPN consent, service binding, coordinator state, startup stages and durations, physical underlay transport type, DNS proxy and socket-protection ownership, packaged Xray version, TUN parameters, runtime liveness, health snapshots, authenticated packet-path probe duration/outcome, rollback and automatic recovery attempts.
- Added unit coverage for diagnostic redaction. Android compilation, unit-test execution, and real-device validation remain pending; this PR does not claim to fix the underlying libXray config rejection.


## Beta 6 candidate preparation — 2026-12-27

- PR #265 (`Upgrade Nexo diagnostics into a professional troubleshooting system`) was merged into `main` as merge commit `75f5ba821ab8c661531f8331698b9fd61d38c85e` after the Native Android build and unit-test workflow completed successfully on its exact head commit.
- The validation workflow ran with `publish_release=false`; its release/signing job was skipped. No tag, signed APK, GitHub Release or Actions artifact was created by that validation run.
- Beta 6 candidate metadata is prepared as versionName `5.6.0-beta.6`, fallback versionCode `42`, and manual workflow tag default `v5.6.0-beta.6`.
- The diagnostics implementation is now in `main`, but the original libXray configuration rejection remains unresolved until a real-device capture is analyzed. The candidate is not release-approved until the user builds/installs it and provides the in-app Diagnostics export.


## Xray flat outbound compatibility fix — 2026-12-27

- Device diagnostics from 5.6.0-beta.6 established that libXray rejects legacy outbound JSON: VLESS `settings.vnext` and Trojan `settings.servers` were removed in favor of flat `settings.address`, `port` and protocol-specific fields. Upstream Xray source confirms the same removal for VMess, Shadowsocks, SOCKS and HTTP outbounds.
- Added a centralized outbound-settings migrator in the session assembler. It converts supported single-endpoint legacy entries before the authoritative `libXray.testXray` call and before the same canonical config is used for runtime startup.
- Preserves server/user fields and stream settings. Multi-server, multi-user, malformed arrays and collisions between flat and nested fields fail closed; no endpoint or credential is silently dropped.
- Added migration unit coverage for VLESS, VMess, Trojan, Shadowsocks, SOCKS and HTTP, plus assembler integration coverage proving VLESS normalization is present in the prepared session JSON.
- **Validation status:** source changes and tests are authored; no build, unit-test run, libXray packaged-core test or device connection has been executed on this PR yet. The exact PR head must pass CI and then be tested on the device with both VLESS and Trojan profiles before this issue can be considered fixed.


## Beta 7 candidate preparation — 2026-12-27

- PR #267 (`Fix libXray rejection of legacy outbound settings`) was merged into `main` as merge commit `b923dcffbbfa89b47e346e83b9eac857c63006b6`.
- The merged change adds a centralized session-assembly migration for legacy nested outbound settings and regression tests for VLESS, VMess, Trojan, Shadowsocks, SOCKS and HTTP. Multi-endpoint, multi-user, malformed and conflicting legacy data fail closed.
- Beta 7 candidate metadata is prepared as versionName `5.6.0-beta.7`, fallback versionCode `43`, and manual workflow tag default `v5.6.0-beta.7`.
- **Validation status:** no successful CI run for PR #267 was available in the GitHub Actions status query at preparation time. No build, unit-test run, signed APK, tag, GitHub Release, Actions artifact or device test is claimed. CI must pass, followed by device testing with both VLESS and Trojan, before merge/release approval.
- The candidate preserves applicationId `com.nexo.nexo_vpn`, the existing signing identity and encrypted user data. No signing or publishing action was performed.



## Native Compose UI polish follow-up — 2026-12-27

- Refined the Home dashboard hierarchy with a compact Nexo/SECURE VPN header and a contained connection hero card. The existing connect/disconnect controller, permission flow, status mapping, timer, ping action, import menu, profile selection and subscription behavior are unchanged.
- Added consistent vertical rhythm between Home dashboard sections without changing profile or subscription data behavior.
- Refined the Settings page introduction and section spacing while retaining the existing settings, DNS/routing, diagnostics and log actions.
- This is a visual/source change only. Android compilation, Compose previews, accessibility walkthrough and real-device light/dark layout validation remain pending on the exact PR head.
- Refined the profile manager's page introduction and search field to use the shared rounded Nexo text-field component.
- Restyled profile ping results as compact latency pills with semantic colors for fast, moderate, slow and timeout results; measurement and thresholds are unchanged.
- Added the currently selected server name to the Home connection card, distinguishing the selected server from the connection state.
- Existing profile selection, edit, import, subscription, ping and connection actions remain connected to their original callbacks.
- Reused the rounded Nexo text-field treatment in profile rename and group-edit dialogs so profile search and profile-management forms share a consistent input style.


## Beta 8 candidate preparation — 2026-12-27

- PR #268 (beta 7 candidate) and PR #269 (native Compose UI polish) are merged into `main`; beta 8 is based on the resulting mainline.
- Prepare Native Android candidate metadata as versionName `5.6.0-beta.8`, fallback versionCode `44`, and manual workflow default `v5.6.0-beta.8`.
- The candidate includes the merged outbound settings migration from PR #267 and UI refinements from PR #269. The user's prior report that Ping and VPN connection worked is recorded as a device observation, not a complete protocol/device acceptance matrix.
- **Validation status:** no beta 8 build, unit-test run, signed APK, tag, GitHub Release, Actions artifact or beta 8 installation is performed or claimed by this preparation PR. CI and device regression testing are still required, especially VLESS and Trojan config validation/connection, plus Home/Profiles/Settings layout checks.
- Preserve `com.nexo.nexo_vpn`, permanent signing identity and encrypted user data. No signing configuration or secret is changed.



## Standalone ping after VPN disconnect — 2026-12-27

- Root cause identified in the shared libXray socket-protection callback: session teardown detached the active VpnService owner, and the callback then returned false for every socket. This also blocked libXray `pingBatch` while the VPN was fully disconnected, causing outbound latency probes to time out.
- Added an explicit standalone/disconnected socket mode. It is enabled before any VPN session exists and restored only when the matching service owner is detached after ordered session cleanup.
- While a VpnService owns the active tunnel, the callback still requires a successful `VpnService.protect(fd)`; failure or exception never falls back to an unprotected socket, preserving loop prevention.
- Added unit coverage for disconnected standalone socket allowance and for the invariant that an active VPN protect failure cannot fall back to direct sockets.
- **Validation status:** source and regression tests are authored; Android build, unit tests and physical-device reconnect/disconnect/ping cycles have not yet been run on this branch.


## Beta 9 candidate preparation — 2026-12-27

- Based on current `main` after merge of PR #272 (server management/editor UI redesign) and the standalone libXray disconnected-ping fix.
- Prepare versionName `5.6.0-beta.9`, fallback versionCode `45`, and manual Android workflow tag default `v5.6.0-beta.9`.
- Preserve `com.nexo.nexo_vpn`, permanent signing identity, encrypted user data and pinned Xray/libXray runtime. No signing secrets, tag, GitHub Release or Actions artifact are created/changed.
- Candidate preparation only: no build or unit-test run and no device acceptance claimed. CI and manual device regression remain required, including disconnected Ping, VPN connect/disconnect, VLESS/Trojan config validation and Home/Profiles/Settings UI in light and dark modes.


## Beta 1 candidate preparation — 2026-12-28

- Prepare Native Android versionName `5.8.0-beta.1`, fallback versionCode `49`, and manual workflow tag default `v5.8.0-beta.1`.
- Base the candidate on current `main`, including merged PR #280 (notification/profile UI polish), PR #282 (notification resource compile fix), PR #283 (debounce transient health-probe failures and preserve the active VPN session until three consecutive failures), and PR #286 (restore Compose BOM `2026.09.00` and Gradle Wrapper `9.8.1`).
- PR #286 addresses the previous Build #628 failure at `:app:checkDebugAarMetadata`; that failed run predates the rollback. A fresh Android Build after the rollback is still required; no successful post-rollback CI result is recorded at candidate preparation time.
- Keep `publish_release=false` as the workflow default and select the beta channel/tag only when explicitly publishing. No build, signing, APK, tag, GitHub Release, or Actions artifact is created by this preparation.
- Preserve production applicationId `com.nexo.nexo_vpn`, the permanent signing identity/secrets, encrypted profile/settings data, and the pinned Xray/libXray runtime. Real-device acceptance remains open, especially long-session stability, transient health-check recovery, reconnect, VLESS/Trojan, notifications, and profile-management actions.


## Beta 2 candidate preparation — 2026-12-28

- Prepare Native Android versionName `5.8.0-beta.2`, fallback versionCode `50`, and manual workflow tag default `v5.8.0-beta.2`.
- Base the candidate on current `main` after merged PR #288 (beta.1 preparation) and PR #289 (Settings and notification refinements). The beta.1 candidate metadata is advanced; no claim is made that beta.1 was built, signed, published, or device-accepted.
- Carry forward the mainline runtime/toolchain baseline: PR #282 notification resource fix, PR #283 transient health-probe debounce, and PR #286 compatible Compose BOM `2026.09.00` / Gradle Wrapper `9.8.1`.
- Keep `publish_release=false` as the workflow default. Validate the exact merged candidate commit with the manual beta workflow before any signing/publication; physical-device acceptance remains required.
- Preserve production applicationId `com.nexo.nexo_vpn`, permanent signing identity/secrets, encrypted profile/settings data, and pinned Xray/libXray runtime. No build, signing, tag, GitHub Release, or Actions artifact is created by this preparation.

## Beta 3 candidate preparation — 2026-12-28

- Prepare Native Android `5.8.0-beta.3` with fallback versionCode `51` and manual workflow tag `v5.8.0-beta.3`.
- Candidate scope: safer recovery during physical network handovers, privacy-safe startup diagnostics, reliable multi-config clipboard import, and subscription import fixes.
- Preserve the production application ID, permanent signing identity, encrypted user data and Xray/libXray-only runtime.
- Validate the merged candidate with the manual workflow and real-device regression tests before publishing. Candidate preparation does not create a tag, APK, or release.

