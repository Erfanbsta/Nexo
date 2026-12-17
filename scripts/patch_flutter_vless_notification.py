#!/usr/bin/env python3
"""Apply guarded Nexo branding to flutter_vless Android VPN notifications."""
from pathlib import Path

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

def replace_one(candidates, replacement, label):
    global source
    for old in candidates:
        if old in source:
            source = source.replace(old, replacement, 1)
            print(f"Patched {label}")
            return
        if replacement in source:
            print(f"Already patched {label}")
            return
    raise SystemExit(
        f"flutter_vless source did not match the expected upstream code for {label}; "
        "refusing an unsafe partial patch."
    )

# Keep the Android channel label branded as Nexo as well as the visible title.
replace_one(
    ['.createNotificationChannel(android.app.NotificationChannel(id, "VPN Service", android.app.NotificationManager.IMPORTANCE_LOW))'],
    '.createNotificationChannel(android.app.NotificationChannel(id, "Nexo VPN", android.app.NotificationManager.IMPORTANCE_LOW))',
    "notification channel name",
)

# The main notification line shows Nexo as its title and the selected profile
# as the primary content. The connection phase remains available as subtext.
replace_one(
    [
        '.setContentTitle(current?.REMARK?.takeIf { it.isNotBlank() } ?: "VPN Service").setContentText(content)',
        '.setContentTitle("Nexo").setContentText(listOf(current?.REMARK?.takeIf { it.isNotBlank() }, content).filterNotNull().joinToString(" • "))',
    ],
    '.setContentTitle("Nexo").setContentText(current?.REMARK?.takeIf { it.isNotBlank() } ?: content).setSubText(content)',
    "notification title and active profile",
)

# Use Nexo's generated monochrome glyph instead of Android's generic warning icon.
replace_one(
    [
        '.setSmallIcon(current?.APPLICATION_ICON?.takeIf { it != 0 } ?: android.R.drawable.ic_dialog_info)',
    ],
    '.setSmallIcon(resources.getIdentifier("nexo_vpn_notification", "drawable", packageName).takeIf { it != 0 } ?: current?.APPLICATION_ICON?.takeIf { it != 0 } ?: android.R.drawable.ic_dialog_info)',
    "Nexo notification small icon",
)

path.write_text(source)
print(f"Updated {path}")
