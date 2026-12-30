# Nexo Runtime, Security and Reliability Review — 2026-12-31

**Reviewed baseline:** `main` at `bea9ce5dcc720ab32df22a0bec64af343609df82`  
**Review type:** static source and repository-reference review  
**Scope sampled:** Android VPN service/session lifecycle, resource ownership, runtime adapter/coordinator, build dependencies, Android manifest, validation/test layout, release workflow and existing cleanup/audit records  
**Validation:** no Gradle build, unit test, CI workflow, emulator, physical-device test, packet capture or release was run  
**Purpose:** establish evidence-based next actions after 6.1.1 beta work; this report is not a production readiness certificate or a claim of exhaustive line-by-line review.

## Executive assessment

The repository has a clear current product architecture: native Kotlin/Compose Android app, one Android `VpnService`, an Android-owned TUN and the official pinned in-process libXray runtime. Session startup gates Connected on authenticated packet-path verification; ownership and rollback are explicitly modeled; profile payloads are encrypted before Room persistence; diagnostic messages are intended to redact sensitive runtime output.

The principal maturity work is now **validation and safe retirement of transitional infrastructure**, not adding another engine or deleting legacy components by filename. Existing records show several legacy consumers still share responsibility with the active path, so piecemeal deletion is not justified.

## Findings

### R1 — Legacy runtime still exists beside the active direct-TUN path
**Status: confirmed; intentional transitional state, not a newly discovered runtime defect.**

The service and source tree still contain child-process Xray/tun2socks launchers, process/resource wrappers, protected-socket broker/SCM_RIGHTS code and legacy startup/cleanup fields. The current direct libXray path is the active connection path. Existing source and dependency documentation identify remaining executable-based config validation and geodata asset consumers from the legacy AAR.

**Risk:** deleting an individual launcher, AAR, asset or resource class could break config validation, geodata, tests or resource teardown even if the active connection path does not instantiate it.

**Next action:** create a precise consumer map for (a) active runtime, (b) config validation, (c) GeoIP/GeoSite loading, (d) legacy-only tests/contracts. Then replace one retained consumer at a time and remove the legacy tree only as a cohesive migration after parity and device acceptance.

### R2 — Dependency verification does not yet provide per-artifact hash assurance for the entire graph
**Status: confirmed in the current dependency inventory.**

Gradle verification metadata and the libXray archive checksum are present, but the repository documents a broad trusted-artifacts exception for non-Xray dependencies and an individually trusted Google Code Scanner artifact. Full resolved debug/release dependency checksum metadata, SBOM, license review and vulnerability scan are still open.

**Risk:** a pinned direct dependency list is not equivalent to integrity verification of all resolved transitive artifacts.

**Next action:** on a controlled Gradle environment, generate metadata for exact debug and release dependency graphs, review artifact origins and hashes, then remove broad trust exceptions only when the resulting metadata is complete and reproducible. Add a generated dependency/SBOM report as a separate reviewed deliverable.

### R3 — Room migration safety has test source, but schema snapshots/evidence are not complete
**Status: documented release gate.**

The migration instrumentation test exists, but current release checklist records that exported Room schema snapshots are not checked in and must be generated from the actual KSP/Room build—not hand-authored.

**Risk:** a future schema change can be difficult to review against the complete migration history without committed generated snapshots.

**Next action:** run the actual Room/KSP generation when the user authorizes validation; review schema output and migration chain before any schema change. Do not alter the schema in this audit PR.

### R4 — Session lifecycle and resource cleanup are deliberately fail-closed; execution evidence remains a separate gate
**Status: source implementation present; runtime/device proof pending.**

The coordinator serializes connect/disconnect/replacement, bounds startup/stop operations, requires authenticated packet-path readiness, performs non-cancellable rollback and retains a failed session state when cleanup cannot be confirmed. The resource group closes resources in reverse registration order and tracks close failures. Existing JVM tests cover cancellation, timeout, replacement, health checks and cleanup failure cases.

**Risk:** source-level ownership contracts and unit-test fixtures cannot prove Android service lifecycle, native JNI behavior, TUN packet delivery or device-specific teardown/handover.

**Next action:** run the existing JVM and packaged-runtime tests only when explicitly requested, then execute the physical-device acceptance plan covering connect/disconnect/revoke, traffic, DNS, IPv4/IPv6, split tunnel, handover, sleep/wake, process death, recovery, Always-on/Lockdown and no-leak containment.

### R5 — Compatibility claims need to remain evidence-tiered
**Status: current roadmap policy; preserve.**

The Xray matrix distinguishes import support, runtime config-test acceptance and device verification. New URI converters, raw JSON pass-through and added protocols do not automatically establish pinned-runtime or device compatibility.

**Next action:** keep the matrix synchronized with the exact pin/schema and add a capability status only when the corresponding evidence exists. Do not broaden feature claims based on parser acceptance.

### R6 — Validation workflow should stay deterministic and user-controlled
**Status: current policy and workflow scope.**

The documented manual validation workflow is intended to validate repository guards, APK assembly, packaged runtime/manifest checks and JVM tests. Emulator-connected instrumentation previously introduced an unavailable-device loop and is not required for the current baseline. Actions artifacts are not part of the preferred APK delivery path; release APKs/checksums belong in GitHub Release assets.

**Next action:** audit workflows for redundant jobs, implicit publishing, emulator provisioning and artifact uploads. Change only when a concrete problem is confirmed; retain manual trigger and explicit publish gate.

## Protected invariants

Every follow-up cleanup/refactor must preserve:

- application ID `com.nexo.nexo_vpn`, permanent signing identity and update compatibility;
- existing encrypted profiles, profile IDs, selected profile, preferences and subscription source data;
- Room schema and migration behavior unless a separate reviewed migration is necessary;
- one Android `VpnService`, one authoritative TUN and one managed Xray session;
- libXray pin, API envelope bounds, socket protection and authenticated packet-path Connected gate;
- fail-closed cleanup/recovery semantics and redacted diagnostics;
- current UI and animations unless a specific request requires a change.

## Next implementation sequence

1. **Legacy consumer map** — generate an exact source/Gradle/test reference map for legacy AAR, executable config-test, geodata and child-process components.
2. **Dependency integrity** — produce and review complete resolved dependency checksums/SBOM, then remove broad trust exceptions safely.
3. **Runtime lifecycle test audit** — map existing tests to contracts and identify missing regression cases; add tests for confirmed gaps only.
4. **Room schema/migration evidence** — generate actual schema snapshots and review migrations under authorized build validation.
5. **Legacy retirement** — replace validator and geodata consumers, prove parity, then remove old runtime and associated tests together.
6. **Physical-device acceptance** — no release or feature status should claim reliability/no-leak/device support without recorded device evidence.

## Review limitation

This review sampled architecture, coordinator/resource ownership, dependency assurance and release/validation records. It did not inspect every Kotlin source file, execute compiler-backed dead-code analysis, resolve all Gradle dependencies, run tests or observe device traffic. A later full source audit must expand the scope and record concrete file/line findings before changes are made.
