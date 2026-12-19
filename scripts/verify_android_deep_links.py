#!/usr/bin/env python3
"""Verify Nexo deep-link schemes survived Android manifest merging."""

from pathlib import Path
import xml.etree.ElementTree as ET

ANDROID_NS = "http://schemas.android.com/apk/res/android"
EXPECTED_SCHEMES = {"vless", "vmess", "trojan", "ss", "socks", "hysteria2", "hy2"}

candidates = [
    path for path in Path("build/app").rglob("AndroidManifest.xml")
    if "debug" in str(path).lower()
    and ("merged_manifest" in str(path).lower()
         or "processDebugMainManifest" in str(path).lower())
]
if not candidates:
    raise SystemExit("Could not locate a merged debug manifest for deep-link verification.")

for manifest_path in candidates:
    root = ET.parse(manifest_path).getroot()
    application = root.find("application")
    if application is None:
        raise SystemExit(f"Application element missing in {manifest_path}")
    schemes = set()
    found_view_filter = False
    for activity in application.findall("activity"):
        for intent_filter in activity.findall("intent-filter"):
            actions = {
                item.get(f"{{{ANDROID_NS}}}name")
                for item in intent_filter.findall("action")
            }
            categories = {
                item.get(f"{{{ANDROID_NS}}}name")
                for item in intent_filter.findall("category")
            }
            if "android.intent.action.VIEW" in actions and "android.intent.category.BROWSABLE" in categories:
                found_view_filter = True
                schemes.update(
                    item.get(f"{{{ANDROID_NS}}}scheme")
                    for item in intent_filter.findall("data")
                )
    missing = EXPECTED_SCHEMES - schemes
    if not found_view_filter or missing:
        raise SystemExit(f"Deep-link VIEW filter or schemes missing in {manifest_path}: {sorted(missing)}")

print(f"Verified Android deep-link schemes in {len(candidates)} merged manifest(s).")
