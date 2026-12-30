# What's new in Nexo

## 6.1.1-beta.2

### Fixes
- Fixed subscription refresh when the HTTPS endpoint redirects on the same hostname to a different HTTPS port, while continuing to reject cross-host redirects.
- Added Android share-link handling for Hysteria2 (`hysteria2://` and `hy2://`) profiles.

### Reliability
- Added regression coverage for cross-port subscription redirects and Hysteria2 deep-link declarations.
- Updated release fallback versioning for the second 6.1.1 beta.

## 6.1.1-beta.1

### Xray compatibility
- Expanded share-link and JSON import compatibility for Xray-based profiles, including Hysteria2, XHTTP, HTTPUpgrade and additional mKCP configurations.
- Added support for VLESS ML-KEM encryption options and additional Shadowsocks cipher families, including XChaCha20 and Shadowsocks 2022.
- Improved compatibility with common legacy VMess, VLESS and Trojan link parameters while preserving strict validation against the pinned Xray schema.
- Improved handling of gRPC authority, Hysteria2 options and profile display names containing spaces.

### Reliability
- Added regression coverage for protocol conversion, profile resolution and pinned libXray configuration validation.
- Improved rejection and error handling for malformed or unsupported profile options.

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
