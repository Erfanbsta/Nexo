#!/usr/bin/env python3
"""Patch file_picker 11.0.3's AGP 9 Kotlin registration regression in CI.

Remove this workaround only after upgrading to a release whose Android
implementation correctly handles android.builtInKotlin=false and the generated
Android release-variant CI build passes without this patch.
"""
from pathlib import Path
import re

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
conditional_target = """    if (!isAgp9OrAbove) {
        kotlinOptions {
            jvmTarget = JavaVersion.VERSION_17.toString()
        }
    }"""
unconditional_plugin = "apply plugin: 'org.jetbrains.kotlin.android'"
unconditional_target = """    kotlinOptions {
        jvmTarget = JavaVersion.VERSION_17.toString()
    }"""


def exact_unconditional_plugin_count(text: str) -> int:
    return len(re.findall(r"(?m)^apply plugin: 'org\.jetbrains\.kotlin\.android'$", text))


def exact_unconditional_target_count(text: str) -> int:
    pattern = (
        r"(?m)^    kotlinOptions \{\n"
        r"        jvmTarget = JavaVersion\.VERSION_17\.toString\(\)\n"
        r"    \}$"
    )
    return len(re.findall(pattern, text))


plugin_conditional_count = source.count(conditional_plugin)
plugin_unconditional_count = exact_unconditional_plugin_count(source)
if plugin_conditional_count == 1 and plugin_unconditional_count == 0:
    source = source.replace(conditional_plugin, unconditional_plugin, 1)
elif plugin_conditional_count != 0 or plugin_unconditional_count != 1:
    raise SystemExit(
        "Unexpected file_picker Kotlin plugin block "
        f"(conditional={plugin_conditional_count}, unconditional={plugin_unconditional_count}); "
        "refusing an ambiguous or unsafe patch."
    )

target_conditional_count = source.count(conditional_target)
target_unconditional_count = exact_unconditional_target_count(source)
if target_conditional_count == 1 and target_unconditional_count == 0:
    source = source.replace(conditional_target, unconditional_target, 1)
elif target_conditional_count != 0 or target_unconditional_count != 1:
    raise SystemExit(
        "Unexpected file_picker Kotlin JVM target block "
        f"(conditional={target_conditional_count}, unconditional={target_unconditional_count}); "
        "refusing an ambiguous or unsafe patch."
    )

if exact_unconditional_plugin_count(source) != 1 or exact_unconditional_target_count(source) != 1:
    raise SystemExit("file_picker AGP 9 patch verification failed.")
path.write_text(source, encoding="utf-8")
print(f"Verified AGP 9 Kotlin workaround for file_picker {EXPECTED_VERSION}: {path}")
