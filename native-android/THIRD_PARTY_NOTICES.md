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
