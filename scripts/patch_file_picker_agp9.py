#!/usr/bin/env python3
"""Patch file_picker 11.0.3's AGP 9 Kotlin registration regression in CI.

Flutter currently generates android.builtInKotlin=false for compatibility.
file_picker 11.0.1–11.0.3 incorrectly infers built-in Kotlin from AGP >= 9
and skips applying the Kotlin Gradle Plugin, so its Kotlin plugin class is
never compiled even though GeneratedPluginRegistrant references it.
"""
from pathlib import Path

cache = Path.home() / ".pub-cache" / "hosted" / "pub.dev"
matches = list(cache.glob("file_picker-11.0.3/android/build.gradle"))
if len(matches) != 1:
    raise SystemExit(
        "Expected exactly one file_picker 11.0.3 Android Gradle file, "
        f"found {len(matches)}. Review the dependency version before changing this patch."
    )

path = matches[0]
source = path.read_text()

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

if conditional_plugin in source:
    source = source.replace(conditional_plugin, unconditional_plugin, 1)
elif unconditional_plugin not in source:
    raise SystemExit("Unexpected file_picker Kotlin plugin block; refusing an unsafe patch.")

if conditional_target in source:
    source = source.replace(conditional_target, unconditional_target, 1)
elif unconditional_target not in source:
    raise SystemExit("Unexpected file_picker Kotlin JVM target block; refusing an unsafe patch.")

if conditional_plugin in source or conditional_target in source:
    raise SystemExit("file_picker AGP 9 patch was incomplete.")

path.write_text(source)
print(f"Patched AGP 9 Kotlin compilation for {path}")
