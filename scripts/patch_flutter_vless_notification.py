#!/usr/bin/env python3
"""Apply a guarded Nexo notification customization to flutter_vless's Android service."""
from pathlib import Path
import sys

matches = list(Path.home().joinpath(".pub-cache").glob("**/flutter_vless_android/android/src/main/kotlin/**/XrayVPNService.kt"))
if not matches:
    matches = list(Path.home().joinpath(".pub-cache").glob("**/XrayVPNService.kt"))
if len(matches) != 1:
    raise SystemExit(f"Expected exactly one flutter_vless Android VPN service source, found {len(matches)}")

path = matches[0]
source = path.read_text()
old = '.setContentTitle(current?.REMARK?.takeIf { it.isNotBlank() } ?: "VPN Service").setContentText(content)'
new = '.setContentTitle("Nexo").setContentText(listOf(current?.REMARK?.takeIf { it.isNotBlank() }, content).filterNotNull().joinToString(" • "))'
if new in source:
    print("Nexo notification customization already applied.")
    sys.exit(0)
if old not in source:
    raise SystemExit("flutter_vless notification source did not match the expected upstream code; refusing an unsafe patch.")
path.write_text(source.replace(old, new, 1))
print(f"Patched Android VPN notification title/body in {path}")
