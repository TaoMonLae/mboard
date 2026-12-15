"""Make the bundled example clips on this Mac, with the same workers the GUI uses."""
from array import array
import json
from pathlib import Path
import subprocess
import sys
import time
import wave
import packs

ROOT = Path(__file__).resolve().parent
BUILD = ROOT / ".build"
PACK = ROOT.parent / "android/app/src/main/assets/speech/Burmese.mbt"
DEST = BUILD / "samples"
TEXT = (ROOT / "Sample.txt").read_text().strip()
VOICES = ["normal", "brisk", "shoon", "thazin", "ko-banyar", "htet-myat", "mms", "f5", "vox"]
VARIANTS = [packs.key(v, p) for v in packs.VOICES for p in packs.ROWS[1:]]


def measure(key, text, dest):
    scale = 0.8 if key == "brisk" else 1.0
    if key in ("normal", "brisk"):
        cmd = [BUILD / "voice", PACK, dest, str(scale)]
    else:
        env = "mlx" if key == "vox" else "py"
        cmd = [BUILD / env / "bin/python", "-I", ROOT / "worker.py", key, dest]
    start = time.perf_counter()
    run = subprocess.run(cmd, input=text, text=True, stdout=subprocess.PIPE, check=True, cwd=ROOT)
    stats = dict(json.loads(run.stdout), elapsed=time.perf_counter()-start, text=text, scale=scale)
    with wave.open(str(dest)) as clip:
        assert clip.getsampwidth() == 2 and clip.getnchannels() == 1
        length = clip.getnframes() / clip.getframerate()
        pcm = array("h", clip.readframes(clip.getnframes()))
        assert length > 0.25 and max(pcm) - min(pcm) > 1000
    return dict(stats, duration=length)


def make(key):
    stats = measure(key, TEXT, DEST / f"{key}.wav")
    length = stats["duration"]
    (DEST / f"{key}.json").write_text(json.dumps(stats, ensure_ascii=False))
    print(f"{key:12} clip {length:.2f}s   synthesis {stats['synthesis']:.2f}s   "
          f"total {stats['elapsed']:.2f}s   peak RSS {stats['peak']/2**20:.0f} MiB", flush=True)


if __name__ == "__main__":
    DEST.mkdir(parents=True, exist_ok=True)
    for key in sys.argv[1:] or VOICES + VARIANTS:
        if key not in VOICES + VARIANTS:
            raise ValueError(key)
        make(key)
