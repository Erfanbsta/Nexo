# Nexo Release Candidate Checklist

This checklist is the final hand-off gate for the next installable Native Android build. It does not authorize publishing a public release.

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

## Publish gate

Only after all applicable checks pass and the user explicitly approves:

- [ ] Add the exact version section to `CHANGELOG.md`.
- [ ] Choose Stable or Beta deliberately; Beta remains optional.
- [ ] Run the manual workflow with `publish_release=false` first for validation.
- [ ] Publish only after the signed APK, checksum, package ID, signing identity and versionCode have been reviewed.
