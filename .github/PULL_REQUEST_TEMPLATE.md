## Summary

<!-- Describe the user-visible or engineering outcome and why it is needed. -->

## Scope and source evidence

- **Pinned libXray / Xray-core:** 
- **Exact upstream source/schema path(s):** 
- **Nexo pipeline layers affected:** import / domain / converter / resolver / config assembly / libXray / Android VPN
- **Compatibility matrix rows updated:** 
- **Status after this PR:** Not audited / Import-supported / Runtime-supported / Device-verified / Unsupported (choose only what evidence supports)

## Changes

- 

## Validation

- [ ] `:app:assembleDebug`
- [ ] `:app:testDebugUnitTest`
- [ ] `:app:connectedDebugAndroidTest` (run on a device/emulator when changing converters, config assembly or libXray runtime behavior)
- [ ] `python3 scripts/verify_native_only_repository.py`
- [ ] `python3 scripts/test_verify_native_android_runtime.py`
- [ ] `python3 scripts/verify_native_android_runtime.py --apk native-android/app/build/outputs/apk/debug/app-universal-debug.apk`
- [ ] `python3 scripts/test_verify_android_manifests.py`
- [ ] `python3 scripts/verify_android_deep_links.py`
- [ ] `python3 scripts/verify_android_package_visibility.py`
- [ ] Pinned libXray config-test evidence recorded (or explicitly pending/not applicable)
- [ ] Positive and negative tests cover the changed behavior

**Commands actually run, exact commit SHA, and results:**

<!-- Do not tick a check that was not run. The repository workflow is manually dispatched; do not imply automatic PR CI. -->

## Runtime and device evidence

- **Runtime config-test:** not run / passed (include exact engine pin and fixture ID)
- **Physical device:** not tested / tested (device, Android version, ABI, network, fixture, date, result)
- **Traffic/DNS/IPv4/IPv6/no-leak checks:** not run / details

## Safety and compatibility

- [ ] No credentials, subscription URLs, private keys, keystores or signing secrets included
- [ ] Application ID `com.nexo.nexo_vpn`, permanent signing identity and update compatibility preserved
- [ ] Existing encrypted profiles, preferences and database migrations remain compatible
- [ ] Android VPN socket protection, TUN ownership and session lifecycle invariants preserved
- [ ] Unsupported options are rejected explicitly; no silent downgrade or field loss
- [ ] Existing UI behavior and animations remain unchanged unless explicitly part of this PR
- [ ] Dependency, license, provenance and rollback impact documented
- [ ] No release, tag, signing or publication is triggered by this PR
