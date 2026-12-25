# Native Feature Parity Matrix

Historical source inventory: this matrix began as a comparison against the former Flutter screens under `lib/screens/` and Flutter VPN/plugin behavior. Those sources and Flutter build tooling have since been removed. The historical entries below are retained to explain migration scope; the current Native status is recorded at the end of this document.

| Flutter capability / source | Native status on PR #181 | Gap / acceptance needed |
|---|---|---|
| Home dashboard and connection control (`nexo_home_page.dart`) | Partial: Native home shows stored profile count and links to profile/settings routes | Native connection UI, actual runtime status, connect/disconnect, latency, traffic and errors are absent; no fake connect control |
| Profile list, selection and metadata | Partial: Room-backed list, metadata-only selection, reorder, rename/group/delete/duplicate, case-insensitive search across profile names/groups, saved-order or A–Z presentation sorting, encrypted VLESS link import/export, SAF plain-text link file prefill | Protocol config conversion, all formats, QR/file/share import, editor, active-engine selection, safe data parity |
| QR scan (`qr_code_scanner_page.dart`) | Partial: Native profile import now invokes Google Code Scanner for QR-only scans, validates the returned payload before showing it for user confirmation, and retains clipboard/file/deep-link fallbacks; no app camera permission is requested | Device test on Google Play services and non-Play-services devices; scanner availability/module-download failure UX; complete camera/QR parity review |
| Settings root (`settings_root.dart`) | Partial | Real setting-by-setting inventory/port and persisted behavior required |
| Appearance (`appearance_page.dart`) | Partial: Native System/Light/Dark theme and haptics | Full palette, language/localization, settings parity and accessibility review |
| DNS (`dns_page.dart`) | Partial: Native screen now edits/persists legacy DNS mode, custom endpoint and bootstrap values; sensitive fields are encrypted at rest where applicable | Engine config mapping, validation against selected runtime, live DNS behavior and leak tests remain pending |
| Routing (`routing_page.dart`) | Partial: Native multiline routing-rule editor with bounded input and encrypted persistence | Rule model/parser, validated Xray config generation, GeoIP/GeoSite semantics and engine acceptance remain pending |
| Split tunneling (`split_tunnel_page.dart`) | Partial: Native package-exclusion editor, searchable launcher-app picker (without broad QUERY_ALL_PACKAGES visibility), strict package-name validation and bounded list persistence | allow/deny semantics, VpnService.Builder integration and device tests remain pending |
| Subscriptions (`subscriptions_page.dart`) | Bounded newline/Base64 multi-protocol share-link parser and UI for already-downloaded content; source URLs encrypted in Native DataStore with add/edit/delete, bounded HTTPS fetch using the saved validated User-Agent, review-before-import and persistent fetch status; bounded SAF file import (1 MB), duplicate/invalid-entry checks, strict import, and idempotent additive refresh that preserves all existing profiles and never auto-deletes removed entries. Full source-to-profile ownership tracking, update/reconciliation of changed entries and rollback to last-good subscription snapshots remain absent | URL/source management, secure fetch, timeouts/cancellation, refresh/status, transactional profile reconciliation, preserving user metadata |
| About/version (`about_page.dart`) | Partial: Native About/readiness page shows app version/build and Android API/release context | License inventory, richer diagnostics and full Flutter parity remain pending |
| Former Flutter VPN service/TUN owner | Removed from the app; Native is the only packaged VPN implementation | Complete real-device acceptance of traffic, DNS, IPv4/IPv6, routing, recovery and no-leak behavior |
| Legacy data migration | Added a Native import screen for the existing Flutter JSON exporter schema: bounded file selection, decode/preflight, profile count/hash preview, explicit consent, verified encrypted backup and atomic Room import; selected-profile metadata is restored. The encrypted Flutter ServerModel envelope is now understood by the Native resolver/exporter/editor, preserving metadata while resolving its actual connection URI. Schema v2 now migrates supported global app settings and global subscription User-Agent; Native applies portable settings and keeps engine options encrypted pending mapping. The UI provides progress, stable-hash retry and verified backup recovery export. Still absent: live Native DNS/routing integration, reviewed engine-option mapping, automatic import of an uncommitted source file (same-file retry is user-driven), a real installed-app export fixture and device acceptance. Flutter has no separate source registry; Native source management is new | Actual Flutter export fixtures, consent, verified backup, progress/recovery/rollback, settings/subscription migration and restart tests |

