# Nexo GeoData updater — implementation boundary

## First supported profile

The first updater profile intentionally follows the official XTLS/Xray-rules-dat defaults:

- `geoip-lite.dat.gz` is installed as `geoip.dat`.
- `geosite.dat.gz` is installed as `geosite.dat`.
- The release is discovered through the GitHub `releases/latest` API.
- Each compressed asset must carry a SHA-256 digest in the release API metadata. Nexo verifies the downloaded bytes against that digest before decompression.
- Compressed downloads are limited to 40 MiB each; expanded files are limited to the existing 128 MiB asset bound.
- Both files are downloaded, digest-checked, decompressed and envelope-checked before either active file is replaced.
- A durable transaction directory contains synced backups and an atomically published manifest before replacement begins.
- Each fixed filename is replaced with an atomic same-directory move. A durable commit marker distinguishes a completed pair from an interrupted transaction.
- On process restart, the asset installer runs journal recovery before Xray can read either file. An uncommitted transaction restores both previous files (or removes newly created targets); a committed transaction keeps the new pair and completes cleanup.
- Backups copy the bytes behind installer-created symlinks. Replacement swaps the link itself for a regular managed file and removes the now-obsolete private backing file after commit/recovery.

The XTLS README identifies GeoIP Lite as including regional routing data for Iran, Russia and mainland China, and GeoSite Standard as including regional domain lists. This makes the Lite + Standard pair the conservative first choice for Nexo. Full GeoIP and Expanded GeoSite remain future selectable profiles because they are substantially larger and need device/storage and category-compatibility review.

## Runtime safety

`NativeXrayAssetInstaller` remains the bootstrap path for first install and continues to preserve existing files. The updater is a separate, inert component; it does not start itself, schedule background work, or change VPN lifecycle. The UI integration must only invoke it while the VPN runtime is stopped, because the active libXray process shares these files. Updates apply to the next session.

The updater uses same-directory staging files and only publishes after both compressed files pass their release digests, gzip decoding and basic protobuf envelope checks. These checks detect truncated/corrupt downloads; they do not prove every category is supported by the pinned Xray runtime. The pinned `libXray` version and the transitional producer AAR remain unchanged.

The old caller-supplied `runtimeStopped: Boolean` assertion has been removed. `NativeVpnGeoDataRuntimeGate` is marked active as soon as the VPN service installs its session resource group and remains active until teardown succeeds. Downloads do not hold this gate (so connecting is not blocked during network I/O); the updater rechecks and holds the same gate only for the short atomic publication window. A connection request therefore cannot start during pair replacement, and a connection that starts during download causes publication to be refused.

## Manual management UI

The Settings screen exposes the official GeoIP Lite + GeoSite Standard updater. It shows the last successfully recorded release tag and install time (older bundled files are reported as version not recorded), progress and a user-facing failure/success state. The UI refuses to start while the shared VPN runtime gate is active, and the updater independently enforces the same requirement at publication time. A successful update is applied to the next VPN session. No automatic scheduling, arbitrary sources, Full/Expanded profiles, or engine changes are introduced.

## Deliberate non-goals in this foundation PR

- No automatic periodic worker or boot receiver.
- No Xray scheduled `geodata` config; the existing runtime compatibility gate rejects that managed lifetime.
- No Full/Expanded selector or arbitrary third-party URLs.
- No removal of the legacy AAR or bundled fallback assets.
- No claim that Iran-specific category semantics are identical to older third-party rule databases.
- No build, test, CI, emulator or device validation was run as part of this PR. Added unit coverage is committed but remains unexecuted.

## Follow-up integration

The next UI change should expose a manual “Check for updates” action, current installed metadata, progress and failure state. The updater now enforces the disconnected-runtime requirement itself; the UI should still show that requirement clearly and explain that changes apply on the next connection. Automatic updates should be considered only after manual update and rollback behavior have been verified on-device.