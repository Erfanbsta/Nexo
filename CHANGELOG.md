# Changelog

All notable user-facing changes to Nexo are summarized here. Entries describe product changes, not individual commits or contributors.

## [Unreleased]

## [6.0.0-beta.1] - 2026-12-28 (beta candidate; not released)

### Added
- Server/profile sorting options: oldest first, newest first, name or lowest ping.
- Swipe navigation between Local Profiles and Subscriptions.
- Frosted status and navigation bars, with real blur on Android 12+ and tinted fallback on older Android versions.

### Changed
- Reorganize Settings into clearer categories and dedicated pages for DNS, Routing, Split tunnelling and Subscriptions.
- Add smoother slide transitions between screens, tabs and About sections, plus animated card resizing.
- Preserve ping results while navigating between screens.
- Carry forward the VPN lifecycle, verified packet-path startup and bounded health-based recovery hardening prepared for 5.9.0.

### Release candidate notes
- Prepare app version `6.0.0-beta.1`, fallback versionCode `54`, and manual beta release tag `v6.0.0-beta.1`.
- Preserve applicationId `com.nexo.nexo_vpn`, saved profiles, encrypted data and existing release signing identity.
- This is a beta candidate only; CI, signed APK verification, update/signing continuity and physical-device tests must pass before publishing.

### Added
- Settings → Servers → Sort by: oldest first, newest first, name or lowest ping.
- Swipe between Local Profiles and Subscriptions.
- Frosted status-bar and navigation areas (real blur on Android 12+, tinted on older versions).

### Changed
- Settings is regrouped into Connection, Servers, Notification, Look and feel and Support; DNS, Routing, Split tunnelling and Subscriptions each open their own page.
- New slide transitions between screens, tabs and About sections; cards resize smoothly.
- Ping results stay when moving between screens.

## [5.9.0] - 2026-12-28 (stable release candidate; not released)

- Focus release hardening on VPN lifecycle, safe teardown, packet-path readiness and automatic health-based recovery; retain fail-closed behavior when cleanup or recovery cannot be verified.
- Expand coordinator regression coverage for recovery exhaustion and cleanup failure so Nexo never reports a recovered/connected state without a verified packet path.
- Prepare Native Android versionName `5.9.0`, fallback versionCode `53`, and set the manual stable-release workflow default to `v5.9.0`.
- Preserve applicationId `com.nexo.nexo_vpn`, existing signing identity, encrypted user data, saved profiles and Xray/libXray runtime.
- Candidate only: CI, signed release build, signing continuity, and physical-device acceptance must pass before publishing the Stable release.

## [5.8.1-beta.1] - 2026-12-28 (beta candidate; not released)

- Add a dedicated About hub with separate Info and in-app update sections.
- Check GitHub Releases for stable updates, with an opt-in to include pre-releases; download and hand off APK installation through Android's verified package installer.
- Reorganize Settings into clearer Personalization, Connection, Notifications and Troubleshooting groups.
- Prepare Native Android candidate metadata as versionName `5.8.1-beta.1` and fallback versionCode `52`; set the manual beta workflow default to `v5.8.1-beta.1`.
- Preserve applicationId `com.nexo.nexo_vpn`, the existing permanent signing identity, encrypted user data and Xray/libXray runtime.
- Candidate preparation only: no CI, build, unit tests, signed APK, tag, GitHub Release, Actions artifact or device acceptance is claimed.

## [5.8.0-beta.3] - 2026-12-28 (beta candidate; not released)

- Improve VPN recovery during Wi-Fi/mobile network changes and add clearer, privacy-safe diagnostics when startup or recovery fails.
- Fix clipboard import so multiple copied configurations are imported together; improve subscription URL paste and mixed-protocol subscription handling.
- Refine Settings, connection notifications, profile selection and ping indicators.
- Preserve the existing app identity, signing key, encrypted user data and Xray/libXray runtime.

## [5.8.0-beta.2] - 2026-12-28 (previous beta candidate)

- Refine Settings and VPN notifications, including controls for profile details and live traffic speed.
- Improve profile-list selection and connection feedback.
- Retain the Android build and runtime compatibility fixes from the previous candidate.

## [5.8.0-beta.1] - 2026-12-28 (previous beta candidate)

- Improve connection stability by avoiding recovery after a single transient health-check failure.
- Fix notification resources and restore a compatible Android build toolchain.
- Polish profile and notification presentation.

## [5.7.1] - 2026-12-28 (stable release candidate; not published)

- Prepare the next Native Android stable candidate as versionName `5.7.1`, fallback versionCode `48`, and manual stable workflow tag `v5.7.1`.
- Carry forward the reviewed notification and profile-management UI polish from PR #280: Nexo notification identity and active profile name, configurable notification details, stronger selected-profile highlighting, animated color-coded ping indicators without numeric latency, and long-press multi-select with share/delete actions.
- Preserve applicationId `com.nexo.nexo_vpn`, permanent signing identity and existing signing secrets, encrypted profile/settings data, and the pinned Xray/libXray runtime.
- Candidate preparation only: no build, CI, signed APK, tag, GitHub Release, or physical-device acceptance is claimed. After merging this candidate, run the manual stable release workflow with permanent signing and verify installation/upgrade and VPN/profile behavior on a real device.


## [5.7.0] - 2026-12-27 (stable release candidate; not published)

