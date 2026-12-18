# Phase 4 — Unified UI/UX

## Goals
- Establish a shared bright, white, minimalist, iOS-inspired visual language.
- Keep Nexo identity and existing workflows; take inspiration from clean native settings and profile lists without copying another client.
- Use consistent color, type hierarchy, spacing, border, radius, and motion values.
- Prefer crisp opaque surfaces and subtle separators over unnecessary glass blur, heavy gradients, or large shadows.
- Keep connection state and profile selection immediately readable, including real delay results and existing server actions.
- Keep settings grouped, accessible, and functional.

## Implementation
- Added `NexoDesign` shared color, spacing, radius, control-height and motion tokens.
- Consolidated the global Material 3 theme: typography, primary/secondary/error colors, buttons, inputs, cards, dialogs, navigation, and snackbars.
- Aligned existing iOS-style Settings tokens with the shared palette.
- Refined profile cards with clear selected/unselected states, opaque surfaces, reduced ornament, shared spacing and delay label hierarchy; removed backdrop blur.
- Simplified the Home connection affordance by removing the heavy gradient and glow, keeping an accessible tap target and clear connected/disconnected color state.
- Standardized reusable Panel and ConnectionOrb surface/motion styling.
- Added regression tests for palette alignment and core design-token constraints.

## Compatibility and boundaries
- No VPN engine, configuration parsing, DNS, routing, profile persistence, signing, package ID, or release-version behavior intentionally changed.
- Existing labels, server management actions, connection controller, settings callbacks, and profile storage remain in place.
- CI verifies code, analysis, widget/unit tests, and Android manifest/configuration steps. Visual quality, font sizing, touch feel, status/navigation bar contrast and actual VPN behavior still require device acceptance on the Samsung Galaxy A55 / Android 17.

## Acceptance checklist
- [ ] Home: connect/disconnect, status, selected profile, delay and traffic labels remain readable.
- [ ] Profiles: selected state obvious; menu actions, delay testing, import and refresh remain usable.
- [ ] Settings: all existing pages open, save and return correctly; controls remain grouped.
- [ ] Dialogs and text inputs have consistent padding, contrast and corner treatment.
- [ ] No clipping/overflow at small widths or large system font scale.
- [ ] Verify light appearance and Android status/navigation bars on device.
