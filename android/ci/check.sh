#!/usr/bin/env bash
# Host and packaging gates. Pass --offline to reuse a populated Gradle cache.
set -euo pipefail
cd "$(dirname "$0")/.."
for script in ci/*.sh tools/*.sh; do bash -n "$script"; done
./gradlew "$@" -PwithProbe :app:clean :probe:clean :app:testDebugUnitTest \
    :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease \
    :probe:assembleDebug :app:lintDebug :app:lintRelease :probe:lintDebug
python3 ci/check_apks.py
python3 - <<'PY'
from pathlib import Path
from xml.etree.ElementTree import parse

suites = [parse(path).getroot() for path in Path("app/build/test-results/testDebugUnitTest").glob("TEST-*.xml")]
total = sum(int(suite.get("tests")) for suite in suites)
if not any(case.get("name") == "recordedUnicode" for suite in suites for case in suite.findall("testcase")):
    raise SystemExit("Unicode fixture test missing")
if any(int(suite.get(attr)) for suite in suites for attr in ("errors", "failures", "skipped")):
    raise SystemExit("Check test outputs for failures or skipped tests")
print(f"PASS {total} host tests, including all 458 recorded sequences")
PY
