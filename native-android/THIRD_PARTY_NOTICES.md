# Third-party notices — Native Android

> **Scope clarification:** The historical Flutter-branded Xray/tun2socks AAR and its independently written process integration have been removed from the current app. The old upstream research record is retained in `../docs/NATIVE_XRAY_RUNTIME_PROVENANCE_AUDIT.md`; it is not a shipped dependency or a source of bundled assets. Current dependency usage is described in `../docs/DEPENDENCIES.md`. This document is not a complete current SBOM/license audit.

## Historical runtime research (not shipped)

The former process-based Xray/tun2socks integration used the upstream `XIIIFOX/flutter_vless` project as a protocol and packaging research reference. No AAR, executable, plugin code, MethodChannel or derived binary from that package is included in the current Native Android application. The historical source and artifact findings remain in `../docs/NATIVE_XRAY_RUNTIME_PROVENANCE_AUDIT.md`.

## Inter font

The bundled Inter font (Copyright The Inter Project Authors) is licensed under the SIL Open Font License 1.1. The license text ships in `app/src/main/assets/licenses/Inter-OFL.txt`.


## Official XTLS/libXray Android runtime

The active in-process Android runtime uses the official XTLS/libXray release:

- Project: https://github.com/XTLS/libXray
- Release: `v26.12.31`
- Tag target commit: `6088b4e52f1e65f3e708c4db1ab9998d23fe2d2e`
- Embedded AAR SHA-256: `7a598b78d872576d9ce41cf0e5ec8ed5a7f10084328bef83cd55abe5d8ffc0da`
- License: **MIT**
- License text: https://github.com/XTLS/libXray/blob/v26.12.31/LICENSE

The runtime embeds Xray-core:

- Project: https://github.com/XTLS/Xray-core
- Source commit: `b1ed35bdafa1625a8764fe8df95009fc66df0841`
- License: **Mozilla Public License 2.0 (MPL-2.0)**
- License text: https://github.com/XTLS/Xray-core/blob/b1ed35bdafa1625a8764fe8df95009fc66df0841/LICENSE
- Pinned source must remain available to recipients of distributed executable builds as required by MPL-2.0.

The embedded Android AAR is verified by the pinned SHA-256 in `native-android/app/build.gradle.kts`; this notice makes no claim about tag-signature status. This focused notice does not constitute a complete transitive Go module, geodata, SBOM or vulnerability audit. See `../docs/NATIVE_LIBXRAY_RUNTIME_PROVENANCE.md` for artifact identity, ABI checks, API contract and remaining release gates.


## Loyalsoldier GeoIP/GeoSite routing data

The app's generated bootstrap GeoData and manual updater consume the data-only release assets from:

- Project: https://github.com/Loyalsoldier/v2ray-rules-dat
- Pinned bootstrap release: `202610162206`
- GeoIP SHA-256: `010bfc2e353c5e34e23156004944444ca260bae999e73171bdd7974056557959`
- GeoSite SHA-256: `8474140bc89940897ee2b629be8fc92f34a496bd32e45829605d17715f4340d6`
- Upstream README: https://github.com/Loyalsoldier/v2ray-rules-dat#readme
- Upstream license file: https://github.com/Loyalsoldier/v2ray-rules-dat/blob/master/LICENSE
- GeoIP generator project and license files: https://github.com/Loyalsoldier/geoip (CC-BY-SA-4.0 and GPL-3.0 are both documented upstream)
- MaxMind GeoLite EULA (updated 2026-02-12): https://www.maxmind.com/en/geolite/eula
- MaxMind guidance for applications distributed to external users: https://support.maxmind.com/knowledge-base/articles/sell-or-display-data-from-geolite-databases-and-web-services

### GeoLite attribution and use restriction

This product includes GeoLite Data created by MaxMind, available from https://www.maxmind.com.

MaxMind's published GeoLite terms require attribution when GeoLite data is used in applications available to users outside the developer's organization. They also prohibit using GeoLite data to identify or locate a specific household, individual, or street address, and prohibit the specified FCRA-related uses. Nexo uses this dataset for network routing categories, not for identifying people or precise locations.

### Licensing status — not a completed legal opinion

The upstream `v2ray-rules-dat` repository is GPL-3.0 licensed. Its GeoIP generator project documents both CC-BY-SA-4.0 and GPL-3.0, and states that it uses MaxMind GeoLite2 Country data as well as additional IP-list sources. The GeoSite build also incorporates multiple domain-list sources. The applicable terms for the compiled `.dat` outputs, combined datasets, redistribution inside an APK, and any share-alike/source-offer obligations have **not** been determined by this engineering review.

The attribution above addresses the explicit MaxMind attribution guidance; it does not resolve the separate GPL/CC-BY-SA and upstream-source questions. Obtain a qualified legal review of the exact release assets and distribution model before publishing a stable release.

## MasterDnsVPN

- Source: https://github.com/masterking32/MasterDnsVPN
- Version: `v2026.11.18.210322-7198b45`, official Android client executables, packaged unmodified by Nexo's build
- License: MIT, Copyright (c) 2026 Amin Mahmoudi

> Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:
>
> The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
>
> THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
