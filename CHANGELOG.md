# Changelog

All notable changes to Nexo VPN are documented in this file.

## [Unreleased]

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
