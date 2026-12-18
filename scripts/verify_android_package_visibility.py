#!/usr/bin/env python3
"""Assert that the merged debug manifest exposes launcher apps only."""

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

# Gradle/AGP versions vary the intermediates directory layout. Search the
# generated Android project rather than hard-coding one app/build location.
candidates = [
    path
    for path in Path("build/app").rglob("AndroidManifest.xml")
    if "debug" in str(path).lower()
    and ("merged_manifest" in str(path).lower()
         or "processDebugMainManifest" in str(path).lower())
]
if not candidates:
    raise SystemExit(
        "Could not locate the merged debug manifest under build/app. "
        "Check the Gradle manifest task output before changing this assertion."
    )

for manifest_path in candidates:
    root = ET.parse(manifest_path).getroot()
    for tag in ("uses-permission", "uses-permission-sdk-23"):
        for permission in root.findall(tag):
            if permission.get(f"{{{ANDROID_NS}}}name") in REMOVED_PERMISSIONS:
                raise SystemExit(
                    f"Broad package visibility permission remains in {manifest_path}"
                )

    camera_declared = any(
        permission.get(f"{{{ANDROID_NS}}}name") == CAMERA_PERMISSION
        for permission in root.findall("uses-permission")
    )
    if not camera_declared:
        raise SystemExit(f"Camera permission is missing from {manifest_path}")

    queries = root.find("queries")
    if queries is None:
        raise SystemExit(f"Launcher <queries> block is missing in {manifest_path}")

    launcher_visible = any(
        intent.find("action") is not None
        and intent.find("category") is not None
        and intent.find("action").get(f"{{{ANDROID_NS}}}name") == MAIN_ACTION
        and intent.find("category").get(f"{{{ANDROID_NS}}}name") == LAUNCHER_CATEGORY
        for intent in queries.findall("intent")
    )
    if not launcher_visible:
        raise SystemExit(f"Launcher intent query is missing in {manifest_path}")

print(f"Verified launcher-only package visibility and QR scanner camera permission in {len(candidates)} merged manifest(s).")
