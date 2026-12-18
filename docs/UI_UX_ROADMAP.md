# Nexo UI/UX Roadmap

This roadmap follows the completed UI consolidation through Phase 8 and guides the next development stages. It is informed by a review of the available Happ Android client materials and the current Nexo source. The public Happ repository does not expose the full Android application source, so Happ comparisons are based on publicly available UI screenshots, release notes, and documented behavior rather than a line-by-line source audit.

## Product and design guardrails

- Keep exactly two primary tabs: Home and Settings.
- Retain Nexo's bright, restrained, iOS-inspired visual identity; borrow useful Happ interaction patterns for configuration, subscription, and import management without copying its visual style wholesale.
- Keep the existing compact connection control and the current server overflow action sheet.
- Keep Settings free of a search icon.
- Do not add a separate Home delete action; deletion remains in the existing overflow menu.
- Prefer a single consolidated pull request for each coherent phase; minimize pull requests and avoid unnecessary dependency churn.
- Preserve application ID `com.nexo.nexo_vpn`, permanent signing, existing encrypted user data, profile identity, and VPN engine/protocol behavior unless a future task explicitly authorizes a scoped change.
- Reuse existing service capabilities and models where possible. Any new engine-facing behavior must be separately justified and tested.
- CI is not a substitute for physical-device acceptance on the Samsung Galaxy A55 / Android 17.

## Phase 9 — Home live dashboard
**Priority: Very high**

- Show live download and upload speeds while connected.
- Show total uploaded and downloaded bytes for the current session.
- Present connection duration and the active server/profile clearly.
- Add an accessible action to test the current connection and display the existing Real Delay result.
- Use restrained transitions for changing metrics and connection states.
- Reuse existing service metrics; expose session byte counters through the service/controller boundary only where required. Do not change VPN engine behavior.

## Phase 10 — Server management
**Priority: Very high**

- Add in-Home search for configurations.
- Add sorting by name, protocol, and measured Real Delay.
- Add filtering by group and subscription.
- Improve grouped configuration presentation with expand/collapse behavior.
- Clarify selected/active profile state and show the latest ping result/status.
- Add favorite/pinned profiles if this can be implemented without changing profile identity or breaking existing storage.

## Phase 11 — Subscription center
**Priority: High**

- Present subscriptions as manageable groups with profile counts.
- Show last update time, update state, progress, and useful failure details.
- Support per-subscription User-Agent and ping preferences where the provider/model supports them.
- Show traffic quota and expiry only when valid provider metadata is available; add parsing/model support rather than inventing values.
- Preserve local names, groups, selected profile, IDs, and unrelated profiles during refresh reconciliation.

## Phase 12 — Full import experience
**Priority: High**

- Make the Home add action open a clear import-choice sheet.
- Support QR scanning with camera permission handling.
- Add file-based import where supported.
- Retain clipboard, subscription URL, manual text, and JSON import paths.
- Provide clear validation feedback, import summaries, and safe error states.
- Keep export/copy/QR generation behavior intact.

## Phase 13 — Appearance and display customization
**Priority: High**

- Add System, Light, and Dark appearance options.
- Adapt system status/navigation bars and system UI contrast to the selected appearance.
- Consider text/display sizing options and localization readiness.
- Preserve Nexo's visual identity and accessibility contrast across themes.

## Phase 14 — Network settings UX
**Priority: Medium**

- Add a structured visual editor for routing rules with clearly separated matcher and action controls.
- Preserve an advanced raw-text editor for existing power users and imported rules.
- Make rule order and presets understandable.
- Add custom DNS controls only where the current runtime supports them safely.
- Improve Split Tunneling explanations, app selection, and empty/loading states.

## Phase 15 — Final UX quality
**Priority: Medium**

- Add restrained haptic feedback where appropriate.
- Respect reduced-motion preferences and provide accessible animation behavior.
- Improve touch targets, semantics, focus order, and screen-reader labels.
- Improve actionable error messages and loading/empty/error states.
- Add a diagnostic viewer/export flow with sensitive data redaction only if the runtime exposes safe diagnostic data.
- Complete physical-device acceptance on Galaxy A55 / Android 17.

## Suggested implementation order

1. Phase 9 — Home live dashboard.
2. Phase 10 — Server management.
3. Phase 11 — Subscription center.
4. Phase 12 — Full import experience.
5. Phase 13 — Appearance and display customization.
6. Phase 14 — Network settings UX.
7. Phase 15 — Final UX quality and device acceptance.

Each phase should begin with a fresh source audit, be implemented as one coherent change set where practical, include focused tests, pass CI before merge, and be manually verified on the target device when it changes visible or network behavior.
