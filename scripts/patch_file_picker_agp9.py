#!/usr/bin/env python3
"""Patch file_picker 11.0.3's AGP 9 Kotlin registration regression in CI.

Remove this workaround only after upgrading to a release whose Android
implementation correctly handles android.builtInKotlin=false and the generated
Android release-variant CI build passes without this patch.
"""
from pathlib import Path

EXPECTED_VERSION = "11.0.3"
cache = Path.home() / ".pub-cache" / "hosted" / "pub.dev"
matches = list(cache.glob(f"file_picker-{EXPECTED_VERSION}/android/build.gradle"))
if len(matches) != 1:
    raise SystemExit(
        f"Expected exactly one file_picker {EXPECTED_VERSION} Android Gradle file, "
        f"found {len(matches)}. Review the dependency version before changing this patch."
    )

path = matches[0]
source = path.read_text(encoding="utf-8")
conditional_plugin = """if (!isAgp9OrAbove) {
    apply plugin: 'org.jetbrains.kotlin.android'
}"""
unconditional_plugin = "apply plugin: 'org.jetbrains.kotlin.android'"
conditional_target = """    if (!isAgp9OrAbove) {
        kotlinOptions {
            jvmTarget = JavaVersion.VERSION_17.toString()
        }
    }"""
unconditional_target = """    kotlinOptions {
        jvmTarget = JavaVersion.VERSION_17.toString()
    }"""


def apply_exactly_once(source: str, conditional: str, unconditional: str, label: str) -> str:
    conditional_count = source.count(conditional)
    unconditional_count = source.count(unconditional)
    if conditional_count == 1 and unconditional_count == 0:
        return source.replace(conditional, unconditional, 1)
    if conditional_count == 0 and unconditional_count == 1:
        return source
    raise SystemExit(
        f"Unexpected {label} block in file_picker {EXPECTED_VERSION} "
        f"(conditional={conditional_count}, unconditional={unconditional_count}); "
        "refusing an ambiguous or unsafe patch."
    )


source = apply_exactly_once(source, conditional_plugin, unconditional_plugin, "Kotlin plugin")
source = apply_exactly_once(source, conditional_target, unconditional_target, "Kotlin JVM target")
if source.count(unconditional_plugin) != 1 or source.count(unconditional_target) != 1:
    raise SystemExit("file_picker AGP 9 patch verification failed.")
path.write_text(source, encoding="utf-8")
print(f"Verified AGP 9 Kotlin workaround for file_picker {EXPECTED_VERSION}: {path}")
