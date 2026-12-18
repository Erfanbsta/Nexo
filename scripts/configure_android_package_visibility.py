#!/usr/bin/env python3
"""Limit Android package visibility to apps exposed by the launcher."""

from pathlib import Path
import xml.etree.ElementTree as ET

ANDROID_NS = "http://schemas.android.com/apk/res/android"
TOOLS_NS = "http://schemas.android.com/tools"
QUERY_ALL_PACKAGES = "android.permission.QUERY_ALL_PACKAGES"
REQUEST_DELETE_PACKAGES = "android.permission.REQUEST_DELETE_PACKAGES"
CAMERA_PERMISSION = "android.permission.CAMERA"
REMOVED_PERMISSIONS = {QUERY_ALL_PACKAGES, REQUEST_DELETE_PACKAGES}
MAIN_ACTION = "android.intent.action.MAIN"
LAUNCHER_CATEGORY = "android.intent.category.LAUNCHER"

ET.register_namespace("android", ANDROID_NS)
ET.register_namespace("tools", TOOLS_NS)

manifest_path = Path("android/app/src/main/AndroidManifest.xml")
if not manifest_path.is_file():
    raise SystemExit(f"Android manifest not found: {manifest_path}")

root = ET.fromstring(manifest_path.read_text(encoding="utf-8"))
if root.tag != "manifest":
    raise SystemExit("Unexpected Android manifest root element.")

# installed_apps 2.2.1 declares QUERY_ALL_PACKAGES. Remove that broad
# permission at manifest merge time; the launcher intent query is sufficient
# for Split Tunnelling, which only lists launchable apps.
for tag in ("uses-permission", "uses-permission-sdk-23"):
    for permission in list(root.findall(tag)):
        if permission.get(f"{{{ANDROID_NS}}}name") in REMOVED_PERMISSIONS:
            root.remove(permission)

camera_permission = next(
    (permission for permission in root.findall("uses-permission")
     if permission.get(f"{{{ANDROID_NS}}}name") == CAMERA_PERMISSION),
    None,
)
if camera_permission is None:
    camera_element = ET.Element(
        "uses-permission",
        {f"{{{ANDROID_NS}}}name": CAMERA_PERMISSION},
    )
    application = root.find("application")
    insert_at = list(root).index(application) if application is not None else len(root)
    root.insert(insert_at, camera_element)

for permission_name in REMOVED_PERMISSIONS:
    removal = next(
        (
            permission
            for permission in root.findall("uses-permission")
            if permission.get(f"{{{ANDROID_NS}}}name") == permission_name
            and permission.get(f"{{{TOOLS_NS}}}node") == "remove"
        ),
        None,
    )
    if removal is None:
        ET.SubElement(
            root,
            "uses-permission",
            {
                f"{{{ANDROID_NS}}}name": permission_name,
                f"{{{TOOLS_NS}}}node": "remove",
            },
        )

queries = root.find("queries")
if queries is None:
    queries = ET.Element("queries")
    application = root.find("application")
    insert_at = list(root).index(application) if application is not None else len(root)
    root.insert(insert_at, queries)

has_launcher_query = False
for intent in queries.findall("intent"):
    action = intent.find("action")
    category = intent.find("category")
    if (
        action is not None
        and category is not None
        and action.get(f"{{{ANDROID_NS}}}name") == MAIN_ACTION
        and category.get(f"{{{ANDROID_NS}}}name") == LAUNCHER_CATEGORY
    ):
        has_launcher_query = True
        break

if not has_launcher_query:
    intent = ET.SubElement(queries, "intent")
    ET.SubElement(intent, "action", {f"{{{ANDROID_NS}}}name": MAIN_ACTION})
    ET.SubElement(intent, "category", {f"{{{ANDROID_NS}}}name": LAUNCHER_CATEGORY})

manifest_path.write_bytes(
    ET.tostring(root, encoding="utf-8", xml_declaration=True)
)

verified = ET.fromstring(manifest_path.read_text(encoding="utf-8"))
remove_directive = all(
    any(
        permission.get(f"{{{ANDROID_NS}}}name") == permission_name
        and permission.get(f"{{{TOOLS_NS}}}node") == "remove"
        for permission in verified.findall("uses-permission")
    )
    for permission_name in REMOVED_PERMISSIONS
)
queries = verified.find("queries")
launcher_visible = False
if queries is not None:
    for intent in queries.findall("intent"):
        action = intent.find("action")
        category = intent.find("category")
        if (
            action is not None
            and category is not None
            and action.get(f"{{{ANDROID_NS}}}name") == MAIN_ACTION
            and category.get(f"{{{ANDROID_NS}}}name") == LAUNCHER_CATEGORY
        ):
            launcher_visible = True
            break

camera_declared = any(
    permission.get(f"{{{ANDROID_NS}}}name") == CAMERA_PERMISSION
    for permission in verified.findall("uses-permission")
)
if not remove_directive or not launcher_visible or not camera_declared:
    raise SystemExit("Could not configure launcher visibility and QR scanner camera permission.")

print("Configured launcher-only package visibility and camera access for QR scanning.")
