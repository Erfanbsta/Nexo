# Nexo UI refresh review — 2026-12-26

## Scope implemented in this branch

- Added a filled speedometer action at the upper-left of Home. It calls the existing bounded libXray ping measurement and continues to show per-profile measured latency; no synthetic ping values are generated.
- Added bottom content padding to the Home lazy list to keep the last profile rows clear of the floating navigation bar.
- Reduced the Home power-control footprint to make more room for profiles.
- Removed the plain-text Home action row; profile management is now entered from Settings, while the top-right plus menu remains the import/subscription entry point.
- Added the missing speedometer vector asset.
- Replaced circular Back controls with the shared arrow-only header on About, Network and Edit server screens.
- Compressed Settings into three cards (Appearance, Network, Diagnostics), replaced the Material slider with persisted minus/plus text-size controls, and moved About/Profile navigation into the Network card.
- Display available profile endpoint host/port under the protocol so profiles with the same display name can be distinguished when the parsed endpoint is available. Country flags remain based only on explicit profile-name metadata; unknown countries keep the globe icon.

## Explicitly unchanged

- VPN connection/session logic, libXray engine, TUN lifecycle, profile persistence, encryption, import/export and subscription parsing.
- No new subscription usage/expiry data, Bypass Iran sites, Block ads, QR share, or server-country metadata has been invented.
- No CI/workflow was dispatched; no APK, release, tag or Actions artifact was created.

## Remaining visual/verification work

- Full gradient-filled treatment for every icon and all seven reference-screen details still need a visual pass against the exact final mockup. The speedometer and existing icons are filled assets, but the existing drawable set is not yet uniformly converted to a shared gradient icon system.
- Remaining motion work: ping progress indication (the latency tester returns results as a batch, so no synthetic progress is shown). The animated ping needle, connection arc/halo, plus-menu rotation, spring tab indicators, lazy profile-row placement and short slide/fade page transitions have since been added.
- Network screen retains its real data-editing fields and policies; DNS mode and installed-app selection now use compact clickable rows, but it is not a multi-page navigation hub.
- Dark/light/system appearance, screen reader semantics, compact-device layout, Home scrolling, ping behavior, and all navigation flows require manual device verification.
- Android compilation and unit tests have not been run as requested (CI was intentionally not triggered).

## Follow-up pass

- Added a shared icon-led section heading component and applied it to the Appearance, Network, Diagnostics, DNS, Routing rules, Split tunnelling and Subscription cards.
- Updated the Edit server payload field to use the shared rounded Nexo text-field treatment.
- Kept section icons as standalone blue icons rather than colored square tiles.

- Replaced the oversized DNS/routing navigation button and Diagnostics runtime button in Settings with compact clickable rows; repeated taps are ignored while the runtime probe is active.
- Added short fade transitions for the Home connection-status label and connection timer text.

## Third UI completion pass

- Added a rotating connection arc during Connecting/Disconnecting and a subtle breathing halo while Connected. Both stop when the app's Reduce motion preference is enabled.
- Added loading rotation to the Home ping-test speedometer and spring rotation of the + icon into a close glyph when the import menu is open.
- Replaced the segmented-tab color swap with a spring-sliding selection indicator; Home and Settings pass the Reduce motion preference to this component.
- Added fade transitions for measured latency values and staggered signal-bar height changes after ping results arrive.
- Replaced remaining Network text inputs with the shared rounded Nexo input component, made DNS mode and installed-app selection compact clickable rows, and shortened the explanatory copy.
- No protocol, VPN, profile storage, subscription, or routing behavior was changed.

- Added a motion-aware spring-sliding indicator to the bottom Home/Settings navigation and short slide/fade transitions for forward and back page navigation.
- Changed the active connection control to the Nexo blue gradient while retaining a fully opaque underlying Material surface to avoid translucent-shadow artifacts.
- Added a dedicated Canvas-based ping gauge whose needle moves while the existing bounded ping batch is running; results remain real measurements, with no invented progress percentage.
- Added a spring-sliding bottom navigation indicator and made page/tab/button motion honor both the in-app Reduce motion setting and Android's global animator/transition duration scales.
- Applied a blue gradient to the active connection control while keeping its shadow-bearing Material surface opaque.
- Added lazy profile-row placement animations for insert/remove/reorder operations using stable profile keys.
- Replaced the static speedometer drawable with a Canvas gauge and animated needle; the unused static vector asset was removed.
