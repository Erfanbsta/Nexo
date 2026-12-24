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

This migration remains a user-initiated file handoff between the existing Flutter app and the Native app; it does not change the current Flutter APK's source of truth or activate native profiles in the VPN engine. Schema v2 now includes supported app settings, explicit consent/backup UI, idempotent retry and verified backup recovery export. Engine-specific settings are preserved encrypted but require reviewed Xray mapping. Migration is never automatic and no legacy data is deleted.

## Acceptance

- Flutter tests assert exact ServerModel JSON preservation and selected profile mapping.
- Native unit tests cover preflight, consent/backup gate, encrypted batch mapping, transaction repository contract, and idempotent completed-migration behavior.
- Integrated post-merge main CI is the validation gate.
- Device testing is not included; this slice cannot certify native VPN traffic or release readiness.

No public release is created.


## Follow-up hardening — 2026-12-24 (working branch; CI pending)

- The Native snapshot codec now accepts the original file bytes and performs strict UTF-8 decoding. Malformed and empty byte sequences are rejected before JSON parsing.
- The migration file picker hashes the original bytes, bounds reads, clears its reusable read buffer and clears the owned snapshot byte array after validation.
- Migration coroutine cancellation is rethrown rather than presented as an ordinary validation/import failure.
- Idempotent retry now reapplies the selected-profile value recorded by the completed Room migration marker. A null selected ID is also applied, clearing any stale Native selection.
- Added JVM regression cases for malformed UTF-8 and empty snapshots.
- Schema v2 transfers profiles and per-profile subscription metadata plus global DNS/routing/split-tunnel/custom DNS settings, global subscription User-Agent, theme, haptics, reduce-motion, text scale and legacy engine options. Native applies portable preferences and stores engine options encrypted for later mapping; DNS/routing are not yet active in a Native VPN. Flutter has no separate subscription-source registry; Native's source manager is a new feature. Committed-import settings/selection are automatically completed from an encrypted DataStore journal after process restart. If the process dies before the Room batch commits, the user reselects the same JSON to retry; a real installed-app export fixture remains open.
- The Room batch and completion marker are atomic. The DataStore selected-profile/settings update is a separate write, protected by an encrypted pending journal. Startup checks the Room marker and automatically reapplies those values if the commit succeeded; if the process died before commit, the user reselects the same source JSON to retry.
- These changes are implementation-only until the Native Foundation workflow passes on the working branch. Flutter data and the active Flutter VPN remain untouched.


## Critical functional migration correction — 2026-12-24 (working branch; CI pending)

- Review of the actual Flutter `ServerModel.toJson()` and Native `NativeProfileConfigResolver` found a functional incompatibility: the migration importer had encrypted the complete ServerModel JSON, while the Native resolver expected a share link or raw Xray JSON. Profiles could therefore appear imported but fail when preparing an Xray config.
- Added a strict legacy payload-envelope codec. Preflight now checks the exported identity/name/group fields against the outer record and validates each actual connection URI using the Native supported-protocol parser before consent/backup/import.
- The complete legacy ServerModel envelope remains encrypted, preserving provider/custom names, original URI/raw input, subscription URL/User-Agent, favorite/security flags, creation metadata and grouping. Only the extracted URI is passed to the Native Xray converter.
- Native config resolution now unwraps migrated profiles and verifies their identity metadata. Native export returns the original connection URI; profile editing updates URI/protocol while retaining all other encrypted legacy metadata; duplicate detection compares the actual URI across migrated and native profiles.
- Added regression tests for migrated-profile config resolution, export, edit metadata preservation, duplicate detection, unsupported protocols and mismatched envelope identity.
- This closes the discovered data-shape mismatch in source code; integrated CI and an actual end-to-end Flutter export fixture/device acceptance are still required before calling migration complete.


## Flutter export entry point — 2026-12-24 (working branch; CI pending)

