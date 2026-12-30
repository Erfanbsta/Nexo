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

booted=false
attempt=0
while [ "$attempt" -lt 120 ]; do
  attempt=$((attempt + 1))
  boot_state="$(adb -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
  if [ "$boot_state" = "1" ]; then
    booted=true
    break
  fi
  sleep 2
done

if [ "$booted" != true ]; then
  echo "Emulator did not report sys.boot_completed=1 within 240 seconds."
  adb devices -l || true
  adb logcat -d -t 500 || true
  exit 1
fi

echo "Emulator boot completed; running packaged libXray instrumentation tests."
adb -s "$serial" shell settings put global window_animation_scale 0
adb -s "$serial" shell settings put global transition_animation_scale 0
adb -s "$serial" shell settings put global animator_duration_scale 0

cd native-android
./gradlew :app:connectedDebugAndroidTest --no-daemon --stacktrace
