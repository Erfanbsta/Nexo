# Nexo GeoData updater — current implementation

## Sources and bootstrap assets

- GeoIP and GeoSite are Xray-compatible protobuf `geoip.dat` and `geosite.dat` files from [Loyalsoldier/v2ray-rules-dat](https://github.com/Loyalsoldier/v2ray-rules-dat).
- The reproducible Android bootstrap is pinned to release `202610162206`.
- Gradle downloads the two raw `.dat` files from fixed release URLs and verifies their exact SHA-256 values before adding the generated directory to Android assets:
  - GeoIP: `010bfc2e353c5e34e23156004944444ca260bae999e73171bdd7974056557959`
  - GeoSite: `8474140bc89940897ee2b629be8fc92f34a496bd32e45829605d17715f4340d6`
- The transitional legacy AAR is no longer the bootstrap GeoData source. It remains temporarily for its legacy native executable consumers; its GeoData entries are not required by the current generated-asset task.

## Manual update flow

The Settings UI exposes an explicit manual update. The updater:

1. Reads the current `releases/latest` metadata from the Loyalsoldier GitHub API.
2. Accepts only a 12–14 digit release tag and the expected `geoip.dat` / `geosite.dat` assets.
3. Requires HTTPS GitHub release asset URLs and SHA-256 digests supplied by the release metadata.
4. Downloads both raw, uncompressed `.dat` files into same-directory staging files. Metadata is bounded to 2 MiB and each data download to the existing 128 MiB asset limit.
5. Verifies both SHA-256 digests, protobuf framing, Xray category identifiers and member counts.
6. Requires the built-in routing categories and all categories referenced by saved custom routing rules to exist.
7. Rejects a candidate that removes any currently installed category, or in which a category of 1,000 or more members loses more than half of them. Smaller reductions are accepted: upstream removes dead domains and addresses in almost every release, so rejecting every reduction blocked every update.
   - For the installed comparison baseline only, legacy protobuf records with missing or unusable category identifiers are ignored because they cannot be referenced by routing rules. Downloaded candidate files still require every record to have a valid identifier.
8. Publishes the pair through the durable transaction journal only after the runtime gate confirms that VPN is still stopped.

No gzip decompression is performed by the current updater; the downloaded release assets are the raw `.dat` files.

## Runtime and crash safety

- The updater is inert until the user explicitly invokes it. It does not schedule background work or use an Xray `geodata.cron` lifecycle.
- The VPN service marks the shared `NativeVpnGeoDataRuntimeGate` active as soon as the session resource group is installed, and it remains active until teardown succeeds.
- The updater performs an early stopped-state check, downloads without holding the gate, then rechecks and holds the same gate only while publishing the pair. A VPN session that starts during network I/O therefore prevents publication.
- A durable transaction journal stores synced backups and a manifest before replacement. Recovery restores the old pair for an uncommitted transaction, or completes cleanup after a committed transaction.
- The active libXray process uses the same app-private GeoData directory populated by `NativeXrayAssetInstaller`. Updates apply to the next VPN session.

## Evidence and remaining release gates

- Native JVM coverage includes checksum failure, malformed protobuf, missing required categories, large-category collapse, ordinary category shrink, active-runtime rejection, runtime-start-during-download rejection and pair replacement.
- GitHub Actions run [#694](https://github.com/Erfanbsta/Nexo/actions/runs/52958808648) on commit `210d2c46b444f9059f190d8f9b8bc4f6d5902b96` passed APK assembly, APK/manifest verification and the Native JVM test task. This does not establish Android instrumentation, physical-device routing behavior or no-leak acceptance.
- No automatic update worker, arbitrary source URL, Full/Expanded selector or scheduled Xray GeoData updater is enabled.
- The MaxMind GeoLite attribution statement and use restriction are recorded in `native-android/THIRD_PARTY_NOTICES.md`. This does not settle the separate GPL-3.0 / CC-BY-SA-4.0 status of the compiled datasets, GeoSite upstream inputs, or source-offer obligations; qualified legal review remains required before a stable release. See `XRAY_GEODATA_SOURCE_AUDIT_2026-12-31.md`.