- Promote the reviewed Native Android work from the 5.6.0-beta.10 candidate to the 5.7.0 stable release candidate, including recent profile-management/editor UI, diagnostics, Xray/libXray fixes, and build/test corrections.
- Prepare release metadata as versionName `5.7.0`, fallback versionCode `47`, and manual stable workflow tag `v5.7.0`.
- Latest main validation workflow run #624 completed successfully after PR #278 merged, covering debug APK assembly, Android runtime/manifest checks, and Native unit tests.
- Preserve applicationId `com.nexo.nexo_vpn`, permanent signing identity and secrets, encrypted user data/profile storage, and pinned Xray/libXray runtime.
- Candidate preparation only: no signed APK, GitHub Release, tag, or physical-device acceptance is claimed. Before publishing, run the stable release workflow with permanent signing and install/test the signed APK on-device, including upgrade install, VPN connect/disconnect, profile import/edit, and diagnostics.


## [5.6.0-beta.10] - 2026-12-27 (beta candidate; not released)

- Include the merged Beta 9 build/test fixes from PRs #275 and #276: remove the remaining malformed escaped newline in the profile editor and correct socket-protection unit-test callback arguments.
- Prepare Native Android candidate metadata as versionName `5.6.0-beta.10`, fallback versionCode `46`, and manual beta workflow default `v5.6.0-beta.10`.
- Preserve applicationId `com.nexo.nexo_vpn`, permanent signing identity, encrypted user data, and the pinned Xray/libXray runtime. No signing configuration or secrets are changed.
- GitHub Actions validation run #623 completed successfully on the merged PR #276 commit, covering debug APK assembly, Android runtime/manifest verification, and Native unit tests. This candidate preparation does not claim a signed APK, GitHub Release, installation or physical-device acceptance; run the workflow for Beta 10 and test the app on device before release approval.


- Redesign the Native UI: Home, add-server menu, Settings, Network, Edit server, Connection log (now its own screen), Manage profiles and manual import.
- Edit server now edits name, address, port, user ID/password and SNI as separate fields, keeps the raw config under Advanced, and can share a saved config as a QR code (built-in encoder, no new dependency).
- Network adds one-tap routing switches (bypass local network, bypass `.ir` sites, block ads) stored as ordinary custom routing rules; DNS choices and switches save immediately.
- Ping tests show per-server progress.
- Per-profile Test, Duplicate, Group, Export and Delete moved from Manage profiles to Edit server.
- Not compiled, built or device-tested yet.

## [5.6.0-beta.9] - 2026-12-27 (beta candidate; not released)

- Include the merged server-management and editor UI redesign from PR #272: Home server-management shortcut, dedicated Settings → Manage profiles entry, clearer profile manager/import/editor screens, safe action feedback, unsaved-edit confirmation, and credential/config safety guidance.
- Include the merged standalone libXray ping fix: disconnected latency probes may use physical-network sockets, while sockets owned by an active VPN session still require successful `VpnService.protect(fd)` and fail closed on protection failure.
- Prepare Native Android candidate metadata as versionName `5.6.0-beta.9`, fallback versionCode `45`, and manual beta workflow default `v5.6.0-beta.9`.
- Preserve applicationId `com.nexo.nexo_vpn`, permanent signing identity, encrypted user data, and the pinned Xray/libXray runtime. No signing settings or secrets are changed.
- Candidate preparation only: no build, unit tests, signed APK, tag, GitHub Release, Actions artifact, installation or device acceptance is claimed. Run CI and manually verify server edit/import, Ping while disconnected, VPN connect/disconnect, VLESS/Trojan, and light/dark UI on device before release approval.


- Fix standalone Xray latency checks after VPN disconnect: once libXray and the TUN are fully stopped, ping sockets may use the physical network without a VPN protect callback; while a VPN service owns the tunnel, failed socket protection still fails closed.

## [5.6.0-beta.8] - 2026-12-27 (beta candidate; not released)

- Include the merged native Compose UI polish from PR #269 across Home, Profiles and Settings, retaining the existing connection, profile, subscription and diagnostics behavior.
- Include the merged Xray outbound settings migration from PR #267 and the beta 7 candidate baseline from PR #268.
- Prepare Native Android candidate metadata as versionName `5.6.0-beta.8`, fallback versionCode `44`, and manual beta workflow default `v5.6.0-beta.8`.
- Preserve applicationId `com.nexo.nexo_vpn`, the permanent signing identity, encrypted user data and the pinned Xray/libXray runtime.
- Candidate preparation only: no build, unit tests, signed APK, tag, GitHub Release, Actions artifact, installation or device acceptance is claimed. The beta 7 outbound migration still requires CI and device regression coverage with VLESS and Trojan; the UI changes require device layout validation.

## [5.6.0-beta.7] - 2026-12-27 (beta candidate; not released)

- Include the Xray outbound compatibility fix from merged PR #267: migrate legacy VLESS/VMess `settings.vnext` and Trojan/Shadowsocks/SOCKS/HTTP `settings.servers` to the current flat settings schema before libXray validation and runtime startup.
- Preserve endpoint and authentication fields for supported single-endpoint profiles; reject malformed, multi-endpoint, multi-user and conflicting legacy entries rather than silently losing data.
- Add regression tests for six outbound protocol families and session-assembly normalization.
- Prepare Native Android candidate metadata as versionName `5.6.0-beta.7`, fallback versionCode `43`, and manual beta workflow default `v5.6.0-beta.7`.
- Candidate preparation only: no build, unit tests, signed APK, tag, GitHub Release, Actions artifact, installation or real-device acceptance is claimed. The merged compatibility change still requires CI and device validation with VLESS and Trojan.

## [5.6.0-beta.6] - 2026-12-27 (beta candidate; not released)

