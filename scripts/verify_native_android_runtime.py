#!/usr/bin/env python3
"""Verify that the Native Android APK contains the pinned runtime for every supported ABI."""

from __future__ import annotations

import argparse
import sys
import zipfile
from collections import Counter
from pathlib import Path


EXPECTED_ABIS = {
    "armeabi-v7a": (1, 40),  # ELFCLASS32, EM_ARM
    "arm64-v8a": (2, 183),   # ELFCLASS64, EM_AARCH64
    "x86": (1, 3),           # ELFCLASS32, EM_386
    "x86_64": (2, 62),       # ELFCLASS64, EM_X86_64
}
REQUIRED_LIBRARIES = ("libxray.so", "libtun2socks.so")
REQUIRED_ASSETS = ("assets/geoip.dat", "assets/geosite.dat")


class VerificationError(ValueError):
    """Raised when an APK does not contain the complete expected native runtime."""


def _verify_elf(path: str, data: bytes, abi: str) -> None:
    if len(data) < 20 or data[:4] != b"\x7fELF":
        raise VerificationError(f"{path} is not a valid ELF shared object")
    elf_class, elf_data = data[4], data[5]
    expected_class, expected_machine = EXPECTED_ABIS[abi]
    if elf_class != expected_class:
        raise VerificationError(f"{path} has the wrong ELF class for {abi}")
    if elf_data != 1:
        raise VerificationError(f"{path} is not little-endian")
    machine = int.from_bytes(data[18:20], byteorder="little")
    if machine != expected_machine:
        raise VerificationError(f"{path} has ELF machine {machine}, expected {expected_machine} for {abi}")


def verify_apk(apk_path: Path) -> dict[str, int]:
    if not apk_path.is_file():
        raise VerificationError(f"APK does not exist: {apk_path}")
    try:
        archive = zipfile.ZipFile(apk_path)
    except (OSError, zipfile.BadZipFile) as error:
        raise VerificationError("APK is not a readable ZIP archive") from error

    with archive:
        counts = Counter(archive.namelist())
        verified_libraries = 0
        for abi in EXPECTED_ABIS:
            for library in REQUIRED_LIBRARIES:
                entry = f"lib/{abi}/{library}"
                if counts[entry] != 1:
                    raise VerificationError(f"Expected exactly one {entry} entry; found {counts[entry]}")
                try:
                    _verify_elf(entry, archive.read(entry), abi)
                except (KeyError, RuntimeError, zipfile.BadZipFile) as error:
                    raise VerificationError(f"Could not read {entry}") from error
                verified_libraries += 1

        for asset in REQUIRED_ASSETS:
            if counts[asset] != 1:
                raise VerificationError(f"Expected exactly one {asset} entry; found {counts[asset]}")
            if not archive.read(asset):
                raise VerificationError(f"{asset} is empty")

    return {"abis": len(EXPECTED_ABIS), "libraries": verified_libraries, "assets": len(REQUIRED_ASSETS)}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True, type=Path, help="Native Android APK to inspect")
    args = parser.parse_args()
    try:
        result = verify_apk(args.apk)
    except VerificationError as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 1
    print(
        "PASS: Native runtime APK contains "
        f"{result['libraries']} ABI-matched executable libraries across "
        f"{result['abis']} ABIs and {result['assets']} geodata assets."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
