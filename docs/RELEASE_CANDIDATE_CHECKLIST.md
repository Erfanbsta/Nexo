# Nexo Release Candidate Checklist

**Prepared candidate:** `v6.3.0-beta.6`  
This checklist is the hand-off gate for the next installable Native Android build. It does not authorize publishing a public release.

## Repository-side checks

- [ ] Latest `main` is the exact source revision used for validation.
- [ ] `scripts/verify_native_only_repository.py` passes.
- [ ] `:app:assembleDebug` passes.
- [ ] APK runtime verifier passes for every required ABI and packaged geodata.
- [ ] Merged-manifest deep-link and package-visibility verifiers pass.
- [ ] `:app:testDebugUnitTest` passes with no ignored unexplained failures.
- [ ] Run `:app:connectedDebugAndroidTest` on an Android device/emulator; specifically confirm the Room 1→2 migration test passes.
- [ ] Generate Room schema JSON from the actual KSP/Room build and review/commit the generated schema snapshot. Do not hand-author schema JSON.
- [ ] Review the exact resolved release dependency graph, checksums, licenses, vulnerabilities and Xray runtime provenance.
- [ ] Confirm release signing secrets exist and the permanent upload key matches the installed production app's signing identity.
- [ ] Read the installed production app's actual `versionCode`; confirm the generated release versionCode is greater.

## Beta functional smoke checks

Run these focused checks on the exact `v6.3.0-beta.6` APK before broader device acceptance. Record the profile type and sanitized outcome; never include credentials, full subscription URLs or raw profile JSON in reports.

- [ ] Import one profile manually and confirm the success summary appears before leaving the import screen.
- [ ] Import a list containing only already-imported profiles and confirm it reports the already-present count instead of a generic import failure.
- [ ] Import a mixed subscription containing MASQUE and confirm added/already-present/skipped counts are understandable.
- [ ] Import a Base64-wrapped Xray JSON document with a UTF-8 BOM and confirm it is recognized.
- [ ] Refresh one subscription and use Update all; confirm partial failures and skipped entries are reported and existing profiles are preserved when entries are skipped.
- [ ] Open a profile editor and confirm QUIC, Advanced and Multiplex/XUDP sections expand/collapse correctly; active Fragment/Multiplex state remains visible while collapsed.
- [ ] Run a batch ping and confirm Select failed selects only unreachable profiles on the active tab; review the selection before deleting anything (there is no automatic deletion).
- [ ] Toggle Fragment and verify unrelated TCP/UDP/QUIC FinalMask entries remain intact; inspect saved/exported profile data after editing.
- [ ] Exercise VLESS/VMess Multiplex/XUDP and Hysteria2 QUIC options only with known compatible test servers; treat them as experimental until packaged-runtime and device evidence is recorded.
- [ ] Confirm Settings groups are easy to navigate: Network (Routing, DNS, Per-app VPN), Profiles (sort and subscriptions), Appearance, Notifications, GeoData, Diagnostics and About.
- [ ] Verify existing Nexo visual identity remains intact: colors, cards, typography, icons, blur and animations.
- [ ] Verify global search finds settings and profiles, opens Settings, and deep-links to Routing, DNS, Per-app VPN and Subscriptions.
- [ ] Verify the Home screen has no Home/Settings bottom tab bar; Settings is above Search on the left side of the Home header; Add is above Ping on the right, with the Nexo title centered.
- [ ] Try malformed DNS/routing JSON and confirm it is rejected safely without changing the saved profile or active session.
- [ ] Check GeoData update behavior with VPN disconnected; verify failed updates retain the previously installed data.
- [ ] Create a MasterDNS profile with encryption method None and no key; confirm it saves and reconnects.
- [ ] Edit an existing MasterDNS profile's domain, key, encryption method and resolver list; confirm the encrypted profile updates without changing its ID/group.
- [ ] Import a MasterDNS link from clipboard, QR/share intent and a text subscription.
- [ ] Use numeric resolvers, IP:port, IPv4/IPv6 CIDR and CIDR:port entries with comment lines; confirm invalid hostnames/ports are rejected.
- [ ] Create, edit and import a MasterDNS profile with 1,000–1,024 resolver entries; confirm the list round-trips intact and a 1,025-entry list is rejected.
- [ ] Run Home ping on MasterDNS profiles and confirm the result is labeled Resolver RTT, uses at most eight evenly sampled resolvers, and reports unreachable when no sampled resolver responds.
- [ ] On ARM64, confirm the MasterDNS startup waits for session initialization and only reports Connected after authenticated traffic succeeds.
- [ ] While connected, interrupt resolver/server reachability and confirm the periodic authenticated health check detects the broken packet path without treating a live client process as healthy.
- [ ] Confirm MasterDNS stop/reconnect/revoke closes the child process and protected-socket listener, removes the temporary key-bearing TOML, and retains only the profile-specific resolver cache in no-backup storage.
- [ ] Confirm the app explains that MasterDNS carries TCP traffic (plus DNS only), that Resolver RTT is not end-to-end tunnel latency, and that MasterDNS is unavailable on x86/x86_64.

**Evidence boundary:** Import-supported does not mean Runtime-supported or Device-verified. Multiplex/XUDP, advanced FinalMask, Sockopt, DNS/routing combinations and several protocol/transport/security pairings still require the exact pinned libXray and/or physical-device evidence recorded in `XRAY_COMPATIBILITY_MATRIX.md`.

## Device acceptance

- [ ] Install/update over the currently installed production app without uninstalling or clearing data.
- [ ] Confirm existing profiles, selected profile, preferences and encrypted subscription sources survive.
- [ ] Confirm VPN consent, connect, disconnect, notification actions and revoke behavior.
- [ ] Confirm real routed traffic and authenticated readiness; do not treat process startup as Connected.
- [ ] Confirm DNS, IPv4, IPv6, split tunneling, custom routing and excluded applications.
- [ ] Exercise Wi-Fi ↔ mobile handover, loss/restoration of connectivity, automatic recovery and long-running sessions.
- [ ] Confirm process death/restart and cleanup do not leave a stale VPN or leak traffic outside the tunnel.
- [ ] Exercise profile import/export, subscription fetch/review/import and migration backup/restore.
- [ ] Record device model, Android version, test outcome and any failure logs.

## Beta publish gate

Only after the exact merged revision has been built, the focused beta smoke checks have been reviewed, and the user explicitly approves beta publication:

- [ ] Add the exact version section to `CHANGELOG.md`.
- [ ] Choose `release_channel=beta` and tag exactly `v6.3.0-beta.6` for this candidate.
- [ ] Run the manual workflow with `publish_release=false` first for validation.
- [ ] Publish only after the signed APK, checksum, package ID, signing identity and versionCode have been reviewed.

Stable publication has additional gates: physical-device DNS/IPv4/IPv6/routing/handover/no-leak acceptance, complete dependency/SBOM and vulnerability review, and GeoData licensing review.
