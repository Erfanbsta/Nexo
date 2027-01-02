# What's new in Nexo

## Unreleased

## 6.3.0-beta.7

### MasterDNS
- Add MasterDNS support to Proxy Only mode without creating an Android TUN.
- Expose mobile-safe MTU discovery and resolver tuning defaults in new and edited profiles.
- Enable LZ4 compression and the selected resolver-balancing strategy; improve privacy-safe accepted/rejected resolver diagnostics.
- Accept WhiteDNS `whitedns.profile` links while preserving their schema.

### Fixes
- Match packet-duplication input limits to the pinned upstream client (normal packets: 1–10; setup packets: 1–12).
- Keep MasterDNS SOCKS listener credentials and ports managed by Nexo.

## 6.3.0-beta.6

### MasterDNS
- Add resolver RTT to Home ping, sampling up to eight configured DNS resolvers and clearly distinguishing resolver latency from end-to-end tunnel latency.
- Increase the per-profile resolver-entry, bounded CIDR expansion and MTU-probe target limits to 1,024.

### Fixes
- Preserve split-tunnel exclusions when per-app allow-list mode is disabled, while validating saved app selections before VPN preparation.
- Fix Proxy Only routing so its generated catch-all replaces, rather than duplicates, the TUN fallback.


## 6.3.0-beta.5

### New features
- Add MasterDnsVPN (DNS tunnel) profiles through manual creation and `masterdns://` import on ARM devices.

### MasterDNS improvements
- Add structured editing for saved MasterDNS profiles.
- Support upstream resolver CIDR ranges, optional resolver ports and comment lines.
- Allow the no-encryption mode without requiring an unused key.
- Wait for the upstream tunnel session before completing startup and use periodic authenticated packet-path health checks.
- Keep temporary MasterDNS credentials/configuration outside Android backup and align resolver-balancing defaults with upstream.

### Fixes
- SOCKS, HTTP and custom-outbound configs connect again; they were rejected for not disabling Xray access logs.

## 6.3.0-beta.4

### Home and subscriptions
- Arrange Home actions around the centered Nexo title: Settings above Search on the left, and Add above Ping on the right.
- Remove the redundant collapse-all subscriptions text action; each subscription keeps its own animated expand/collapse chevron.
- Keep Update all available when multiple subscriptions are present.

## 6.3.0-beta.3

### Improvements
- Add global search for settings and local/subscription profiles, with direct navigation to supported Network Settings sections.
- Remove the separate Home and Settings bottom tabs; open Settings from the Home header.
- Keep Home actions grouped around the centered Nexo title with the existing Nexo visual identity.
- Refine shared expand/collapse motion and keep the existing Nexo visual identity consistent across expandable sections.

## 6.3.0-beta.2

### Fixes
- Allow unused legacy GeoData categories to disappear during the Loyalsoldier migration while preserving active routing requirements and large-category shrink protection.
- Keep existing GeoIP/GeoSite files untouched when a required category is missing or candidate validation fails.

### Improvements
- Rename the Settings section to **Asset files** and clarify its GeoIP/GeoSite labels.
- Replace the always-visible profile search field with a compact circular search control and Nexo-style expand/collapse animation.

## 6.3.0-beta.1

### Improvements
- Grouped advanced profile-editor sections and reorganized Settings using the existing Nexo design system.
- Added a reviewable Select failed action after ping; profiles are never deleted automatically.

### Imports and subscriptions
- Import and refresh summaries distinguish added, already-present, skipped and failed entries.
- Fixed MASQUE links being skipped in plain-text and Base64 subscriptions.
- Fixed recognition of BOM-prefixed Base64 Xray JSON subscriptions.

### Validation and reliability
- Reject malformed DNS/routing section shapes during native config preflight.
- Keep imported Xray listener, API, metrics and observability services outside the app-owned VPN lifecycle.

