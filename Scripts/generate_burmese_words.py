"""Build MBoard's word list from ICU and the reviewed entries in Dictionary/."""
import argparse
import hashlib
import tempfile
import unicodedata
from collections import Counter
from pathlib import Path
from urllib.request import urlopen

from word_frequencies import frequencies, ranked


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ("https://raw.githubusercontent.com/unicode-org/icu/release-78.1/"
          "icu4c/source/data/brkitr/dictionaries/burmesedict.txt")
SHA256 = "61d8abc3d9102b2f9bf0c9f44db0d7ab89b18172d8cd26832e4c83174bd8673b"
OUTPUTS = (ROOT / "Core/Resources/BurmeseWords.txt",
           ROOT / "android/app/src/main/assets/language/BurmeseWords.txt")


def entries(text):
    for line in text.splitlines():
        line = line.strip()
        if line and not line.startswith("#"):
            yield line


def build(source):
    if hashlib.sha256(source).hexdigest() != SHA256:
        raise ValueError("ICU source differs from the pinned version")
    base = set(entries(source.decode("utf-8-sig")))
    directory = ROOT / "Dictionary"
    additions = set(entries((directory / "additions.txt").read_text(encoding="utf-8")))
    exclusions = set(entries((directory / "exclusions.txt").read_text(encoding="utf-8")))
    corrections = {}
    for row in entries((directory / "corrections.tsv").read_text(encoding="utf-8")):
        original, corrected = row.split("\t")
        if original not in base or original == corrected or original in corrections:
            raise ValueError(f"Review correction for {original!r}")
        corrections[original] = corrected
    reviewed = additions.union(corrections.values())
    for word in reviewed:
        if any(c.isspace() for c in word) or word in corrections:
            raise ValueError(f"Invalid or conflicting reviewed spelling: {word!r}")
    for word in exclusions:
        if word not in base or word in corrections or word in reviewed:
            raise ValueError(f"Review exclusion for {word!r}")
    words = base.difference(corrections, exclusions).union(reviewed)
    # Flag suspicious dictionary data for review, never rewrite typed text here.
    flagged = sorted(w for w in words if any(c.isdecimal() or c == "\u200c" for c in w)
                     or unicodedata.category(w[0]).startswith("M") or w.endswith("္")
                     or unicodedata.normalize("NFC", w) != w)
    if flagged:
        raise ValueError(f"Review malformed Burmese entries: {flagged}")
    return b"".join(word + b"\n" for word in sorted(w.encode("utf-8") for w in words))


def ranking(data, cache):
    resources = OUTPUTS[0].parent
    priorities = (resources / "conversational.txt").read_text().splitlines()
    phrases = set(priorities)
    if not priorities or len(priorities) != len(phrases):
        raise ValueError("Empty or duplicate conversational list")
    for word in phrases:
        if (not 2 <= len(word) <= 40 or not "က" <= word[0] <= "ဪ"
                or not all("က" <= ch <= "ဿ" for ch in word) or word.endswith("္")
                or unicodedata.normalize("NFC", word) != word):
            raise ValueError(f"Review conversational entry: {word!r}")
    triggers = set()
    for line in (resources / "BurmeseNextWords.tsv").read_text().splitlines():
        key, *values = line.split("\t")
        if (key in triggers or not 1 <= len(values) <= 3 or len(set(values)) != len(values)
                or not {key, *values} <= phrases):
            raise ValueError(f"Review continuation: {line}")
        triggers.add(key)
    words = set(data.decode().splitlines()) | phrases
    counts = frequencies("my", words, cache)
    # Keep the whole ICU list mapped and alphabetized. Only bucket the small
    # conversational and frequently observed subset on the keyboard worker.
    subset = {w for w in words if len(w) > 1 and counts[w] >= 2} | phrases
    order = ranked(subset, priorities, counts, Counter())
    return "".join(w + "\n" for w in order).encode()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, help="use a local copy of the pinned ICU file")
    parser.add_argument("--cache", type=Path, help="directory for the pinned OpenSLR transcript index")
    parser.add_argument("--check", action="store_true", help="verify the bundled file without writing")
    args = parser.parse_args()
    if args.cache:
        args.cache.mkdir(parents=True, exist_ok=True)
    if args.source:
        source = args.source.read_bytes()
    else:
        with urlopen(SOURCE, timeout=30) as response:
            source = response.read()
    data = build(source)
    with tempfile.TemporaryDirectory() as temp:
        table = ranking(data, args.cache or Path(temp))
    outputs = {file: data for file in OUTPUTS}
    for file in OUTPUTS:
        outputs[file.with_name("BurmeseRanked.txt")] = table
    for name in ("BurmeseNextWords.tsv", "conversational.txt"):
        outputs[OUTPUTS[1].with_name(name)] = OUTPUTS[0].with_name(name).read_bytes()
    for output, contents in outputs.items():
        if args.check:
            if output.read_bytes() != contents:
                parser.exit(1, f"{output} differs. Run the generator and review the diff.\n")
        else:
            output.write_bytes(contents)


if __name__ == "__main__":
    main()
