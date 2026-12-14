#!/usr/bin/env bash
# Exercise the packaged Android ONNX Runtime with the precise, public test recording.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ ${ANDROID_SERIAL:-} =~ ^emulator-[0-9]+$ && $(adb shell getprop ro.kernel.qemu | tr -d '\r') = 1 ]] || {
    echo 'Name a disposable emulator with ANDROID_SERIAL' >&2
    exit 1
}
sample=${1:?Path to the upstream example.mp3}
echo "95a05898f25ec3e5a150710efe4c4032f678b6367c1236645ea057238bb3a140  $sample" | sha256sum -c -
raw=$(mktemp)
trap 'rm -f "$raw"; adb shell run-as org.eimg.mboard rm -f cache/mboard-public.pcm' EXIT
ffmpeg -v error -y -i "$sample" -f s16le -ar 16000 -ac 1 "$raw"
# FFmpeg's floating-point MP3 decoder rounds some samples differently on Apple silicon.
# Pin both known conversions of the verified public MP3 and check the guest copy too.
digest=$(sha256sum "$raw" | awk '{print $1}')
case "$digest" in
    74131804532253ad05a169dc48eb911cd060dd0d76215a352a92c5ddb1d54ce4) ;;
    1f9f66633e5b889d7e132afee03316b6a10e5dabf84aa64e024a2e35d641a8ee) ;;
    *) echo "Unrecognized conversion of the public sample" >&2; exit 1 ;;
esac
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell run-as org.eimg.mboard mkdir -p cache
adb shell -T 'run-as org.eimg.mboard tee cache/mboard-public.pcm >/dev/null' < "$raw"
adb shell run-as org.eimg.mboard sha256sum cache/mboard-public.pcm | grep -q "^$digest "
result=$(adb shell am instrument -w -e suite speech org.eimg.mboard.test/org.eimg.mboard.Smoke)
echo "$result"
grep -q 'smoke=PASS' <<< "$result"
grep -q 'INSTRUMENTATION_CODE: -1' <<< "$result"
