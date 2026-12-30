#!/usr/bin/env python3
"""Unit tests for Native Android merged-manifest verification scripts."""

import tempfile
import unittest
from pathlib import Path
import xml.etree.ElementTree as ET

from verify_android_deep_links import EXPECTED_SCHEMES, verify_manifest as verify_deep_links
from verify_android_package_visibility import verify_manifest as verify_visibility

ANDROID_NS = "http://schemas.android.com/apk/res/android"
A = f"{{{ANDROID_NS}}}"


def write_manifest(directory: str, *, schemes=None, permissions=(), allow_backup="false") -> Path:
    root = ET.Element("manifest")
    for permission in permissions:
        ET.SubElement(root, "uses-permission", {A + "name": permission})
    queries = ET.SubElement(root, "queries")
    intent = ET.SubElement(queries, "intent")
    ET.SubElement(intent, "action", {A + "name": "android.intent.action.MAIN"})
    ET.SubElement(intent, "category", {A + "name": "android.intent.category.LAUNCHER"})
    application = ET.SubElement(root, "application", {A + "allowBackup": allow_backup})
    activity = ET.SubElement(application, "activity", {A + "name": ".MainActivity"})
    launcher = ET.SubElement(activity, "intent-filter")
    ET.SubElement(launcher, "action", {A + "name": "android.intent.action.MAIN"})
    ET.SubElement(launcher, "category", {A + "name": "android.intent.category.LAUNCHER"})
    view = ET.SubElement(activity, "intent-filter")
    ET.SubElement(view, "action", {A + "name": "android.intent.action.VIEW"})
    ET.SubElement(view, "category", {A + "name": "android.intent.category.DEFAULT"})
    ET.SubElement(view, "category", {A + "name": "android.intent.category.BROWSABLE"})
    for scheme in (EXPECTED_SCHEMES if schemes is None else schemes):
        ET.SubElement(view, "data", {A + "scheme": scheme})
    path = Path(directory) / "AndroidManifest.xml"
    ET.ElementTree(root).write(path, encoding="utf-8", xml_declaration=True)
    return path


class NativeManifestVerifierTest(unittest.TestCase):
    def test_accepts_current_supported_deep_link_schemes(self):
        with tempfile.TemporaryDirectory() as directory:
            verify_deep_links(write_manifest(directory))

    def test_accepts_hysteria2_deep_link_schemes(self):
        with tempfile.TemporaryDirectory() as directory:
            verify_deep_links(write_manifest(directory, schemes=EXPECTED_SCHEMES))

    def test_rejects_missing_hysteria2_deep_link_scheme(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(ValueError, "missing schemes"):
                verify_deep_links(write_manifest(directory, schemes=EXPECTED_SCHEMES - {"hy2"}))

    def test_accepts_launcher_only_visibility_without_camera_permission(self):
        with tempfile.TemporaryDirectory() as directory:
            verify_visibility(write_manifest(directory))

    def test_rejects_broad_package_visibility_permission(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(ValueError, "QUERY_ALL_PACKAGES"):
                verify_visibility(write_manifest(
                    directory,
                    permissions=("android.permission.QUERY_ALL_PACKAGES",),
                ))

    def test_rejects_app_camera_permission_for_delegated_scanner(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(ValueError, "CAMERA"):
                verify_visibility(write_manifest(
                    directory,
                    permissions=("android.permission.CAMERA",),
                ))

    def test_rejects_enabled_application_backup(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(ValueError, "backup"):
                verify_visibility(write_manifest(directory, allow_backup="true"))


if __name__ == "__main__":
    unittest.main()
