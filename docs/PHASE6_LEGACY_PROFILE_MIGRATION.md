# Phase 6 — Legacy profile migration preflight

## Progress

- Slice 1 (#161): Native Keystore-backed profile vault and encrypted-at-rest tests.
- Slice 2 (this PR): Versioned legacy export DTO and side-effect-free migration preflight. Validates schema version, record count, IDs, names, payload bounds, duplicate IDs, native ID collisions and selected-profile consistency before any writes.

## Still required before profile migration is complete

1. Define a Flutter export adapter for the exact ServerModel.toJson() record schema without changing current production storage.
2. Add explicit user-consent flow and explain what profile fields are copied.
3. Create and verify an encrypted rollback backup before touching native storage.
4. Import payloads through NativeProfileVault; keep configuration/share-link payloads encrypted at rest.
5. Use a Room transaction for batch profile writes and preserve selected profile mapping.
6. Handle interrupted migration, backup restore, repeated migration, unreadable records, duplicates and key/cipher failures.
7. Prove migration does not alter the active Flutter profile list or VPN service; no second TUN/VPN owner is allowed.
8. Add end-to-end migration tests and post-merge main CI validation before calling the migration slice complete.

This PR intentionally does not read Flutter secure storage directly, copy data automatically, delete legacy data, request consent, or write imported profiles. It is a pure validation boundary to make the later migration safe and testable.
