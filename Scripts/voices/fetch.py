"""Fetch pinned pronunciation data, or all weights for publishing new voices."""
import argparse
import concurrent.futures
import hashlib
import json
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parent
MODEL = json.loads((ROOT / "models.json").read_text())


def verified(path, size, digest):
    if not path.exists() or path.stat().st_size != size:
        return False
    if len(digest) == 40:
        return hashlib.sha1(f"blob {size}\0".encode() + path.read_bytes()).hexdigest() == digest
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest() == digest


def download(entry):
    name, (size, digest) = entry
    path = ROOT / ".build" / "nara" / name
    path.parent.mkdir(parents=True, exist_ok=True)
    if verified(path, size, digest):
        return
    url = f"https://huggingface.co/{MODEL['repo']}/resolve/{MODEL['revision']}/{name}"
    part = path.with_suffix(path.suffix + ".part")
    if not verified(part, size, digest):
        if part.exists() and part.stat().st_size >= size:
            part.unlink()
        subprocess.run(["curl", "-fsSL", "--connect-timeout", "30", "--speed-time", "60",
                        "--speed-limit", "512", "--retry", "3", "-C", "-", url, "-o", str(part)], check=True)
    if not verified(part, size, digest):
        raise ValueError(f"Bad checksum for {name}")
    part.replace(path)
    print(f"Ready: {name}", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--weights", action="store_true", help="Include all four voice models")
    args = parser.parse_args()
    jobs = [(name, check) for name, check in MODEL["files"].items()
            if args.weights or not name.startswith("onnx/") or name == "onnx/htet-myat/voice.json"]
    with concurrent.futures.ThreadPoolExecutor(max_workers=6) as executor:
        list(executor.map(download, jobs))