- Include the merged professional diagnostics system from PR #265: bounded 500-event in-memory history, millisecond timestamps, stable sequence ordering, process-relative timing, latest-100 viewer and full-log export with safe device metadata.
- Add end-to-end, privacy-redacted diagnostics across profile preparation, libXray API/config validation, VPN service lifecycle, TUN ownership, health checks, packet-path verification, rollback and recovery; sensitive endpoints, credentials and profile payloads remain redacted.
- Add regression coverage for diagnostic redaction and preserve the existing Xray/libXray runtime, applicationId `com.nexo.nexo_vpn`, permanent signing identity and encrypted user data.
- Prepare Native Android candidate metadata as versionName `5.6.0-beta.6` and versionCode `42`; set the manual beta workflow default to `v5.6.0-beta.6`.
- Candidate preparation only: no beta APK, signed build, tag, GitHub Release, Actions artifact, installation or real-device acceptance is claimed. The CI validation for PR #265 passed; this does not establish that the underlying connection/config rejection is fixed.

## [5.6.0-beta.5] - 2026-12-27 (beta candidate; not released)

- Add privacy-safe diagnostics for profile config assembly, Xray asset preparation, and libXray config-test outcomes, including exception class names only.
- Record validation start, rejection stage and successful engine acceptance in Settings → Diagnostics → Connection log for both connection preparation and manual profile validation.
- Prepare Native Android fallback version metadata for 5.6.0-beta.5 (versionCode 41) and set the manual beta release workflow default to v5.6.0-beta.5.
- Preserve applicationId com.nexo.nexo_vpn, permanent signing identity, encrypted user data, and pinned Xray/libXray runtime.
- Candidate preparation only: no build, tests, signing, APK installation or device acceptance is claimed; no tag, GitHub Release or Actions artifact is created by this change.

## [5.6.0-beta.4] - 2026-12-27 (beta candidate; not released)

- Include the in-app Settings → Diagnostics connection log viewer from PR #262, with bounded in-memory history, copy and clear actions, and privacy-safe libXray startup/TUN/packet-path events.
- Prepare Native Android fallback version metadata for 5.6.0-beta.4 (versionCode 40) and set the manual beta release workflow default to v5.6.0-beta.4.
- Preserve applicationId com.nexo.nexo_vpn, permanent signing configuration, encrypted user data, and the pinned Xray/libXray runtime.
- Candidate preparation only: no build, tests, signing, APK installation or device acceptance is claimed; no tag, GitHub Release or Actions artifact is created by this change.


- Add an in-app Settings → Diagnostics connection log with recent libXray startup, TUN ownership and authenticated packet-path outcomes; logs can be copied or cleared and remain in memory only.

## [5.6.0-beta.3] - 2026-12-27 (beta candidate; not released)

- Include the merged redacted libXray startup diagnostics from PR #259, recording startup stage, Core running state, TUN ownership and packet-path probe outcome without logging profile contents, server addresses, credentials, DNS queries or raw exceptions.
- Prepare Native Android version metadata for 5.6.0-beta.3 with fallback versionCode 39 and set the manual release workflow default to v5.6.0-beta.3.
- Preserve applicationId com.nexo.nexo_vpn, permanent signing identity, encrypted user data, and the pinned Xray/libXray runtime.
- Candidate preparation only: no build, tests, signing, APK installation or device acceptance is claimed; no tag, GitHub Release or Actions artifact is created by this change.

## [5.6.0-beta.2] - 2026-12-27 (beta candidate; not released)

- Include the merged Phase 5 VPN startup and network-lifecycle hardening from PR #257: stage-specific redacted startup diagnostics, safer physical-underlay selection, retryable Android resource teardown, and preserved coroutine cancellation.
- Add the 14-scenario real-device acceptance checklist covering connection lifecycle, network handover, DNS, IPv4/IPv6, revoke, offline recovery and leak-sensitive stop conditions.
- Keep the Xray-only in-process libXray v26.12.22 runtime, Android TUN ownership, production application ID, permanent signing identity and encrypted user data unchanged.
- Prepare version metadata for 5.6.0-beta.2 (fallback versionCode 38) and set the manual release workflow default to the matching beta tag.
- This is candidate preparation only: build/tests and device acceptance are not certified; no tag, GitHub Release or Actions artifact is created by this change.

## [5.6.0-beta.1] - 2026-12-27 (beta candidate; not released)

- Consolidate the native Xray-only architecture around the in-process libXray v26.12.22 runtime and Android-owned TUN file descriptor.
- Improve profile conversion and import compatibility for VLESS, VMess, Trojan, Shadowsocks, SOCKS/SOCKS5 and basic HTTP proxy links, with explicit rejection of unsupported options.
- Add typed, secret-safe profile resolution diagnostics and align profile validation/session preparation with the active libXray TUN configuration.
- Harden libXray API envelope limits, exact runtime version checks, socket-protection failure handling and runtime provenance documentation.
- Add ABI/JNI instrumentation coverage and a 16 KiB ELF alignment audit task; these checks remain pending execution.
- Preserve the production application ID, existing signing identity, encrypted user data, and artifact-free Actions validation workflow.
- Prepare the signed beta release path for ABI-specific and universal APKs with SHA-256 checksums. No build, test, device acceptance, tag or GitHub Release is claimed by this preparation entry.


## [5.5.0] - 2026-12-26 (stable candidate; not released)

- Prepare the next Native Android stable version after the published 5.4.0 release.
- Set the local fallback metadata to versionName 5.5.0 and versionCode 36; the signed release workflow derives a higher versionCode from its run number.
- Preserve the production application ID, permanent signing identity, encrypted profile/settings data, pinned libXray v26.12.22 runtime, and existing release asset/checksum flow.
- This is version/release preparation only. It does not claim new VPN functionality or certify build, signing, upgrade, or physical-device acceptance. No tag or GitHub Release is created by this preparation PR.

## [5.4.0] - 2026-12-26

