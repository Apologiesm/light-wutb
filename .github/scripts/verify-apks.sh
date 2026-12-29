#!/usr/bin/env bash
set -euo pipefail

APK_DIR="android/app/build/outputs/apk/release"
ABIS=(arm64-v8a armeabi-v7a x86_64 x86)

for abi in "${ABIS[@]}"; do
  apk="$APK_DIR/app-${abi}-release.apk"
  if [ ! -f "$apk" ]; then
    echo "FAIL: missing APK $apk"
    exit 1
  fi
  echo "== $apk =="
  if ! unzip -l "$apk" | grep -qE "lib/${abi}/liblight_wutb_adblock\.so"; then
    echo "FAIL: lib/${abi}/liblight_wutb_adblock.so is missing from $apk"
    unzip -l "$apk"
    exit 1
  fi
  unzip -l "$apk" | grep -E "lib/${abi}/liblight_wutb_adblock\.so"
done

UNIVERSAL="$APK_DIR/app-universal-release.apk"
if [ ! -f "$UNIVERSAL" ]; then
  echo "FAIL: missing APK $UNIVERSAL"
  exit 1
fi
echo "== $UNIVERSAL =="
for abi in "${ABIS[@]}"; do
  if ! unzip -l "$UNIVERSAL" | grep -qE "lib/${abi}/liblight_wutb_adblock\.so"; then
    echo "FAIL: lib/${abi}/liblight_wutb_adblock.so is missing from the universal APK"
    unzip -l "$UNIVERSAL"
    exit 1
  fi
  unzip -l "$UNIVERSAL" | grep -E "lib/${abi}/liblight_wutb_adblock\.so"
done

echo "PASS: all 4 ABI native libraries are packed in the per-ABI and universal APKs"