# Phase 3 — Engine, Real Delay, DNS and Routing Audit

## Runtime facts

- The app uses the native Android Xray runtime through the pinned `flutter_vless` bridge. The core performs protocol processing; Flutter owns the app UI and service coordination.
- Per-profile delay tests call the native `getServerDelay(config)` API and report the engine's HTTP probe latency in milliseconds. This is not an ICMP ping and is not a TCP-connect-only measurement.
- Delay probes launch an isolated native profile runtime. Nexo intentionally prevents a per-profile probe from running while the device VPN is connected and probes multiple profiles sequentially to avoid competing core instances.
- Active-session delay uses the engine's `getConnectedServerDelay()` API. Its exact probe implementation is owned by the pinned native integration, not by Dart.
- DNS selections are applied to a derived profile for the next connection. Cloudflare, Google and Quad9 use Xray's `https+local` DoH endpoint form, hostname bootstrap mappings, and retain imported resolver entries/rules.
- Custom routing rules are prepended to imported Xray routing rules. Supported matchers are domain/full/keyword/regexp, IP/CIDR, GeoIP and GeoSite; actions target proxy, freedom/direct or blackhole/block outbounds.
- Android per-app exclusions are passed to the native VPN start call as blocked package names. This is the plugin's VPN exclusion model; it is not a separate Dart packet-routing implementation.

## Safety and compatibility boundaries

- Imported profile data is not rewritten in storage when app DNS or routing preferences are applied; customizers work on decoded copies.
- DNS and routing options are not advertised as active on an already-running tunnel; they take effect on the next connection.
- Nexo cannot guarantee that every imported Xray rule, GeoIP/GeoSite database tag, or DNS behavior is supported by every remote profile/runtime combination. Native engine behavior must be verified on a real Android device and network.
- The Dart unit suite validates profile construction, validation and service coordination. It cannot prove real network reachability, DNS leak resistance, TLS behavior or latency quality. Those require device/network acceptance testing.
