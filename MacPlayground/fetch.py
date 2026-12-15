"""Fetch only revision-pinned inference files. The running app never downloads models."""
import concurrent.futures
import hashlib
import json
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parent
MODELS = json.loads((ROOT / "models.json").read_text())


def verified(path, size, digest):
    if not path.exists() or path.stat().st_size != size:
        return False
    if len(digest) == 40:
        return hashlib.sha1(f"blob {size}\0".encode() + path.read_bytes()).hexdigest() == digest
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest() == digest


def download(entry):
    key, name, size, digest = entry
    model = MODELS[key]
    path = ROOT / ".build" / "models" / key / name
    path.parent.mkdir(parents=True, exist_ok=True)
    if verified(path, size, digest):
        return
    url = f"https://huggingface.co/{model['repo']}/resolve/{model['revision']}/{name}"
    part = path.with_suffix(path.suffix + ".part")
    if not verified(part, size, digest):
        if part.exists() and part.stat().st_size >= size:
            part.unlink()
        subprocess.run(["curl", "-fsSL", "--connect-timeout", "30", "--speed-time", "60",
                        "--speed-limit", "512", "--retry", "3", "-C", "-", url, "-o", str(part)], check=True)
    if not verified(part, size, digest):
        raise ValueError(f"Bad checksum for {key}/{name}")
    part.replace(path)
    print(f"Ready: {key}/{name}", flush=True)


if __name__ == "__main__":
    mobile = sys.argv[1:] == ["--mobile"]
    keys = ["nara"] if mobile else (sys.argv[1:] or MODELS)
    jobs = [(key, name, *check) for key in keys for name, check in MODELS[key]["files"].items()
            if not mobile or not name.startswith("onnx/") or name.startswith("onnx/htet-myat/")]
    with concurrent.futures.ThreadPoolExecutor(max_workers=6) as executor:
        list(executor.map(download, sorted(jobs, key=lambda j: j[2] > 5_000_000)))
