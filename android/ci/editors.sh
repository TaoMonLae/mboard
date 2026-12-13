#!/usr/bin/env bash
# Clears only test data on the named disposable emulator. No external keyboard apps.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ ${ANDROID_SERIAL:-} =~ ^emulator-[0-9]+$ && $(adb shell getprop ro.kernel.qemu | tr -d '\r') = 1 ]] || exit 1
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb install -r -t probe/build/outputs/apk/debug/probe-debug.apk
adb shell pm clear org.eimg.mboard
adb shell settings put secure show_ime_with_hard_keyboard 1
# Starting instrumentation kills the target process. Bind the IME inside the new process.
adb shell ime disable org.eimg.mboard/.Keyboard
adb shell ime enable org.eimg.mboard/.Keyboard
result=$(adb shell am instrument -w -e selectIme true -e suite editors org.eimg.mboard.test/org.eimg.mboard.Smoke)
echo "$result"
grep -q 'smoke=PASS' <<< "$result"
grep -q 'INSTRUMENTATION_CODE: -1' <<< "$result"
