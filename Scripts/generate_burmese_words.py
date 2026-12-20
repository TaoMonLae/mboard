"""Build MBoard's word list from ICU and the reviewed entries in Dictionary/."""
import argparse
import hashlib
from pathlib import Path
from urllib.request import urlopen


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
    flagged = sorted(w for w in words if any(c.isdecimal() or c == "\u200c" for c in w))
    if flagged:
        raise ValueError(f"Review digits or zero-width non-joiners in Burmese entries: {flagged}")
    return b"".join(word + b"\n" for word in sorted(w.encode("utf-8") for w in words))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, help="use a local copy of the pinned ICU file")
    parser.add_argument("--check", action="store_true", help="verify the bundled file without writing")
    args = parser.parse_args()
    if args.source:
        source = args.source.read_bytes()
    else:
        with urlopen(SOURCE, timeout=30) as response:
            source = response.read()
    data = build(source)
    for output in OUTPUTS:
        if args.check:
            if output.read_bytes() != data:
                parser.exit(1, f"{output} differs. Run the generator and review the diff.\n")
        else:
            output.write_bytes(data)


if __name__ == "__main__":
    main()
