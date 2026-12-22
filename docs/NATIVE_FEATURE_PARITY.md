# Native Feature Parity Matrix

Source inventory: current Flutter screens under `lib/screens/` and `lib/screens/settings/`, plus current Flutter VPN/plugin behavior. This matrix is intentionally conservative: a screen existing in Flutter is not considered Native-complete merely because a Native shell route exists.

| Flutter capability / source | Native status on PR #181 | Gap / acceptance needed |
|---|---|---|
| Home dashboard and connection control (`nexo_home_page.dart`) | Partial: Native home shows stored profile count and links to profile/settings routes | Native connection UI, actual runtime status, connect/disconnect, latency, traffic and errors are absent; no fake connect control |
| Profile list, selection and metadata | Partial: Room-backed list, metadata-only selection, reorder, rename/group/delete, encrypted VLESS link import/export, SAF plain-text link file prefill | Protocol config conversion, all formats, QR/file/share import, editor, active-engine selection, safe data parity |
| QR scan (`qr_code_scanner_page.dart`) | Partial: Android `vless://` deep-link entry is registered and validated; no camera scan UI; selected plain-text VLESS link file is bounded to 16 KB and requires user-confirmed import | Camera permission, QR reader, scan UI and camera/device test coverage |
| Settings root (`settings_root.dart`) | Partial | Real setting-by-setting inventory/port and persisted behavior required |
| Appearance (`appearance_page.dart`) | Partial: Native System/Light/Dark theme and haptics | Full palette, language/localization, settings parity and accessibility review |
| DNS (`dns_page.dart`) | Not implemented | Port DNS models/options, Xray config mapping, actual runtime and leak/routing tests |
| Routing (`routing_page.dart`) | Not implemented | Rules UI/domain, validated config generation and engine acceptance |
| Split tunneling (`split_tunnel_page.dart`) | Not implemented | Android package selection, allow/deny semantics, VPN builder integration and device tests |
| Subscriptions (`subscriptions_page.dart`) | Bounded raw/Base64 VLESS content parser and UI for already-downloaded content; bounded SAF file import (1 MB), duplicate/invalid-entry checks and atomic encrypted import. URL/source management, secure fetching, refresh/status, transactional profile reconciliation preserving user metadata still absent | URL/source management, secure fetch, timeouts/cancellation, refresh/status, transactional profile reconciliation, preserving user metadata |
| About/version (`about_page.dart`) | Not implemented | Native app version, runtime/build provenance, licenses and diagnostics |
| Existing Flutter VPN service/TUN owner | Intentionally remains current production owner | Native Xray runtime, supported Xray-to-TUN handoff, one-owner lifecycle, foreground service, routes/DNS/IPv4/IPv6, recovery and real-device no-leak proof |
| Legacy data migration | Core primitives previously merged; Native production UX not implemented | Actual Flutter export fixtures, consent, verified backup, progress/recovery/rollback, settings/subscription migration and restart tests |

## Completion policy

- "Partial" means working code for the explicitly named increment only; it does not imply parity.
- No Native VPN connect action should be exposed until a real Xray runtime and single-owner TUN handoff are implemented and verified.
- Flutter and its data remain intact until all parity and migration acceptance gates pass.
- The Native Foundation workflow produces a debug/test artifact only. It is not a release workflow.