## Completion policy

- "Partial" means working code for the explicitly named increment only; it does not imply parity.
- No Native VPN connect action should be exposed until Activity-owned consent/binding is wired and the service-owned Xray/TUN transaction passes end-to-end device acceptance.
- Flutter and its data remain intact until all parity and migration acceptance gates pass.
- The single `Nexo Android` workflow is manually dispatched. Its default path builds/verifies the debug APK and runs JVM unit tests without uploading artifacts; the separate release job runs only when `publish_release=true` and receives `contents: write` permission. The manual Actions-cache cleanup workflow remains independent.


## PR #182 additions
- Subscription sources are stored in Native DataStore with URL encrypted by the existing Android Keystore cipher; source list only exposes IDs/names and latest fetch result/time.
- Users can add, edit, fetch, review, import, or delete a source. Source deletion does not delete imported profiles.
- Flutter migration JSON (schema version 1) can be selected from storage, previewed and imported only after explicit consent and a verified encrypted backup. The importer uses the existing Room transaction/idempotency mechanism.
- These additions do not configure Xray, create a VPN service, start TUN, or make Native a production connection path.

- Native share-link/config payload importer validates the currently supported import protocols (VLESS, VMess, Trojan, Shadowsocks, SOCKS) and raw Xray JSON structure/outbound count before encrypting the original payload. Protocols without a current converter, including Hysteria2/Hy2, are rejected rather than stored as connectable profiles. This is import/export validation only, not runtime execution.
- Native profile editing validates a changed share-link or raw Xray JSON payload and re-encrypts it while preserving profile identity, order, group and selected state; it does not apply the config to a VPN runtime.


## PR #188 additions (in progress)
- Added Native VLESS URI → Xray client JSON conversion for supported TCP, WebSocket and gRPC transports with TLS/Reality options. Unsupported transports/security and TLS insecure-certificate bypass are rejected rather than silently altered. Unit tests cover common config structure and rejection cases.
- Added bounded raw-Xray JSON config-test execution through the packaged `libxray.so` binary, with time/output limits, private temporary config cleanup and structured failure states. This is config validation only; no VPNService/TUN or packet flow is present.
- These components are not wired into connect/disconnect yet. Existing Flutter VPN remains the sole active tunnel owner.

- Added a mutex-serialized Native VPN session coordinator contract with explicit disconnected/connecting/connected/disconnecting/failed states, idempotent connect while already connected, and best-effort engine cleanup on startup failure. Unit tests cover transitions and failure behavior. No production Android VpnService/TUN adapter is connected yet, so this coordinator is not a working VPN connection by itself.

- Added a Native encrypted-profile config resolver that loads the selected profile, decrypts it only in memory, converts VLESS links through the tested converter, structurally checks raw Xray JSON, and explicitly rejects share-link protocols without a converter. Resolver does not launch Xray or VPN.

- PR #188 converter scope update: Native config resolution now converts VLESS (supported TCP/WS/gRPC with TLS/Reality constraints), VMess (bounded base64 JSON, TCP/WS/gRPC, conservative cipher/TLS settings), Trojan (TCP/WS/gRPC with TLS or explicit none), and common SIP002 Shadowsocks (AEAD allowlist, no plugin transport). Unsupported fields are rejected. SOCKS, Hysteria2, Clash, sing-box, WireGuard and advanced raw-config conversion/runtime checks remain incomplete.
- PR #188 safety update: resolver payload and coordinator config sizes are capped at 2 MiB; coordinator start/stop are bounded by timeouts, cleans up after startup failure/cancellation and redacts engine exception messages from state. These contracts do not constitute a real service or live connection.

