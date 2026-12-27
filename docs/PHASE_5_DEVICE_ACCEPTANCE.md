# Phase 5 — VPN lifecycle device acceptance

This checklist is for validating the native Android VPN service after building and installing the exact commit under review. Source implementation is not proof of device behavior. Record the device model, Android version, build variant, commit SHA, network type and result for every case.

## Before testing

- [ ] Install the APK built from the PR head commit; record its full SHA.
- [ ] Confirm the app can be opened and the VPN consent prompt appears when required.
- [ ] Import/select a known-good Xray profile supported by the pinned libXray runtime.
- [ ] Confirm the device has working internet without Nexo before connecting.
- [ ] Start with system VPN always-on / lockdown disabled for the first pass, so failures can be diagnosed safely.
- [ ] Keep Android logcat available. Share only redacted logs; never share profile JSON, server address, UUID, password, private key or subscription URL/token.

## Required cases

| ID | Scenario | Procedure | Expected result |
|---|---|---|---|
| P5-01 | First connection | Connect once on a stable Wi-Fi network. | UI reaches Connected only after the authenticated packet-path check succeeds; traffic works through VPN. |
| P5-02 | Repeated connect/disconnect | Connect and disconnect at least 5 times. | Each cycle completes; no stuck Connecting/Disconnecting state, duplicate foreground notification or stale TUN. |
| P5-03 | Profile switch | Disconnect, select another known-good profile, connect. | New profile is used; no previous session resources remain. |
| P5-04 | App background/foreground | Connect, background app, wait 2 minutes, reopen. | VPN remains active and UI state reconciles with service state. |
| P5-05 | Screen sleep/wake | Connect, turn screen off for 2 minutes, wake device. | VPN remains active or recovers; no false Connected state. |
| P5-06 | Wi-Fi to mobile | Connect on Wi-Fi, disable Wi-Fi while mobile data is available. | Physical underlay changes safely; traffic recovers or a specific safe failure is shown. |
| P5-07 | Mobile to Wi-Fi | Connect on mobile, enable/join Wi-Fi. | Underlay changes safely; no recursive VPN underlay. |
| P5-08 | Airplane mode | Connect, enable airplane mode for 30 seconds, disable it and restore internet. | Connection fails/recoveries are reported honestly; recovery uses a fresh runtime session. |
| P5-09 | Offline/online | Connect, remove internet without disabling VPN, restore internet. | No false Connected state while packet path is unavailable; recovery is bounded. |
| P5-10 | VPN consent revoke | Connect, revoke Nexo VPN permission from Android settings/system prompt. | Service stops, state leaves Connected, TUN/resources are released. |
| P5-11 | DNS | With VPN connected, resolve several normal domains and open HTTPS sites. | DNS works consistently; no DNS timeout or unintended direct fallback. |
| P5-12 | IPv4/IPv6 | Test IPv4 and IPv6 destinations separately where the network supports them. | Supported families work; unsupported family does not create a stuck or false-ready session. |
| P5-13 | Stop from notification | Connect, tap Disconnect in the foreground notification. | Session stops and UI receives the external stop event. |
| P5-14 | App process death | Connect, force-stop the app (not uninstall), then inspect Android VPN status and reopen. | No orphan runtime/TUN; UI safely rebinds or reports service loss. |

## Evidence to record

For each case record: pass/fail, timestamp, Android version, network transition, visible safe error message, whether internet worked before/during/after, and a redacted logcat excerpt around the failure. Do not include secrets or raw configuration.

## Stop conditions

- Stop testing if the device loses all connectivity unexpectedly, the VPN remains active after a confirmed disconnect/revoke, or the app reports Connected while traffic is not routed through the tunnel.
- Do not enable Always-on VPN or lockdown until the normal lifecycle and recovery cases pass.
- A failed packet-path probe is a failure, not a successful connection. Do not bypass the readiness gate to make the UI say Connected.

## Exit criteria

Phase 5 can be marked complete only after the automated JVM/Android checks pass on the exact commit and the required device cases above pass with evidence. Any failure should be recorded as a reproducible issue and fixed before closing the phase.