- Publish the Native Android-only 5.4.0 stable release from the 5.3.0 beta line, retaining Kotlin + Jetpack Compose and the pinned in-process libXray v26.12.22 engine.
- Carry forward beta-tested improvements in profile import/conversion, explicit unsupported-protocol reporting, HTTPS subscription source validation, proxy-routed Xray pingBatch measurements, and VPN session/TUN lifecycle integration.
- Publish signed ABI-specific and universal APKs with SHA-256 checksums through the GitHub Stable Release workflow.
- Preserve the production application ID, permanent signing identity, encrypted profile/settings data, and Native Android-only architecture.

## [5.3.0-beta.5] - 2026-12-26

- Accept valid explicit HTTPS ports for subscription sources, including common alternate TLS ports, while retaining HTTPS-only validation and same-origin redirect/token protections.
- Improve native profile conversion regression coverage for VLESS Reality and Trojan TLS+WebSocket share links, including Reality spider path, custom port, TLS fingerprint and ALPN handling.
- Report Hysteria2 profiles as explicitly unsupported by the current Xray-only engine instead of presenting a generic conversion error; no protocol-engine scope expansion in this beta.
- Prepare Beta 5 version metadata for manual Android build and device testing; no Actions artifacts, tag, or public release is created by this changelog update.

## [5.3.0-beta.4] - 2026-12-26

- Replace TCP-only profile checks with upstream libXray v26.12.22 pingBatch measurements, routed explicitly through each profile's selected proxy outbound.
- Move the active VPN session to the managed in-process libXray v26.12.22 engine and native Android TUN-FD handoff; remove tun2socks from the active transport path.
- Protect Xray dialer/listener sockets through VpnService and preserve Android Private DNS for Go system lookups with a session-owned loopback resolver bridge.
- Validate session configs with the upstream libXray testXray API and verify the runtime Core version before establishing the tunnel.

## [5.3.0-beta.3] - 2026-12-26

- Polish the Native Android UI toward the approved mockup, including Home, subscription management, import, Settings and About.
- Add direct QR, clipboard and file import actions from Home, with clear success, failure and cancellation feedback.
- Improve disconnected/connected power-button contrast, card surfaces, typography, navigation and rounded input styling.
- Prepare the next manual beta test build as 5.3.0-beta.3 (versionCode 32 fallback).
- Preserve the Android application ID, signing identity, encrypted profile/settings storage, VPN/Xray engine and artifact-free Actions workflow.
- This entry prepares a test build only; it does not create a tag, publish a GitHub Release, or certify physical-device acceptance.

## [5.3.0-beta.2] - 2026-12-26

- Redesign Home, Subscriptions, Import and About with a light/dark glass style and a floating bottom bar.
- Keep the VPN session alive independently of the Activity, and reset state when the VPN is stopped from the notification.
- Subscription refresh is one tap and additive; servers are grouped by source after a refresh.
- Add a connection timer and cancellable manual TCP latency checks.
- Skip invalid subscription entries while reporting counts; persist detected protocol/source metadata with a safe Room migration.
- Follow at most three same-origin HTTPS subscription redirects and keep source tokens confined to the original host.
- Keep GitHub Actions artifact-free; debug APKs remain on the ephemeral runner.

## [5.3.0-beta.1] - 2026-12-26

### Native Android
- Apply saved Native DNS presets and validated Custom DoH bootstrap settings to new Xray sessions.
- Add typed custom routing rules for domain, IP, CIDR, GeoIP and GeoSite matchers with Proxy, Direct and Block actions while preserving imported profile rules.
- Improve profile management, settings and Home screen spacing and hierarchy for a less crowded Native interface.
- Refine the adaptive launcher icon safe area without changing the approved Nexo logo artwork.

### Build and release
- Prepare the Native Android beta candidate while preserving the production application ID, permanent signing identity, encrypted profile/settings storage and pinned Xray runtime.
- Publish signed arm64-v8a, armeabi-v7a, x86, x86_64 and universal APK variants directly as GitHub Release assets; do not upload Actions artifacts.
- This entry prepares the beta candidate only. It does not certify physical-device acceptance or publish a release.

## [5.2.0] - 2026-12-26

### Native Android
- Continue the migration to the native Kotlin and Jetpack Compose application, removing the legacy Flutter/Dart application layer from the shipped project.
- Integrate the native Android VPN service with the pinned Xray runtime and retain runtime artifact verification for supported Android ABIs.
- Strengthen VPN connection lifecycle handling, cancellation, disconnect recovery and network-change resilience.
- Improve native profile and subscription import validation, secure handling of temporary import data, and encrypted profile/settings persistence and migration recovery.
- Extend native DNS and custom routing configuration while preserving imported profile settings and existing rule behavior.
- Add native Android unit-test coverage and release-readiness checks for manifests, deep links, package visibility and runtime contents.

### Build and release
- Prepare the 5.2.0 native Android build while preserving the application ID and permanent signing compatibility.
- Keep signed APK generation and release publication subject to the existing manually selected workflow and release-tag validation.
- This changelog entry documents the current build candidate; it does not claim physical-device acceptance or publish a GitHub Release.


## [4.1.1] - 2026-12-21

### Test build preparation
- Prepare Nexo 4.1.1 with Android build number 30 for the next manually generated signed test APK.
- Preserve the existing Flutter/Dart production app, Android application ID, permanent signing identity, encrypted profile/settings storage, and pinned flutter_vless/Xray runtime.
- Make every manual workflow run build and upload signed installable APK artifacts; public GitHub Release publishing remains a separate explicit opt-in.
- Keep Stable/Beta GitHub Release publishing as a separate explicit manual opt-in; main-branch CI and default manual dispatch do not publish a release.
- Native Kotlin/Compose and profile-migration work remains groundwork and is not included as production VPN runtime or feature parity in this Flutter APK.
- This version bump prepares a test build only; it does not create a tag, publish a GitHub Release, or certify physical-device acceptance.



