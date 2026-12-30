#!/bin/sh
set -eu

serial="${ANDROID_SERIAL:-emulator-5554}"

echo "Starting ADB server..."
adb start-server
echo "Connected Android devices:"
adb devices -l

if ! timeout 180s adb -s "$serial" wait-for-device; then
  echo "Emulator did not become available to ADB."
  adb devices -l || true
  adb logcat -d -t 300 || true
  exit 1
fi

# android-emulator-runner only invokes this script after sys.boot_completed=1.
# Keep a single defensive check rather than polling for boot a second time.
boot_state="$(adb -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
if [ "$boot_state" != "1" ]; then
  echo "Emulator runner started the test script before Android boot completed."
  adb devices -l || true
  adb logcat -d -t 500 || true
  exit 1
fi

echo "Emulator boot completed; running packaged libXray instrumentation tests."
cd native-android
./gradlew :app:connectedDebugAndroidTest --no-daemon --stacktrace
