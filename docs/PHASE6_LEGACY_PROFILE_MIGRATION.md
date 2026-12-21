# Phase 6 — Legacy profile migration

## Progress

- Slice 1 (#161): Native Keystore-backed profile vault and encrypted-at-rest tests.
- Slice 2 (#162): Versioned legacy export DTO and side-effect-free migration preflight. Validates schema version, count, IDs, names, payload bounds, duplicate IDs, native ID collisions and selected-profile consistency.
- Slice 3 (#164, merged): Explicit migration executor imports preflight-approved records through NativeProfileVault, preserves source order and selected-profile ID in its result, and attempts cleanup of records written by this invocation if a later write fails. Tests cover successful import and simulated mid-batch failure.

## Safety and scope

The executor does not read Flutter secure storage, delete or modify legacy records, request user consent, activate profiles, or interact with the VPN service. Caller must first obtain consent and verify an encrypted backup. Native payloads are passed through the vault encryption path.

Rollback currently is best-effort per-profile cleanup, not a Room database transaction; a process kill or cleanup failure can leave partial native records. This slice is not yet safe to run as an unattended production migration.

## Still required before migration is complete

1. Define and test a Flutter export adapter for exact ServerModel.toJson() records, including selected-profile ID.
2. Add explicit user-consent flow and disclose copied profile fields.
3. Create and verify an encrypted rollback backup before any native writes.
4. Upgrade repository/DAO to a single Room transaction for batch import and selected-profile mapping.
5. Add durable migration state, interrupted/repeated-run recovery, and verified backup restore.
6. Handle unreadable records, duplicates, existing native data, and cipher/Keystore failures without losing source data.
7. Prove migration does not alter the active Flutter profile list or VPN service; no second TUN/VPN owner is allowed.
8. Add integration tests and post-merge main CI validation before calling migration complete.

No public release is produced by this work.
