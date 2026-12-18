#!/usr/bin/env bash
# Disposable emulator only. This replaces app data and switches the active IME.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ ${ANDROID_SERIAL:-} =~ ^emulator-[0-9]+$ && $(adb shell getprop ro.kernel.qemu | tr -d '\r') = 1 ]] || {
    echo 'Name a disposable emulator with ANDROID_SERIAL' >&2
    exit 1
}
suite=${1:-smoke}
case "$suite" in
    smoke|assist|editing|reader|aloud|systemVoice|missingVoice|recordings|saved) ;;
    voices)
        folder=$(realpath "${2:?Pass the local voices-v1 folder}")
        for voice in shoon thazin ko-banyar; do
            test -s "$folder/nara-$voice-mixed.zip"
        done
        ;;
    *) exit 2 ;;
esac
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell pm clear org.eimg.mboard
if [[ $suite = voices ]]; then
    adb shell run-as org.eimg.mboard mkdir -p cache
    for voice in shoon thazin ko-banyar; do
        file="nara-$voice-mixed.zip"
        adb shell -T "run-as org.eimg.mboard tee cache/$file >/dev/null" < "$folder/$file"
    done
fi
adb shell settings put secure show_ime_with_hard_keyboard 1
# Starting instrumentation kills the target process. Bind the IME inside the new process.
adb shell ime disable org.eimg.mboard/.Keyboard
adb shell ime enable org.eimg.mboard/.Keyboard
result=$(adb shell am instrument -w -e selectIme true -e suite "$suite" org.eimg.mboard.test/org.eimg.mboard.Smoke)
echo "$result"
grep -q 'smoke=PASS' <<< "$result"
grep -q 'INSTRUMENTATION_CODE: -1' <<< "$result"
