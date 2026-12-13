#!/usr/bin/env bash
# Run after verification on a clean local Android branch. Never overwrite a previous export.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ $(git branch --show-current) == codex/android-native && -z $(git status --porcelain) ]]
[[ ${1:-} =~ ^[a-zA-Z0-9._-]+$ ]]
out=${2:-/workspace/handoff}/"$1-$(git rev-parse --short HEAD)"
mkdir "$out"
out=$(realpath "$out")
git archive --format=zip --output="$out/android-source.zip" HEAD -- .
git bundle create "$out/mboard.bundle" refs/heads/codex/android-native
git bundle verify "$out/mboard.bundle"
cp app/build/outputs/apk/debug/app-debug.apk "$out/MBoard-debug.apk"
cp app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk "$out/MBoard-smoke.apk"
cp -r app/build/reports/previews "$out/"
cp PROGRESS.md RESULTS.md README.md ANDROID_SPEC.md IMPLEMENTATION_PLAN.md "$out/"
cp app/build/reports/lint-results-debug.txt "$out/lint.txt"
mkdir "$out/tests"
cp app/build/test-results/testDebugUnitTest/TEST-*.xml "$out/tests/"
git log -1 --format='%H %s' > "$out/revision.txt"
if [[ -n ${EVIDENCE_DIR:-} ]]; then
    mkdir "$out/verification"
    cp -r "$EVIDENCE_DIR"/. "$out/verification/"
fi
cd "$out"
find . -type f ! -name SHA256SUMS -print0 | LC_ALL=C sort -z | xargs -0 sha256sum > SHA256SUMS
sha256sum -c --quiet SHA256SUMS
echo "$out"
