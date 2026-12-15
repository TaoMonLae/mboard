#!/usr/bin/env bash
# Read a trusted local export and use a fresh, empty directory. The input stays unchanged.
set -euo pipefail
exportDir=$(realpath "${1:?Local MBoard export directory}")
work=$(python3 -c 'import os, sys; print(os.path.realpath(sys.argv[1]))' "${2:?New scratch directory outside the export}")
shift 2
[[ "$work" != "$exportDir" && "$work" != "$exportDir/"* ]]
mkdir "$work"
(cd "$exportDir" && sha256sum -c --quiet SHA256SUMS)
echo "PASS exported file hashes"
git clone -q --no-checkout --single-branch --branch main \
    "$exportDir/mboard.bundle" "$work/repository"
(
    cd "$work/repository"
    git fsck --full
    version=$(git rev-parse HEAD)
    [[ "$version" = "$(awk 'NR == 1 {print $1}' "$exportDir/revision.txt")" ]]
    echo "PASS restored bundle at $version"
)
python3 - "$work/repository" "$exportDir/android-source.zip" <<'PY'
import hashlib
from subprocess import check_output
from sys import argv
from zipfile import ZipFile
# Use Git blob IDs, without applying the checkout CRLF filter for gradlew.bat.
def git(*args):
    return check_output(["git", "-C", argv[1], *args])
algo = git("rev-parse", "--show-object-format").decode().strip()
tree = {}
for record in git("ls-tree", "-rz", "HEAD:android").decode().split("\0"):
    if not record:
        continue
    header, name = record.split("\t", 1)
    mode, kind, digest = header.split()
    if kind != "blob" or mode not in ("100644", "100755"):
        raise SystemExit(f"Unexpected Git entry for {name}")
    tree[name] = (digest, mode == "100755")
for name in ("Light.png", "Dark.png"):
    blob = git("rev-parse", f"HEAD:Shared/Brand.xcassets/MBoardMark.imageset/{name}")
    tree["brand/" + name] = (blob.decode().strip(), False)
voice = {}
for line in git("show", "HEAD:android/ci/read-aloud.sha256").decode().splitlines():
    digest, name = line.split("  ")
    voice["app/src/main/assets/" + name] = digest
with ZipFile(argv[2]) as delivery:
    if sorted(tree.keys() | voice.keys()) != sorted(f.filename for f in delivery.infolist() if not f.is_dir()):
        raise SystemExit("Archive file lists differ")
    for name, digest in voice.items():
        if hashlib.sha256(delivery.read(name)).hexdigest() != digest:
            raise SystemExit(f"Read Aloud asset differs from Git manifest for {name}")
    for name, expected in tree.items():
        data = delivery.read(name)
        digest = hashlib.new(algo, f"blob {len(data)}\0".encode() + data).hexdigest()
        executable = bool(delivery.getinfo(name).external_attr >> 16 & 0o111)
        if (digest, executable) != expected:
            raise SystemExit(f"Source or executable mode differs from Git for {name}")
print(f"PASS {len(tree)} source files match the Android tree in Git")
PY
unzip -q "$exportDir/android-source.zip" -d "$work/standalone"
cd "$work/standalone"
bash ci/check.sh "$@"
python3 ci/compare_export.py "$exportDir"
