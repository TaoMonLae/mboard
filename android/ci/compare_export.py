#!/usr/bin/env python3
"""Run inside a clean source ZIP after ci/check.sh. Compare APK contents with the handoff."""
from hashlib import sha256
from pathlib import Path
from sys import argv
from zipfile import ZipFile
from check_apks import DEBUG, SMOKE, RELEASE, PROBE


def contents(file):
    with ZipFile(file) as archive:
        entries = {entry.filename: sha256(archive.read(entry)).digest() for entry in archive.infolist()}
        if len(entries) != len(archive.infolist()):
            raise SystemExit(f"Duplicate ZIP entries in {file}")
        return entries


if __name__ == "__main__":
    if len(argv) != 2:
        raise SystemExit("Pass an absolute path to the candidate export directory")
    export = Path(argv[1])
    if not export.is_absolute():
        raise SystemExit("Use an absolute path")
    for actual, name in ((DEBUG, "MBoard-debug.apk"), (RELEASE, "MBoard-release-unsigned.apk"),
                         (SMOKE, "MBoard-smoke.apk"), (PROBE, "MBoard-editor-test.apk")):
        expected = export / name
        a, b = contents(expected), contents(actual)
        different = sorted(k for k in set(a) | set(b) if a.get(k) != b.get(k))
        if different:
            raise SystemExit(f"Changed entries in {name} {different}")
        same = sha256(actual.read_bytes()).digest() == sha256(expected.read_bytes()).digest()
        print(f"PASS {name}  {len(b)} identical uncompressed entries  whole file equal={same}")