### Fixes
- Domain routing rules (Iran bypass, ad blocking, custom `domain:` and `geosite:` rules) now apply to device traffic; the VPN reads the destination name from HTTP, TLS and QUIC.
- Local proxy ports in an imported JSON config are reachable only from this device, not from the local network.
- Opening or sharing a `hysteria2://`, `hy2://` or WireGuard link imports it.
- JSON configs that contain a disabled legacy `mux` block are no longer rejected.
- Android no longer offers Always-on VPN for Nexo, which it cannot start and which could block all connections.

### New
- "Update all" refreshes every subscription.

## 6.2.0

### DNS and Xray compatibility
- DNS resolution failures on the selected physical network now receive a bounded SERVFAIL response instead of silently timing out.
- Native TUN configuration now validates DNS and routing policy, outbound/balancer references, transport-security pairings, Sockopt and advanced FinalMask structures against the pinned Xray schema.
- Unsupported routing-script and balancer lifecycle combinations are rejected rather than silently ignored. Schema validation does not imply live protocol interoperability or device-tested support.


### Fixes
- Subscription refresh now removes stale source-owned profiles before publishing the new DataStore link index, so an interrupted cross-store cleanup can be retried instead of orphaning profiles.
- Retired the unused Xray/tun2socks child-process stack and generate the native TUN config directly, removing temporary SOCKS credentials and port allocation.

### New
- "Import manually" is now a full form for VLESS, VMess, Trojan, Shadowsocks, Hysteria2, WireGuard, SOCKS and HTTP, with transport, TLS/REALITY, Fragment and FinalMask settings. Editing a config uses the same form.
- WireGuard links and wg-quick `.conf` files can be imported.

### Fixes
- Release version codes are higher than 6.1.0's again, so this release installs over it.
- Updating a subscription removes configs the provider no longer lists (the selected one is kept) instead of leaving them in Local Configs.
- "Reduce motion" is off by default, so animations play unless you turn it on.
- The update check picks the highest version, not the first release GitHub lists.
- "Check & install" for GeoData failed on every run: it rejected real category names containing "!" and any category that became smaller. Now only a missing category, or a large one losing more than half its entries, is rejected.
- Configs from a newly added or refreshed subscription are no longer skipped by the automatic ping.
- Custom routing accepts list names such as `geosite:geolocation-!cn`.

### Cleanup
- Removed screens that could no longer be opened (old profile manager and old-data migration).

### GeoData
- Switched the bundled bootstrap and manual updater to the audited Loyalsoldier data source.
- Rejects updates that remove installed categories; failed compatibility checks keep the previous files.
- Restores the exact previously shipped XTLS Lite + Standard pair to the byte-verified compatible bootstrap data when detected.

## 6.2.0-beta.2

### GeoData
- Added manual updates for the official GeoIP Lite and GeoSite Standard data.
- Shows the installed release and update time, with clear progress and failure feedback.
- Updates are applied only while the VPN is disconnected and take effect on the next connection.
- Failed updates preserve the previously installed GeoData.

## 6.2.0-beta.1

### Routing
- Improved the Iran bypass preset to cover `.ir` domains, the maintained `geosite:category-ir` domain list, and Iranian IP ranges.

## 6.1.1

### Configuration and imports
- Added guided manual configuration creation and editing for supported protocols, with advanced raw Xray JSON editing.
- Added WireGuard share-link and wg-quick configuration import.
- Expanded supported Xray share-link formats, subscription parsing, redirects and JSON imports; improved handling of duplicate entries and unusual names/options.

### Reliability and usability
- Improved ping responsiveness, cancellation and result presentation, including concurrent batches and subscription-specific pinging.
- Added independently collapsible subscription groups, update timestamps and collapse-all controls.
- Refined screen spacing, scroll clearance, blur and bottom-tab behavior while preserving existing motion and respecting system animation settings.
- Improved haptic confirmation, profile-list responsiveness and settings persistence.
- Android 12 (API 31) or newer is required.

