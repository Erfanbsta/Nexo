# Phase 6 — Native profile data and secure payload flow

## Goal

Turn the Phase 5 Room metadata and Keystore cipher primitives into a tested native profile persistence boundary. This is the first functional native data slice; it does not yet import or migrate profiles from the Flutter production store.

## Included

- A small cipher contract that permits JVM tests without Android Keystore.
- Native profile vault that encrypts payload bytes before handing a profile record to the repository.
- Profile listing remains metadata-only; payload decryption happens only on explicit load by profile ID.
- Save, load, remove and clear flow through the existing repository abstraction.
- Unit tests verify ciphertext is what the repository receives, successful round-trip, and missing-profile behavior.

## Security and migration boundaries

- No plaintext configuration/share-link payload is written to Room or emitted by the metadata Flow.
- Android Keystore AES-GCM remains the production cipher implementation.
- No secrets are written to logs, notifications, or Compose UI state.
- Existing Flutter profile storage and VPN runtime remain untouched and authoritative.
- This phase does not add a second VPN service, connect Xray to Native VPN, or claim profile import/migration parity.
- A future migration step must define source format/version, backup and rollback, duplicate handling, and user-consent behavior before copying Flutter profiles.

## Validation

The post-merge main CI is the phase completion gate: native Gradle unit tests and build, existing Flutter analyze/tests, Xray verification, and integrated Android APK build. Physical-device checks and live VPN/profile import remain future validation.
