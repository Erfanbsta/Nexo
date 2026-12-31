# Independent legacy GeoData AAR audit

This audit closes one evidence gap identified in [the Xray GeoData source audit](XRAY_GEODATA_SOURCE_AUDIT_2026-12-31.md): the producer repository records hashes for the two geodata inputs, but those hashes had not yet been compared with bytes extracted directly from the exact Maven AAR used by Nexo.

## Locate the exact dependency

Resolve the normal Android dependency graph (this is not a test or release task), then locate the pinned artifact in the Gradle cache:

```bash
find ~/.gradle/caches/modules-2/files-2.1/dev.tfox.fluttervless/xray-android/26.11.9-protect1 -name '*.aar' -type f
```

Use the resulting `xray-android-26.11.9-protect1.aar` path with the audit script:

```bash
python3 scripts/audit_legacy_geodata_aar.py /path/to/xray-android-26.11.9-protect1.aar
```

The script uses only Python's standard library. It reads, but never modifies, the AAR. It checks both embedded files against the producer's source-bound input manifest hashes recorded in the source audit and prints the top-level GeoIP country / GeoSite category identifiers decoded from the Xray protobuf envelope.

## Interpreting the result

- **PASS** means the exact AAR's embedded `assets/geoip.dat` and `assets/geosite.dat` are byte-identical to the producer commit's recorded input files.
- **FAIL** means at least one embedded file differs. Stop the migration investigation and explain the mismatch; do not select replacement files by approximate size or filename.
- The category listing is an inventory aid, not a complete semantic compatibility test. It does not establish the origin/license of the source datasets or prove every category works with Nexo's pinned libXray runtime.
- Keep the legacy AAR and current bundled assets in place until this audit and the remaining provenance, licensing, and pinned-runtime compatibility checks are complete.

No Gradle build, unit test, CI workflow, emulator, device test, or release is run by this script.