## [4.0.0] - 2026-12-20

### Major release
- Consolidate the bright, minimalist iOS-inspired Nexo interface and shared theme-scoped design tokens across Home and Settings.
- Continue Home architecture cleanup with independently testable profile-list filtering and sorting while preserving existing profile actions and order modes.
- Refresh the project foundation, dependency set, Android build workflow, and release validation checks for the 4.0.0 stable candidate.

### Profile management and import
- Separate locally imported profiles from subscription-sourced profiles while keeping their common profile engine and actions.
- Import supported VPN share links from Android share/VIEW intents, with cold-start queueing, input validation, duplicate handling, and secure-storage handoff.
- Improve profile persistence/recovery and subscription reconciliation to preserve stable profile identity, names, groups, favorites, timestamps, and unrelated profiles where matching is safe.
- Guard subscription refresh against unexpectedly destructive partial or shrinking results.

### VPN engine and network safety
- Improve connect/disconnect lifecycle recovery, timeout handling, and response to immediate native disconnect events.
- Keep real-delay checks aligned with the selected profile's DNS and routing behavior.
- Harden subscription redirect handling against HTTPS-to-HTTP downgrade and scope explicit insecure transport consent to the intended profile/configuration.
- Preserve user DNS, routing, and split-tunneling settings when applying Nexo-managed overrides.

### Security and compatibility
- Redact sensitive subscription URL material and reduce exposure of raw platform/storage exception details in logs.
- Keep encrypted profile/settings persistence, the stable Android application ID, and permanent signing continuity.
- Update secure storage to 10.3.4 after CI validation; existing-install data continuity and physical-device upgrade acceptance remain release checks.
- Keep the Xray runtime pinned through flutter_vless 1.1.8+1; no unverified runtime upgrade is included.

### Release candidate verification
- Set the stable candidate version to 4.0.0 and Android build number to 29.
- This version/changelog update prepares the release candidate only. It does not create a tag, publish a GitHub Release, or certify physical-device acceptance.
- Complete the 4.0.0 checklist in docs/RELEASING.md before publishing.

## [3.9.0-beta.1] - 2026-12-20

### Beta test build preparation
- Set the app version to 3.9.0-beta.1 and Android build number to 28 for manual beta testing.
- Include the merged main-branch fixes through commit 3cd7eb9, including profile-save failure handling, encrypted backup recovery access, subscription URL secret redaction, and VPN connection controller lifecycle cleanup.
- Preserve the Android application ID, permanent signing configuration, encrypted profile/settings storage, dependency lockfile, and pinned flutter_vless/Xray runtime.
- This change prepares a manually built beta test APK only; it does not create a tag, publish a GitHub Release, or claim physical-device acceptance.
- Install and test on the target Android device before treating the beta as accepted.

## [3.7.0] - 2026-12-19

### Security
- Keep explicit insecure HTTP and untrusted TLS consent scoped to the exact saved subscription profile configuration; a regenerated profile matched only by protocol/name no longer inherits bypass consent from the previous configuration.

### Fixed
- Harden subscription reconciliation against carrying profile-specific security exceptions to changed server configurations while preserving stable profile identity and ordinary local metadata.
- Retain the current Android deep-link import, VPN lifecycle recovery, DNS/routing customization, and profile reconciliation behaviors under the existing regression suite.

### Compatibility
- Prepare app version 3.7.0 with Android build number 27 for stable-release validation.
- Preserve the Android application ID, signing identity and workflow, encrypted profile/settings storage, and pinned flutter_vless/Xray runtime.
- This PR prepares the release candidate only; it does not create a tag, publish a GitHub Release, or claim physical-device acceptance.

### Import / Android Integration
- Accept shared VPN configuration links through Android VIEW intents and route them into the existing parser, duplicate/profile handling, and secure storage flow.
- Register VLESS, VMess, Trojan, Shadowsocks, SOCKS, and Hysteria2 share-link schemes without adding a third-party deep-link dependency.
- Queue cold-start links until saved profiles finish loading; reject unsupported/oversized/whitespace payloads before import.

### VPN Engine / Network
- Phase 3 review: retain native-event-authoritative connect/disconnect recovery, timeout handling, and real-delay probes with the same DNS/routing profile; add redirect-policy regression coverage for the profile/subscription network boundary.

### Profile Import / Subscription
- Reject HTTPS subscription redirects to plain HTTP even when HTTP import consent is enabled for that subscription; HTTP consent remains limited to HTTP-origin subscriptions.
- Add unit coverage for HTTPS redirect safety, explicit HTTP consent, and credential-bearing or hostless redirect targets.

### Advanced Routing / Configurations
- Phase 5 review: preserve existing imported routing/DNS settings when applying Nexo-managed overrides; validate the remaining configuration boundaries in CI before claiming new engine features.

### VPN Engine / Network
- Treat an immediate native DISCONNECTED callback after startVless is requested as a failed connect attempt, even if the engine skipped CONNECTING; continue ignoring stale shutdown events during initialization and the VPN permission prompt.

### UI / UX
- Redesign the Home header and profile switcher around the approved Nexo bright iOS-inspired mockup.
- Separate locally imported profiles from subscription-sourced profiles with a compact segmented selector while retaining the shared profile engine and existing server actions.
- Show subscription overview only in the subscription view and expose per-feed refresh, subscription User-Agent settings, and real-delay testing as direct icon actions rather than a hidden overflow menu.
- Keep Import manually, About, Settings, DNS, Routing, Split Tunnelling, and other secondary pages on the shared light/dark iOS-style component system.