- Additional PR #188 progress: basic SOCKS5/SOCKS share-link conversion (server/port and optional user/password) is now supported in the Xray config resolver. Unsupported query/fragment options and invalid ports/credentials are rejected; tests cover auth and reject cases.
- Config-converter scope currently includes VLESS, VMess, Trojan, SIP002 Shadowsocks and basic SOCKS5. These converters produce Xray JSON only; they do not prove the generated config passes the packaged engine's test mode or establishes traffic. Hysteria2, Clash/sing-box, WireGuard and full URI/options parity remain unsupported.

- Native URI import and Android share/deep-link entry points accept VLESS, VMess, Trojan, Shadowsocks, SOCKS and SOCKS5 formats, aligned with the currently available converters. Hysteria2/Hy2 are rejected until a converter exists. Config conversion remains limited to supported VLESS, VMess, Trojan, Shadowsocks and basic SOCKS5 options; no converter is wired to a live VPN.
- Raw Xray JSON now passes bounded protocol/outbound/routing checks before config resolution; the packaged Xray config-test and live runtime integration are still separate acceptance steps.
- Kotlin 2.2 Native build has switched to the supported compilerOptions JVM 17 DSL; CI validation pending.

- PR #188 strict-input hardening: VMess import enforces link/decoded byte limits, strict UTF-8, canonical Base64 padding/trailing bits and normalized malformed-JSON errors. Legacy Shadowsocks import rejects malformed Base64 padding and invalid UTF-8 credentials; regression tests cover these cases. Trojan/VLESS case-normalized query parsing now maps security-related options consistently, and VLESS Vision flow requires TLS or Reality. CI is still needed to compile and execute these tests.


## Legacy settings migration coverage

- Flutter schema v2 includes global DNS, routing, split-tunnel package exclusions, custom DNS settings, subscription User-Agent, theme, haptics, reduce-motion, text scaling and the complete legacy engine-options map.
- Native stores the portable values in DataStore and retains engine-options JSON for a reviewed mapping. These values are preserved, not yet applied to a live Native VPN service.


## Current status after Phase 6 — 2026-12-24

The PR-specific entries above are historical implementation notes. The following is the current acceptance boundary on `main` after PRs #207, #208 and #210:

- Legacy migration is implemented and automated validation passed. Schema-v2 settings are preserved in Native storage, but DNS/routing and legacy engine options are not activated in a live Native VPN.
- Native profile/subscription management and config conversion are implemented for the explicitly supported formats; unsupported formats/options must continue to fail closed rather than be silently altered.
- Xray/tun2socks packaging, protected-socket broker, service-owned resource group, TUN establishment, FD handoff and authenticated packet-path probe are composed in a source-level `NativeXrayVpnService` startup transaction and typed engine adapter. The Activity-owned consent/binding/connect/disconnect flow is not yet wired into the Native UI.
- `NativeXrayVpnService.ACTION_START` intentionally fails closed; only an explicit locally-bound session path can invoke the internal transaction. Flutter remains the sole active production VPN/TUN owner. No parallel service or Flutter removal is permitted until authenticated packet flow, service lifecycle, DNS/routing, reconnect and no-leak behavior are accepted.
- Device tests remain deferred during implementation, but are mandatory before production cutover.

## Phase 7 Native network-settings increment — 2026-12-24

- Added a navigable Native Network Settings screen for DNS mode/custom endpoint/bootstrap, multiline routing rules, split-tunnel package exclusions and subscription User-Agent.
- All values persist in one DataStore transaction; routing rules, custom DNS endpoint and User-Agent use the existing Keystore-backed encryption helper. Package names are validated against the repository's existing allowlist contract and count/length bounds.
- The screen explicitly states that these preferences are Native-preparation state only. They do not modify Flutter's active tunnel and are not applied to a live Native VPN engine.
- This closes a Native editing/persistence UI gap, but **does not complete Phase 7**: runtime wiring, app picker, DNS/routing rule semantics, full profile/subscription/connection UI parity, QR camera scanning and live traffic acceptance remain open.


