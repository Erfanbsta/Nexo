# Nexo — Master Development Plan (Native Android)

**Single source of truth | 2026-12-26**  
**Reference studied:** 2dust/v2rayNG source at `49a17b3` (release 2.4.9), selected core/service/storage/subscription/ViewModel files and current release notes.  
**Constraints:** Kotlin + Jetpack Compose; English UI; Xray-only v1; preserve `com.nexo.nexo_vpn`, signing identity and user data; no Flutter, sing-box, SSH or MasterDNS in v1.

This replaces previous roadmaps, phase plans, parity plans and consolidated master plans. It is a target plan, not a declaration of completed work. Each phase requires source, CI and/or real-device evidence.

## 1. Goal and parity definition

Deliver an independently implemented, mature Android proxy/VPN client with v2rayNG-like core workflows, reliability, usability and compatibility—not copied source, legacy modes, or features added without value.

### v1 scope
- Xray runtime; one app-owned VpnService and one authoritative TUN.
- VLESS, VMess, Trojan, Shadowsocks and Xray-supported SOCKS/HTTP profile forms.
- URI, QR, clipboard, deep-link, file and Xray JSON import/export.
- Profile list/groups, edit/clone/delete/search/sort, selection and safe replacement.
- Subscription sources, refresh, custom headers, background scheduling, last-good cache and atomic updates.
- VPN lifecycle, per-app policy, DNS, routing, supported GeoIP/Geosite assets.
- TCP reachability vs real proxy delay tests, traffic/health diagnostics.
- Secure persistence, upgrade compatibility, redacted logs, signed APK and release verification.

### Deferred
No second engine, SSH/MasterDNS, root/iptables transparent proxy, proxy-only mode, TV UI, WebDAV, proxy chaining, MASQUE/WARP or experimental transports unless separately justified and approved. Unsupported profiles must be reported clearly, never marked runnable.

## 2. Lessons from v2rayNG source review

Studied concepts in `CoreServiceManager`, `LauncherManager`, `CoreVpnService`, `MmkvManager`, `SettingsManager`, `SubscriptionUpdater`, `ProfileReplacement`, related ViewModels, and release notes:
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
| Config/compatibility | URI/JSON parsing, typed profiles, Xray conversion and capability checks | start/stop VPN |
| Xray adapter | pinned runtime API, config test, start/readiness/health/stop, supported stats | UI, consent, profile CRUD |
| VPN/platform | one VpnService, TUN, foreground lifecycle, protect sockets, network callbacks, teardown | subscriptions/profile editor |
| Diagnostics/security | redacted logs, error mapping, secret handling, dependency/license audit | raw secret config logging |

Contracts:
1. One owner for TUN and session resources; start/stop/profile switch/revoke serialized, idempotent and bounded.
2. UI never launches runtime or owns descriptors. Prepared policy/config is an immutable session snapshot.
3. Connected only after runtime readiness and a real authenticated traffic-path probe.
4. Every feature has explicit runtime capability; unsupported input returns a safe, actionable reason.
5. No credentials/UUIDs/keys/full configs in logs or diagnostic exports; temporary secrets stay app-private/no-backup and are cleaned.
6. App ID, signing/update identity, DB migrations and profile data remain upgrade-compatible.

## 4. Phases and exit gates

### Phase 0 — Full baseline audit
Inventory every file/class, active path, dependencies, duplicated/legacy/dead code; trace UI→profile→config→runtime→TUN→readiness→stop; capture DB/app ID/signing/runtime hashes, CI and device test baseline.
**Gate:** all active classes have owners; known defects and reproducible CI/device matrix documented; no blind mass deletion.

### Phase 1 — Runtime provenance and supply chain
Pin Xray version and hash; inspect AAR/binaries, ABI/API, protect socket, FD handoff, DNS, config test, readiness, logs, delay/traffic and stop contracts. Verify source provenance, build reproducibility, licenses/notices and redistribution obligations. Decide retain external artifact vs Nexo-owned build.
**Gate:** provenance/license record, ABI smoke tests and integration evidence; no undocumented runtime assumptions.

### Phase 2 — Architecture cleanup
Normalize domain/repository/use-case interfaces; ViewModels use use cases; isolate converters/runtime; consolidate duplicate connection state/resource ownership; remove only proven dead or redundant code; add architecture tests.
**Gate:** clear dependency direction, one owner per responsibility, behavior/data preserved, CI green.

### Phase 3 — VPN reliability
Harden consent, foreground service, notifications, start/stop/restart, revoke, service binding, process/activity death, partial-start rollback and cleanup. Validate TUN/routes/MTU, IPv4/IPv6, socket protection, DNS, network callbacks, handover, outage recovery, health checks and backoff.
**Gate:** real-device repeated connect/disconnect, profile switch, revoke, sleep/wake, Wi-Fi↔mobile, airplane mode and offline/online tests; no stuck states, leaked TUN or orphan processes.