### Compatibility
- UI-only; preserve profile persistence, subscription reconciliation, import/parser, VPN engine, DNS/routing, split tunnelling, application ID, signing identity, and release workflow.
- No version bump or public release; 3.3.0+26 remains the current manual test version.

## [3.3.0] - 2026-12-19

### Fixed
- Keep the VPN session timer in a consistent HH:MM:SS format, including sessions longer than one hour.
- Preserve subscription profile creation timestamps and favorite state during refresh when profiles are safely matched, alongside existing local metadata.

### Security
- Avoid logging raw platform/storage exception details during settings loading, VPN startup, profile loading and disconnect retries, reducing the risk of sensitive configuration data appearing in diagnostics.

### Test build preparation
- Set app version to 3.3.0 and Android build number to 26 for the next manually triggered signed test APK.
- Preserve the Android application ID, permanent signing identity, encrypted storage format, VPN engine dependency versions, and release workflow behavior.
- No GitHub Release or release tag is created by this version-preparation change.


## [3.2.0] - 2026-12-19

### Fixed
- Reject empty regular-expression routing matchers so an accidental blank expression cannot match every domain.
- Patch the pinned `file_picker 11.0.3` Android Gradle script during CI so its Kotlin plugin is compiled with AGP 9 while Flutter keeps `android.builtInKotlin=false`; this resolves the missing `FilePickerPlugin` class without changing the file-import API or secure-storage major version.
- Compile the unsigned Android Release variant in pull-request CI so release-only plugin registration and Java/Kotlin compilation failures are caught before merge.
- Correct the GitHub Releases link in the README.

### Changed
- Bump the app version to 3.2.0 and Android build number to 25 for the next signed device-test build.
- Preserve the operating-system text scale when applying Nexo's in-app text-size preference.
- Keep existing profile DNS entries and unrelated routing rules when applying Nexo-managed network overrides.

### Added
- Add configuration file import with extension and size validation.
- Add appearance preferences for system/light/dark themes, app-wide text scaling, haptic feedback, and reduced motion.
- Add Cloudflare, Google, Quad9, and validated custom DNS-over-HTTPS resolvers with bootstrap IP support.
- Add a visual routing rule editor with matcher/action selection, rule reordering, validation, and an advanced text mode.

### Maintenance
- Align the declared Dart and Flutter minimum SDK constraints with the resolved dependency graph.
- Pin the dependency-lockfile workflow to Ubuntu 24.04 and remove redundant image-generation work from CI.
- Correct repository links and document the actual lockfile and Android package-visibility behavior.
- Remove four superseded phase-audit documents and the unused legacy color palette; retain the current release guide and shared Nexo design tokens.

## [3.1.1] - 2026-12-19

### Added
- Replace the cluttered add-configuration screen with four clear actions: import from clipboard, import manually, import subscription, and scan a QR code.
- Add live QR scanning with camera permission and direct handoff to the existing configuration/subscription import pipeline.

### Changed
- Remove the redundant Home heading from the Home screen while keeping the top-right add button.
- Bump the app version to 3.1.1 and Android build number to 24 for the next installable test build.

## [3.1.0] - 2026-12-18

### Test build preparation
- Bump the app version to 3.1.0 and Android build number to 23 for the next installable device-test build.
- Preserve the Android application ID, permanent signing configuration, stored user data compatibility, and existing VPN behavior.
- No VPN engine, protocol, profile parsing, or persistence behavior changes are included in this version-preparation update.
- Pin the Android build runner to Ubuntu 24.04 for a stable, reproducible CI environment instead of following the moving ubuntu-latest image.

## [3.0.0] - 2026-12-18

### Major release — architecture, engine and UI consolidation
- Complete the stability and lifecycle audit, repository extraction, and storage/controller resilience work from the 1.x–2.x development roadmap.
- Harden native Xray engine integration, real-delay probing, DNS resolver customization, routing composition, and split-tunnel package visibility.
- Introduce the shared bright minimalist iOS-inspired UI system across Home, server profiles, Settings, cards, dialogs, and controls.
- Improve profile import and validation for share links, multi-profile text, and Xray JSON; retain source inputs for safe copy/export and refresh.
- Harden subscription refresh reconciliation to preserve local profile identity, names, groups, selection, and unrelated profiles; guard against unexpectedly destructive shrink results.
- Keep explicit opt-in for insecure HTTP/TLS subscriptions and scope certificate exceptions to the subscription host.
- Preserve Android application ID, permanent release signing, encrypted settings/profile persistence, and existing user-data compatibility.

### Release verification
- CI: Flutter analyze/tests, Android VPN configuration, merged package visibility, and manifest verification.
- Build: signed split-ABI APKs plus universal APK, with arm64-v8a and universal assets named explicitly.
- Physical-device acceptance (Galaxy A55 / Android 17), installation over existing 2.7.x, connect/disconnect, import, subscription refresh, DNS/routing, split tunnelling, Real Delay, notifications, and UI accessibility remain tester verification items; CI alone does not certify these network/device behaviors.

## [2.7.6] - 2026-12-18

### Release assets
- Keep `Nexo-v2.7.6.apk` as the legacy ARM64-v8a installer filename.
- Add the explicit `Nexo-v2.7.6-arm64-v8a.apk` asset for 64-bit ARM devices.
- Add `Nexo-v2.7.6-universal.apk` containing Flutter-supported Android ABIs for broad device compatibility.
- Continue providing separate `armeabi-v7a` and `x86_64` APKs.

### Release preparation
- Preserve Android application ID `com.nexo.nexo_vpn`, permanent signing setup, and existing app data compatibility.
- Validate version/tag/changelog consistency and build signed split-ABI and universal APKs in the release workflow.
- Complete manual installation and VPN feature verification on a physical device before considering the release fully device-tested.

## [2.7.5] - 2026-12-18

