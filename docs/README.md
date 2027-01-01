# Nexo Documentation

This directory contains maintained technical references, compatibility evidence, operational guidance and dated review records.

## Start here

| Document | Purpose | Status |
| --- | --- | --- |
| [Project README](../README.md) | Product overview, supported Android baseline, installation and source build | User-facing |
| [Master Development Plan](MASTER_DEVELOPMENT_PLAN.md) | Architecture goals, Xray capability audit and staged maturity roadmap | Living roadmap |
| [Full Client Audit](NEXO_FULL_CLIENT_AUDIT.md) | Nexo source/screen audit, v2rayNG stable/pre-release comparison and prioritized gaps | Updated 2027-01-01 |\n| [Phase 2 Protocol Completeness](PHASE_2_PROTOCOL_COMPLETENESS.md) | MASQUE/WARP, custom outbound JSON, WireGuard DNS and remaining evidence gates | Source implementation record |
| [Xray Compatibility Matrix](XRAY_COMPATIBILITY_MATRIX.md) | Import, conversion, runtime and device evidence kept distinct | Living capability ledger · libXray 26.12.31 |
| [Development Workflow](DEVELOPMENT_WORKFLOW.md) | Branching, review, validation and release safeguards | Maintainer workflow |
| [Release Guide](RELEASING.md) | Beta/stable publishing, signing and acceptance requirements | Operational guide |
| [Release Candidate Checklist](RELEASE_CANDIDATE_CHECKLIST.md) | Pre-release handoff and risk review | Operational checklist |
| [Dependency Inventory](DEPENDENCIES.md) | Direct dependencies, versions, compatibility notes and update policy | Maintenance reference |
| [Security Policy](../SECURITY.md) | Responsible vulnerability reporting | Security process |
| [Contributing Guide](../CONTRIBUTING.md) | Contribution expectations and local validation | Contributor reference |

## Architecture and implementation references

- [Architecture audit](ARCHITECTURE_AUDIT_PHASE_0_2026-12-27.md)
- [Legacy runtime consumer map](LEGACY_XRAY_RUNTIME_CONSUMER_MAP_2026-12-31.md) — exact static reference inventory and staged safe-retirement plan
- [Native Xray runtime provenance audit](NATIVE_XRAY_RUNTIME_PROVENANCE_AUDIT.md)
- [Native libXray runtime provenance](NATIVE_LIBXRAY_RUNTIME_PROVENANCE.md)
- [Runtime integration blockers](NATIVE_XRAY_RUNTIME_INTEGRATION_BLOCKERS.md)
- [Protected socket broker protocol](NATIVE_PROTECTED_SOCKET_BROKER_PROTOCOL.md)
- [Custom routing policy](NATIVE_CUSTOM_ROUTING_POLICY.md)
- [Android deep-link import](ANDROID_DEEP_LINK_IMPORT.md)
- [Third-party notices](THIRD_PARTY_NOTICES.md)

## Historical review records

Dated audits and cleanup/UI reviews are retained to preserve decisions, findings and migration history. They are snapshots, not automatically current descriptions of the codebase. When a historical document conflicts with a living reference, use the current README, Master Development Plan, Compatibility Matrix, Dependency Inventory and Release Guide. Historical findings should be re-verified before being treated as open issues.

## Documentation standards

- State the reviewed commit, date, scope and validation limits for technical audits.
- Distinguish static source review, automated tests, packaged-runtime config tests and physical-device acceptance.
- Do not describe unrun tests or unverified capabilities as passing or supported.
- Keep end-user release notes concise; put build, signing and maintainer instructions in technical documentation.
- Update the relevant living document when behavior or architecture changes, rather than creating another competing roadmap.
