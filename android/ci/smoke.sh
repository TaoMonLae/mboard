#!/usr/bin/env bash
# Disposable emulator only. This replaces app data and switches the active IME.
set -euo pipefail
cd "$(dirname "$0")/.."
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 || { echo 'Requires a disposable emulator'; exit 1; }
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell pm clear org.eimg.mboard
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell ime enable org.eimg.mboard/.Keyboard
adb shell ime set org.eimg.mboard/.Keyboard
result=$(adb shell am instrument -w org.eimg.mboard.test/org.eimg.mboard.Smoke)
echo "$result"
grep -q 'smoke=PASS' <<< "$result"
grep -q 'INSTRUMENTATION_CODE: -1' <<< "$result"