### Release preparation
- Consolidate the reviewed 2.7.3 fixes and Settings redesign for the 2.7.5 release build.
- Keep Android application ID, permanent signing configuration and split-ABI release pipeline unchanged.
- Final tagged release workflow will validate the version/changelog, build signed split-ABI APKs, and publish arm64-v8a as the primary APK.


## [2.7.3] - 2026-12-18

### Fixed
- Use Xray's local DoH scheme for Cloudflare, Google and Quad9 so resolver bootstrap does not depend on the proxy route.
- Enable IP/GeoIP routing against domain destinations by applying `IPIfNonMatch` only to generated profiles when the strategy is missing or `AsIs`.
- Run real-delay probes against the same DNS- and routing-customized profile used by the VPN connection; show timeout/error states with a redacted reason tooltip.
- Initialize the native VPN status listener even when individual encrypted settings fail to load, and derive connection UI state directly from the controller phase.
- Recover the local UI from a disconnect timeout only after the user confirms Android reports Nexo as disconnected.
- Require explicit consent before using HTTP subscriptions or accepting an untrusted TLS certificate; keep certificate exceptions scoped to the subscription host.
- Preserve original share inputs through subscription reconciliation and server duplication.

### Added
- Add copy-link and QR export actions to server cards.
- Add per-subscription controls for allowing or disabling untrusted TLS certificates.
- Allow subscription refresh over the active VPN or after disconnecting for a direct refresh.
- Add a testable VPN engine interface and recovery tests for a native engine that never reports DISCONNECTED.

### Changed
- Move text controllers into their owning dialogs, remove unused legacy screens/widgets, and replace the ignored-blur GlassPanel with Panel.
- Load encrypted startup settings concurrently and show server-list skeletons while data loads.
- Raise Home/server-card typography to at least 12sp and add accessibility labels to connection, ping and server-card controls.
- Refresh the lockfile only when pubspec.yaml changes; build split ABI APKs and publish arm64-v8a as the primary release asset.
- Restrict split-tunnelling app visibility to launcher activities and remove the unused broad QUERY_ALL_PACKAGES and REQUEST_DELETE_PACKAGES permissions from the merged Android manifest.

### Notes
- The flutter_vless Android adapter has no per-instance dispose API; its method-channel adapter replaces and cancels the previous status subscription on reinitialization. Nexo now reuses the engine for unchanged options.
- The installed flutter_vless Android runtime bundles geoip.dat and geosite.dat, so no additional GeoIP/GeoSite warning is required.

## [2.7.2] - 2026-12-18

### Changed
- Rebuild Settings as an iOS-style inset-grouped interface with dedicated DNS, split-tunnelling, routing, subscriptions and About pages.
- Save engine switches and network preferences immediately, with rollback and feedback when persistence fails.
- Load installed app names first and fetch app icons lazily; add an optional system-app filter.
- Remove the broad QUERY_ALL_PACKAGES manifest permission and query launchable apps through Android package visibility declarations.

### Added
- Add reusable iOS settings components, shared visual tokens and Cupertino navigation.


## [2.7.1] - 2026-12-18

### Fixed
- Constrain native Core version details so long runtime strings cannot collapse the Settings row or overflow the screen; retain the full value in a tooltip.
- Provide Material surfaces inside decorated panels so ListTile and SwitchListTile ink effects remain visible.
- Use the installed package version in Settings, restore the Nexo blue Material controls, soften Settings input fields, and restore spacing before Subscriptions.

### Changed
- Bump app version to 2.7.1 and Android build number to 17 for the next device-test build.

### Added
- Add selectable Cloudflare, Google and Quad9 DNS-over-HTTPS resolvers for new VPN sessions while preserving imported profile DNS entries and the original saved configuration.
- Add custom domain, IP/CIDR, GeoIP and GeoSite routing rules with Proxy, Direct and Block actions while preserving imported profile rules.
- Add Android per-app split tunneling with encrypted app-exclusion preferences applied by the native VPN engine.
- Add configurable subscription User-Agent support for subscription imports and refreshes.

## [2.7.0] - 2026-12-18

### Changed
- Pin the Flutter integration package to flutter_vless 1.1.8+1, whose Android native runtime is built from the official Xray-core v26.11.9 release.
- Redesign Settings with a clearer app overview and separate VPN engine/runtime information.
- Query the loaded native runtime for its actual Xray version instead of labeling the Flutter integration as the VPN engine.
- Add persisted native controls for automatic reconnect, Android Quick Settings tile, and privacy-filtered diagnostics, gated by runtime capabilities.
- Apply engine option changes only while disconnected and store preferences in encrypted local storage.
- Bump the app version to 2.7.0 and Android build number to 16.


## [2.6.1] - 2026-12-18

### Fixed
- Fix the Home and Settings content layout by preventing the bottom navigation from consuming the available screen height.
- Reconcile re-imported subscriptions with existing profiles to prevent duplicate server entries while preserving stable IDs, local names, groups and selection when matches are safe; automatically select the first profile when importing the first subscription.
- Handle early native VPN shutdown events promptly and avoid restoring a stale connected state if the engine confirms disconnection while reporting a stop error.
- Display the current 2.6.1 app version consistently in Settings.

### Changed
- Bump app version to 2.6.1 and Android build number to 15.

## [2.6.0] - 2026-12-18

### Fixed
- Prevent profile changes while encrypted configuration storage is still loading or has failed to load, protecting existing saved profiles from accidental overwrite.
- Show the Nexo app name and active profile in the Android VPN foreground notification, with the Nexo notification channel and icon.

### Changed
- Replace direct TCP socket timing with the native Xray profile-based real-delay probe, available before connecting.
- Show per-profile delay results in the compact server list and run probes sequentially to avoid overlapping native core sessions.
- Bump app version to 2.6.0 and Android build number to 14.


