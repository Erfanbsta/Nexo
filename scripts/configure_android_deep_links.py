#!/usr/bin/env python3
"""Configure Android share-link intents without overwriting unexpected native edits.

Only Flutter's known generated MainActivity template is transformed. Re-running
the script on its own output is a no-op; unknown/custom content fails loudly.
"""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ANDROID_NS = "http://schemas.android.com/apk/res/android"
ET.register_namespace("android", ANDROID_NS)
manifest_path = Path("android/app/src/main/AndroidManifest.xml")
gradle_path = Path("android/app/build.gradle.kts")
if not manifest_path.is_file() or not gradle_path.is_file():
    raise SystemExit("Generated Android manifest or Gradle file is missing.")

gradle = gradle_path.read_text(encoding="utf-8")
namespace_match = re.search(r'namespace\s*=\s*"([^"]+)"', gradle)
if namespace_match is None:
    raise SystemExit("Could not determine Android namespace for MainActivity.")
namespace = namespace_match.group(1)
root = ET.fromstring(manifest_path.read_text(encoding="utf-8"))
application = root.find("application")
if application is None:
    raise SystemExit("Android manifest has no application element.")

launcher_activity = None
for activity in application.findall("activity"):
    for intent_filter in activity.findall("intent-filter"):
        actions = {item.get(f"{{{ANDROID_NS}}}name") for item in intent_filter.findall("action")}
        categories = {item.get(f"{{{ANDROID_NS}}}name") for item in intent_filter.findall("category")}
        if "android.intent.action.MAIN" in actions and "android.intent.category.LAUNCHER" in categories:
            launcher_activity = activity
            break
    if launcher_activity is not None:
        break
if launcher_activity is None:
    raise SystemExit("Could not find the generated Flutter launcher activity.")

activity_name = launcher_activity.get(f"{{{ANDROID_NS}}}name")
allowed_names = {None, ".MainActivity", "MainActivity", f"{namespace}.MainActivity",
                 "io.flutter.embedding.android.FlutterActivity"}
if activity_name not in allowed_names:
    raise SystemExit(f"Unexpected launcher activity {activity_name!r}; refusing to replace custom Android code.")
launcher_activity.set(f"{{{ANDROID_NS}}}name", f"{namespace}.MainActivity")
launcher_activity.set(f"{{{ANDROID_NS}}}exported", "true")

schemes = ("vless", "vmess", "trojan", "ss", "socks", "hysteria2", "hy2")
matching_filters = []
for intent_filter in launcher_activity.findall("intent-filter"):
    actions = {item.get(f"{{{ANDROID_NS}}}name") for item in intent_filter.findall("action")}
    categories = {item.get(f"{{{ANDROID_NS}}}name") for item in intent_filter.findall("category")}
    if "android.intent.action.VIEW" in actions and "android.intent.category.BROWSABLE" in categories:
        matching_filters.append(intent_filter)

if matching_filters:
    target_filter = matching_filters[0]
    categories = {item.get(f"{{{ANDROID_NS}}}name") for item in target_filter.findall("category")}
    if "android.intent.category.DEFAULT" not in categories:
        ET.SubElement(target_filter, "category", {f"{{{ANDROID_NS}}}name": "android.intent.category.DEFAULT"})
    registered = {
        item.get(f"{{{ANDROID_NS}}}scheme")
        for existing_filter in matching_filters
        for item in existing_filter.findall("data")
    }
    for scheme in schemes:
        if scheme not in registered:
            ET.SubElement(target_filter, "data", {f"{{{ANDROID_NS}}}scheme": scheme})
else:
    intent_filter = ET.SubElement(launcher_activity, "intent-filter")
    ET.SubElement(intent_filter, "action", {f"{{{ANDROID_NS}}}name": "android.intent.action.VIEW"})
    ET.SubElement(intent_filter, "category", {f"{{{ANDROID_NS}}}name": "android.intent.category.DEFAULT"})
    ET.SubElement(intent_filter, "category", {f"{{{ANDROID_NS}}}name": "android.intent.category.BROWSABLE"})
    for scheme in schemes:
        ET.SubElement(intent_filter, "data", {f"{{{ANDROID_NS}}}scheme": scheme})

