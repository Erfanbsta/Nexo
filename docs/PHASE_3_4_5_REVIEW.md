# Phase 3–5 Implementation Review

This review is based on the current `main` code and the focused files inspected for this change. It is a code-level inventory, not a physical-device acceptance report.

## Phase 3 — VPN engine and network reliability

Already present:
- Engine lifecycle is abstracted behind `VpnEngine` and `VpnConnectionPort`, allowing lifecycle tests without Android.
- UI connection state follows native engine status events; connecting/disconnecting operations are guarded and have timeouts.
- Immediate native disconnect during connect is handled as a failed attempt, with regression tests for stale permission/init events.
- Real-delay probes use the saved profile with the same DNS and routing customizers; per-profile probes are blocked while a tunnel is active.
- Native counters, session duration, current-connection delay, and server delay are exposed to the UI.

Still requires device/network verification:
- Long-duration sessions, device sleep/wake, network changes, IPv4/IPv6 behavior, Android Always-on/lockdown interactions, DNS leak behavior, and reconnect behavior on Galaxy A55 / Android 17.
- CI tests do not prove traffic is routed as intended on every server/network.

## Phase 4 — Profiles and subscriptions

Already present:
- Multi-format import and profile management (rename, group, favorite, duplicate, delete, sort/search, copy and QR export).
- Subscription download is bounded by timeout and response size, validates HTTP/HTTPS consent, limits redirect count, and scopes certificate bypass to the original host.
- Reconciliation attempts exact configuration matching, then only an unambiguous protocol/name match; it preserves stable ID, local name, group, User-Agent, creation time, favorite, selection and other profile metadata.
- Empty/invalid responses and unexpectedly large shrink results are guarded against; unrelated profiles are retained.

This PR closes a redirect-policy gap: HTTP opt-in must not allow an HTTPS subscription to downgrade to HTTP through a redirect.

## Phase 5 — Advanced configuration

Already present:
- DNS presets and custom HTTPS DoH with bootstrap address support, applied to a copy of the imported Xray profile.
- Domain/full/keyword/regexp, IP/CIDR, GeoIP and GeoSite routing matchers with Proxy/Direct/Block actions.
- Per-app split tunneling using Android launcher package visibility rather than broad `QUERY_ALL_PACKAGES`.
- Protocol import is limited to the parser/engine's actual supported formats; import recognition is not a guarantee every profile/server option is runtime-compatible.

Not included as new features in this review:
- Incoming deep-link/app-link handling for configuration imports.
- Adding protocol or advanced Xray options beyond the capabilities exposed by the pinned `flutter_vless` / Xray runtime.
- New network behaviors that require physical device testing.

## Validation boundary

This PR adds focused redirect-policy unit tests. Flutter analyze/test and Android build results must be taken from the GitHub Actions run after the branch is pushed; physical-device/network acceptance remains manual.
