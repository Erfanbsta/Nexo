# Nexo full client audit (Phase Zero)

## Scope and limits

| Item | Reviewed |
|---|---|
| Nexo baseline | `main` at `bb8f1ed` (after PR #426, release `v6.2.0`) |
| Engine before Phase 1 | libXray `v26.12.22`, Xray-core `cb0b20ee` |
| Phase 1 target | libXray `v26.12.31`, Xray-core `b1ed35bdafa1` |
| v2rayNG | default branch at `e20a08a` (2026-12-31, 2.4.x line). The stable 2.3.15 tag was not compared separately |

This is a **static source review**. Nothing was built, tested, run on a device or measured for this document.

Read in detail: config assembler, DNS policy, subscription fetcher/importer/repository, share-intent handling, latency tester, GeoData, manifest, Home and subscription actions, and the upstream sources cited below.
Not reviewed line by line: FinalMask and Socket policy rules, the VPN service lifecycle beyond startup, and most Compose screens. Happ, Hiddify and NekoBox were not reviewed. No performance, battery, accessibility, dependency-vulnerability or license audit was done.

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
| Multiplex / XUDP controls | Yes | Partial | Raw JSON only |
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

Phase 1 now pins the official libXray `v26.12.31` Android release and its Xray-core dependency `b1ed35bdafa1625a8764fe8df95009fc66df0841`. The libXray tag commit is `3f1c73736080fa14e483725f863cb11ff28effac`.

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

**Validation boundary:** upstream libXray CI/build passed, and the downloaded official AAR was inspected. No Nexo Gradle build, JVM tests, packaged Nexo config-test, Nexo CI, emulator or physical-device test was run for this upgrade. Existing feature statuses must not be promoted to Runtime-supported or Device-verified until the corresponding packaged-runtime and device evidence exists.

## Prioritized tasks

| # | Task | Depends on |
|---|---|---|
| 1 | Run Nexo build, JVM tests and packaged-libXray config tests; verify routing on a device | Phase 1 PR merge / owner validation |
| 2 | Pin libXray `v26.12.31`, migrate `sudoku` to `tsudoku`, and cover the new `userLevel` matcher | Implemented in Phase 1 PR; runtime/device validation remains pending |
| 3 | Drop imported inbounds; review what else imported JSON may control (`log` file paths, `api`, `metrics`, `stats`) | 1 |
| 4 | Subscription traffic/expiry info and optional auto update | |
| 5 | Profile search | |
| 6 | Latency test for the active connection | |
| 7 | Quick Settings tile, then real Always-on support (system start path) | 1 |
| 8 | Include-only per-app mode; MTU and IPv6 settings | |
| 9 | Multiplex/XUDP controls in the editor; MASQUE share links | 2 |
| 10 | Packaged-runtime golden tests and device acceptance per matrix row | device |

## Open security and architecture blockers

- Imported JSON sections such as `log`, `api` and `metrics` are passed to Xray; their effect in this app has not been audited.
- Real Always-on support needs a consent-checked system start path; the service is designed to refuse it today.
- Balancers and observatory have no verified health-check lifecycle.
- GeoData licensing still needs legal review (see the third-party notices).
- No physical-device evidence exists for any matrix row.
