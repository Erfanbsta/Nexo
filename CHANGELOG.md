# Changelog

All notable changes to Nexo VPN are documented in this file.

## [Unreleased]

### Added
- Configure permanent Android release signing through protected GitHub Actions secrets.

### Changed
- Expand the project documentation with current import formats and release requirements.
- Clarify that the endpoint scanner measures TCP/TLS reachability, not VPN tunnel latency.

### Fixed
- Prevent tag-based releases from using temporary CI debug signing keys.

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
