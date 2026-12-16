# Changelog

All notable changes to Nexo VPN are documented in this file.

## [Unreleased]

### Added
- Organize server profiles into custom groups and filter the list by group.
- Move profiles between groups or back to the ungrouped list.

### Changed
- Show the complete documented protocol/profile compatibility in the server list.
- Clarify that WireGuard profiles must be imported through Clash YAML or sing-box JSON.

### Fixed
- Document bug fixes here.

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
