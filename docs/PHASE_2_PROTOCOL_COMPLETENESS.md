# Phase 2 — Protocol completeness implementation record

**Reviewed baseline:** Nexo 823dbc423ffd70fa1ae070077f624cc76fd27ae5 (PR #428 merge)  
**Engine:** official libXray v26.12.31, Xray-core b1ed35bdafa1625a8764fe8df95009fc66df0841  
**Review date:** 2027-01-01  
**Validation:** source/diff review only. No Gradle build, JVM tests, CI, packaged-runtime config-test, emulator or physical-device traffic test was run.

## Implemented

- Added NativeMasqueConfigConverter for the v2rayNG masque:// URI form, including TLS-only security, exactly one supported ALPN (h2 or h3), SNI/peer, fingerprint, path/host, bounded custom headers, certificate pin/name fields, DNS list and optional WARP key/address material. ECH is rejected to match the upstream MASQUE client mapping.
- Added masque:// to Android share/deep-link extraction and the manifest VIEW scheme list. URI import is routed through the same converter from stored-profile resolution.
- Added standalone Custom Outbound JSON import. A single outbound object is validated, assigned Nexo's proxy tag only in the runtime wrapper, and combined with the existing direct fallback/routing rule. The encrypted stored payload and exported payload remain the original standalone JSON, so import/export does not rewrite user JSON.
- Custom outbound import is intentionally limited to the pinned Xray outbound protocol allowlist and known top-level outbound fields. Unknown top-level fields, malformed settings, XDRIVE, and compatibility-policy failures are rejected rather than silently dropped.
- Audited WireGuard conversion and closed the identified remoteDNS loss: dns from share links and DNS from wg-quick [Interface] are now mapped to Xray WireGuard settings.remoteDNS with bounds. Conflicting aliases, blank values, unknown share-link query keys and unsupported wg-quick options (including OS routing/firewall hooks) are rejected rather than silently discarded.
- Reviewed the existing Hysteria2 converter and regression suite: v2/hy2, TLS verification, Salamander, UDPHop port ranges/interval, QUIC force-brutal bandwidth semantics, aliases and invalid values already have explicit positive/negative fixtures. No global Hysteria2 interval preference is added because that is an app-wide behavior/editor feature outside safe URI conversion.
- Added converter, parser, resolver and Android share-intent fixtures for MASQUE and standalone custom outbound; extended WireGuard fixtures to assert DNS preservation. Added optional Android instrumentation golden cases that invoke the packaged libXray testXray API for MASQUE h2, h3, WARP with synthetic X25519 keys, custom VLESS outbound and WireGuard remoteDNS. They are authored but intentionally not executed.

## Compatibility and security boundaries

- Xray's pinned MasqueConfig schema is host, path, user, pass, headers, warp, and xmux. The share-link importer maps only fields represented by the v2rayNG URI format and deliberately rejects unknown query options. It does not infer unsupported xmux controls.
- WARP requires a private key in URI userinfo and publickey; address defaults match v2rayNG when omitted, and partial key material is rejected. MASQUE remoteDNS defaults are aligned with the upstream client. The pinned Xray path-template variables are preserved only when they are in the official allowlist.
- MASQUE always uses TLS and never emits allowInsecure. TLS fingerprint is mapped only for h2; ECH is not mapped, matching the upstream MASQUE client. Reserved HTTP headers (Host, Capsule-Protocol) and malformed header names/values are rejected.
- XDRIVE remains unsupported and intentionally rejected by Nexo's compatibility policy. This PR does not add XDRIVE URI/JSON support or weaken that policy.
- WireGuard and MASQUE remoteDNS are restricted to numeric IP literals without hostname resolution. DNS mapping is source-level conversion only; Android UDP/TUN reachability and runtime behavior are not certified.
- Hysteria2 fixtures are source tests, not evidence that a packaged Android libXray runtime accepted them or that UDP traffic works.

## Evidence still required

1. Run the Native JVM suite and record the exact task and commit.
2. Run the packaged libXray testXray golden tests on a developer-provided Android device for MASQUE/WARP, custom outbound, WireGuard and Hysteria2 fixtures.
3. Verify live MASQUE h2 and h3 paths separately, including WARP and custom Authorization headers; verify WireGuard remote DNS and UDP traffic; verify Hysteria2 hopping and force-brutal traffic.
4. Keep every feature at Import-supported until its exact packaged-runtime config-test passes. Keep Device-verified unset until dated physical-device traffic evidence exists.
5. The reported 18-link corpus remains unavailable as repository fixtures; this work does not claim reproduction of that corpus or exhaustive protocol × transport × security coverage.

## Scope not claimed complete

This is completion of the source-level Phase 2 implementation slice, not the whole evidence gate. Exhaustive valid-combination cross-product generation, property/fuzz testing, the original 18-link corpus, packaged-runtime execution and physical-device acceptance remain open. The next implementation phase can proceed after the owner reviews/merges this PR, while these evidence gates remain explicit.
