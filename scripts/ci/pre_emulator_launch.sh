#!/bin/sh
set -eu

android_home="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$android_home" ]; then
  echo "ANDROID_HOME/ANDROID_SDK_ROOT is not configured on the runner."
  exit 1
fi

echo "Runner storage before emulator launch:"
df -h / /home/runner /tmp "$android_home" 2>/dev/null || true
df -i / /home/runner /tmp 2>/dev/null || true

qemu="$android_home/emulator/qemu/linux-x86_64/qemu-system-x86_64"
if [ ! -x "$qemu" ]; then
  echo "Expected x86_64 QEMU binary was not found at $qemu"
  exit 1
fi

missing="$(ldd "$qemu" 2>&1 | grep 'not found' || true)"
if [ -n "$missing" ]; then
  echo "Android emulator is missing host shared libraries:"
  echo "$missing"
  exit 1
fi
