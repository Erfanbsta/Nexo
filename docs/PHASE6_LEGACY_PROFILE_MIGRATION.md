# Phase 6 — Safe legacy profile migration

## Implemented migration core in PR #177

- Flutter read-only exporter uses production `ProfileRepository.load()` and exact `ServerModel.toJson()`; emits versioned DTO, selected ID, display/group metadata, and complete profile payload records.
- Export checks unreadable-profile recovery state, profile count, per-record and total size, and selected-ID consistency; it never writes/deletes or changes selection.
- Native preflight validates schema, bounds, required fields, duplicates, ID collisions, and selected-profile integrity.
- Native backup store encrypts snapshots with Android Keystore cipher in app-private files, verifies SHA-256 after decrypting, and supports integrity-checked restore.
- Import requires explicit caller consent and a backup verifier proving encrypted backup integrity/restorability.
- Native payloads are encrypted before Room persistence.
- Room transaction inserts all profiles and durable migration-completion marker together; failure/crash before commit leaves no partial batch.
- Migration ID + snapshot SHA-256 make exact repeat imports idempotent and reject reuse with changed content.
- Existing Flutter profile data and active VPN engine are never modified or started/stopped by migration code.

## Integration boundary / limitations

This PR provides export and guarded native import APIs, but does not expose a production migration screen, automatically transfer files between app processes, change the current Flutter APK's source of truth, migrate engine-specific settings, or activate native profiles in the VPN engine. Native foundation remains a separate app module. User-facing consent/backup UI, transfer handoff, settings migration, and native engine cutover require later integration/acceptance work. Migration is not run automatically and no legacy data is deleted.

## Acceptance

- Flutter tests assert exact ServerModel JSON preservation and selected profile mapping.
- Native unit tests cover preflight, consent/backup gate, encrypted batch mapping, transaction repository contract, and idempotent completed-migration behavior.
- Integrated post-merge main CI is the validation gate.
- Device testing is not included; this slice cannot certify native VPN traffic or release readiness.

No public release is created.