## 6.1.1-beta.4

### Ping, subscriptions and UI
- Added same-button cancellation for a running ping sweep, with a cancel-state animation and light haptic feedback.
- Runs up to ten profile pings concurrently using two native batches of five, respecting libXray's five-config per-call limit.
- Displays timed-out configs with gray, crossed-out signal bars; weak and moderate results remain red and yellow.
- Subscription groups can be independently collapsed or expanded with Nexo motion, and a collapse-all/expand-all control keeps large lists manageable.
- Subscription headers show the last update time without a redundant date; refreshing a subscription queues ping checks only for that source's configs.
- Refined top-edge blur and bottom-navigation scroll clearance for more consistent screen framing.
- Home and Settings bottom tabs fade and slide away during active list/page scrolling, then smoothly return as soon as scrolling settles; reduced-motion and system animation settings are respected.
- Reviewed the Home, Settings, Network Settings, Profiles, Logs, About and shared navigation/inset layouts for scroll clearance, page framing and consistent spacing.

## 6.1.1-beta.3

### Configuration management
- Added a guided manual configuration form for VLESS, VMess, Trojan, Shadowsocks, Hysteria2, WireGuard, SOCKS and HTTP, shared by new configs and supported share-link editing.
- Added WireGuard share-link and wg-quick `.conf` import; raw Xray JSON remains available in the advanced editor.

### Subscriptions and imports
- XHTTP, HTTPUpgrade, mKCP and Hysteria2 links are now supported, along with more Shadowsocks ciphers (including 2022), gRPC `gun` mode, URI-style VMess and Reality Trojan.
- Names with spaces, underscores in host names and unknown link options no longer cause a config to be rejected.
- JSON array subscriptions and more full Xray JSON configs can be imported; `.json` files can be picked from Open file.
- Subscriptions can follow up to three HTTPS redirects on the original host (including alternate ports), hold up to 2000 configs, or retry with a compatible client name.
- Importing a pasted list skips configs you already have instead of rejecting the whole list.
- Links asking to skip certificate verification are imported with verification left on.

### Improvements
- Haptic feedback now drives the vibrator directly, so it works when the phone's touch vibration is off.
- Phones with about 4 GB of memory or less use a solid bar tint instead of live blur.
- Large config lists redo less work while ping results arrive.

## 6.1.0

### Improvements
- Screen navigation uses directional transitions, including Android predictive Back gestures.
- Connection and completed-ping events provide subtle haptic confirmation and respect system and in-app haptic settings.
- Existing screen and list animations are preserved, with more efficient visible-item calculations.
- Settings, diagnostics and app information are easier to navigate.

### Fixes
- Subscription imports now accept raw pretty-printed Xray JSON and Base64-encoded Xray JSON.
- Improved handling of connection feedback and profile-list interactions.

### Reliability
- Improved recovery behavior after repeated runtime health failures; recovery remains explicit to avoid unsafe automatic restarts.
- Android 12 (API 31) or newer is required.

## 6.1.0-beta.3

### Improvements
- Android system Back now uses directional screen transitions, including predictive Back gestures.
- Haptic confirmations use Android's semantic feedback API for connection and completed-ping events.

## 6.1.0-beta.2

### Fixes
- Haptic feedback now uses Android's vibration service for connection and completed-ping confirmations.
- Settings changes are saved safely when navigating away from Settings.
- Animations are off by default.
- Logs now have a dedicated Diagnostics section.
- Info brings app version, core details and update checking together on one screen.

## 6.1.0-beta.1

### Improvements
- Screen navigation now uses clearer directional transitions, with the previous screen remaining visible during navigation.
- Shorter, lighter animations improve responsiveness, especially on less powerful devices.
- The new Animations setting is enabled by default and lets you turn interface motion off.
- Haptic feedback is subtle: once when the VPN connects and once after the full ping test finishes.

