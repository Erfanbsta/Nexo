#!/usr/bin/env python3
"""Verify Native Android deep-link declarations in the merged debug manifest."""

from pathlib import Path
import xml.etree.ElementTree as ET

ANDROID_NS = "http://schemas.android.com/apk/res/android"
EXPECTED_SCHEMES = {"vless", "vmess", "trojan", "ss", "socks", "socks5", "hysteria2", "hy2", "wireguard", "wg", "masque", "masterdns"}
BUILD_ROOT = Path("native-android/app/build/intermediates")


def merged_debug_manifests() -> list[Path]:
    if not BUILD_ROOT.is_dir():
        return []
    return sorted(
        path for path in BUILD_ROOT.rglob("AndroidManifest.xml")
        if "debug" in path.as_posix().lower()
        and any(
            marker in path.as_posix().lower()
            for marker in ("merged_manifest", "merged_manifests", "processdebugmainmanifest")
        )
    )


def verify_manifest(path: Path) -> None:
    root = ET.parse(path).getroot()
    application = root.find("application")
    if application is None:
        raise ValueError(f"Application element missing in {path}")

    for activity in application.findall("activity"):
        has_launcher = any(
            "android.intent.action.MAIN" in {
                item.get(f"{{{ANDROID_NS}}}name") for item in intent.findall("action")
            }
            and "android.intent.category.LAUNCHER" in {
                item.get(f"{{{ANDROID_NS}}}name") for item in intent.findall("category")
            }
            for intent in activity.findall("intent-filter")
        )
        if not has_launcher:
            continue

        schemes: set[str] = set()
        has_browsable_view = False
        for intent in activity.findall("intent-filter"):
            actions = {
                item.get(f"{{{ANDROID_NS}}}name") for item in intent.findall("action")
            }
            categories = {
                item.get(f"{{{ANDROID_NS}}}name") for item in intent.findall("category")
            }
            if (
                "android.intent.action.VIEW" in actions
                and "android.intent.category.BROWSABLE" in categories
            ):
                has_browsable_view = True
                schemes.update(
                    item.get(f"{{{ANDROID_NS}}}scheme")
                    for item in intent.findall("data")
                    if item.get(f"{{{ANDROID_NS}}}scheme")
                )
        missing = EXPECTED_SCHEMES - schemes
        if has_browsable_view and not missing:
            return
        raise ValueError(
            f"Launcher activity deep-link filter is incomplete in {path}; "
            f"missing schemes: {sorted(missing)}"
        )

    raise ValueError(f"Launcher activity is missing from merged manifest: {path}")


def main() -> int:
    candidates = merged_debug_manifests()
    if not candidates:
        raise SystemExit(
            f"Could not locate a merged debug manifest under {BUILD_ROOT}. "
            "Inspect the AGP manifest-merger output before changing this check."
        )
    for manifest in candidates:
        verify_manifest(manifest)
    print(
        f"Verified {len(candidates)} merged Native debug manifest(s) "
        f"with schemes: {', '.join(sorted(EXPECTED_SCHEMES))}."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
