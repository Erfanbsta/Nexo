# Nexo full client audit (Phase Zero)

## Scope and limits

| Item | Reviewed |
|---|---|
| Nexo baseline | Historical source-review baseline `39d26df3d598d178ce0863b9accd989f3c08d62e`; current follow-up baseline `be6af0b7415e03f7cf997972f884fa792396d081` (stable `v6.2.0`; PRs #452–#457 merged after the historical review) |
| Pinned engine | official libXray `v26.12.31`; embedded Xray-core `b1ed35bdafa1625a8764fe8df95009fc66df0841` |
| Xray latest stable | `v26.12.31`, published 2026-12-31; GitHub marks it non-prerelease |
| v2rayNG stable | `2.3.15`, commit `57907cf354d9769200ed4717b4430d605abe0952`, published 2026-11-01 |
| v2rayNG pre-release | `2.4.10`, commit `e20a08af60cdf2fe6675421ddc7991f94b23e8e6`, published 2026-12-31; GitHub marks it prerelease |

This is a **static source review**. Nothing was built, tested, run on a device or measured for this document.

This is a **source-level audit**, not runtime or device acceptance. The reviewed main commit is `39d26df3d598d178ce0863b9accd989f3c08d62e`. The source review includes the app screens, VPN service, connection controller, Xray assembler, DNS/routing, FinalMask and socket policies, subscription paths and libXray provenance. PRs #439–#442 and #444–#445 have since been merged. No build or test was run during this documentation refresh. The owner reported a successful build after PR #431; no build/test evidence for the post-#434 baseline or these later merges was supplied or run here. Packaged-runtime instrumentation and physical-device traffic remain unverified.

Happ, Hiddify and NekoBox were not source-audited in this pass; use them as targeted references during the relevant feature PRs rather than treating them as completed parity reviews. Performance/battery measurements, full accessibility review, dependency vulnerability/SBOM work and complete licensing review belong to Phase Eight and remain open.

## Follow-up review after beta UX PRs #452–#457 (2027-01-01)\n\nThis is a focused delta review, not a claim that the entire Phase Zero audit was repeated. PR #452 adds stricter structural validation for DNS/routing input; its regression tests remain unexecuted. PR #453/#454 refine existing profile-editor and Settings presentation without changing Nexo's visual identity. PR #455 improves import/subscription result counts and skipped-entry safety; per-entry skip reasons are still not exposed. PR #456 adds the beta smoke checklist. PR #457 adds a Select failed action after ping that feeds the existing manual bulk-selection flow; it does not delete profiles automatically.\n\nThe last recorded green validation run #718 predates PRs #452–#457. No current-main build, tests, CI, instrumentation or device acceptance is claimed here. Runtime/device evidence in the compatibility matrix remains unchanged.\n\n## Current Nexo screen and lifecycle audit

| Area | Source reviewed | Current capability / finding |
|---|---|---|
| Navigation and app shell | `MainActivity.kt` | Home, new config, import profile, edit profile, Settings, Network settings, Logs and About routes; animated navigation and existing Nexo bottom bar remain the product shell. |
| Home and profiles | `HomeScreen.kt`, `MainActivity.kt` | Profile list/selection, subscription grouping/collapse, local and subscription profile sorting, ping batch/cancel, import entry points (clipboard, QR, file, manual), single-source and update-all actions, edit/export/duplicate/delete flows. Merged PR #440 adds search across local and subscription profile display name, group and protocol; invalid-profile removal after a test remains absent. |
| Profile editor/import | `NativeProfileEditScreen.kt`, `NativeProfileImportScreen.kt`, `NativeNewConfigScreen.kt`, `NativeProfilePayloadParser.kt`, `NativeProfileExporter.kt`, `ConfigForm.kt` | Guided share-link editor with raw JSON advanced input, validation/test action, QR/copy export, name/group editing, duplicate/delete and import from link/Base64/WireGuard text/JSON. Merged PR #432 adds guided VLESS/VMess Multiplex/XUDP controls; #434 adds Hysteria2 hopping/bandwidth controls; #444 adds typed Fragment fields; #445 adds Hysteria2 QUIC congestion/BBR fields. Full schema-aware advanced coverage remains incomplete; unsupported import entries are counted but detailed per-entry reasons are not surfaced in the Home completion message. |
| Connection and service lifecycle | `ConnectionController.kt`, `NativeXrayVpnService.kt`, `NativeVpnSessionCoordinator.kt`, `NativeVpnSessionResourceGroup.kt` | One explicit consent-checked bound-service startup path; implicit `ACTION_START` fails closed; foreground state precedes TUN/resource setup; one resource owner serializes cleanup; authenticated packet-path readiness is required before Connected; startup failures roll back. A degraded session retains its TUN until explicit stop/reconnect. |
| Network handover | `NativeXrayVpnService.kt`, `NativeLibXrayRuntimeResource.kt` | Android underlying-network metadata is tracked and selected physical DNS resolution is session-scoped. Existing Xray sockets are not migrated when the underlying network changes; recovery is a separate reconnect/probe-gated operation. Physical handover and no-leak behavior are not device-verified. |
| Network settings | `NativeNetworkSettingsScreen.kt`, `NativeXrayDnsPolicy.kt`, `NativeXrayRoutingPolicy.kt` | DNS profile presets/custom DoH endpoint + bootstrap, routing presets/custom text rules, per-app exclusion list and subscription User-Agent. No include-only app mode, user-selectable IPv6 policy or MTU control is exposed. |
| Settings | `NativeSettingsScreen.kt`, `AppPreferencesRepository.kt` | Routing/DNS/per-app navigation, sorting, subscriptions/User-Agent, theme, text scale, animation and haptic preferences, notification profile/traffic options, GeoData manager, logs and About. |
| Diagnostics and About | `NativeLogsScreen.kt`, `NativeDiagnosticsLogStore.kt`, `NativeAboutScreen.kt` | In-memory redacted logs can be copied or cleared; copied report includes app and Android version. About shows app version and queries the Xray runtime version, and hosts the update center. No complete structured runtime/ABI/TUN/DNS diagnostic bundle is currently recorded in the report. |
| GeoData | `NativeGeoDataManagementCard.kt`, `NativeGeoDataUpdater.kt`, `NativeGeoDataMetadataStore.kt` | Manual Loyalsoldier pair update with pinned bootstrap data, validation, rollback/journal and runtime-session gate. Device routing acceptance and legal review remain open. |

### Engine-policy source review

- `NativeXrayFinalMaskPolicy.kt` now uses the v26.12.31 TCP/UDP registries and typed bounded checks for the implemented mask settings, including Header-Custom, Filter, Proxy Protocol, Fragment, Noise, Salamander, Tsudoku, XDNS, Xicmp, TURN, XMC, Realm and UDPHop. QUIC parameter bounds and selected transport incompatibilities are checked. This is a preflight policy; it is not a generic editor or runtime/device evidence.
- `NativeXraySocketPolicy.kt` restricts the pinned SocketConfig key set, custom sockopts, Happy Eyeballs and bounded scalar/enum fields. Merged PR #442 corrects the schema to accept Xray's int32 `tfo` and `receiveOriginalDestAddress`, with positive/negative fixtures authored but not executed in this review. Android socket ownership and `VpnService.protect` remain authoritative. Imported custom socket settings still require packaged-runtime and device behavior evidence.
- `NativeXrayDnsRoutingPolicy.kt` checks bounded DNS fields, query strategies, rule targets/references, balancer types/selectors and `userLevel`. The native TUN path rejects routing script and balancer health strategies that require an Observatory lifecycle Nexo does not own.
- Merged PR #439 removes the imported-inbound loopback rewrite and rejects non-empty imported inbounds, API/metrics listeners, observatory probes and unsafe access/file logging. This closes the identified unmanaged-listener exposure at the assembler policy boundary. Regression fixtures are authored but have not been executed in this review; packaged-runtime and device verification remain pending.

## v2rayNG stable versus pre-release comparison

The prior parity table described v2rayNG generically and therefore hid important differences between its stable and pre-release channels. The official GitHub release metadata was checked separately for `2.3.15` (stable) and `2.4.10` (pre-release).

| Capability | v2rayNG 2.3.15 stable | v2rayNG 2.4.10 pre-release | Nexo at this audit |
|---|---|---|---|
| Subscription workflow | Update, test after update, remove invalid after test, sort after test; custom HTTP headers | Adds per-subscription update and selectable update actions; subscription usage display moved into groups | Single/update-all and optional ping after update exist; no scheduled auto-update, arbitrary custom headers, traffic/expiry parsing or remove-invalid-after-test option |
| Ping and latency | TCP ping with bounded concurrency | Adds real connection latency test timeout (default 12s), auto-scroll after sort | Batch ping and cancellation exist; no equivalent active-proxy real connection latency test |
| Custom outbound JSON | Existing custom JSON configuration flow | Explicit custom outbound JSON import | Phase 2 adds standalone outbound JSON import with original-payload preservation and resolver wrapping; full guided editor remains absent |
| MASQUE / WARP | Not in the stable release notes | MASQUE (+WARP) share-link support | Phase 2 adds v2rayNG-format MASQUE/WARP URI import; packaged-runtime and UDP/TUN traffic remain unverified |
| Routing rule sets | Existing routing rules | Import rule sets from network URL, clipboard and QR | GeoIP/GeoSite updater and text rules exist; no general remote rule-set URL/QR importer |
| Hysteria2 port hopping | Existing Hysteria2 support | Adds global port-hopping interval setting | Per-config Hysteria2/UDPHop mapping and validation exist; no global interval preference/editor |
| XDRIVE | Not listed in stable release notes | XDRIVE transport editor support | Intentionally rejected pending Android storage/network lifecycle and security design |
| Multiplex | Mux available in server settings | Mux settings moved to per-profile controls | PR #432 adds guided VLESS/VMess Multiplex/XUDP controls and a Nexo-namespaced link extension; source fixtures authored but not executed; no passing packaged config-test recorded |
| WireGuard | Adds `remoteDNS` field | No new WireGuard change called out | PR #429 maps `remoteDNS` from share links and wg-quick configs; parser/converter/resolver fixtures are authored, but packaged-runtime and device UDP/DNS behavior remain unverified |
| Platform UI | Compose migration and phone UI | Android TV screens and UI updates | Native Compose phone UI with Nexo identity; Android TV is not a current target |

This comparison is feature-oriented, not a line-by-line audit of every v2rayNG screen or every upstream class. Release notes are cross-checked against source for MASQUE parsing, custom outbound parsing, XDRIVE transport fields, subscription usage metadata and the profile editor. Do not infer that a v2rayNG feature is safe or directly portable to Nexo.

## Findings fixed with this audit

| Severity | Finding | Evidence | Fix |
|---|---|---|---|
| High | Domain and GeoSite routing rules could not match device traffic: the TUN inbound had no sniffing, so Xray saw only IP addresses. This affected "Bypass Iran sites" (domain part), "Block ads" and custom domain rules | `NativeXrayConfigAssembler`; Xray `proxy/tun/handler.go`, `app/dispatcher/default.go` | Sniff HTTP/TLS/QUIC with `routeOnly` |
| High | Inbounds from imported JSON ran unchanged. Xray's default listen address is all interfaces, so a provider config could open a proxy to the local network | `NativeXrayConfigAssembler` | Non-loopback listen addresses are replaced with `127.0.0.1` |
| Medium | Android offered Always-on VPN although the service refuses a system start; with lockdown this blocks all traffic | `AndroidManifest.xml`, `NativeXrayVpnService.onStartCommand` | `SUPPORTS_ALWAYS_ON=false` |
| Medium | `hysteria2://` and `hy2://` were registered deep links that the parser rejected | `NativeProfileShareIntentParser` | Accepted, plus `wireguard://` and `wg://` |
| Medium | Any JSON config with a legacy `mux` block was rejected, even when disabled | `NativeXrayMultiplexPolicy` | Only an enabled legacy `mux` is rejected |

Loopback inbounds are still reachable by other apps on the same device. Nexo does not use imported inbounds, so removing them is a reasonable follow-up.

## Feature parity with v2rayNG

Status: **Yes**, **Partial** (works with limits or raw JSON only), **No**. "Yes" means present in source, not device-verified.

| Area | v2rayNG | Nexo | Notes on Nexo |
|---|---|---|---|
| VLESS, VMess, Trojan, Shadowsocks, SOCKS, Hysteria2, WireGuard | Yes | Yes | Form editor and share links |
| HTTP/HTTPS proxy | Partial | Yes | |
| MASQUE share link | Yes (`MasqueFmt`) | Partial | Raw JSON only |
| Custom JSON config / outbound | Yes | Yes | |
| RAW, WS, gRPC, HTTPUpgrade, XHTTP, mKCP, TLS, REALITY | Yes | Yes | Per-combination runtime evidence is in the compatibility matrix |
| Multiplex / XUDP controls | Yes | Partial | Guided VLESS/VMess editor controls and Nexo-namespaced link mapping in merged PR #432; source fixtures authored but not executed; no packaged-runtime evidence |
| Fragment | Global setting | Partial | Per config |
| Sniffing | Setting | Yes | Always on, route only; no setting |
| Routing domain strategy setting | Yes | No | |
| Routing rule sets management | Yes | Partial | Presets and text rules |
| Balancer / observatory | Yes | Partial | Validated raw JSON; lifecycle not verified |
| Remote DNS choice | Yes | Yes | Profile, three DoH presets or custom DoH |
| Domestic DNS, hosts, FakeDNS | Yes | Partial | Raw JSON only |
| Per-app routing | Include or exclude | Partial | Exclude only |
| IPv6 / prefer IPv6 settings | Yes | No | IPv6 is always routed into the tunnel |
| MTU setting | Yes | No | |
| Local SOCKS/HTTP sharing | Yes | No | |
| Proxy-only mode | Yes | No | |
| Subscription auto update | Yes | No | |
| Update all subscriptions | Yes | Yes | Added with this audit |
| Subscription traffic/expiry info | Yes | No | |
| Profile search | Yes | No | |
| Sort by name / latency | Yes | Yes | |
| Remove invalid configs after test | Yes | No | |
| Latency test while connected | Yes | No | `pingBatch` cannot run during a managed session |
| Custom test URL, timeout, concurrency | Yes | No | |
| Quick Settings tile, widget, shortcut, boot start | Yes | No | |
| Backup / restore (incl. WebDAV) | Yes | No | |
| GeoData update | Yes | Yes | Verified pair, rollback; single source |
| In-app app update | Yes | Yes | |
| QR, clipboard, file, deep link import | Yes | Yes | |

Nexo-specific strengths to keep: encrypted profile storage, fail-closed config assembly, verified and crash-recoverable GeoData publication, and its own UI.

## Xray `v26.12.31` upgrade assessment

Phase 1 is merged in PR #427. The current `main` pin is official libXray `v26.12.31` and Xray-core `b1ed35bdafa1625a8764fe8df95009fc66df0841`. The libXray tag commit is `3f1c73736080fa14e483725f863cb11ff28effac`.

The upstream libXray build workflow run `52933619714` completed successfully, including the Android AAR build, all four Android ABIs, and the release job. The packaged AAR was inspected independently:
- SHA-256: `7a598b78d872576d9ce41cf0e5ec8ed5a7f10084328bef83cd55abe5d8ffc0da`.
- `classes.jar` contains `libXray.LibXray`, `libXray.DialerController`, and `go.Seq`; the public `invoke`, socket-controller registration, DNS and reset methods used by Nexo remain present.
- `libgojni.so` is present for `armeabi-v7a`, `arm64-v8a`, `x86` and `x86_64`.
- The Gradle bootstrap now pins the inner AAR checksum, validates the release ZIP entry before extraction, and retains the existing class/ABI checks.

Relevant Xray-core changes across the 27 commits from `v26.12.22` to `v26.12.31`:
- FinalMask `sudoku` was removed and replaced by `tsudoku`. The new schema requires a UUID password and accepts `paddingRate` (0..1) and `lowEntropy`; the old custom-table and padding-min/max fields are no longer valid. Nexo's TCP/UDP registries and strict settings validator now match this schema; legacy `sudoku` is rejected.
- Router context was refactored and `userLevel` matching was added. Nexo now validates the `userLevel` PortList shape and uint16 ranges before passing routing rules to Xray.
- XDRIVE gained a database backend and additional storage code. Nexo continues to reject XDRIVE; no unsupported UI or runtime capability is advertised.
- gRPC, WebSocket, MASQUE, HTTP/2 fingerprinting, TLS, Hysteria, DNS, WireGuard and proxy implementations also changed upstream. This source diff is not proof that each affected transport works in Nexo; keep per-combination compatibility evidence separate.

The libXray Invoke API remains version 3. Nexo's reflection-based boundary still targets the same methods and the runtime version expectation is updated to `26.12.31`.

**Validation boundary:** upstream libXray CI/build passed and the official AAR was inspected. PR #427 did not run a Nexo build or test. The owner subsequently reports a green post-merge build; no exact task/run ID was provided, and no GitHub Actions run is associated with merge commit `7c44f8e`. Packaged Nexo config-test/instrumentation and physical-device tests remain unverified. Existing feature statuses must not be promoted to Runtime-supported or Device-verified until the corresponding evidence exists.

## Phase 2 implementation update (source review, 2027-01-01)

The Phase 2 implementation PR now adds MASQUE/WARP URI import and Android VIEW routing, standalone Custom Outbound JSON preservation and runtime wrapping, and WireGuard remoteDNS mapping for both share-link dns and wg-quick DNS entries. Hysteria2 port-hopping, Salamander and QUIC force-brutal validation already have positive/negative source fixtures. See PHASE_2_PROTOCOL_COMPLETENESS.md and the compatibility matrix. This is not packaged-runtime or device acceptance; all new capabilities remain Import-supported.

## Prioritized tasks

| # | Task | Depends on |
|---|---|---|
| 1 | Record the exact green post-merge build task/run; execute packaged-libXray instrumentation golden tests when a device is available | PR #427 merged; owner reports build green, packaged runtime/device gates remain open |
| 2 | Pin libXray `v26.12.31`, migrate `sudoku` to `tsudoku`, and cover the new `userLevel` matcher | Complete in merged PR #427; runtime/device validation remains pending |
| 3 | Remove or explicitly disable unsupported imported inbounds; audit imported `log`, `api`, `metrics` and `stats` controls | Security hardening PR; source/runtime review required |
| 4 | Subscription traffic/expiry info and optional auto update | |
| 5 | Profile search | |
| 6 | Latency test for the active connection | |
| 7 | Quick Settings tile, then real Always-on support (system start path) | 1 |
| 8 | Include-only per-app mode; MTU and IPv6 settings | |
| 9 | Multiplex/XUDP controls in the editor; MASQUE URI import and custom-outbound format | Phase 2 protocol/editor work |
| 10 | Packaged-runtime golden tests and device acceptance per matrix row | device |

## Open security and architecture blockers

- Imported JSON sections such as `log`, `api` and `metrics` are passed to Xray; their effect in this app has not been audited.
- Real Always-on support needs a consent-checked system start path; the service is designed to refuse it today.
- Balancers and observatory have no verified health-check lifecycle.
- GeoData licensing still needs legal review (see the third-party notices).
- No physical-device evidence exists for any matrix row.
