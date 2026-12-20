#!/usr/bin/env python3
"""Verify pinned Xray runtime libraries and 16 KiB ELF alignment in an APK."""

from __future__ import annotations

import argparse
import struct
import sys
import zipfile
from pathlib import PurePosixPath

ABIS = ("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
LIBRARIES = ("libxray.so", "libtun2socks.so")
REQUIRED_ASSETS = ("geoip.dat", "geosite.dat")
PAGE_ALIGNMENT = 16 * 1024


def load_alignment(data: bytes, label: str) -> list[int]:
    if len(data) < 16 or data[:4] != b"\x7fELF":
        raise ValueError(f"{label}: invalid ELF header")

    elf_class = data[4]
    encoding = data[5]
    if encoding not in (1, 2):
        raise ValueError(f"{label}: unsupported ELF byte order")
    endian = "<" if encoding == 1 else ">"

    if elf_class == 2:
        if len(data) < 64:
            raise ValueError(f"{label}: truncated ELF64 header")
        phoff = struct.unpack_from(endian + "Q", data, 32)[0]
        phentsize = struct.unpack_from(endian + "H", data, 54)[0]
        phnum = struct.unpack_from(endian + "H", data, 56)[0]
        minimum_entry_size = 56
        header_format = endian + "IIQQQQQQ"
    elif elf_class == 1:
        if len(data) < 52:
            raise ValueError(f"{label}: truncated ELF32 header")
        phoff = struct.unpack_from(endian + "I", data, 28)[0]
        phentsize = struct.unpack_from(endian + "H", data, 42)[0]
        phnum = struct.unpack_from(endian + "H", data, 44)[0]
        minimum_entry_size = 32
        header_format = endian + "IIIIIIII"
    else:
        raise ValueError(f"{label}: unsupported ELF class")

    if phentsize < minimum_entry_size or phnum == 0:
        raise ValueError(f"{label}: missing or malformed program headers")
    if phoff + phentsize * phnum > len(data):
        raise ValueError(f"{label}: program headers exceed the ELF file")

    alignments: list[int] = []
    for index in range(phnum):
        offset = phoff + index * phentsize
        header = struct.unpack_from(header_format, data, offset)
        if header[0] == 1:  # PT_LOAD
            alignments.append(header[-1])

    if not alignments:
        raise ValueError(f"{label}: no PT_LOAD segments found")
    if any(value < PAGE_ALIGNMENT or value % PAGE_ALIGNMENT != 0 for value in alignments):
        raise ValueError(f"{label}: PT_LOAD alignment is below 16 KiB")
    return alignments


def verify(apk: Path) -> None:
    if not apk.is_file():
        raise ValueError(f"APK not found: {apk}")

    with zipfile.ZipFile(apk) as archive:
        names = set(archive.namelist())
        for abi in ABIS:
            for library in LIBRARIES:
                entry = f"lib/{abi}/{library}"
                if entry not in names:
                    raise ValueError(f"Missing packaged runtime library: {entry}")
                data = archive.read(entry)
                alignments = load_alignment(data, entry)
                print(f"OK {entry}: PT_LOAD alignments " + ", ".join(hex(v) for v in alignments))

        for asset in REQUIRED_ASSETS:
            matches = [name for name in names if PurePosixPath(name).name == asset]
            if not matches:
                raise ValueError(f"Missing packaged Xray geodata asset: {asset}")
            if not any(archive.getinfo(name).file_size > 0 for name in matches):
                raise ValueError(f"Packaged Xray geodata asset is empty: {asset}")
            print(f"OK {asset}: packaged")

    print(f"Verified Xray runtime payload in {apk.name}")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk", required=True, type=Path)
    args = parser.parse_args()
    try:
        verify(args.apk)
    except (OSError, ValueError, zipfile.BadZipFile, struct.error) as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