- The repository had a read-only `LegacyProfileMigrationExporter` service and tests, but no user-facing action invoked it. That meant users could not produce the JSON file required by the Native migration screen from the Flutter app itself.
- Added a Settings → Data & migration → Export migration snapshot action. It requires an explicit warning confirmation because the JSON contains connection credentials and subscription URLs, then uses the existing `file_picker 13.6.3` Android save-file flow to create `nexo-migration.json`.
- Export is refused when profile storage failed to load; the exporter also refuses while a profile recovery backup is pending. The Flutter profile source and selection remain read-only and unchanged.
- The export action clears its owned byte buffer after save/cancel/failure. The JSON file itself is intentionally plaintext for transfer and must be kept private/deleted after migration.
- Added a widget test proving the sensitive-data confirmation is required before the exporter callback runs.


## Additional secret-buffer and duplicate handling review — 2026-12-24

- The migration executor clears temporary UTF-8 profile bytes immediately after Keystore encryption.
- Native subscription source URL add/update and stored-URL decode clear temporary URL byte arrays; vault and failed backup-restore size/integrity checks clear decrypted buffers before throwing.
- Subscription batch import now unwraps the URI from an existing migrated Flutter profile envelope during duplicate detection, and clears all decrypted/encrypted temporary arrays it owns.
- Added a regression test that rejects a subscription link already present inside a migrated profile envelope.


## Schema v2 settings migration — 2026-12-24

- Flutter now emits schema version 2 with the existing profile payloads and selected profile plus app-level DNS mode, routing rules, split-tunnel package exclusions, custom DoH endpoint/bootstrap, global subscription User-Agent, `VlessOptions.toMap()` engine options, theme, haptics, reduce-motion and text-scale preferences.
- Export reads settings and engine options through their existing repositories and refuses to produce a partial snapshot if any settings read fails. It remains read-only and preserves the Flutter source.
- Native decoding remains backward compatible with schema v1 and strictly validates schema v2 settings before backup or import. Package names, DNS enum, text scale, User-Agent controls and payload bounds are checked.
- Native DataStore applies the portable preferences in one edit transaction and exposes the imported DNS/routing/split-tunnel/UA state in Settings. The legacy engine-options JSON is preserved verbatim for a reviewed mapping; it is deliberately not blindly applied to Xray.
- The migration UI now lists retained encrypted backups and offers a consented, integrity-verified recovery export to a user-selected JSON file. Recovery never deletes the encrypted backup or mutates Native profiles. File IO, hashing, validation and backup encryption run off the Compose main thread.
- Stable snapshot-hash migration IDs and the Room completion marker allow reselecting the same snapshot after process death; the idempotent retry path reapplies selection and settings without duplicating profile rows.
- The original Flutter data and active VPN owner remain untouched. Native DNS/routing/engine activation and real traffic acceptance remain separate later-phase gates.


## Cross-language schema contract fixture

- Added `native-android/app/src/test/resources/legacy_migration_schema_v2.json` as a shared golden fixture based on the current Flutter `ServerModel.toJson()` shape and schema v2 settings.
- Flutter exporter tests rebuild the same snapshot and compare its data structure to the fixture. Native JVM tests decode it and run the complete migration preflight, including URI and settings validation.
- This is a shared contract fixture, not a claim that an APK-generated export has been captured from a physical device. A real installed-app file handoff and restart acceptance remain outstanding.


## Phase 6 checkpoint

**Implementation status: 100% complete; automated validation passed.**

Completed and merged:
- Flutter Settings export with explicit consent and schema v2 settings snapshot.
- Native v1/v2 compatibility, strict preflight, encrypted profile/settings storage and metadata-preserving operations.
- Backup-before-write, Room atomic import/marker, encrypted pending journal, automatic post-commit startup recovery, and same-file retry for pre-commit interruption.
- Verified backup recovery export, cross-language golden fixture, and regression coverage.

Automated validation:
- Native Android Foundation run #240 passed the Native unit suite and packaged Xray/tun2socks verification.
- Nexo Android Build run #568 passed Flutter analysis, all Flutter tests and APK builds. Its only failure was artifact upload due to GitHub Actions storage quota. PR #210 is merged and validation-only manual runs now skip artifact upload.

Deferred acceptance gates (not unfinished migration implementation):
- A real installed-app export/import handoff and restart check has not been captured. Device testing remains deferred during implementation, as requested.
- DNS/routing activation and legacy engine-options mapping belong to Native runtime integration; migration intentionally preserves these values without activating them.

No release was published. Flutter source data and its active VPN owner remain untouched.
