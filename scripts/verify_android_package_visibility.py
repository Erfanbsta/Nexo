#!/usr/bin/env python3
"""Assert that the merged debug manifest exposes launcher apps only."""

from pathlib import Path
import xml.etree.ElementTree as ET

ANDROID_NS = "http://schemas.android.com/apk/res/android"
QUERY_ALL_PACKAGES = "android.permission.QUERY_ALL_PACKAGES"
REQUEST_DELETE_PACKAGES = "android.permission.REQUEST_DELETE_PACKAGES"
REMOVED_PERMISSIONS = {QUERY_ALL_PACKAGES, REQUEST_DELETE_PACKAGES}
MAIN_ACTION = "android.intent.action.MAIN"
LAUNCHER_CATEGORY = "android.intent.category.LAUNCHER"

intermediates = Path("android/app/build/intermediates")
if not intermediates.is_dir():
    raise SystemExit("Android Gradle intermediates were not generated.")

candidates = [
    path
    for path in intermediates.rglob("AndroidManifest.xml")
    if "merged_manifest" in str(path).lower()
    and "debug" in path.parts
]
if not candidates:
    raise SystemExit("Could not find the merged debug Android manifest.")

for manifest_path in candidates:
    root = ET.parse(manifest_path).getroot()
    for tag in ("uses-permission", "uses-permission-sdk-23"):
        for permission in root.findall(tag):
            if permission.get(f"{{{ANDROID_NS}}}name") in REMOVED_PERMISSIONS:
                raise SystemExit(
                    f"Broad package visibility permission remains in {manifest_path}"
                )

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

print(f"Verified launcher-only package visibility in {len(candidates)} merged manifest(s).")
