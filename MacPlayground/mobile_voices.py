"""Build voices-v1 ZIPs, a pinned mobile catalog and offline audition clips."""
import hashlib
import json
from pathlib import Path
import subprocess
import tempfile
import wave
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

import numpy as np
import onnx

from packs import ROOT, pack
from worker import session, windowed_audio

ASSETS = ROOT.parent / "android/app/src/main/assets"
LIBRARY = ASSETS / "voices"
OUT = ROOT.parent / "releases/voices-v1"
SAMPLE = "မင်္ဂလာပါ။ ဒီနေ့ ရာသီဥတု သာယာလှပါတယ်။ Have a nice day!"
FILES = ["voice.json", "encoder.onnx", "encoder.bin", "decoder.onnx", "decoder.bin"]
CHANGES = """
Original model: https://huggingface.co/YeeNyunn/nara-mini-v1
Revision: 3bb67349a64aa700c48964687f02c69635d4eeb9
MBoard modified encoder.onnx, decoder.onnx and their external weights
(encoder.bin, decoder.bin) for mixed INT4/INT8 mobile inference.
Use the matching voice.json. MBoard renders audio in overlapping windows.
"""


def archive(folder, voice):
    path = OUT / f"nara-{voice}-mixed.zip"
    for name in ("encoder", "decoder"):
        onnx.checker.check_model(str(folder / f"{name}.onnx"))
    with ZipFile(path, "w") as out:
        for name in FILES + ["LICENSE", "NOTICE"]:
            data = (folder / name).read_bytes()
            if name == "NOTICE":
                data += CHANGES.encode()
            out.writestr(ZipInfo(name), data, ZIP_DEFLATED, compresslevel=5)
    # Pin exact deflate ranges so iOS never interprets untrusted ZIP paths.
    with ZipFile(path) as source:
        assert source.testzip() is None
        files = []
        for name in FILES:
            entry = source.getinfo(name)
            assert not entry.extra and entry.compress_type == ZIP_DEFLATED
            files.append(dict(name=name, offset=entry.header_offset + 30 + len(name),
                              compressed=entry.compress_size, size=entry.file_size))
    return dict(id=voice, bytes=path.stat().st_size, sha256=hashlib.sha256(path.read_bytes()).hexdigest(), files=files)


def preview(folder, voice, phrases):
    metadata = json.loads((folder / "voice.json").read_text())
    encoder, decoder = [session(folder / f"{name}.onnx", True) for name in ("encoder", "decoder")]
    audio = []
    for phrase in phrases:
        ids = [metadata["vocab"][c] for c in " ".join(phrase["symbols"])]
        index = np.argmin(np.abs(np.array(metadata["centers"]) - len(ids)))
        style = np.array([metadata["styles"][index]], dtype=np.float32)
        durations, prosody, text = encoder.run(["durations", "prosody", "text"], {
            "style": style, "tokens": np.array([[0, *ids, 0]], dtype=np.int64)})
        inputs = {k: np.repeat(v, durations[0], axis=2) for k, v in (("prosody", prosody), ("text", text))}
        audio.append(windowed_audio(decoder, dict(inputs, style=style)))
    pcm = np.concatenate(audio)
    peak = np.abs(pcm).max()
    assert np.isfinite(peak) and peak > 0.0001 and 24000 < len(pcm) < 240000
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(tmp) / "sample.wav"
        with wave.open(str(path), "wb") as clip:
            clip.setparams((1, 2, 24000, 0, "NONE", "not compressed"))
            clip.writeframes((pcm * (28000 / peak)).astype("<i2").tobytes())
        subprocess.run(["afconvert", "-f", "m4af", "-d", "aac", "-b", "48000", str(path),
                        str(LIBRARY / f"{voice}.m4a")], check=True)
    print(voice, len(pcm)/24000, "seconds", flush=True)


if __name__ == "__main__":
    LIBRARY.mkdir(exist_ok=True)
    OUT.mkdir(exist_ok=True, parents=True)
    script = (ASSETS / "nara/frontend.js").read_text() + """
const fs = require('fs');
const englishTable = require('vm').runInNewContext(fs.readFileSync('pack/english.js','utf8')+';englishTable');
const convert = burmeseFrontend(JSON.parse(fs.readFileSync('pack/rules.json','utf8')));
console.log(JSON.stringify(readingPhrases(process.argv[1], convert)));
"""
    phrases = json.loads(subprocess.check_output(["node", "-e", script, SAMPLE], cwd=ASSETS / "nara"))
    catalog = []
    for voice in ("htet-myat", "shoon", "thazin", "ko-banyar"):
        folder = pack(voice + "-mixed")
        preview(folder, voice, phrases)
        if voice != "htet-myat":
            catalog.append(archive(folder, voice))
    (LIBRARY / "catalog.json").write_text(json.dumps(catalog, indent=2) + "\n")
    (OUT / "SHA256SUMS").write_text("".join(f"{p['sha256']}  nara-{p['id']}-mixed.zip\n" for p in catalog))
