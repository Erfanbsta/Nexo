# Changelog

All notable changes to Nexo are documented in this file.

## [Unreleased]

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
- Preserve the Android application ID, permanent signing configuration, encrypted storage format, VPN engine dependency versions, and release workflow behavior.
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
- Bump app version to 3.1.0 and Android build number to 23 for the next installable device-test build.
- Preserve the Android application ID, permanent signing identity, stored user data compatibility, and existing VPN behavior.
- No VPN engine, protocol, profile parsing, or persistence behavior changes are included in this version-preparation update.
- Pin the Android build runner to Ubuntu 24.04 for a stable, reproducible CI environment instead of following the moving ubuntu-latest image.

