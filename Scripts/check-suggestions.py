"""Replay shared cases and optional public text on both compiled dictionary engines."""
import argparse
from collections import Counter
import os
from pathlib import Path
import re
import subprocess
import tempfile
import unicodedata

ROOT = Path(__file__).resolve().parents[1]
FIXTURE = ROOT / "android/app/src/test/resources/Suggestions.tsv"


def read_samples(path):
    cases = []
    for row in path.read_text(encoding="utf-8").splitlines():
        tag, text = row.split("\t", 1)
        if tag not in {"my", "shn", "mnw", "ksw"}:
            raise ValueError(f"Unknown language {tag}")
        for run in re.findall(r"[က-ဿ၌-ႏႚ-႟ꩠ-ꩿꧠ-ꧯ]+", unicodedata.normalize("NFC", text)):
            for i in range(1, len(run) - 1):
                cases.append((tag, run[max(0, i - 48):i], run[i:i + 48]))
    return cases


def replay(directory, cases):
    rows = FIXTURE.read_text(encoding="utf-8").splitlines()
    seen = {tuple(line.split("\t")[:2]) for line in rows}
    rows.extend(tag + "\t" + left for tag, left in sorted({(t, p) for t, p, _ in cases} - seen))
    (directory / "queries.tsv").write_text("\n".join(rows) + "\n", encoding="utf-8")
    env = dict(os.environ, MBOARD_REPLAY=str(directory))
    subprocess.run(["swift", "test", "--filter", "CompletionTests.testSuggestionReplay"],
                   cwd=ROOT, check=True, env=env)
    subprocess.run(["./gradlew", "--offline", ":app:testDebugUnitTest", "--rerun",
                    "--tests", "*LexiconTest.suggestionReplay"], cwd=ROOT / "android", check=True, env=env)
    ios, android = [(directory / (platform + ".tsv")).read_text(encoding="utf-8").splitlines()
                    for platform in ("ios", "android")]
    if len(ios) != len(rows) or len(android) != len(rows):
        raise ValueError("Incomplete replay")
    results = {}
    for row, a, b in zip(rows, ios, android):
        if a != b:
            raise ValueError(f"Different offers for {row!r}: iOS {a!r}, Android {b!r}")
        results[tuple(row.split("\t")[:2])] = [item.split("=")[1] for item in a.split("\t") if item]
    print(f"Identical titles and insertions for {len(rows)} queries")
    hits, total = Counter(), Counter()
    for tag, left, right in cases:
        total[tag] += 1
        if any(len(s) >= 2 and right.startswith(s) for s in results[tag, left]):
            hits[tag] += 1
    for tag in sorted(total):
        print(f"{tag}: {hits[tag]}/{total[tag]} top-three matches ({hits[tag] / total[tag]:.2%})")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--samples", type=Path, help="UTF-8 lines with language code, tab, public sample text")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory() as directory:
        replay(Path(directory), read_samples(args.samples) if args.samples else [])