## Phase 7 Native About/readiness increment — 2026-12-24

- Added a Native About/readiness route with app version/code and Android API/release details.
- The page explicitly reports that Native VPN is not production-ready, identifies the missing Xray-to-TUN/authenticated traffic/DNS-routing/reconnect/no-leak acceptance, and confirms Flutter remains the only active tunnel owner.
- DNS mode editing now uses the supported legacy resolver choices (`profile`, `cloudflare`, `google`, `quad9`, `custom`) instead of accepting arbitrary strings. Custom DoH setup remains preparatory and is not activated against a live VPN.
- This improves settings parity and reduces malformed DNS-mode values; it does not close Phase 7 runtime or device acceptance gates.

- Native DNS settings now reject unsupported resolver mode names and validate custom DoH endpoint scheme/authority plus numeric IPv4/IPv6 bootstrap inputs before persistence. JVM regression tests cover supported modes, malformed modes, HTTPS-only resolver URLs, credential-bearing URLs, hostname bootstrap rejection and missing bootstrap.

- Native Settings now exposes persisted Reduce Motion and text-scale controls (80%–140%) rather than only displaying imported values. These are UI preference controls and do not imply tunnel readiness.


- Network settings editor hardening: multiline routing/excluded-app text is capped by actual UTF-8 encoded byte size (64 KiB), not UTF-16 character count, and truncation preserves complete Unicode code points. JVM tests cover ASCII/multibyte boundaries and supplementary characters. These remain editor-side safeguards only; runtime semantics and device acceptance are still open.


- Custom DNS resolver validation also rejects out-of-range explicit URL ports (outside 1–65535) and accepts the highest valid port; JVM regression coverage added. This is input hardening only, not a live resolver test.

- Split-tunnel UI now offers a searchable picker of launchable installed apps using a narrow `MAIN`/`LAUNCHER` package-visibility query. Selection is accessible, sorted/deduplicated, capped at 256 entries, and still allows manual package entry. The selected list remains preparatory data only; Android `VpnService.Builder` allow/disallow integration and device acceptance are not implemented.


## Phase 7 Native profile-list increment — 2026-12-24

- Added case-insensitive profile/group search and presentation sorting (saved order or A–Z) to the Native profile list.
- Search/sort is presentation-only: it does not rewrite Room sort order; manual Move up/down controls are hidden while alphabetical sorting is active.
- Pure list filtering/sorting behavior has JVM tests for profile names, group names, empty/no-match queries, and non-mutating order.
- This does not add profile duplication, QR camera scanning, subscription reconciliation, localization, or a live VPN connection UI.


## Phase 7 Native profile duplication increment — 2026-12-24

- Added a profile-list Duplicate action. It creates a new profile ID and appends it to saved order without changing the original or starting a VPN session.
- For migrated Flutter ServerModel envelopes, duplication rewrites the envelope ID/name and sets the duplicate's customName to the new copy label, while preserving provider name, subscription metadata, group, favorite flags, security options, and original connection URI.
- The operation decrypts only inside the importer, uses strict UTF-8 decoding, validates the duplicated connection payload, enforces the existing payload size limit, encrypts before persistence, and serializes through the existing profile mutation lock.
- JVM tests cover ordinary link duplication, legacy metadata preservation, and unknown profile IDs.


## Phase 7 Native layout/accessibility hardening — 2026-12-24

- Long Native profile, settings, profile-edit, subscription-source/import, and Flutter-migration screens now use vertical scrolling so controls remain reachable on shorter displays and with enlarged text.
- Profile selection, duplication, deletion, reordering, rename, group updates and export now preserve coroutine cancellation; selection/deletion/duplication failures are surfaced in the UI instead of escaping the screen coroutine.
- This is layout/error-state hardening, not a completed accessibility or localization audit.


## Phase 7 Native subscription User-Agent wiring — 2026-12-24

