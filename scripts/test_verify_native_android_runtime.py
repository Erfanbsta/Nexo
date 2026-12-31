import struct
import tempfile
import unittest
import zipfile
from pathlib import Path

from verify_native_android_runtime import EXPECTED_ABIS, VerificationError, verify_apk


def fake_elf(abi: str, alignment: int = 16 * 1024) -> bytes:
    elf_class, machine = EXPECTED_ABIS[abi]
    header = bytearray(52 + 32 if elf_class == 1 else 64 + 56)
    header[:4] = b"\x7fELF"
    header[4] = elf_class
    header[5] = 1
    header[16:18] = (3).to_bytes(2, "little")  # ET_DYN
    header[18:20] = machine.to_bytes(2, "little")
    header[20:24] = (1).to_bytes(4, "little")  # ELF version
    if elf_class == 1:
        program_offset, entry_size = 52, 32
        struct.pack_into("<I", header, 28, program_offset)
        struct.pack_into("<H", header, 42, entry_size)
        struct.pack_into("<H", header, 44, 1)
        struct.pack_into("<I", header, program_offset, 1)  # PT_LOAD
        struct.pack_into("<I", header, program_offset + 28, alignment)
    else:
        program_offset, entry_size = 64, 56
        struct.pack_into("<Q", header, 32, program_offset)
        struct.pack_into("<H", header, 54, entry_size)
        struct.pack_into("<H", header, 56, 1)
        struct.pack_into("<I", header, program_offset, 1)  # PT_LOAD
        struct.pack_into("<Q", header, program_offset + 48, alignment)
    return bytes(header)


def write_apk(
    path: Path,
    *,
    omit: str | None = None,
    wrong_abi: str | None = None,
    bad_alignment: str | None = None,
    wrong_type: str | None = None,
    include_legacy: bool = False,
) -> None:
    with zipfile.ZipFile(path, "w") as archive:
        for abi in EXPECTED_ABIS:
            libraries = ["libgojni.so"]
            if include_legacy:
                libraries.extend(("libxray.so", "libtun2socks.so"))
            for library in libraries:
                entry = f"lib/{abi}/{library}"
                if entry == omit:
                    continue
                source_abi = "x86_64" if abi == wrong_abi else abi
                alignment = 4096 if abi == bad_alignment else 16 * 1024
                data = bytearray(fake_elf(source_abi, alignment))
                if abi == wrong_type:
                    data[16:18] = (2).to_bytes(2, "little")
                archive.writestr(entry, bytes(data))
        for asset in ("assets/geoip.dat", "assets/geosite.dat"):
            if asset != omit:
                archive.writestr(asset, b"test-geodata")


class NativeRuntimeApkVerifierTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.apk = Path(self.temp.name) / "native.apk"

    def tearDown(self) -> None:
        self.temp.cleanup()

    def test_accepts_in_process_runtime_and_assets_for_each_abi(self) -> None:
        write_apk(self.apk)
        self.assertEqual({"abis": 4, "libraries": 4, "assets": 2}, verify_apk(self.apk))

    def test_rejects_legacy_child_process_runtime_libraries(self) -> None:
        write_apk(self.apk, include_legacy=True)
        with self.assertRaisesRegex(VerificationError, "Deprecated child-process runtime"):
            verify_apk(self.apk)

    def test_rejects_missing_official_libgojni_for_one_abi(self) -> None:
        write_apk(self.apk, omit="lib/arm64-v8a/libgojni.so")
        with self.assertRaisesRegex(VerificationError, "libgojni.so"):
            verify_apk(self.apk)

    def test_rejects_library_with_wrong_elf_machine(self) -> None:
        write_apk(self.apk, wrong_abi="arm64-v8a")
        with self.assertRaisesRegex(VerificationError, "ELF machine"):
            verify_apk(self.apk)

    def test_rejects_native_library_that_is_not_an_elf_shared_object(self) -> None:
        write_apk(self.apk, wrong_type="arm64-v8a")
        with self.assertRaisesRegex(VerificationError, "not an ELF shared library"):
            verify_apk(self.apk)

    def test_rejects_native_library_without_16k_page_alignment(self) -> None:
        write_apk(self.apk, bad_alignment="arm64-v8a")
        with self.assertRaisesRegex(VerificationError, "smaller than 16 KiB"):
            verify_apk(self.apk)

    def test_rejects_missing_geodata(self) -> None:
        write_apk(self.apk, omit="assets/geosite.dat")
        with self.assertRaisesRegex(VerificationError, "geosite.dat"):
            verify_apk(self.apk)

    def test_rejects_non_zip_input(self) -> None:
        self.apk.write_text("not an apk")
        with self.assertRaisesRegex(VerificationError, "ZIP archive"):
            verify_apk(self.apk)


if __name__ == "__main__":
    unittest.main()
