#!/usr/bin/env bash
# Destructive to this test profile only. Requires an earlier APK pair and the same debug key.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ ${ANDROID_SERIAL:-} =~ ^emulator-[0-9]+$ && $(adb shell getprop ro.kernel.qemu | tr -d '\r') = 1 ]] || exit 1
baseline=$(realpath "${1:?Path to the previous debug export folder}")
candidate=app/build/outputs/apk/debug/app-debug.apk
tests=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
baseApp="$baseline/MBoard-debug.apk"
baseTests="$baseline/MBoard-smoke.apk"
signer() {
    "$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --print-certs "$1" |
        awk '/certificate SHA-256 digest/ {print $NF}'
}
key=$(signer "$baseApp")
[[ -n "$key" && "$key" = "$(signer "$candidate")" && "$key" = "$(signer "$baseTests")" &&
   "$key" = "$(signer "$tests")" ]] || { echo "Debug certificates differ"; exit 1; }
echo "Shared debug signer $key"
versionCode() {
    "$ANDROID_HOME/build-tools/35.0.0/aapt2" dump badging "$1" |
        sed -n "s/^package: name='org[.]eimg[.]mboard' versionCode='\\([0-9]*\\)'.*/\\1/p"
}
oldVersion=$(versionCode "$baseApp")
newVersion=$(versionCode "$candidate")
[[ -n "$oldVersion" && -n "$newVersion" && "$oldVersion" -lt "$newVersion" ]] || {
    echo "Expected an earlier MBoard baseline and a newer candidate"
    exit 1
}
baselineInstall() {
    adb install -t -r -d "$baseApp"
    adb install -t -r -d "$baseTests"
}
candidateInstall() {
    adb install -t -r "$candidate"
    adb install -t -r "$tests"
}
checkVersion() {
    local info
    info=$(adb shell dumpsys package org.eimg.mboard | grep -m 1 'versionCode=' || true)
    echo "$info"
    [[ "$info" == *"versionCode=$1 "* ]]
    [[ $(adb shell settings get secure default_input_method | tr -d '\r') = org.eimg.mboard/.Keyboard ]]
}
smoke() {
    local result
    result=$(adb shell am instrument -w org.eimg.mboard.test/org.eimg.mboard.Smoke)
    echo "$result"
    grep -q 'smoke=PASS' <<< "$result"
    grep -q 'INSTRUMENTATION_CODE: -1' <<< "$result"
}

baselineInstall
adb shell pm clear org.eimg.mboard
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell ime enable org.eimg.mboard/.Keyboard
adb shell ime set org.eimg.mboard/.Keyboard
checkVersion "$oldVersion"
smoke
echo "Signed in-place upgrade"
candidateInstall
checkVersion "$newVersion"
smoke
echo "Debug-only rollback"
baselineInstall
checkVersion "$oldVersion"
smoke
echo "Restore candidate"
candidateInstall
checkVersion "$newVersion"
smoke
