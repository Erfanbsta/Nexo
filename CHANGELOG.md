# Changelog

All notable changes to Nexo are documented in this file.

## [Unreleased]

## [2.5.5] - 2026-12-17

### Changed
- Prepare the app version and Android build number for the 2.5.5 test release.
- Confirm the Nexo ribbon-style turquoise-to-blue logo remains the app's shared logo mark.

### Review
- Keep the recent VPN shutdown-state safeguards, encrypted profile storage, import parser fixes, and subscription reconciliation protections.

### Fixed
- Detect the actual proxy outbound when Xray JSON places direct or blocking outbounds before it, so imported profiles receive the correct protocol label.


### Tests
- Cover raw Xray JSON import, protocol detection from outbound configuration, and safe rejection of malformed JSON.

### Tests
- Expand malformed supported share-link regression coverage across VLESS, Trojan, SOCKS, and invalid VMess payloads.

### Tests
- Add regression coverage for empty, whitespace-only, malformed supported configuration links, empty multi-profile input, and protocol label normalization.

### Tests
- Cover the VPN controller's disconnecting/busy-state forwarding and verify that disposing a controller does not dispose an injected service.

### Fixed
- Keep the VPN in a disconnecting/unknown-stop state when native shutdown times out or throws, instead of falsely showing disconnected while Android may still have an active tunnel.
- Preserve session metrics until the engine confirms a disconnected event; block reconnect attempts while shutdown remains unconfirmed.

### Security
- Store imported server profiles and selected-profile metadata using encrypted Android secure storage.
- Migrate existing SharedPreferences data with read-back verification before removing plaintext copies.
- Preserve unreadable legacy profile data in an encrypted recovery backup.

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
