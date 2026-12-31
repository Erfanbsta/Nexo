# Third-party notices — Native Android runtime research

> **Scope clarification:** The Flutter-branded Android package discussed below is a legacy runtime research/provenance reference and is not itself a Flutter runtime in the current app. Current dependency usage is described in `../docs/DEPENDENCIES.md`. Preserve this notice while any bundled AAR assets or derived components remain; do not interpret this research note as a complete current SBOM/license audit.

> **Scope clarification:** The Flutter-branded Android package discussed below is a legacy runtime research/provenance reference and is not itself a Flutter runtime in the current app. Current dependency usage is described in `../docs/DEPENDENCIES.md`. Preserve this notice while any bundled AAR assets or derived components remain; do not interpret this research note as a complete current SBOM/license audit.

# Third-party notices — Native Android runtime research

## flutter_vless Android integration

The Native Android runtime process and geodata integration were reviewed against the upstream source project:

- Project: https://github.com/XIIIFOX/flutter_vless
- Reviewed source revision: `a56429a73d0229ffd5ac5223bfabdcd6a7c19724`
- Android package: `packages/flutter_vless_android`
- Copyright: Copyright (c) 2024-2026 13FOX Studio / tfox.dev
- Package license: MIT License
- Package notice: The upstream Android package identifies itself as the Android implementation of the official flutter_vless project maintained by 13FOX Studio and requests preservation of its copyright and MIT license notice in redistributions and derived packages.

The Native Xray process/TUN contract and the create-only geodata staging approach are documented from this source. Nexo's implementation is independently written and does not embed the upstream Flutter plugin, MethodChannel, or its production VpnService.

### MIT License

MIT License

Copyright (c) 2024-2026 13FOX Studio / tfox.dev

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## Separate runtime licensing review remains open

The MIT metadata declared by the Android AAR producer is not sufficient to establish the licensing of every bundled component. Before production acceptance, inventory and verify the exact licenses and notices for Xray Core, tun2socks, GeoIP/GeoSite data, transitive Go modules, native build tools, and any other packaged binary/data asset. Generate an SBOM, record source revisions and per-ABI hashes, review applicable notices/source-offer obligations, and complete CVE review. This document does not declare that audit complete.

## Inter font

The bundled Inter font (Copyright The Inter Project Authors) is licensed under the SIL Open Font License 1.1. The license text ships in `app/src/main/assets/licenses/Inter-OFL.txt`.


## Official XTLS/libXray Android runtime

The active in-process Android runtime uses the official XTLS/libXray release:

- Project: https://github.com/XTLS/libXray
- Release: `v26.12.22`
- Tag target commit: `6088b4e52f1e65f3e708c4db1ab9998d23fe2d2e`
- Archive SHA-256: `7625550ef0fae72b5687caf4966bb85341fd0f040c70b51d1e3aadbaac300c00`
- License: **MIT**
- License text: https://github.com/XTLS/libXray/blob/v26.12.22/LICENSE

The runtime embeds Xray-core:

- Project: https://github.com/XTLS/Xray-core
- Source commit: `cb0b20ee851d7fd68a903756b0c6ae3cd6486349`
- License: **Mozilla Public License 2.0 (MPL-2.0)**
- License text: https://github.com/XTLS/Xray-core/blob/cb0b20ee851d7fd68a903756b0c6ae3cd6486349/LICENSE
- Pinned source must remain available to recipients of distributed executable builds as required by MPL-2.0.

The libXray tag is unsigned; the release archive is verified by the pinned SHA-256 in `native-android/app/build.gradle.kts`. This focused notice does not constitute a complete transitive Go module, geodata, SBOM or vulnerability audit. See `../docs/NATIVE_LIBXRAY_RUNTIME_PROVENANCE.md` for artifact identity, ABI checks, API contract and remaining release gates.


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
