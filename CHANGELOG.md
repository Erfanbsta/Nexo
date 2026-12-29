# What's new in Nexo

## Unreleased

### Improvements
- All dialogs, menus and short messages share one look and entrance animation.
- The add menu and subscription menu are now the same card, growing out of their button.
- The screen behind menus and dialogs is blurred (Android 12 and later).
- Back gestures preview the previous screen as you swipe, and bottom tabs cross-fade.
- The selected config is outlined along its card shape.
- "Server" and "profile" wording is now "config" throughout.

### Fixes
- A subscription update no longer makes every later disconnect run a ping test again.
- Closing the QR scanner is no longer reported as a failed import.
- Updates: an old downloaded file can no longer be offered in place of the new one, failed downloads can be retried, fast toggling of pre-releases no longer shows stale results, and beta installs check for newer betas by default.

## Unreleased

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


A short, user-focused summary of changes. Internal build, signing, workflow and release-preparation notes are intentionally excluded.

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
- Safer cleanup when a connection cannot be restored.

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