manifest_bytes = ET.tostring(root, encoding="utf-8", xml_declaration=True)

kotlin_path = Path("android/app/src/main/kotlin") / Path(*namespace.split(".")) / "MainActivity.kt"
if not kotlin_path.is_file():
    raise SystemExit(f"Generated MainActivity is missing: {kotlin_path}")
generated_template = f"""package {namespace}

import io.flutter.embedding.android.FlutterActivity

class MainActivity : FlutterActivity()
"""
managed_source = f"""// NEXO_MANAGED_DEEP_LINK_MAIN_ACTIVITY
package {namespace}

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.os.Handler
import android.os.Looper
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {{
    private var deepLinkSink: EventChannel.EventSink? = null
    private val pendingDeepLinks = mutableListOf<String>()

    override fun onCreate(savedInstanceState: android.os.Bundle?) {{
        intent?.dataString?.let {{ link ->
            if (link.length <= 2 * 1024 * 1024) pendingDeepLinks.add(link)
        }}
        super.onCreate(savedInstanceState)
    }}

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {{
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "nexo/camera_permission")
            .setMethodCallHandler {{ call, result ->
                if (call.method == "openAppSettings") {{
                    val settingsIntent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName"),
                    )
                    settingsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(settingsIntent)
                    result.success(true)
                }} else {{
                    result.notImplemented()
                }}
            }}
        EventChannel(flutterEngine.dartExecutor.binaryMessenger, "nexo/deep_link_events")
            .setStreamHandler(object : EventChannel.StreamHandler {{
                override fun onListen(arguments: Any?, events: EventChannel.EventSink?) {{
                    deepLinkSink = events
                    Handler(Looper.getMainLooper()).post {{
                        val sink = deepLinkSink
                        if (sink != null && pendingDeepLinks.isNotEmpty()) {{
                            pendingDeepLinks.toList().forEach(sink::success)
                            pendingDeepLinks.clear()
                        }}
                    }}
                }}

                override fun onCancel(arguments: Any?) {{
                    deepLinkSink = null
                }}
            }})
    }}

    override fun onNewIntent(intent: Intent) {{
        super.onNewIntent(intent)
        setIntent(intent)
        intent.dataString?.let {{ link ->
            val sink = deepLinkSink
            if (sink != null) {{
                sink.success(link)
            }} else if (link.length <= 2 * 1024 * 1024 &&
                pendingDeepLinks.size < 5 && link !in pendingDeepLinks) {{
                pendingDeepLinks.add(link)
            }}
        }}
    }}
}}
"""
current = kotlin_path.read_text(encoding="utf-8").replace("\r\n", "\n")
write_managed_source = False
if current == managed_source:
    pass
elif current.strip() == generated_template.strip():
    write_managed_source = True
else:
    raise SystemExit(
        f"Unexpected MainActivity content at {kotlin_path}; "
        "refusing to overwrite custom or modified native code."
    )

verified = ET.fromstring(manifest_bytes)
verified_app = verified.find("application")
if verified_app is None:
    raise SystemExit("Android manifest application element disappeared.")
verified_activity = next(
    (a for a in verified_app.findall("activity")
     if a.get(f"{{{ANDROID_NS}}}name") == f"{namespace}.MainActivity"),
    None,
)
if verified_activity is None:
    raise SystemExit("Deep-link MainActivity registration was not written.")
registered_schemes = {
    item.get(f"{{{ANDROID_NS}}}scheme")
    for intent_filter in verified_activity.findall("intent-filter")
    for item in intent_filter.findall("data")
}
if not set(schemes).issubset(registered_schemes):
    raise SystemExit("Not all supported configuration schemes are registered.")
final_source = managed_source if write_managed_source else current
if not all(marker in final_source for marker in (
    "// NEXO_MANAGED_DEEP_LINK_MAIN_ACTIVITY",
    "nexo/deep_link_events",
    "nexo/camera_permission",
    "override fun onNewIntent",
)):
    raise SystemExit("MainActivity deep-link integration failed verification.")
# All preconditions have passed; only now mutate the generated native files.
if write_managed_source:
    kotlin_path.write_text(managed_source, encoding="utf-8")
manifest_path.write_bytes(manifest_bytes)
print("Configured and verified Nexo Android deep links.")
