"""Build the versioned MBoard 10-bit translation download from Freococo BF16."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import struct

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
REVISION = "a54829110fb5e663fadd427c13270fde8636060c"
SOURCE = "b5792cccff854efe02b92ee77817de84786ddcadb022a26bdfe9ee6c594a2349"
TOKENIZER = "abb0486c9edaaf32ee5b10074db0077263407d1fe4006c74ad2c6261285b6403"
PACKED = "0fb4ac32c2680bc08840cc84836e59ef2035a5e0713dcbe1f32bf189250e4952"
EXPANDED = "7bf0e46888a7ee4c229d0333147cf5f9948243d95f41c014a02a7f4ebe94b277"


def digest(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def floats(bits):
    return (bits.astype("<u4") << 16).view("<f4")


def codebook(values):
    """Fit 1024 scalar centroids to the matrix histogram. No training data needed."""
    hist = np.zeros(65536, dtype=np.int64)
    for start in range(0, values.size, 1 << 20):
        hist += np.bincount(values[start:start + (1 << 20)], minlength=65536)
    ids = np.flatnonzero(hist)
    order = floats(ids).argsort()
    ids = ids[order]
    x = floats(ids).astype(np.float64)
    weights = hist[ids].astype(np.float64)
    if x.size <= 1024:
        centers = np.pad(x, (0, 1024 - x.size), mode="edge")
    else:
        mass = np.cbrt(weights * np.square(np.gradient(x)))
        cdf = (mass.cumsum() - mass * 0.5) / mass.sum()
        centers = np.interp((np.arange(1024) + 0.5) / 1024, cdf, x)
    for _ in range(100):
        bucket = np.searchsorted((centers[1:] + centers[:-1]) * 0.5, x)
        counts = np.bincount(bucket, weights, minlength=1024)
        sums = np.bincount(bucket, weights * x, minlength=1024)
        update = np.divide(sums, counts, where=counts > 0, out=centers.copy())
        if np.array_equal(update, centers):
            break
        centers = update
    # Round to nearest even BF16, then assign each original value to its closest entry.
    bits = centers.astype("<f4").view("<u4")
    table = ((bits + 0x7fff + ((bits >> 16) & 1)) >> 16).astype("<u2")
    c = floats(table).astype(np.float64)
    lut = np.zeros(65536, dtype="<u2")
    lut[ids] = np.searchsorted((c[1:] + c[:-1]) * 0.5, x)
    return table, lut


def pack(source, target):
    # MBQ1: signed big-endian record lengths. Negative = literal byte count.
    # Positive = weight count, then 1024 BF16 entries and groups of eight indices
    # (eight low bytes, then the two high bits of each, least significant first).
    expanded = hashlib.sha256()
    with source.open("rb") as f, target.open("xb") as out:
        def literal(raw):
            out.write(struct.pack(">i", -len(raw)))
            out.write(raw)
            expanded.update(raw)

        out.write(b"MBQ1")
        prefix = f.read(8)
        header = f.read(int.from_bytes(prefix, "little"))
        literal(prefix + header)
        for tensor in sorted(json.loads(header).values(), key=lambda t: t["data_offsets"][0]):
            start, end = tensor["data_offsets"]
            raw = f.read(end - start)
            if len(tensor["shape"]) == 1:
                literal(raw)
                continue
            values = np.frombuffer(raw, dtype="<u2")
            table, lut = codebook(values)
            out.write(struct.pack(">i", values.size))
            out.write(table.tobytes())
            for i in range(0, values.size, 1 << 20):
                idx = lut[values[i:i + (1 << 20)]].reshape(-1, 8)
                high = ((idx >> 8) << np.arange(0, 16, 2, dtype="<u2")).sum(axis=1, dtype="<u2")
                out.write(np.concatenate([idx.astype("u1"), high.view("u1").reshape(-1, 2)], axis=1).tobytes())
                expanded.update(table[idx].tobytes())
    if expanded.hexdigest() != EXPANDED:
        raise ValueError("Expanded weights differ from the evaluated 10-bit model")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("originals", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    weights = args.originals / "model.safetensors"
    tokenizer = args.originals / "tokenizer.model"
    if digest(weights) != SOURCE or digest(tokenizer) != TOKENIZER:
        raise ValueError(f"Expected Freococo MyanmarTranslator-210M-Pro at {REVISION}")
    folder = args.output
    folder.mkdir(parents=True, exist_ok=False)
    pack(weights, folder / "model.q10")
    shutil.copyfile(tokenizer, folder / "tokenizer.model")
    shutil.copyfile(ROOT / "Dictation/Model-LICENSE.txt", folder / "LICENSE.txt")
    shutil.copyfile(ROOT / "android/app/src/main/assets/licenses/Translation.txt", folder / "NOTICE.txt")
    hashes = {p.name: digest(p) for p in sorted(folder.iterdir())}
    if hashes["model.q10"] != PACKED or hashes["tokenizer.model"] != TOKENIZER:
        raise ValueError("Output does not match the pinned translation-v1 download")
    lines = [f"{value}  {name}\n" for name, value in hashes.items()]
    (folder / "SHA256SUMS").write_text("".join(lines))
    print("".join(lines), end="")


if __name__ == "__main__":
    main()
