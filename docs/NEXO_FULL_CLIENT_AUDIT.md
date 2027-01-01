# Nexo full client audit (Phase Zero)

## Scope and limits

| Item | Reviewed |
|---|---|
| Nexo | `main` at `a2aefd01` (after PR #424, release `v6.2.0`) |
| Pinned engine | libXray `v26.12.22`, Xray-core `cb0b20ee` |
| Newer engine | Xray-core `v26.12.31` (`b1ed35bd`), libXray tag `v26.12.31` |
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

The libXray tag and `libxray-android.zip` asset exist. SHA-256 of the downloaded asset: `df683072476742bb16b1849dac2134f37ac4ace97fa4d53d18c60577f086bc0d`. ABI contents and the JNI surface were **not** inspected.

Differences from the pin that affect Nexo (`infra/conf`, `app/router`):

- The FinalMask `sudoku` schema was replaced: old table and padding fields are gone, `password` must be a UUID, and `paddingRate`/`lowEntropy` are new. `NativeXrayFinalMaskPolicy.validateSudoku`, its tests and any form fields must change together with the pin.
- XDRIVE gained a database backend. Nexo rejects XDRIVE, so no change is needed.
- Router context was refactored and `userLevel` matching added. Routing behavior needs a regression run.

Decision: do not bump in this change. It needs the schema update, a build and the runtime config tests.

## Prioritized tasks

| # | Task | Depends on |
|---|---|---|
| 1 | Build, run JVM tests and verify domain routing on a device | this change |
| 2 | Upgrade to libXray `v26.12.31` with the `sudoku` changes | 1 |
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
