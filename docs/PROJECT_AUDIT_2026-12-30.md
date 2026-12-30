# Nexo Project Audit — 2026-12-30

**Baseline:** `main` at `3183bb1c75fbee1770b1bd833f6070a6601dce10` (after PR #365).  
**Scope:** Static repository review focused on release readiness, subscription/import paths, Android entry points, Xray runtime ownership, persistence, security boundaries and existing validation coverage.  
**Important:** No build, test, CI, emulator, device session or release was run for this audit. Findings below are source-level findings; physical-device behavior remains unverified.

## Findings corrected for 6.1.1-beta.2

### 1. Hysteria2 share links were missing from Android intent filters
The profile parser and converter accept `hysteria2://` and `hy2://`, but the launcher Activity manifest only declared VLESS, VMess, Trojan, Shadowsocks and SOCKS schemes. Pasting/importing within Nexo could work while tapping a Hysteria2 share link in another app could fail to launch Nexo.

**Correction:** Add both Hysteria2 schemes to the launcher VIEW/BROWSABLE intent filter. Extend the merged-manifest verifier's expected scheme set and add a negative test for a missing `hy2` declaration. Generic `http://` and `https://` schemes are intentionally not registered to avoid hijacking ordinary web links.

### 2. Subscription redirect guard rejected same-host HTTPS port changes
The fetcher accepted custom HTTPS ports, but the redirect guard originally required the destination port to match the initial port. This rejected same-host transitions such as a panel endpoint on 2096 redirecting to 443.

**Correction already merged in PR #365:** Allow HTTPS redirects on the same hostname across ports; keep cross-host redirects blocked. Regression coverage verifies a 2096-to-443 redirect and that the original query token is not forwarded to the redirect destination.

## Release preparation

- App identity remains `com.nexo.nexo_vpn`; minimum Android version remains API 31.
- Permanent signing configuration and secret names are unchanged.
- Beta 2 fallback is `6.1.1-beta.2` / versionCode `64`.
- Release workflow default tag is `v6.1.1-beta.2`; generated version codes must exceed 64.
- Beta release remains an explicit manual workflow; this PR does not create a tag, start a workflow or publish an artifact.

## Architecture and security review

- Active VPN path remains Kotlin/Compose + Android `VpnService`/TUN + pinned in-process libXray. No second engine, Flutter, SSH or MasterDNS was added.
- The transitional legacy Xray/tun2socks AAR and executable-based config validator/geodata consumers remain. They are not removed because their remaining consumers and asset contract must be retired together.
- VPN session coordinator still treats authenticated packet-path readiness as the Connected gate; startup and TUN handoff alone are not enough.
- Profile payloads remain encrypted before Room persistence; subscription source URLs and tokens must not be logged.
- Subscription fetching remains HTTPS-only, bounded to 1 MiB, UTF-8 strict, limited to three redirects, and rejects cross-host redirects.
- Release workflow validates tag format, changelog entry, tag/release state, required signing secrets, signed APKs, ABI contents and SHA-256 checksums before publishing.

## Remaining known gates (not silently claimed as fixed)

1. **Room schema snapshots:** Room schema export is configured, but reviewed schema snapshots are not present in the repository. Generate them from the actual Room/KSP build and review migration history before a schema-changing release.
2. **Dependency assurance:** dependency verification metadata and pinned libXray archive hash exist, but a complete resolved release dependency SBOM, vulnerability scan and license review remain separate work.
3. **Legacy runtime retirement:** remove the transitional AAR/executable/assets only after replacing its config-test and GeoIP/GeoSite consumers and proving the direct libXray path on supported ABIs and devices.
4. **Xray evidence:** Import support, pinned-engine config-test acceptance and live-device connectivity remain separate states. Newly added transports/features must not be labelled device-verified without real-device traffic evidence.
5. **Physical-device acceptance:** VPN start/stop/revoke, IPv4/IPv6, DNS, split tunneling, excluded apps, network handover, sleep/wake, process death, long-running stability and leak prevention still require manual testing.
6. **Always-on/Lockdown:** confirm and document exact supported behavior on real Android versions; do not imply support from manifest or unit tests alone.

## Validation policy

The user runs all builds, tests, CI and releases manually. This audit and its PR did not trigger any of them.
