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
REQUIRED_LIBRARIES = ("libgojni.so",)
LEGACY_PROCESS_LIBRARIES = ("libxray.so", "libtun2socks.so")
REQUIRED_ASSETS = ("assets/geoip.dat", "assets/geosite.dat")
MIN_LOAD_ALIGNMENT = 16 * 1024
ET_DYN = 3
ELF_VERSION_CURRENT = 1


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
    elf_type = int.from_bytes(data[16:18], byteorder="little")
    if elf_type != ET_DYN:
        raise VerificationError(f"{path} is not an ELF shared library")
    elf_version = int.from_bytes(data[20:24], byteorder="little")
    if elf_version != ELF_VERSION_CURRENT:
        raise VerificationError(f"{path} has an unsupported ELF version")
    machine = int.from_bytes(data[18:20], byteorder="little")
    if machine != expected_machine:
        raise VerificationError(f"{path} has ELF machine {machine}, expected {expected_machine} for {abi}")

    if elf_class == 1:
        if len(data) < 52:
            raise VerificationError(f"{path} has a truncated ELF32 header")
        program_offset = int.from_bytes(data[28:32], "little")
        entry_size = int.from_bytes(data[42:44], "little")
        entry_count = int.from_bytes(data[44:46], "little")
        minimum_entry_size = 32
        align_offset, align_size = 28, 4
        segment_offset_offset, segment_address_offset, word_size = 4, 8, 4
    else:
        if len(data) < 64:
            raise VerificationError(f"{path} has a truncated ELF64 header")
        program_offset = int.from_bytes(data[32:40], "little")
        entry_size = int.from_bytes(data[54:56], "little")
        entry_count = int.from_bytes(data[56:58], "little")
        minimum_entry_size = 56
        align_offset, align_size = 48, 8
        segment_offset_offset, segment_address_offset, word_size = 8, 16, 8

    if entry_count == 0 or entry_size < minimum_entry_size:
        raise VerificationError(f"{path} has no valid ELF program headers")
    if program_offset + entry_size * entry_count > len(data):
        raise VerificationError(f"{path} has truncated ELF program headers")

    load_segments = 0
    for index in range(entry_count):
        entry = data[program_offset + index * entry_size:program_offset + (index + 1) * entry_size]
        if int.from_bytes(entry[0:4], "little") != 1:  # PT_LOAD
            continue
        load_segments += 1
        alignment = int.from_bytes(entry[align_offset:align_offset + align_size], "little")
        file_offset = int.from_bytes(entry[segment_offset_offset:segment_offset_offset + word_size], "little")
        virtual_address = int.from_bytes(entry[segment_address_offset:segment_address_offset + word_size], "little")
        if alignment < MIN_LOAD_ALIGNMENT or alignment & (alignment - 1):
            raise VerificationError(f"{path} has a PT_LOAD alignment smaller than 16 KiB")
        if file_offset % alignment != virtual_address % alignment:
            raise VerificationError(f"{path} has inconsistent PT_LOAD file and memory alignment")
    if load_segments == 0:
        raise VerificationError(f"{path} has no PT_LOAD segments")

def verify_apk(apk_path: Path, expected_abis: tuple[str, ...] | None = None) -> dict[str, int]:
    if not apk_path.is_file():
        raise VerificationError(f"APK does not exist: {apk_path}")
    try:
        archive = zipfile.ZipFile(apk_path)
    except (OSError, zipfile.BadZipFile) as error:
        raise VerificationError("APK is not a readable ZIP archive") from error

    selected_abis = expected_abis or tuple(EXPECTED_ABIS)
    if not selected_abis or any(abi not in EXPECTED_ABIS for abi in selected_abis):
        raise VerificationError(f"Unsupported or empty ABI selection: {selected_abis}")

    with archive:
        counts = Counter(archive.namelist())
        verified_libraries = 0
        for abi in EXPECTED_ABIS:
            for library in LEGACY_PROCESS_LIBRARIES:
                entry = f"lib/{abi}/{library}"
                if counts[entry] != 0:
                    raise VerificationError(
                        f"Deprecated child-process runtime library must not be packaged: {entry}"
                    )
        for abi in selected_abis:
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

    return {"abis": len(selected_abis), "libraries": verified_libraries, "assets": len(REQUIRED_ASSETS)}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True, type=Path, help="Native Android APK to inspect")
    parser.add_argument(
        "--expected-abis", nargs="+", choices=tuple(EXPECTED_ABIS), default=None,
        help="ABIs expected in this APK; defaults to all supported ABIs (universal APK).",
    )
    args = parser.parse_args()
    try:
        result = verify_apk(args.apk, tuple(args.expected_abis) if args.expected_abis else None)
    except VerificationError as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 1
    print(
        "PASS: Native runtime APK contains "
        f"{result['libraries']} ABI-matched native libraries across "
        f"{result['abis']} ABIs and {result['assets']} geodata assets."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