### Reliability
- Improved handling of interrupted VPN sessions. After repeated runtime health failures, the VPN remains in a contained state and requires an explicit reconnect.
- Android 12 (API 31) or newer is now required.

## 6.0.0

### Improvements
- A refreshed native Android experience with clearer configuration management and reorganized Settings.
- A consistent design for dialogs, menus and in-app messages, with smoother transitions and predictive back navigation.
- Refined dark mode, system splash screen and Nexo connection status icon.
- Clearer DNS, routing and per-app VPN settings.
- Smoother configuration-list interactions, with motion controls that respect Android's Reduce motion setting.
- Subscription refresh and update controls provide clearer progress and failure feedback.
- Improved diagnostic redaction for authorization credentials and common API-token fields.

### Fixes
- Fixed subscription refresh triggering unnecessary ping tests on later disconnects.
- Fixed QR scanner cancellation being reported as an import failure.
- Improved update downloads and installation handling, including stale APK prevention and retry behavior.
- Fixed connection timer flicker and several profile-selection, notification and UI-state issues.

A short, user-focused summary of changes. Internal build, signing, workflow and release-preparation notes are intentionally excluded.

## 6.0.0-beta.4

### Improvements
- The status bar now shows the Nexo “N” mark while connected.
- Dark mode uses true black and neutral grey surfaces, including the system splash screen.
- Settings have a more consistent layout and clearer per-app VPN, routing and DNS navigation.
- Server cards use a softer, elastic scrolling animation (disabled with Reduce motion).
- Subscription updates use an animated sync icon instead of a progress bar and status text.

### Fixes
- The About screen logo displays correctly in dark mode.
- The connection timer no longer flickers every second.
- Switching servers while connected now explains that disconnection is required.
- Ping controls and subscription update failures provide clearer feedback.

## 6.0.0-beta.3

### Improvements
- Refined the Home screen layout, with more predictable profile-list scrolling and cleaner system notification presentation.
- Clearer Settings section names make connection, profile, notification and appearance options easier to find.

### Security
- Improved diagnostic log redaction to better protect authorization credentials and common API-token fields.

### Fixes
- Fixed several Android build and UI issues affecting the latest beta candidate.

## 6.0.0-beta.2

### Improvements
- Cleaner Home screen with compact, rounded server cards and smoother list scrolling.
- Less distracting ping progress; results remain available for server status and sorting.
- The in-app updater prefers the APK built for your device's CPU architecture, reducing unnecessary universal downloads.

### Fixes
- Simplified release notes to focus on changes users need to know.

## 6.0.0-beta.1

### Features
- Sort servers by name, age or ping.
- Swipe between Local Profiles and Subscriptions.
- Check for beta and preview updates in the app.

### Improvements
- Easier-to-navigate Settings, with dedicated DNS, Routing, Split tunnelling and Subscription pages.
- Smoother screen and tab transitions.
- Ping results stay available when switching screens.
- Refined system-bar styling.

### Reliability
- Improved VPN startup, shutdown and recovery behavior.

## 5.9.0

### Reliability
- Improved VPN lifecycle handling and recovery after connection problems.

## 5.8.1-beta.1

### Features
- Check for updates and install releases from inside Nexo.
- Opt in to beta and preview versions.

### Improvements
- Settings are grouped into clearer sections.

## 5.8.0-beta.3

### Improvements
- More reliable reconnects after network changes.
- Better handling of pasted profiles and subscription links.
- Clearer connection diagnostics and refined profile controls.

## 5.8.0-beta.2

### Improvements
- Refined profile selection and connection feedback.
- Improved notification and profile details.

## 5.8.0-beta.1

### Reliability
- More stable recovery after temporary connection health-check failures.

### Fixes
- Fixed notification resources and Android build compatibility.

## Earlier versions
Previous releases brought profile management and editor improvements, connection diagnostics, notification and ping refinements, subscription import fixes, and general stability improvements.
