# Xray advanced-capability source audit

> **Historical snapshot:** This source audit records the Xray/FinalMask review at its dated pre-merge baseline. PRs #439–#442 and #444–#445 have since merged; use `MASTER_DEVELOPMENT_PLAN.md` and `XRAY_COMPATIBILITY_MATRIX.md` for current implementation status. The findings below remain useful as source/schema research, not as a statement that those PRs are still open.

> **Historical snapshot — superseded for current compatibility decisions.** This audit is pinned to Xray-core `cb0b20ee851d7fd68a903756b0c6ae3cd6486349` / libXray `v26.12.22`. Nexo now pins official libXray `v26.12.31` / Xray-core `b1ed35bdafa1625a8764fe8df95009fc66df0841`. Use the living `XRAY_COMPATIBILITY_MATRIX.md` and the v26.12.31 source for current schema decisions; do not treat this file as current authority.

**Audit date:** 2026-12-31  
**Nexo baseline before this PR:** `c43c40f8372409ed1e66af3bbdae445f3cd91011` (PR #409 merged; user reports a successful build after PR #409)  
**Pinned Xray-core:** `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`  
**Pinned libXray:** `v26.12.22`  
**Evidence:** pinned source/schema inspection only. No config-test, build, JVM test, instrumentation, CI, APK inspection or physical-device test was run.

This audit records upstream schema facts and Nexo integration boundaries. It does not upgrade any capability to Runtime-supported or Device-verified.

## Multiplexing and XUDP

Sources:
- [infra/conf/xray.go](https://github.com/XTLS/Xray-core/blob/cb0b20ee851d7fd68a903756b0c6ae3cd6486349/infra/conf/xray.go)
- [infra/conf/vless.go](https://github.com/XTLS/Xray-core/blob/cb0b20ee851d7fd68a903756b0c6ae3cd6486349/infra/conf/vless.go)
- [infra/conf/vmess.go](https://github.com/XTLS/Xray-core/blob/cb0b20ee851d7fd68a903756b0c6ae3cd6486349/infra/conf/vmess.go)
- [proxy/vless/account.go](https://github.com/XTLS/Xray-core/blob/cb0b20ee851d7fd68a903756b0c6ae3cd6486349/proxy/vless/account.go)

Findings:
- The active JSON path is `outbounds[].settings.multiplex` for VLESS and VMess. The legacy outbound-level `outbounds[].mux` field is explicitly logged as ignored by the pinned core.
- Fields: `maxInnerConns`, `xudpMaxInnerConns`, `xudpProxyUDP443`, `maxReuseTimes`, `xudpMaxReuseTimes`.
- All numeric pool/reuse values must be non-negative. If both pool sizes are zero, multiplex is disabled. When a pool is enabled, a zero reuse count defaults to 1024.
- `xudpProxyUDP443` accepts `reject`, `allow`, or `skip`; default is `reject`.
- XUDP is not a separate outbound or stream transport. Its pool and UDP/443 policy are part of VLESS multiplex settings.
- Nexo VLESS/VMess share-link converters do not map multiplex URI parameters. Raw JSON pass-through can preserve `settings.multiplex`, but no per-feature packaged config-test or device evidence is recorded.

**Nexo status before PR #405:** raw-JSON import/preservation only. PR #405 adds static app-side validation for VLESS/VMess `settings.multiplex`, including non-negative pinned int16/int32 bounds for pool/reuse values, the `reject|allow|skip` UDP/443 enum, ambiguous aliases and explicit rejection of legacy `outbounds[].mux`. PR #406 adds Android instrumentation golden tests that call the packaged libXray `testXray` API for VLESS/VMess multiplex and UDP/443 policies; these tests are authored but not executed. No URI mapping, managed UI, passing packaged-runtime config-test result or device traffic evidence is established. Status remains Import-supported; do not mark Runtime-supported or Device-verified. Legacy `outbounds[].mux` is ineffective and must not be presented as active configuration.

## FinalMask and QUIC

Sources:
- [infra/conf/transport_internet.go](https://github.com/XTLS/Xray-core/blob/cb0b20ee851d7fd68a903756b0c6ae3cd6486349/infra/conf/transport_internet.go)
- [infra/conf/transport_finalmask.go](https://github.com/XTLS/Xray-core/blob/cb0b20ee851d7fd68a903756b0c6ae3cd6486349/infra/conf/transport_finalmask.go)

FinalMask has separate registries; a mask valid for UDP is not automatically valid for TCP.

| TCP masks | UDP masks |
|---|---|
| `filter` | `filter` |
| `header-custom` | `header-custom` |
| `proxy-protocol` | `mkcp-legacy` |
| `fragment` | `noise` |
| `sudoku` | `salamander` |
| `xmc` | `sudoku` |
| | `xdns` |
| | `xicmp` |
| | `realm` |
| | `udphop` |
| | `turn` |

JSON locations are `streamSettings.finalmask.tcp`, `streamSettings.finalmask.udp`, and the separate `streamSettings.finalmask.quicParams`. UDP port hopping is the UDP FinalMask mask `{"type":"udphop","settings":{"mode":"intervalRemote","interval":30,"remotePorts":"20000-30000"}}`; it is not a `quicParams` field. QUIC validation includes case-insensitive congestion values `reno`, `bbr`, `brutal`, `force-brutal` (empty selects the pinned default); BBR profile is also case-insensitive and may be empty for its default; force-brutal requires upload bandwidth; non-zero brutal bandwidth must be at least 65,536 bytes/second; non-zero receive windows must be at least 16,384; max idle timeout is 4–120 seconds; keepalive is 2–60 seconds; max incoming streams must be at least 8 when set. BBR profile accepts conservative, standard or aggressive (standard default).

Transport-specific restrictions also exist: XDRIVE over H3 to Google Drive allows only the `noise` UDP mask, and XHTTP/QUIC congestion combinations have special handling. Therefore a generic mask editor or universal option set would be unsafe.

The prior Hysteria2 converter mapped port hopping to a non-existent `quicParams.udpHop` field, which the pinned Xray `QuicParamsConfig` does not define. PR #410 corrects this: Salamander and port hopping are emitted under `finalmask.udp`; the `udphop` mask uses `mode=intervalRemote`, `interval` and `remotePorts`. Bandwidth limits remain in `quicParams.congestion=force-brutal` with `brutalUp`/`brutalDown`. Source review found a correctness gap: the converter could emit `force-brutal` with only a download limit, although the pinned schema requires a positive upload bandwidth. The follow-up change rejects download-only and zero-upload + download combinations; positive upload-only and upload+download remain representable. The converter's Mbps inputs are integer-bounded, so any positive Mbps value exceeds the pinned 65,536 bytes/second minimum. This is converter validation evidence only, not packaged-runtime acceptance.

Nexo has a bounded compatibility-policy gate for the pinned TCP/UDP mask registries, FinalMask container shape, QUIC enum/type checks, QUIC receive-window and timeout bounds, `maxIncomingStreams`, and the UDP `udphop` mask's mode, interval, remote IP and remote-port fields. PR #410 extends this with field-level Fragment, Noise and UDPHop settings checks, rejection of ignored QUIC receive-window aliases, case-insensitive QUIC enum handling, bounded QUIC bandwidth parsing using the pinned `Bandwidth.Bps()` unit semantics, and the XHTTP `brutal` incompatibility rule. It rejects unknown mask types in the wrong registry and unknown top-level QUIC fields. The policy validates Fragment/Noise/UDPHop settings, QUIC rate magnitudes and UDP-hop port grammar, but does not validate every other per-mask `settings` schema or all transport-specific pairings; those remain separate audit work. In particular, the policy is not evidence that any mask or QUIC mode is Runtime-supported. JVM regression fixtures are authored but not executed.

**Nexo status:** selected mKCP legacy mapping does not imply general FinalMask support. Full mask/QUIC support remains Import-only or Not audited until each type and valid transport pairing has fixtures and packaged runtime evidence.

## Socket options and Android ownership

Source: [infra/conf/transport_sockopt.go](https://github.com/XTLS/Xray-core/blob/cb0b20ee851d7fd68a903756b0c6ae3cd6486349/infra/conf/transport_sockopt.go).

The pinned schema exposes mark, TCP Fast Open, TProxy, domain strategy, dialerProxy, TCP keepalive/congestion/window/MSS/user-timeout, v6only, interface binding, MPTCP, custom socket options, address/port strategy, Happy Eyeballs and trusted X-Forwarded-For.

Schema acceptance does not prove Android safety. Imported interface binding, marks, custom socket options and dialer proxy behavior must not bypass Nexo `VpnService.protect`, selected physical Network, TUN ownership or local underlay policy. The removed outbound `proxySettings` field is not accepted; upstream points to `streamSettings.sockopt.dialerProxy`.

**Nexo status:** raw JSON pass-through only; no managed UI or Android policy compatibility proof. Do not advertise all sockopt fields as supported.

## DNS and routing

Sources:
- [infra/conf/dns.go](https://github.com/XTLS/Xray-core/blob/cb0b20ee851d7fd68a903756b0c6ae3cd6486349/infra/conf/dns.go)
- [infra/conf/router.go](https://github.com/XTLS/Xray-core/blob/cb0b20ee851d7fd68a903756b0c6ae3cd6486349/infra/conf/router.go)

DNS schema includes nameserver ID/address/client IP/port, domain and expected/unexpected-IP matching, query strategy, fallback controls, tags/timeouts, cache/stale settings, final query, hosts, global query strategy, DNS script and parallel-query settings.

Routing schema includes domain/IP, port, network, source IP/port, user, inbound tags, protocol, attributes, local IP/port, process, local OS, webhook, balancers and balancing strategies. A routing script cannot be combined with ordinary rules or domain strategy. Nexo custom routing intentionally supports a smaller typed subset.

Nexo's active DNS bridge resolves on a selected physical Android Network and preserves Android Private DNS. Imported Xray DNS/routing still needs compatibility review against the bridge, TUN DNS interception, DNS outbound behavior and no-leak guarantees.

**Nexo status:** selected custom DNS/routing paths exist, but full imported schema parity, DNS scripts, balancers, DoH/DoT bootstrap/fallback and physical-network leak behavior remain open.

## Next implementation sequence

1. Decide whether VLESS/VMess multiplex is import-only or user-editable; keep TCP multiplex pools distinct from XUDP pools.
2. Add fixtures for disabled defaults, VLESS/VMess multiplex, XUDP UDP/443 reject/allow/skip, invalid negative values and legacy `mux` ignored/rejected behavior. Run the packaged pinned config-test before marking Runtime-supported.
3. Audit FinalMask by TCP/UDP registry and transport; do not implement a generic free-form editor.
4. Audit sockopt field-by-field against Android protected sockets and physical-network lifecycle; reject conflicts with local policy rather than silently dropping fields.
5. Expand DNS/routing as separate bounded tasks, preserving physical Network DNS resolution and explicit rule order.
6. Keep physical-device traffic, UDP reachability, IPv4/IPv6, DNS leak and no-leak acceptance separate from source/runtime status.

## Validation record

- Inspected pinned upstream source at the exact commit listed above.
- Inspected Nexo converters, config assembler, DNS policy/proxy, routing policy and compatibility validator at baseline `12ea99385d0744709cc3ad5e3254751ef5895151`.
- User reports a successful APK build after PR #407. PR #408 and this PR have not been validated by a user-supplied build/test result. This PR's JVM fixtures are authored only; no build, JVM test, packaged config-test, CI, APK inspection, emulator or physical-device test is run by the assistant.

## PR #410 — FinalMask settings and QUIC semantic validation

Pinned-source files inspected at Xray-core `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`:
- `infra/conf/transport_finalmask.go`: `FragmentMask.Build`, `NoiseMask.Build`, `parseNoiseExp`, and `QuicParamsConfig.Build`.
- `infra/conf/transport_method.go`: `Bandwidth.Bps`.
- `infra/conf/transport_internet.go`: XHTTP and XDRIVE transport-specific QUIC checks.

PR #410 adds:
- Strict allow-lists and typed/ranged validation for Fragment, Noise and UDPHop settings, including range-string parsing, packet encodings, script/noise mutual exclusion, randRange byte bounds and UDPHop mode/interval/remote-port checks; signed ranges retain the pinned parser's behavior.
- QUIC brutal bandwidth parsing with the exact pinned unit aliases and byte/second conversion; reject malformed/overflowing rates, non-zero rates below 65,536 bytes/second, and force-brutal without positive upload bandwidth.
- Validate UDP-hop port/range syntax and reject the pinned XHTTP + `congestion=brutal` combination.
- JVM regression fixtures for valid and invalid settings/rates/pairings.

Limitations: Lua script compilation remains the pinned runtime's responsibility; other FinalMask types still require their own settings schemas. No feature is promoted to Runtime-supported or Device-verified. Tests are authored only; no build, JVM test, packaged config-test, CI or device validation was run.


## PR — additional FinalMask settings schemas

Pinned source rechecked at Xray-core `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`, `infra/conf/transport_finalmask.go`.

The compatibility policy now validates the settings shape and scalar types for these additional masks:
- `filter`: string arrays for `blockedSourceIPs` and `allowedSourceIPs`. IP-rule semantics and GeoData resolution remain the pinned runtime's responsibility.
- `proxy-protocol`: version must be the default zero or version 1/2.
- `salamander`: password type and optional packet-size range (positive, capped at 2048 when enabled).
- `sudoku`: supported canonical/legacy aliases, string/list types, uint32 padding bounds, and rejection of simultaneously supplied aliases.
- `xicmp`: boolean datagram flag and literal IP address list.
- `turn`: server array/object shape, required non-empty server credentials, integer timing fields and boolean channel-bind flag.

JVM regression fixtures cover representative valid and invalid shapes. These checks are intentionally not promoted to packaged-runtime support: no build, JVM test, instrumentation, CI, APK inspection or device test was run for this PR. Complex schemas remain open for separate work: `header-custom` (nested transforms and expression semantics), `xmc` (large Minecraft/XMC schema), `xdns` (resolver/domain/TLS/QUIC semantics), and `realm` (URL, STUN and port-mapping semantics). Runtime remains the final authority for semantic parsing and transport interoperability.


## PR — XDNS FinalMask schema gate

Pinned implementation reviewed: Xray-core `infra/conf/transport_finalmask.go` at `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`.

The UDP `xdns` mask now has a bounded structural validator:
- Domain entries: names, signed int32 field bounds, numeric DNS type arrays, and alphabet type.
- Resolver entries: address arrays, int32 worker, TLS/QUIC object shape, and supported resolver URL schemes (`tcp`, `udp`, `https`; bare host:port follows the pinned UDP default).
- `extraPoll` is constrained to the pinned 0..3 range.
- QUIC resolver congestion `brutal` is rejected, matching the pinned XDNS builder.

The policy deliberately does not claim semantic validation of XDNS domain alphabets, DNS type behavior, TLS credentials/certificates, QUIC nested settings, or resolver reachability. Those remain delegated to the pinned builder/runtime. JVM fixtures cover representative accepted and rejected structures. No build or test was executed for this PR; this remains schema-level evidence only.


## PR — Header-Custom TCP/UDP schema gate

Pinned implementation reviewed: Xray-core `infra/conf/transport_finalmask.go` at `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`, covering `HeaderCustomTCP`, `HeaderCustomUDP`, `TCPItem`, `UDPItem`, `CustomTransform`, `CustomTransformArg`, `validateCustomItemSpec` and `buildCustomTransformArg`.

The compatibility policy now checks:
- Distinct TCP sequence arrays (`clients`, `servers`, `errors`) and UDP item arrays (`client`, `server`), including the UDP `prefix|standalone` mode.
- Item field allow-lists, Int32 delay/rand shape, byte-range bounds, packet encodings (`array`, `str`, `hex`, `base64`), and mutually exclusive item kinds.
- ASCII variable-name grammar for capture/reuse identifiers.
- Recursive transform structure, required operation/arguments, exactly-one-value transform arguments, unsigned 64-bit bounds and nested byte encodings.
- A finite transform nesting limit to keep malformed imported JSON from causing unbounded recursive validation.

The upstream builder leaves transform operation semantics to the runtime; this policy therefore validates the expression envelope and value types, not whether every operation name or metadata key is meaningful. Runtime remains authoritative for expression execution and transport behavior. JVM fixtures cover representative TCP/UDP valid and invalid configurations. No Gradle build, JVM test, packaged config-test, CI, APK inspection, emulator or physical-device test was run for this PR.


## PR — Realm UDP FinalMask schema gate

Pinned implementation reviewed: Xray-core `infra/conf/transport_finalmask.go` at `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`, covering `Realm.Build`.

The UDP `realm` validator checks the `realm://` / `realm+http://` URL envelope (token user-info, host and ID path), a non-empty `stunServers` array with valid host:port entries, and the object/string shapes of `tlsConfig`, `portMapping` and `ipMode`. The pinned builder delegates TLS semantics and port-mapping details to their respective builders/types; this gate intentionally does not claim to validate those nested semantics, resolve STUN hosts or prove Realm reachability.

JVM fixtures cover valid HTTPS/HTTP Realm URL forms and malformed schemes, credentials, STUN lists, ports and TLS container types. No build, JVM test, packaged config-test, CI, APK inspection, emulator or physical-device test was run. Realm remains schema-gated/import-only pending packaged-runtime and traffic evidence.


## PR — XMC TCP FinalMask schema gate

Pinned source reviewed at Xray-core `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`: `infra/conf/transport_finalmask.go` (`XMC.Build`, `XMCProfile.Build`, `XMCYggdrasil`) and `transport/internet/finalmask/xmc/config.proto`.

The new bounded validator checks XMC profile usernames/UUIDs/required texture fields, legacy password presence and byte limit, padding turn shape/ranges/direction, the no-padding conflict, uint32 protocol-version bounds, custom channel string types, and Yggdrasil API/credentials/player/allow-list structure. Protocol-version membership, cryptographic profile verification, TLS/network reachability, padding runtime behavior and Minecraft interoperability remain the pinned runtime's responsibility; this is not a complete XMC runtime certification.

JVM positive/negative fixtures added. No build, tests, packaged-runtime config test, CI, APK, emulator or device validation was run. XMC remains schema-gated/import-only until packaged config tests and real traffic evidence are available.


## PR — pinned Transport/Security compatibility gate

Pinned Xray-core source reviewed at `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`, specifically the stream transport/security builder in `infra/conf/transport_internet.go`. The pinned builder removes legacy XTLS and permits REALITY only with RAW, XHTTP or gRPC. Xray's network aliases map TCP/RAW, GUN/gRPC and SplitHTTP/XHTTP to those transport implementations.

Nexo now performs an early compatibility check for stream security:
- Accepts the pinned security selectors `none`, `tls` and `reality`; rejects removed `xtls` and unknown selectors.
- Restricts REALITY to RAW/TCP, XHTTP and gRPC, including their documented aliases.
- Applies the same check to inbound and outbound stream settings.
- Leaves TLS and transport-specific option semantics to the pinned Xray parser; this does not certify ALPN/ECH/certificate behavior, transport interoperability or live connectivity.

JVM fixtures cover valid and invalid pairings. This is app-side static validation only: no Gradle build, JVM test, packaged-runtime config-test, CI, APK inspection, emulator or physical-device test was run. No capability is promoted to Runtime-supported or Device-tested.


## PR — pinned Sockopt JSON contract and Android boundary

Pinned Xray-core source reviewed at `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`: `infra/conf/transport_sockopt.go`, `infra/conf/transport_internet.go`, `transport/internet/system_dialer.go`, `transport/internet/sockopt_linux.go` and `transport/internet/config.go`.

Nexo now validates the stream-level `sockopt` object against the pinned JSON contract before runtime:
- Checks supported field names and JSON types, signed/unsigned numeric widths, TCP Fast Open boolean/integer forms, domain/address-port strategy enums, Happy Eyeballs shape, and custom socket-option string/integer fields.
- Keeps platform-dependent socket-option execution with pinned Xray; a schema-valid option is not a guarantee that Android's kernel, permissions or device supports it.
- Nexo's libXray dialer/listener controller still calls Android `VpnService.protect()` for runtime sockets and fails closed if protection fails while a VPN owner is active. This does not make user-requested interface binding, packet marks, transparent proxy options or custom kernel socket options harmless; their effective behavior remains platform/runtime dependent.

This is a bounded JSON compatibility gate, not an Android kernel capability probe or a no-leak certification. No Gradle build, JVM tests, packaged-runtime config-test, CI, APK inspection, emulator or physical-device test was run. Sockopt remains Import-supported pending packaged config tests and device-level traffic verification.


## PR #420 — DNS and routing compatibility gate for the 6.2.0 release candidate

Pinned source: Xray-core `infra/conf/dns.go` and `infra/conf/router.go` at `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`.

This release-candidate change adds a bounded Nexo-side preflight for DNS and routing fields that are material to the active Android TUN session:

- DNS query strategies are limited to the pinned `UseIP`, `UseIP4`, `UseIP6` and `UseSys` families; DNS booleans and the uint32 `serveExpiredTTL` field are type/range checked.
- DNS script conflicts enforced by the pinned builder are checked, including global fallback/parallel flags and per-server domain/skipFallback/finalQuery options.
- Routing domain strategy is bounded to `AsIs`, `IPIfNonMatch` and `IPOnDemand`.
- Balancer tags/selectors, supported strategy names and routing-rule target references are checked before libXray receives the session.
- Routing scripts are explicitly rejected for native TUN sessions. The current assembler must inject DNS interception and ordered session catch-all rules; the pinned router does not permit scripts together with rules/domainStrategy, and silently dropping either side would change routing semantics.
- DNS and routing key canonicalization now includes these advanced fields rather than only `servers/hosts/rules`.

This is an early compatibility gate, not full DNS/routing schema parity. Nested DNS nameserver semantics, all routing match fields, balancer strategy-specific settings, observatory/health-check behavior, DNS script execution, and DoH/DoT reachability remain delegated to the pinned runtime or unaudited. No capability is promoted to Runtime-supported or Device-verified. Routing Script remains intentionally unsupported by the current Nexo TUN architecture.

Regression fixtures cover supported/unsupported strategies, DNS field types/ranges, pinned DNS-script conflicts, balancer structure and rule references, routing-script rejection, and malformed containers. Static review only: no Gradle build, JVM tests, packaged libXray config-test, CI, APK inspection or device test was run.


Additional scope boundary for PR #420: the native session policy currently accepts the pinned `random` and `roundRobin` balancer strategies. `leastPing`, `leastLoad` and non-empty `fallbackTag` require a configured observatory; Nexo has not integrated observatory lifecycle/health-check ownership into the native VPN session, so those options are intentionally rejected rather than accepted and allowed to fail at runtime. Routing Script remains intentionally rejected for the same session-ownership reason. This does not mean DNS Script is unsupported: DNS Script is retained when it obeys the pinned DNS builder's mutual-exclusion rules.
