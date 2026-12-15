"""Nara voice IDs and the local files used by each comparison row."""
from pathlib import Path

ROOT = Path(__file__).resolve().parent
NARA = ROOT / ".build/models/nara/onnx"
OUTPUT = ROOT / ".build/packs"
VOICES = ("thazin", "htet-myat", "shoon", "ko-banyar")
PROFILES = ("mapped", "int8", "mixed", "int4")
SHARED = {"short": "mixed", "window": "mixed", "window4": "int4"}
ROWS = ("original", *PROFILES, *SHARED)


def key(voice, profile):
    if voice not in VOICES or profile not in ROWS:
        raise ValueError("Unknown Nara profile")
    return voice if profile == "original" else f"{voice}-{profile}"


def pack(name):
    if name in VOICES:
        return NARA / name
    voice, _, profile = name.rpartition("-")
    if profile not in ROWS:
        raise ValueError("Unknown Nara profile")
    return OUTPUT / key(voice, SHARED.get(profile, profile))


def size(name):
    return sum(p.stat().st_size for p in pack(name).iterdir()
               if p.suffix in {".json", ".onnx", ".bin"})
