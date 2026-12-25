#!/usr/bin/env python3
"""Verify Native Android package visibility and privacy-sensitive manifest flags."""

from pathlib import Path
import xml.etree.ElementTree as ET

ANDROID_NS = "http://schemas.android.com/apk/res/android"
REMOVED_PERMISSIONS = {
    "android.permission.QUERY_ALL_PACKAGES",
    "android.permission.REQUEST_DELETE_PACKAGES",
}
CAMERA_PERMISSION = "android.permission.CAMERA"
MAIN_ACTION = "android.intent.action.MAIN"
LAUNCHER_CATEGORY = "android.intent.category.LAUNCHER"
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
    for tag in ("uses-permission", "uses-permission-sdk-23"):
        for permission in root.findall(tag):
            name = permission.get(f"{{{ANDROID_NS}}}name")
            if name in REMOVED_PERMISSIONS:
                raise ValueError(f"Broad package visibility permission {name} remains in {path}")
            if name == CAMERA_PERMISSION:
                raise ValueError(
                    f"Unexpected {CAMERA_PERMISSION} permission: delegated Google Code Scanner must not require app camera permission in {path}"
                )

    application = root.find("application")
    if application is None:
        raise ValueError(f"Application element missing in {path}")
    if application.get(f"{{{ANDROID_NS}}}allowBackup", "true").lower() != "false":
        raise ValueError(f"Application backup must remain disabled in {path}")
    if application.get(f"{{{ANDROID_NS}}}usesCleartextTraffic", "false").lower() == "true":
        raise ValueError(f"Cleartext network traffic must remain disabled in {path}")

    queries = root.find("queries")
    if queries is None:
        raise ValueError(f"Launcher <queries> block is missing in {path}")
    launcher_visible = any(
        intent.find("action") is not None
        and intent.find("category") is not None
        and intent.find("action").get(f"{{{ANDROID_NS}}}name") == MAIN_ACTION
        and intent.find("category").get(f"{{{ANDROID_NS}}}name") == LAUNCHER_CATEGORY
        for intent in queries.findall("intent")
    )
    if not launcher_visible:
        raise ValueError(f"Launcher-only package visibility query is missing in {path}")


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
        f"Verified {len(candidates)} merged Native debug manifest(s): "
        "launcher-only package visibility, no broad/camera permissions, "
        "backup disabled and cleartext traffic disabled."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
