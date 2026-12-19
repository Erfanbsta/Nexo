#!/usr/bin/env python3
"""Configure Android VIEW intents for Nexo configuration share links."""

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
        actions = {
            item.get(f"{{{ANDROID_NS}}}name")
            for item in intent_filter.findall("action")
        }
        categories = {
            item.get(f"{{{ANDROID_NS}}}name")
            for item in intent_filter.findall("category")
        }
        if "android.intent.action.MAIN" in actions and "android.intent.category.LAUNCHER" in categories:
            launcher_activity = activity
            break
    if launcher_activity is not None:
        break

if launcher_activity is None:
    raise SystemExit("Could not find the generated Flutter launcher activity.")

launcher_activity.set(f"{{{ANDROID_NS}}}name", f"{namespace}.MainActivity")
launcher_activity.set(f"{{{ANDROID_NS}}}exported", "true")

schemes = ("vless", "vmess", "trojan", "ss", "socks", "hysteria2", "hy2")
existing = False
for intent_filter in launcher_activity.findall("intent-filter"):
    actions = {
        item.get(f"{{{ANDROID_NS}}}name")
        for item in intent_filter.findall("action")
    }
    categories = {
        item.get(f"{{{ANDROID_NS}}}name")
        for item in intent_filter.findall("category")
    }
    data_schemes = {
        item.get(f"{{{ANDROID_NS}}}scheme")
        for item in intent_filter.findall("data")
    }
    if (
        "android.intent.action.VIEW" in actions
        and "android.intent.category.BROWSABLE" in categories
        and set(schemes).issubset(data_schemes)
    ):
        existing = True
        break

if not existing:
    intent_filter = ET.SubElement(launcher_activity, "intent-filter")
    ET.SubElement(intent_filter, "action", {
        f"{{{ANDROID_NS}}}name": "android.intent.action.VIEW",
    })
    ET.SubElement(intent_filter, "category", {
        f"{{{ANDROID_NS}}}name": "android.intent.category.DEFAULT",
    })
    ET.SubElement(intent_filter, "category", {
        f"{{{ANDROID_NS}}}name": "android.intent.category.BROWSABLE",
    })
    for scheme in schemes:
        ET.SubElement(intent_filter, "data", {
            f"{{{ANDROID_NS}}}scheme": scheme,
        })

manifest_path.write_bytes(ET.tostring(root, encoding="utf-8", xml_declaration=True))

kotlin_path = Path("android/app/src/main/kotlin") / Path(*namespace.split(".")) / "MainActivity.kt"
kotlin_path.parent.mkdir(parents=True, exist_ok=True)
kotlin_path.write_text(f"""package {namespace}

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
        intent?.dataString?.let {{ link ->\n            if (link.length <= 2 * 1024 * 1024) pendingDeepLinks.add(link)\n        }}
        super.onCreate(savedInstanceState)
    }}

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {{
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            "nexo/camera_permission",
        ).setMethodCallHandler {{ call, result ->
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
        EventChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            "nexo/deep_link_events",
        ).setStreamHandler(object : EventChannel.StreamHandler {{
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
                // Delivered immediately to the active Flutter listener.
            }} else {{
                if (link.length <= 2 * 1024 * 1024 &&\n                    pendingDeepLinks.size < 5 && link !in pendingDeepLinks) {{
                    pendingDeepLinks.add(link)
                }}
            }}
        }}
    }}
}}
""", encoding="utf-8")

# Verify the resulting manifest and generated native entry point before CI proceeds.
verified = ET.fromstring(manifest_path.read_text(encoding="utf-8"))
verified_activity = next(
    (
        activity for activity in verified.find("application").findall("activity")
        if activity.get(f"{{{ANDROID_NS}}}name") == f"{namespace}.MainActivity"
    ),
    None,
)
if verified_activity is None or not kotlin_path.is_file():
    raise SystemExit("Deep-link activity registration was not written.")
verified_schemes = {
    item.get(f"{{{ANDROID_NS}}}scheme")
    for intent_filter in verified_activity.findall("intent-filter")
    for item in intent_filter.findall("data")
}
if not set(schemes).issubset(verified_schemes):
    raise SystemExit("Not all supported configuration schemes are registered.")

print("Configured Nexo Android deep links for supported VPN share schemes.")
