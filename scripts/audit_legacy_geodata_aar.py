#!/usr/bin/env python3
"""Independently verify GeoIP/GeoSite bytes embedded in Nexo's transitional Xray AAR.

No third-party Python packages are required. The script never modifies the AAR.
"""
from __future__ import annotations

import argparse
import hashlib
import sys
import zipfile
from pathlib import Path

EXPECTED = {
    "assets/geoip.dat": {
        "size": 16_587_403,
        "sha256": "010bfc2e353c5e34e23156004944444ca260bae999e73171bdd7974056557959",
        "label": "GeoIP",
    },
    "assets/geosite.dat": {
        "size": 11_205_406,
        "sha256": "8474140bc89940897ee2b629be8fc92f34a496bd32e45829605d17715f4340d6",
        "label": "GeoSite",
    },
}


class AuditError(Exception):
    pass


def read_varint(data: bytes, offset: int) -> tuple[int, int]:
    value = 0
    shift = 0
    while shift < 64:
        if offset >= len(data):
            raise AuditError("truncated protobuf varint")
        byte = data[offset]
        offset += 1
        if shift == 63 and byte > 1:
            raise AuditError("overflowing protobuf varint")
        value |= (byte & 0x7F) << shift
        if byte < 0x80:
            return value, offset
        shift += 7
    raise AuditError("invalid protobuf varint")


def fields(data: bytes):
    offset = 0
    while offset < len(data):
        key, offset = read_varint(data, offset)
        number, wire = key >> 3, key & 7
        if number == 0:
            raise AuditError("protobuf field number zero")
        if wire == 0:
            value, offset = read_varint(data, offset)
        elif wire == 1:
            end = offset + 8
            if end > len(data):
                raise AuditError("truncated fixed64 field")
            value, offset = data[offset:end], end
        elif wire == 2:
            length, offset = read_varint(data, offset)
            end = offset + length
            if end > len(data):
                raise AuditError("truncated length-delimited field")
            value, offset = data[offset:end], end
        elif wire == 5:
            end = offset + 4
            if end > len(data):
                raise AuditError("truncated fixed32 field")
            value, offset = data[offset:end], end
        else:
            raise AuditError(f"unsupported protobuf wire type {wire}")
        yield number, wire, value


def category_names(data: bytes, label: str) -> list[str]:
    # Xray GeoIPList and GeoSiteList both use field 1 for repeated records;
    # each record's field 1 is its UTF-8 country/category identifier.
    names: set[str] = set()
    records = 0
    for number, wire, record in fields(data):
        if number != 1 or wire != 2:
            continue
        records += 1
        identifier = None
        for child_number, child_wire, child_value in fields(record):
            if child_number == 1 and child_wire == 2:
                try:
                    identifier = child_value.decode("utf-8")
                except UnicodeDecodeError as exc:
                    raise AuditError(f"{label} contains a non-UTF-8 category identifier") from exc
                break
        if identifier:
            names.add(identifier)
    if records == 0 or not names:
        raise AuditError(f"{label} has no recognizable Xray records/category identifiers")
    return sorted(names, key=str.casefold)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("aar", type=Path, help="path to xray-android-26.11.9-protect1.aar")
    args = parser.parse_args()
    if not args.aar.is_file():
        parser.error(f"AAR does not exist: {args.aar}")

    failures = []
    try:
        with zipfile.ZipFile(args.aar) as archive:
            for entry, expected in EXPECTED.items():
                try:
                    info = archive.getinfo(entry)
                    payload = archive.read(entry)
                except KeyError:
                    raise AuditError(f"missing required AAR entry: {entry}")
                digest = hashlib.sha256(payload).hexdigest()
                size_ok = len(payload) == expected["size"]
                hash_ok = digest == expected["sha256"]
                print(f"{entry}:")
                print(f"  size:   {len(payload):,} bytes ({'MATCH' if size_ok else 'MISMATCH'})")
                print(f"  sha256: {digest} ({'MATCH' if hash_ok else 'MISMATCH'})")
                if not size_ok or not hash_ok:
                    failures.append(entry)
                names = category_names(payload, expected["label"])
                print(f"  top-level categories: {len(names)}")
                for name in names:
                    print(f"    - {name}")
    except (zipfile.BadZipFile, OSError, AuditError) as exc:
        print(f"AUDIT ERROR: {exc}", file=sys.stderr)
        return 2

    if failures:
        print("\nRESULT: FAIL — embedded assets do not match the producer source manifest.")
        print("Do not replace the bundled assets until the provenance discrepancy is explained.")
        return 1
    print("\nRESULT: PASS — both embedded assets match the producer source-manifest hashes.")
    print("This verifies byte identity to the recorded producer inputs, not upstream provenance,")
    print("license compliance, or semantic compatibility with another GeoData release.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
