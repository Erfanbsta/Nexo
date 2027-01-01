# What's new in Nexo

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
