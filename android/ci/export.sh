#!/usr/bin/env bash
# Run after verification on a clean local Android branch. Never overwrite a previous export.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ $(git branch --show-current) == codex/android-rc2 && -z $(git status --porcelain) ]]
[[ ${1:-} =~ ^[a-zA-Z0-9._-]+$ ]]
out=${2:-/workspace/handoff}/"$1-$(git rev-parse --short HEAD)"
python3 ci/check_apks.py
python3 ci/check_reports.py
test -s app/build/reports/previews/Myanmar.png
mkdir "$out"
out=$(realpath "$out")
mark=../Shared/Brand.xcassets/MBoardMark.imageset
git archive --format=zip --output="$out/android-source.zip" --prefix=brand/ \
    --add-file="$mark/Light.png" --add-file="$mark/Dark.png" --prefix= HEAD -- .
git bundle create "$out/mboard.bundle" refs/heads/codex/android-rc2
git bundle verify "$out/mboard.bundle"
cp app/build/outputs/apk/debug/app-debug.apk "$out/MBoard-debug.apk"
cp app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk "$out/MBoard-smoke.apk"
cp app/build/outputs/apk/release/app-release-unsigned.apk "$out/MBoard-release-unsigned.apk"
cp probe/build/outputs/apk/debug/probe-debug.apk "$out/MBoard-editor-test.apk"
cp -r app/build/reports/previews "$out/"
cp PROGRESS.md RESULTS.md README.md ANDROID_SPEC.md DEVICE_CHECKLIST.md IMPLEMENTATION_PLAN.md "$out/"
cp app/build/reports/lint-results-debug.txt "$out/lint.txt"
cp app/build/reports/lint-results-release.txt "$out/lint-release.txt"
cp probe/build/reports/lint-results-debug.txt "$out/lint-editor-test.txt"
mkdir "$out/tests"
cp app/build/test-results/testDebugUnitTest/TEST-*.xml "$out/tests/"
git log -1 --format='%H %s' > "$out/revision.txt"
unzip -tq "$out/android-source.zip"
if [[ -n ${EVIDENCE_DIR:-} ]]; then
    mkdir "$out/verification"
    cp -r "$EVIDENCE_DIR"/. "$out/verification/"
fi
cd "$out"
python3 - <<'PY'
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile
with ZipFile("MBoard-review-kit.zip", "x", compression=ZIP_DEFLATED) as kit:
    for path in sorted(Path().rglob("*")):
        if not path.is_file():
            continue
        if path.parts[0] in ("tests", "previews", "verification") or path.suffix in (".md", ".txt") or \
                path.name in ("MBoard-smoke.apk", "MBoard-editor-test.apk"):
            kit.write(path)
PY
unzip -tq MBoard-review-kit.zip
find . -type f ! -name SHA256SUMS -print0 | LC_ALL=C sort -z | xargs -0 sha256sum > SHA256SUMS
sha256sum -c --quiet SHA256SUMS
echo "$out"
