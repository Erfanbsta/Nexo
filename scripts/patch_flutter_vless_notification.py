#!/usr/bin/env python3
"""Apply guarded Nexo title, profile and small-icon overrides to flutter_vless."""
from pathlib import Path
import sys

cache = Path.home() / ".pub-cache"
matches = list(cache.glob("**/flutter_vless_android/android/src/main/kotlin/**/XrayVPNService.kt"))
if not matches:
    matches = list(cache.glob("**/XrayVPNService.kt"))
if len(matches) != 1:
    raise SystemExit(
        "Expected exactly one flutter_vless Android VPN service source, "
        f"found {len(matches)}"
    )

path = matches[0]
source = path.read_text()

replacements = (
    (
        '.setContentTitle(current?.REMARK?.takeIf { it.isNotBlank() } ?: "VPN Service").setContentText(content)',
        '.setContentTitle("Nexo").setContentText(listOf(current?.REMARK?.takeIf { it.isNotBlank() }, content).filterNotNull().joinToString(" • "))',
        "notification title/profile",
    ),
    (
        '.setSmallIcon(current?.APPLICATION_ICON?.takeIf { it != 0 } ?: android.R.drawable.ic_dialog_info)',
        '.setSmallIcon(resources.getIdentifier("nexo_vpn_notification", "drawable", packageName).takeIf { it != 0 } ?: current?.APPLICATION_ICON?.takeIf { it != 0 } ?: android.R.drawable.ic_dialog_info)',
        "Nexo notification small icon",
    ),
)

changed = []
for old, new, label in replacements:
    if new in source:
        continue
    if old not in source:
        raise SystemExit(
            f"flutter_vless source did not match the expected upstream code for {label}; "
            "refusing an unsafe partial patch."
        )
    source = source.replace(old, new, 1)
    changed.append(label)

if changed:
    path.write_text(source)
    print(f"Patched {', '.join(changed)} in {path}")
else:
    print(f"Nexo notification customizations already applied in {path}")