## [2.5.8] - 2026-12-18

### Changed
- Redesign the Home screen around a centered animated connection control, connection status and session timer.
- Simplify primary navigation to Home and Settings with an iOS-style pill navigation bar.
- Move configuration import and subscription refresh actions to the Home screen add menu.
- Refresh server cards for the light Nexo interface and add current-connection ping testing.
- Bump app version to 2.5.8 and Android build number to 13 for device testing.


## [2.5.7] - 2026-12-17

### Changed
- Set the Android VPN foreground notification title to Nexo and show the active profile name alongside the connection state.
- Apply a guarded CI patch to the pinned flutter_vless Android notification implementation so the custom title/body survive generated Android project builds.
- Bump app version to 2.5.7 and Android build number to 12 for the next manual device-test build.

### Fixed
- Keep the custom Nexo monochrome VPN notification icon and improve notification identity at a glance.

## [2.5.6] - 2026-12-17

### Fixed
- Avoid ambiguous subscription refresh matches when multiple saved profiles share the same protocol and name; preserve local IDs and groups only when the fallback identity is unique.

### Changed
- Bump app version to 2.5.6 and Android build number to 11 for the next manual device-test build.
- Update both Settings version displays to 2.5.6.

### Review
- Keep the supplied Nexo logo as the single in-app asset and generate launcher icon densities from that artwork in CI.

## [2.5.5] - 2026-12-17

### Changed
- Prepare app version 2.5.5 and Android build number 10 for device testing.
- Replace the hand-drawn in-app logo with the exact supplied Nexo PNG asset.
- Generate Android launcher density icons from the same PNG so branding stays consistent across the app and launcher.

### Fixed
- Detect the actual proxy outbound when Xray JSON places direct or blocking outbounds before it, so imported profiles receive the correct protocol label.
- Keep VPN state as disconnecting/unknown when native shutdown times out or throws; prevent reconnect until shutdown is confirmed.
- Preserve session metrics until the engine confirms disconnection.

### Security
- Store imported server profiles and selected-profile metadata using encrypted Android secure storage.
- Migrate existing SharedPreferences data with read-back verification before removing plaintext copies.
- Preserve unreadable legacy profile data in an encrypted recovery backup.

### Tests
- Cover raw Xray JSON import, outbound protocol detection, malformed and empty configuration links, protocol normalization, and VPN controller busy/disconnecting state.
- Verify disposing a controller does not dispose an injected service.

## [2.5.3] - 2026-12-17

### Changed
- Refine the light UI with higher contrast and clean, opaque panels.
- Reduce unnecessary visual effects and idle animations for smoother rendering.
- Align Android launcher icon with the Nexo ribbon-style blue N branding.

### Fixed
- Improve visibility of text and controls on light surfaces.
- Remove the legacy shield visual from the connection centerpiece.


## [2.5.2] - 2026-12-17

### Changed
- Apply the new Nexo visual identity with a minimal blue N logo and a clean light theme.
- Standardize the in-app product name to Nexo and remove the shield branding.


## [2.5.1] - 2026-12-17

### Fixed
- Replace overlapping animated tab layers with an IndexedStack to prevent screen content bleeding through translucent panels and reduce unnecessary off-screen compositing.
- Keep inactive tabs mounted while only rendering the selected page and disabling tickers on hidden tabs.

## [2.5.0] - 2026-12-17

### Added
- Liquid Glass-inspired dark interface with animated connection status and reusable glass components.
- Dedicated configuration management, scanner, and settings screens.
- Configuration search, grouping, rename, duplicate, delete, and subscription refresh.
- Expanded protocol/config import support through the flutter_vless engine, including VLESS, VMess, Trojan, Shadowsocks, SOCKS, Hysteria2, Xray JSON, Clash YAML, sing-box JSON, and supported WireGuard imports.
- Regression tests for storage recovery, scanner reachability, subscription reconciliation, VPN shutdown state, and connection-controller behavior.

### Changed
- Extract app bootstrap, screens, and VPN connection orchestration into separate modules.
- Improve VPN connection/disconnection state handling and prevent premature disconnected status.
- Keep Android app identity and permanent signing workflow stable for upgrade installs.

### Fixed
- Preserve local profile identity and metadata during subscription refresh when profiles can be matched safely.
- Guard against unexpectedly small subscription refresh results deleting saved profiles.
- Avoid disposing injected VPN service instances when the connection controller is disposed.

## [2.0.2] - 2026-12-17

### Fixed
- Create GitHub Releases as drafts before uploading signed APKs.
- Publish a release only after its APK has been uploaded successfully.
- Keep already published immutable releases untouched during workflow reruns.

## [2.0.1] - 2026-12-17

### Changed
- Require the permanent Android signing key for every installable APK.
- Keep pull-request validation separate from installable release builds.
- Verify the Android application ID remains stable across updates.
- Increase Android versionCode for the next signed update.

### Fixed
- Prevent CI-only signing keys from being mistaken for distributable APKs.
- Use version-specific artifact names and permanent GitHub Releases for distribution.

## [2.0.0] - 2026-12-16

### Added
- Initial Nexo VPN Android application release.
- Import individual configuration links and multi-profile subscriptions.
- Support subscription refresh while preserving existing profile identities.
- Search server profiles by name or protocol.
- Rename, duplicate, and delete server profiles.
- Slide-to-connect interaction with live VPN connection state.
- Release APK build and validation through GitHub Actions.

### Changed
- Refresh the application interface with the Nexo VPN visual identity.

### Fixed
- Synchronize the VPN service state listener with the home screen.
- Normalize imported subscription profiles before passing configurations to the VPN runtime.
