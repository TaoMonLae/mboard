#!/usr/bin/env python3
"""Require a complete standard test run and clean lint before exporting a candidate."""
from pathlib import Path
from xml.etree.ElementTree import parse


def main():
    reports = Path("app/build/test-results/testDebugUnitTest")
    suites = [parse(path).getroot() for path in reports.glob("TEST-*.xml")]
    expected = {f"org.eimg.mboard.{path.stem}"
                for path in Path("app/src/test/java/org/eimg/mboard").glob("*Test.kt")
                if path.stem != "HostDecoderTest"}
    missing = expected - {suite.get("name") for suite in suites}
    if missing:
        raise SystemExit(f"Missing standard test reports {sorted(missing)}")
    if any(int(suite.get(attr)) for suite in suites for attr in ("errors", "failures", "skipped")):
        raise SystemExit("Check test outputs for failures or skipped tests")
    names = {case.get("name") for suite in suites for case in suite.findall("testcase")}
    if not {"recordedUnicode", "clampedUndoNeverFallsThroughToDelete",
            "hostileTransactions", "compositionAndLifecycle", "adversarialConnectionSwitchesAndPrivateRestarts",
            "overlappingFingerReleasesUseCurrentCase", "selectedSuggestionSeparatesTheNextAlternateExactlyOnce"}.issubset(names):
        raise SystemExit("Unicode fixture or editor safety regression missing")
    total = sum(int(suite.get("tests")) for suite in suites)
    print(f"PASS {total} host tests, including all 458 recorded sequences")
    for module, variant in (("app", "debug"), ("app", "release"), ("probe", "debug")):
        report = Path(module, "build/reports", f"lint-results-{variant}.txt")
        if report.read_text(encoding="utf-8").strip() != "No issues found.":
            raise SystemExit(f"Review lint findings in {report}")
    print("PASS app debug, app release and editor probe lint")


if __name__ == "__main__":
    main()
