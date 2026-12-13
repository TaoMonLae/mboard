#!/usr/bin/env bash
# Optional large-model test. Requires a disposable emulator with 1.1 GB free.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') = 1 ]] || exit 1
archive=${1:?Path to the MBoard-English-Myanmar.zip release pack}
echo "9b504f46fc1b0661011b07fa09179a60c609f0940944e1a57a40d15393ff166d  $archive" | sha256sum -c -
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell run-as org.eimg.mboard mkdir -p cache
trap 'adb shell run-as org.eimg.mboard rm -f cache/mboard-public.zip' EXIT
echo "Sending verified pack to test cache"
adb shell -T 'run-as org.eimg.mboard tee cache/mboard-public.zip >/dev/null' < "$archive"
echo "Starting real model test"
result=$(adb shell am instrument -w -e suite translation org.eimg.mboard.test/org.eimg.mboard.Smoke)
echo "$result"
grep -q 'smoke=PASS' <<< "$result"
grep -q 'INSTRUMENTATION_CODE: -1' <<< "$result"