### Phase 4 — Profile and Xray compatibility
Typed models and parsers for supported protocols; URI/QR/clipboard/deep-link/file/JSON import/export; TLS, Reality, WS, gRPC, TCP and supported options; stable metadata and IDs; capability matrix; malformed/oversized/ambiguous input and fuzz tests.
**Gate:** fixtures per format; conversion + Xray config-test + device connection evidence; no silent option loss or false success.

### Phase 5 — Profile manager and data integrity
Search, groups, sort, edit/clone/delete/bulk actions, duplicate detection, selection, safe replacement; Room transactions/migrations, backup/export, corruption handling and upgrade from installed Nexo.
**Gate:** import/edit/reorder/update/restart/upgrade/restore preserve IDs, selection and data; no secret/profile loss.

### Phase 6 — Subscription manager
Multiple sources/groups, enabled state, custom HTTP headers, update one/all, WorkManager scheduling, network constraints, cancellation and progress. TLS validation, bounded redirects, origin/token/header protection, timeouts and size limits. Atomic snapshot, add/change/remove detection, preserve manual edits/selection, last-good cache and rollback. Optional update→test→sort→remove-invalid as separate choices.
**Gate:** 200/304, auth, redirects, TLS error, timeout, offline, empty/invalid/oversized/duplicate feeds tested; failure never destroys last-good data.

### Phase 7 — DNS, routing and app policy
Typed DNS defaults/custom supported resolvers, bootstrap/fallback; ordered direct/proxy/block rules; GeoIP/Geosite update/import/version/hash/rollback; split tunnel and IPv4/IPv6 route policy. Expose only rules actually implemented by Xray/Android.
**Gate:** DNS/packet leak tests, deterministic rule precedence, direct/proxy/block, app exclusions and malformed-policy tests.

### Phase 8 — Diagnostics and testing
Separate TCP reachability from proxy delay; real proxy test through runtime-supported API; batch test concurrency cap, cancellation/timeouts and per-profile outcomes; traffic/speed only if runtime supports; session health/duration; redacted diagnostics.
**Gate:** tests accurately distinguish TCP from proxy path; secrets absent from logs/exports.

### Phase 9 — Product/UI polish
English Compose dashboard, profile/group/subscription manager, routing/DNS, settings, diagnostics/about; loading/empty/error/unsupported states, accessibility, dark theme, responsive layouts, confirmations/undo. No dead or misleading controls.
**Gate:** first launch→import→select→connect→troubleshoot→refresh→disconnect walkthrough passes.

### Phase 10 — Security and release readiness
Threat review for imports, subscriptions, config files, logs, temp files, backup/export; dependency audit/SBOM/license notices/runtime hashes; signing and update identity verification; ABI packaging, changelog, CI and APK integrity; automated and manual device acceptance.
**Gate:** clean CI on exact commit, tests green, signed install/upgrade verified, device checklist passed, no critical/high issue. No release/tag/artifact upload without explicit approval.

### Phase 11 — Post-v1 decisions
Evaluate new Xray transports/protocols and advanced features only from user demand, runtime capability and maintenance cost. SSH/MasterDNS or a second engine require separate architecture decisions; not v1 commitments.

## 5. Parity checklist

| Capability | Target | Proof |
|---|---|---|
| URI/QR/clipboard/deep link/file import | v1 | parser + device tests |
| Xray JSON import/export | supported subset v1 | round-trip + compatibility tests |
| Profile groups/edit/clone/delete/selection | v1 | repository/UI tests |
| Subscription update one/all, headers, schedule | v1 | HTTP fixtures |
| Atomic replacement and selection preservation | v1 | rollback/merge tests |
| Update→test→sort→remove invalid | optional v1 workflow | use-case tests |
| VLESS/VMess/Trojan/SS/SOCKS | supported Xray subset | golden configs + device tests |
| TLS/Reality/WS/gRPC/TCP | as runtime supports | fixture and device matrix |
| Config test, readiness, VPN start/stop/revoke | v1 | runtime/lifecycle tests |
| Auto-connect/recovery | opt-in v1 | reboot/network matrix |
| DNS/routing/Geo assets/split tunnel | supported subset | leak/rule tests |
| TCP + real proxy delay, traffic stats | runtime-supported | semantic/measurement tests |
| Root, proxy-only, TV, WebDAV, chaining, extra engine | deferred | separate product decision |

## 6. PR quality rules
Small reviewable changes; tests for logic and integration; build/manifest/app ID/ABI/runtime verification; CI green on exact commit before claiming ready; real device required for VPN/TUN/DNS/protection/recovery/signing; document migration and unsupported cases. No automatic merge, release, tag or Actions artifact upload.

## 7. Current status
Phases are pending or in progress until audited and evidenced; this document does not mark them complete. Start with Phase 0, then turn audit findings into a prioritized backlog. Avoid broad rewrite before baseline.

References: https://github.com/2dust/v2rayNG/tree/49a17b3 · https://github.com/XTLS/Xray-core · https://github.com/Erfanbsta/Nexo
