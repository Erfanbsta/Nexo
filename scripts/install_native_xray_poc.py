#!/usr/bin/env python3
"""Install the Phase 3 Kotlin runtime probe and strict Maven checksum pins."""

from pathlib import Path
import re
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

    # Flutter's generated Android app does not guarantee a JUnit dependency.
    # The Phase 3 JVM probe tests use JUnit 4 APIs, so install the exact test
    # dependency into the generated app module before Gradle compiles tests.
    app_gradle = ANDROID / "app/build.gradle.kts"
    gradle_content = app_gradle.read_text()
    junit_dependency = '    testImplementation("junit:junit:4.13.2")'
    if junit_dependency not in gradle_content:
        dependency_blocks = list(re.finditer(r"(?m)^dependencies\\s*\\{", gradle_content))
        if len(dependency_blocks) != 1:
            raise SystemExit(
                "Expected exactly one dependencies block in generated app/build.gradle.kts"
            )
        block = dependency_blocks[0]
        gradle_content = (
            gradle_content[:block.end()]
            + "\\n"
            + junit_dependency
            + gradle_content[block.end():]
        )
        app_gradle.write_text(gradle_content)

    if junit_dependency not in app_gradle.read_text():
        raise SystemExit("Failed to configure the JUnit 4 dependency for native Xray JVM tests")

    print("Installed isolated Kotlin Xray probe, JUnit test dependency and strict runtime pins.")


if __name__ == "__main__":
    main()
