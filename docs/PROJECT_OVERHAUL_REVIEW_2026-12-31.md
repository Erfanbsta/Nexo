# Nexo project-wide reliability overhaul — 2026-12-31

> **Historical baseline:** this review predates the current main baseline and is retained as a dated decision record. Its open findings must be rechecked against current source before implementation; use the living Master Development Plan and Compatibility Matrix for current status.

**Reviewed baseline:** `main` at `4c9700dc0a08ef244d859b280b91bb4ac7fce2a6`  
**Review type:** static source, repository and documentation review  
**Validation performed:** source inspection only; no Gradle build, unit/instrumentation test, CI workflow, emulator, physical-device test, packet capture or release was run  
**Supersedes:** the older sampled maturity review where its baseline or next-action list is no longer current

## Executive summary

Nexo is a native Kotlin/Jetpack Compose Android client with a single Android `VpnService`, an Android-owned TUN and the pinned in-process libXray runtime. The source has explicit session coordination, resource ownership, authenticated packet-path readiness, encrypted profile persistence, bounded subscription fetching and transactional GeoData publication.

The review found one concrete data-consistency defect in subscription refresh reconciliation and fixed it in PR #401. A follow-up static call-site audit now also retires the unreachable child-process Xray/tun2socks implementation and its obsolete AAR without changing the active libXray engine. Room schema changes and app identity/signing changes remain outside this cleanup because they require separate generated evidence and migration review.

## Scope reviewed

The static review covered:
- Android application identity, SDK configuration, manifest permissions/components and release/validation workflow definitions;
- VPN session coordinator, service resource ownership, TUN setup, runtime adapter/config assembly and readiness gates;
- profile vault, Room repository/DAO, subscription parser/importer/fetcher/source metadata and refresh reconciliation;
- GeoData updater, protobuf/category validation, runtime gate and crash-recovery transaction journal;
- ping batching/session state, app preferences, haptics and the Home/settings integration;
- the current Xray compatibility matrix, development plan, dependency notes and prior audit records.

This is a broad, evidence-based review of high-risk paths, not a claim that every line in every source file was formally verified.

## Finding resolved in this PR

### R1 — Subscription refresh could orphan stale profiles after process interruption
**Severity:** medium  
**Status:** fixed in this PR; regression decision tests added but not executed.

The source-link index lives in DataStore while profile rows live in Room. The previous reconciliation sequence wrote the new DataStore link set first and then deleted stale Room rows. If Android terminated the process between those operations, the stale profile IDs were no longer in the source index, so a later refresh could not discover and remove those leftover rows.

The new sequence is failure-retryable:
1. Serialize source-link reconciliation and source deletion with a repository mutex.
2. Read and validate the current source index.
3. Delete only stale rows still owned by that source, leaving the selected profile and all profiles on partial/failed parses intact.
4. Publish the new DataStore link set only after Room cleanup succeeds.

If deletion is interrupted, the old link index remains and a later refresh can retry. If the process stops after the Room deletes but before the DataStore edit, the remaining stale IDs are harmless and the next refresh reconciles them. The selected-profile retention behavior remains unchanged.

## Remaining findings and explicit gates

### R2 — Full dependency graph integrity evidence is incomplete
**Status:** open; do not weaken verification.

The repository pins important build tools and the libXray archive, but the existing dependency audit records broad trusted-artifact exceptions for parts of the non-Xray dependency graph. A complete resolved debug/release dependency checksum review, SBOM and vulnerability/license review still need a controlled Gradle resolution. This PR does not resolve dependencies or invent verification metadata.

**Next:** when validation is explicitly authorized, resolve the exact debug and release graphs, inspect all artifacts/origins, generate complete Gradle verification metadata and an SBOM, then remove broad trust exceptions only when the graph is fully covered.

### R3 — Room schema/migration evidence remains incomplete
**Status:** open; no schema change made.

The existing migration path and instrumentation source are present, but exported Room schema snapshots are not yet committed as generated evidence. Do not hand-author schema files or change database schema as part of a static cleanup.

