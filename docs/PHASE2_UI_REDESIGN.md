# Phase 2 — Nexo UI redesign

## Design reference
Use the user-approved Nexo mockup as the target: bright iOS-inspired surfaces, soft cool background, blue brand controls, centered connection area, compact profile cards, grouped settings, and restrained motion. Keep light and dark modes usable.

## Implemented in this PR
- Center the Home brand title and keep the compact top-right add/import action.
- Add a pill-style segmented selector for **Local Profiles** and **Subscriptions**.
- Filter the Home server list by source without changing the underlying stored profiles or selected-profile behavior.
- Show subscription feed summary only while viewing Subscriptions.
- Expose per-subscription refresh, User-Agent settings, and real-delay test as visible quick actions instead of an overflow-only menu.
- Continue to use existing iOS-style Settings groups and dedicated secondary pages for DNS, Routing, Split Tunnelling, Subscription preferences, Appearance, and About.
- Keep manual import form and About page in the shared Nexo color, spacing, and rounded-surface language.

## Preserved behavior
No intentional changes to parsing, import methods (clipboard, manual, subscription URL, QR, file), subscription fetch/reconciliation, profile persistence, server selection/favorites/grouping, ping implementation, VPN lifecycle, DNS, routing, split tunnelling, engine configuration, Android application ID, signing, or release workflow.

## Manual acceptance checklist
- [ ] Home header and segmented selector fit Galaxy A55 / Android 17 and respect text scaling.
- [ ] Local Profiles contains only profiles without a subscription source.
- [ ] Subscriptions contains only subscription-managed profiles and shows feed summaries.
- [ ] Refresh per feed works and shows in-progress state.
- [ ] Subscription settings opens the existing User-Agent editor and saves as before.
- [ ] Real-delay action runs against the existing subscription profile set and shows results.
- [ ] Import manually, QR, clipboard, file, and subscription import remain functional.
- [ ] About, DNS, Routing, Split Tunnelling, Appearance, and Settings remain navigable and visually consistent.
- [ ] Connect/disconnect, profile selection, favorite, rename, delete, duplicate, group, and copy/QR actions remain functional.
- [ ] Light/dark mode, reduced motion, text scaling, status/navigation bars, and keyboard behavior are checked on device.

CI validates Flutter analysis/tests and Android configuration; physical VPN/network and visual acceptance still require device testing.

## Post-merge review follow-up
- Hide the global subscription refresh action in Local Profiles; it is shown only in Subscriptions.
- Scope the all-profile delay test to the currently selected source tab, and update its accessibility label/tooltip accordingly.
- Do not infer subscription refresh time from profile `createdAt`; use a neutral fallback status unless an actual refresh result is available.
- Manual regression: switch tabs and verify Refresh only appears for Subscriptions and Ping/Delay tests only visible profiles.