- The saved Native subscription User-Agent is now supplied to HTTPS subscription-source requests instead of always sending a hard-coded header.
- Header values are trimmed, limited to 512 characters and reject all ISO control characters to prevent header injection; blank values use the Native default.
- Fetch transport remains HTTPS-only, redirect-disabled, size/time bounded, and query-token-safe. Response parsing runs off the UI thread and temporary response bytes are cleared after strict UTF-8 decoding.
- JVM tests cover User-Agent validation and the actual request header.


## Phase 7 Native additive subscription refresh — 2026-12-24

- Added an explicit safe-refresh action after a user reviews fetched subscription content. It appends only previously unseen profiles in a single Room transaction.
- Repeated refreshes are idempotent; existing encrypted payloads, profile IDs, names, groups and user metadata are left untouched. Empty/invalid refreshes fail before writes, preserving last-good profiles. Profiles missing from a later subscription are never automatically deleted.
- Strict manual import remains available and still rejects any entry already present.
- JVM tests cover first refresh, repeat/no-op refresh, duplicate entries and preservation of an existing renamed/grouped profile.
- This is intentionally additive refresh, not full source ownership/reconciliation: updates to changed server entries, automatic removal, source-to-profile mapping and last-good snapshot rollback remain open.
- Subscription parser now enforces the 1 MiB limit in UTF-8 bytes, not UTF-16 character count.
- Temporary Base64-decoded subscription bytes and bounded HTTP response buffers are zeroed after decoding and on read/decode failure paths.
- Editing a saved subscription source now clears its previous fetch timestamp/status when the URL changes, so the UI cannot present a successful fetch from an old endpoint as current. A name-only edit preserves the existing fetch history.
- Subscription source rename and URL-only edits now update only their intended fields inside a single DataStore transaction; they no longer read a stale counterpart field and write it back, avoiding lost updates if source edits overlap.
- Fetched subscription review content is now associated with the source that produced it. Starting another fetch, a failed fetch, deleting that source, or changing its endpoint clears the old review buffer; this prevents importing stale content under a different source configuration.
- Native profile file import now clears its temporary read buffer and read chunk on success, failure, and cancellation, and checks coroutine cancellation while reading. Shared profile deep links are consumed once instead of remaining as stale initial import content after navigating away. VMess and both SIP002/legacy Shadowsocks decoded credential buffers are also zeroed after strict UTF-8/JSON validation. The shared strict Base64 decoder also wipes its internal output buffer, and both VMess/Shadowsocks config converters clear decoded credential bytes in `finally` blocks. Regression tests also assert that redirects remain disabled and oversized declared responses are rejected before the response body is opened.


## Phase 7 Native clipboard import — 2026-12-24

- Native profile import now has a Paste from clipboard action that validates the candidate payload off the main thread before placing it in the editor.
- Native subscription-content import similarly validates clipboard content before loading it into the review screen.
- Empty/unsupported clipboard content is rejected with an explicit error; neither action imports until the user confirms the separate import action.
- Clipboard input follows the same strict payload/content byte caps as file and text input.


## Phase 7 Native migrated-profile metadata consistency — 2026-12-24

- Native rename and group-edit actions now update both the Room profile metadata and the encrypted Flutter ServerModel envelope in one profile-row save.
- Provider/custom name, URI, subscription URL/User-Agent, creation metadata, favorite and security flags remain preserved.
- The editor verifies the stored envelope still matches its Room identity/name/group before mutation; malformed or inconsistent payloads fail closed.
- Regression tests cover rename/group synchronization and preservation of the other legacy fields.


## Phase 7 Native QR scanner — 2026-12-24

- Added Google Code Scanner 16.1.0 with QR-only format selection and auto-zoom. The scanner is delegated to Google Play services, so Nexo does not request camera permission or implement a custom camera pipeline.
- Install-time metadata requests the unbundled `barcode_ui` module; first-use download may still occur on devices where the module is not present.
- Scanned text is validated with the same strict Native profile parser and only placed into the import editor. The user must still confirm encrypted import; scanning never connects or changes the active VPN.
- Devices without compatible Google Play services or with scanner-module failures receive a fallback message and can use clipboard, file or deep-link import.
- Physical-device verification remains pending; QR UI is implemented but device acceptance is not claimed.


