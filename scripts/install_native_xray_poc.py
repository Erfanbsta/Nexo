#!/usr/bin/env python3
"""Install the Phase 3 Kotlin runtime probe and strict Maven checksum pins."""

from pathlib import Path
import shutil

ROOT = Path(__file__).resolve().parents[1]
ANDROID = ROOT / "android"
SOURCE = ROOT / "native/android-xray-poc/NativeXrayRuntimeProbe.kt"
TEST_SOURCE = ROOT / "native/android-xray-poc/NativeXrayRuntimeProbeTest.kt"
VERIFICATION = ROOT / "native/android-xray-poc/verification-metadata.xml"
KOTLIN_TARGET = (
    ANDROID
    / "app/src/main/kotlin/com/nexo/nexo_vpn/nativeengine/NativeXrayRuntimeProbe.kt"
)
TEST_TARGET = (
    ANDROID
    / "app/src/test/kotlin/com/nexo/nexo_vpn/nativeengine/NativeXrayRuntimeProbeTest.kt"
)
VERIFICATION_TARGET = ANDROID / "gradle/verification-metadata.xml"


def install(source: Path, target: Path) -> None:
    if not source.is_file():
        raise SystemExit(f"Required Phase 3 input is missing: {source.relative_to(ROOT)}")
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source, target)
    if target.read_bytes() != source.read_bytes():
        raise SystemExit(f"Failed to install Phase 3 input: {target}")


def main() -> None:
    if not (ANDROID / "app/build.gradle.kts").is_file():
        raise SystemExit("Generated Android app is missing; run flutter create first")
    install(SOURCE, KOTLIN_TARGET)
    install(TEST_SOURCE, TEST_TARGET)
    install(VERIFICATION, VERIFICATION_TARGET)
    print("Installed isolated Kotlin Xray probe and strict runtime dependency pins.")


if __name__ == "__main__":
    main()
