#!/usr/bin/env python3
"""Guard the repository's Native Android-only source/build boundary."""

from __future__ import annotations

import subprocess
import sys
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
FORBIDDEN_NAMES = {
    ".metadata",
    ".packages",
    ".flutter-plugins",
    ".flutter-plugins-dependencies",
    "pubspec.yaml",
    "pubspec.lock",
}
FORBIDDEN_ROOT_DIRS = {"lib", "android"}
FLUTTER_COMMAND = re.compile(
    r"(?im)^\s*(?:flutter\s+(?:pub|analyze|test|build|create)|"
    r"dart\s+(?:format|run|analyze|test))\b"
)


def main() -> int:
    try:
        tracked = subprocess.run(
            ["git", "ls-files", "-z"],
            cwd=ROOT,
            check=True,
            capture_output=True,
        ).stdout.decode("utf-8").split("\0")
    except (OSError, subprocess.CalledProcessError) as error:
        print(f"Native-only repository check could not inspect Git files: {error}", file=sys.stderr)
        return 2

    tracked = [item for item in tracked if item]
    violations: list[str] = []

    for item in tracked:
        path = Path(item)
        if path.suffix.lower() == ".dart":
            violations.append(f"Dart source: {item}")
        if path.name in FORBIDDEN_NAMES:
            violations.append(f"Flutter/Dart project metadata: {item}")
        if len(path.parts) > 1 and path.parts[0] in FORBIDDEN_ROOT_DIRS:
            violations.append(f"Legacy Flutter project directory: {item}")

    workflow_dir = ROOT / ".github" / "workflows"
    if workflow_dir.exists():
        for workflow in sorted(workflow_dir.glob("*.yml")) + sorted(workflow_dir.glob("*.yaml")):
            content = workflow.read_text(encoding="utf-8")
            if FLUTTER_COMMAND.search(content):
                violations.append(f"Flutter/Dart build command in workflow: {workflow.relative_to(ROOT)}")

    if violations:
        print("Native-only repository check FAILED:")
        for violation in violations:
            print(f" - {violation}")
        return 1

    print(
        "Native-only repository check passed: "
        f"{len(tracked)} tracked files; no Dart sources, Flutter manifests, "
        "legacy Flutter project directories, or Flutter/Dart workflow commands."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
