"""Measure single-voice archives in memory. No archives are published or installed."""
import csv
from io import BytesIO
import lzma
import zipfile

from packs import VOICES, key, pack
from samples import BUILD, PACK


def measure(files, codec):
    dest = BytesIO()
    with zipfile.ZipFile(dest, "w", compression=codec, compresslevel=5) as archive:
        for path in files:
            archive.write(path, path.name)
    size = dest.tell()
    with zipfile.ZipFile(dest) as archive:
        for path in files:
            if archive.read(path.name) != path.read_bytes():
                raise ValueError(f"Archive mismatch: {path.name}")
    return size


def xz(files):
    total = 0
    for path in files:
        raw = path.read_bytes()
        compressed = lzma.compress(raw, preset=1)
        if lzma.decompress(compressed) != raw:
            raise ValueError(f"XZ mismatch: {path.name}")
        total += len(compressed)
    return total


def report(voice, profile, files):
    row = dict(voice=voice, profile=profile, bytes=sum(f.stat().st_size for f in files),
               zip_bytes=measure(files, zipfile.ZIP_DEFLATED))
    if profile == "int4":
        row["xz_bytes"] = xz(files)
    print(row, flush=True)
    return row


if __name__ == "__main__":
    rows = []
    for voice in VOICES:
        for profile in ("int4", "mixed"):
            folder = pack(key(voice, profile))
            files = [folder / name for name in ("encoder.onnx", "encoder.bin", "decoder.onnx",
                                                "decoder.bin", "voice.json", "LICENSE", "NOTICE")]
            rows.append(report(voice, profile, files))
    if PACK.is_file():
        rows.append(report("Freococo", "mobile", [PACK]))
    with (BUILD / "bundle-sizes.csv").open("w", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)