- Duplicate migrated profiles now set the new Flutter `customName` override to the duplicate label, matching Flutter's `ServerModel.copyWith(name: ...)` semantics while retaining the original provider name and other metadata.
- Rename updates also keep `name` and `customName` aligned; group-only changes preserve a null custom-name override.


## Phase 7 asynchronous UI operation hardening — 2026-12-25

- Native profile payload editing now snapshots the exact payload at save time, validates and persists that immutable snapshot, disables editing while saving, and prevents Cancel navigation from racing with the save.
- Native network-settings persistence now snapshots DNS/routing/DNS endpoint/bootstrap/split-tunnel/User-Agent values before starting the transaction. The form, app picker, selectors and Back navigation are disabled while the transaction is active, avoiding mixed or misleading UI state.
- Subscription-source edit now clears the currently reviewed content for that source after any successful edit, not only when the raw URL text differs. The repository validates/canonicalizes the endpoint; clearing conservatively avoids retaining content if equivalent URL spellings normalize to a changed endpoint.
- These changes only serialize UI state and prevent stale review/import operations. They do not activate DNS/routing/split tunnel or change VPN ownership.


## Current status after Native-only cutover — 2026-12-25

This section tracks the Native-only cutover and latest implementation state. Older PR-specific notes and the original parity matrix above are historical records, not statements of current ownership.

- **Flutter removal:** no tracked Dart source, pubspec manifest, Flutter project metadata, root Flutter `lib/` or generated root `android/` project remains. The app is Kotlin/Jetpack Compose under `native-android/`; the manual build workflow has no Flutter/Dart toolchain.
- **Connection path:** the Native UI invokes an Activity-owned connection session. It rechecks Android VPN consent, binds explicitly to the local `NativeXrayVpnService`, prepares the selected encrypted profile, enters foreground, starts the protected Xray/tun2socks transaction, establishes the TUN and performs an authenticated HTTPS packet-path probe before reporting Connected.
- **Tunnel policy:** the current TUN configuration applies a dual-stack full-tunnel route and the selected app-exclusion list through Android's disallowed-application API. This is package-level exclusion, not arbitrary per-app route policy.
- **DNS and routing:** the virtual DNS endpoint and imported profile routing are part of session assembly. Native session preparation maps `profile`, Cloudflare, Google, Quad9 and Custom DoH selections into the next Xray session; custom hostname bootstrap is pinned through Xray's `dns.hosts` map while preserving the HTTPS hostname for TLS. Typed user rules support `domain`, `ip`, `cidr`, `geoip` and `geosite` matchers with explicit Proxy/Direct/Block actions. They are scoped to Nexo's generated TUN ingress, evaluated before imported profile rules, and do not rewrite the imported rules. JVM config/parser coverage is added; the syntax and precedence contract is documented in [Native Custom Routing Policy](NATIVE_CUSTOM_ROUTING_POLICY.md). The pinned runtime config-test and real-device routing/DNS leak checks remain required.
- **Subscriptions:** the saved Native subscription User-Agent is used by HTTPS source fetches. Source/profile reconciliation remains additive and conservative; changed-entry reconciliation and automatic removal are not implemented.
- **Acceptance still open:** no source review or successful APK build substitutes for device verification. Test real proxy traffic, DNS over IPv4/IPv6, app exclusions, network handover, reconnect, process/activity death, permission revocation, Always-on/lockdown behavior, long sessions and leak behavior before calling the Native runtime production-ready.
- **Build workflow:** the integrated workflow is manual-only. A validation run with `publish_release=false` builds/tests but does not publish or upload an APK. An installable signed APK is produced only by an explicitly requested beta/stable release run and is uploaded directly to GitHub Release.
