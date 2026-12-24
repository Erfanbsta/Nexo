#!/usr/bin/env bash
# Fetches the pinned in-process Xray library and builds hev-socks5-tunnel for Android.
# Outputs are generated files and are not committed.
set -euo pipefail

XRAY_TAG="v26.12.22"
XRAY_SHA256="6dd2e2a0d7a07713790b96109020667594db920153c5a0e924a7dbfa166330e0"
HEV_COMMIT="74a76b9eca60f34b72f333f8664d353a0c9adf20" # hev-socks5-tunnel 2.21.0

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
app="$root/native-android/app"
ndk="${ANDROID_NDK_HOME:-${ANDROID_NDK_LATEST_HOME:?Set ANDROID_NDK_HOME}}"

mkdir -p "$app/libs"
curl -fsSL --retry 3 -o "$app/libs/libv2ray.aar" \
  "https://github.com/2dust/AndroidLibXrayLite/releases/download/$XRAY_TAG/libv2ray.aar"
echo "$XRAY_SHA256  $app/libs/libv2ray.aar" | sha256sum --check --strict

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
git clone -q https://github.com/heiher/hev-socks5-tunnel "$work/jni"
git -C "$work/jni" checkout -q "$HEV_COMMIT"
git -C "$work/jni" submodule update -q --init --recursive

# The JNI names must match com.nexo.nativeapp.tunnel.HevTunnel.
"$ndk/ndk-build" -j"$(nproc)" \
  NDK_PROJECT_PATH="$work" \
  APP_BUILD_SCRIPT="$work/jni/Android.mk" \
  NDK_APPLICATION_MK="$work/jni/Application.mk" \
  APP_PLATFORM=android-24 \
  APP_MODULES=hev-socks5-tunnel \
  NDK_LIBS_OUT="$app/hev-jni" \
  NDK_OUT="$work/obj" \
  "APP_CFLAGS=-O3 -DPKGNAME=com/nexo/nativeapp/tunnel -DCLSNAME=HevTunnel"

find "$app/hev-jni" -name '*.so' -print
