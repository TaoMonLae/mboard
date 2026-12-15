"""Measure Nara in fresh workers. Only fixed public examples are written to disk."""
import argparse
import csv
import json
from pathlib import Path
import statistics
import sys
import wave

import packs
from samples import BUILD, ROOT, TEXT, measure

OUT = BUILD / "comparison"
PASSAGES = {"conversation": TEXT, "paragraph": (ROOT / "Paragraph.txt").read_text().strip()}


def transcriber():
    import numpy as np
    import onnxruntime as ort
    from scipy.signal import resample_poly
    sys.path.insert(0, str(ROOT.parent / "android/tools"))
    from evaluate_speech import assets, decode

    vocabulary = {i: s for s, i in json.loads((assets / "vocab.json").read_text()).items()}
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = 2
    engine = ort.InferenceSession(str(assets / "speech.ort"), opts, providers=["CPUExecutionProvider"])

    def transcribe(path):
        with wave.open(str(path)) as f:
            x = np.frombuffer(f.readframes(f.getnframes()), "<i2").astype("f") / 32768
            audio = resample_poly(x, 16000, f.getframerate())
        output = engine.run(["ids"], {"audio": audio.reshape(1, -1)})[0]
        return decode(output.flatten(), vocabulary)
    return transcribe


def write(rows, name):
    with (OUT / name).open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)


def compare(repeats, asr, profiles=packs.ROWS):
    OUT.mkdir(parents=True, exist_ok=True)
    results = []
    clips = {}
    for label, text in PASSAGES.items():
        for trial in range(repeats):
            for voice in packs.VOICES:
                # Rotate order so the baseline doesn't always run first.
                start = trial % len(profiles)
                order = profiles[start:] + profiles[:start]
                for profile in order:
                    name = packs.key(voice, profile)
                    clip = OUT / f"{name}-{label}.wav"
                    stats = measure(name, text, clip)
                    row = dict(passage=label, voice=voice, profile=profile, trial=trial + 1,
                               size_mib=packs.size(name)/2**20, peak_mib=stats["peak"]/2**20,
                               synthesis_s=stats["synthesis"], total_s=stats["elapsed"],
                               audio_s=stats["duration"])
                    results.append(row)
                    clips[clip] = row
                print(label, trial + 1, voice, flush=True)
                write(results, "runs.csv")
    summary = []
    for label in PASSAGES:
        for profile in profiles:
            group = [r for r in results if r["passage"] == label and r["profile"] == profile]
            row = dict(passage=label, profile=profile, runs=len(group))
            for key in ("size_mib", "peak_mib", "synthesis_s", "total_s", "audio_s"):
                row[key] = round(statistics.median(r[key] for r in group), 3)
            row["max_peak_mib"] = round(max(r["peak_mib"] for r in group), 2)
            summary.append(row)
    write(summary, "medians.csv")
    if asr:
        recognize = transcriber()
        write([dict(voice=r["voice"], profile=r["profile"], passage=r["passage"],
                    reference=PASSAGES[r["passage"]], transcript=recognize(file))
               for file, r in clips.items()], "transcripts.csv")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repeats", type=int, default=3, choices=range(1, 7))
    parser.add_argument("--asr", action="store_true", help="Transcribe the last trial with MBoard's Android ASR assets")
    parser.add_argument("--window-test", action="store_true",
                        help="Compare INT4, mixed Windowed and INT4 Windowed in a separate report")
    args = parser.parse_args()
    if args.window_test:
        OUT = BUILD / "window-test"
        compare(args.repeats, args.asr, ("int4", "window", "window4"))
    else:
        compare(args.repeats, args.asr)