**Next:** generate snapshots through the actual Room/KSP build when a build is authorized, review the complete migration chain, and commit only generated schema output.

### R4 — Legacy child-process Xray/tun2socks path and AAR
**Status:** retired in the follow-up runtime-cleanup PR; source-only evidence, not build-verified.

A fresh reference scan found the old service entry point had no production caller outside its own deprecated implementation. The active adapter invokes `startRuntimeSession()` and `startLibXrayRuntimeTransport()`; it does not construct the old process launchers. The follow-up removes the unreferenced process startup, CLI validator, process resource wrappers, tun2socks FD handoff, broker/client protocol and the old Maven AAR. It preserves the active Android-owned TUN resource, `NativeLibXrayDnsProxy`, physical-network DNS resolver, in-process socket-protection resource and `libgojni.so` binding.

The config assembler now creates the Android TUN inbound directly; the obsolete temporary SOCKS ingress, credentials, port allocation and tun2socks YAML are gone. The Gradle runtime verifier and APK verifier are updated to require the official libXray JNI library and pinned GeoData assets, and to reject legacy child-process binaries. No build, test, APK inspection or dependency resolution was run for this change.

### R5 — Xray compatibility claims remain evidence-tiered
**Status:** open roadmap work; matrix policy preserved.

The pinned engine remains libXray `v26.12.31` with embedded Xray-core `b1ed35bdafa1625a8764fe8df95009fc66df0841`. Parser/import support must not be represented as runtime-supported or device-verified. Mux/XUDP, full FinalMask variants, sockopt/dialer controls, DNS/routing/balancers, XDRIVE and WireGuard/MASQUE combinations still require exact pinned-source/schema fixtures and runtime evidence. No new capability was promoted based on static inspection alone.

### R6 — GeoData licensing is not fully cleared
**Status:** release gate remains open.

MaxMind attribution and use restrictions are recorded. The separate licensing status of compiled/combined GeoIP and GeoSite data, upstream inputs, GPL-3.0 / CC-BY-SA-4.0 obligations and any source-offer requirements still need qualified review. Do not describe the data bundle as legally cleared until that review is complete.

### R7 — Device reliability and no-leak acceptance remain unproven on the current baseline
**Status:** open; expected while device testing is paused.

The latest known green validation evidence is run #694 on older commit `210d2c46b444f9059f190d8f9b8bc4f6d5902b96`. It is not evidence for current main `487e819...` or this PR. It also did not establish Android instrumentation, physical-device traffic, DNS/routing, network handover, sleep/wake, process-death recovery or no-leak behavior. The stable release workflow correctly retains an explicit physical-device acceptance gate.

### R8 — Build and release workflows remain intentionally manual
**Status:** retained.

The validation workflow is manually triggered or reusable by the release workflow; it assembles and verifies the APK and runs JVM tests. The release workflow invokes validation and publishes only from `main`, after channel/tag/changelog/signing checks. No emulator loop, Actions artifact upload or automatic release was added. The user requested no CI/build/test for this overhaul, and none was started.

## Protected invariants

All changes in this PR preserve:
- production `applicationId = com.nexo.nexo_vpn` and the existing debug suffix;
- signing identity and in-place update compatibility;
- Room schema, profile IDs, encrypted profile payloads, selected profile and saved preferences;
- one Android `VpnService`, one authoritative TUN and one managed libXray session;
- socket protection, authenticated packet-path readiness, fail-closed cleanup and bounded input handling;
- the pinned Xray/libXray runtime and current UI/animation behavior;
- manual-only validation/release behavior and no Actions build artifacts.

## PR changes

- Make subscription refresh reconciliation retryable across the Room/DataStore boundary.
- Serialize source-link reconciliation with source deletion to prevent competing operations from interleaving.
- Add focused JVM regression tests for selected-profile retention and partial-refresh safety.
- Refresh the Xray roadmap/matrix baseline, link this review from the README and record the fix in the changelog.

## Validation statement

No build, test, CI workflow, emulator, device, packet capture, dependency resolution, release or publish action was performed. The code and documentation were reviewed statically only. The added tests are unexecuted and must not be treated as passing evidence.
