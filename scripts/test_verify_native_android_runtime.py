import tempfile
import unittest
import warnings
import zipfile
from pathlib import Path

from verify_native_android_runtime import EXPECTED_ABIS, VerificationError, verify_apk


def fake_elf(abi: str) -> bytes:
    elf_class, machine = EXPECTED_ABIS[abi]
    header = bytearray(64)
    header[:4] = b"\x7fELF"
    header[4] = elf_class
    header[5] = 1
    header[18:20] = machine.to_bytes(2, "little")
    return bytes(header)


def write_apk(path: Path, *, omit: str | None = None, wrong_abi: str | None = None) -> None:
    with zipfile.ZipFile(path, "w") as archive:
        for abi in EXPECTED_ABIS:
            for library in ("libxray.so", "libtun2socks.so"):
                entry = f"lib/{abi}/{library}"
                if entry == omit:
                    continue
                source_abi = "x86_64" if abi == wrong_abi else abi
                archive.writestr(entry, fake_elf(source_abi))
        for asset in ("assets/geoip.dat", "assets/geosite.dat"):
            if asset != omit:
                archive.writestr(asset, b"test-geodata")


class NativeRuntimeApkVerifierTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.apk = Path(self.temp.name) / "native.apk"

    def tearDown(self) -> None:
        self.temp.cleanup()

    def test_accepts_all_native_libraries_and_assets_for_each_abi(self) -> None:
        write_apk(self.apk)
        self.assertEqual(
            {"abis": 4, "libraries": 8, "assets": 2},
            verify_apk(self.apk),
        )

    def test_rejects_missing_forwarder_for_one_abi(self) -> None:
        write_apk(self.apk, omit="lib/arm64-v8a/libtun2socks.so")
        with self.assertRaisesRegex(VerificationError, "libtun2socks.so"):
            verify_apk(self.apk)

    def test_rejects_library_with_wrong_elf_machine(self) -> None:
        write_apk(self.apk, wrong_abi="armeabi-v7a")
        with self.assertRaisesRegex(VerificationError, "ELF machine"):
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
