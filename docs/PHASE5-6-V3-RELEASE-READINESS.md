# Phase 5 + 6 — Configuration/Profile Management Audit and Nexo 3.0.0 Readiness

## Scope
This single PR consolidates the final configuration/profile/subscription audit and release preparation. It does not claim that CI can substitute for real device/network acceptance.

## Configuration and profile management audit
- Single share links and multi-profile text are handled by ConfigurationParserService; supported protocols are explicitly recognized and malformed/unsupported input fails with FormatException rather than silently creating an invalid profile.
- Raw Xray JSON import derives the proxy protocol from outbounds, including when a direct outbound appears first.
- Server profile records retain stable IDs, source URI/configuration, raw input, subscription source, group, and per-subscription insecure transport consent.
- Repository/storage layer persists profile list and selection independently; clearing selection does not delete stored profiles.
- Import/refresh behavior is reconciled by SubscriptionReconciler: preserve stable profile IDs, local names/groups, selected profile, unrelated local profiles and profiles belonging to other subscriptions.
- Duplicate entries are not silently collapsed when source identity is ambiguous.
- A refresh returning a suspiciously smaller profile set is rejected through SubscriptionShrinkException to avoid accidental mass deletion.
- HTTP subscription fetching and invalid TLS certificate acceptance require explicit user opt-in. TLS exception is host-scoped; redirect trust is not broadened.
- Server actions include rename, duplicate, group, delete, copy configuration/source link and QR where applicable.

## Final technical audit
- VPN engine integration remains behind the service/controller boundary; state recovery and disposal/lifecycle tests are in place.
- Real Delay uses the native engine probe and is not described as ICMP ping.
- DNS and routing customizers operate on derived configurations, are idempotent, and avoid mutating imported source profiles.
- Split tunnelling uses launcher-activity package visibility rather than broad QUERY_ALL_PACKAGES.
- Android application ID remains `com.nexo.nexo_vpn`; no intentional signing-key or persisted-schema reset is introduced.
- Release workflow verifies pubspec version/tag/changelog match, configures permanent signing from repository secrets, runs analysis/tests and Android configuration checks, and builds split-ABI plus universal APKs.

## 3.0.0 metadata
- Flutter version: `3.0.0+22`
- Git tag to use after PR merge and successful CI: `v3.0.0`
- Release workflow requires the existing permanent signing secrets. Never rotate or replace the signing key for this upgrade.
- Release assets expected: legacy ARM64-named APK, explicit arm64-v8a APK, universal APK, armeabi-v7a APK, x86_64 APK.

## CI scope vs physical acceptance
CI can verify static analysis, Dart unit/widget tests, Android manifest/package visibility and Flutter VLESS setup. It cannot certify connectivity on a particular ISP, native VPN permission prompts, DNS leak behavior, routing reachability, real-delay accuracy, battery/background behavior, or visual layout on the user's device.

## Device test checklist (Galaxy A55 / Android 17)
- [ ] Install 3.0.0 over 2.7.6 without uninstalling; confirm app ID/signature compatibility and saved profiles/settings remain.
- [ ] Launch, status/navigation bar readability, app logo, Home, Settings, text scaling and dialogs.
- [ ] Import a share link, QR, multi-link text and Xray JSON; malformed inputs show safe errors.
- [ ] Rename, duplicate, group, select, delete and copy/export profile; verify selection and data persistence after restart.
- [ ] Refresh subscription: stable IDs/local names/groups/selection retained; failed or suspiciously small update does not wipe profiles.
- [ ] Connect/disconnect repeatedly; verify Android VPN dialog, notification label and active profile.
- [ ] Real Delay for valid, timeout and offline profiles; results are clearly distinguished from ICMP.
- [ ] Verify DNS modes and routing rules on real network; check split tunnel include/exclude behavior.
- [ ] Test direct/active VPN subscription refresh and explicit insecure HTTP/TLS consent.
- [ ] Test background/foreground, screen off/on, airplane mode/recovery, and battery behavior.
- [ ] Confirm all APK variants install where relevant; ARM64-v8a is preferred for Galaxy A55.

## Release status
This PR prepares source and version metadata. Do not publish a stable GitHub Release or mark 3.0.0 device-verified until CI is green, signed artifacts are produced, and the physical-device checklist is completed.
