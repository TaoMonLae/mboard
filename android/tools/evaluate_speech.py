#!/usr/bin/env python3
"""Compare the original and APK model using one pinned public Burmese sample.
example.mp3 from https://huggingface.co/freococo/myanmar_asr/resolve/e40d48e354f6ee1b8e15e4fc513cfba7d624e80a/example.mp3
"""
import argparse
import hashlib
import json
from pathlib import Path
import statistics
import subprocess
import time

import numpy as np
import onnxruntime as ort

assets = Path(__file__).resolve().parents[1] / "app/src/main/assets/speech"


def decode(ids, vocab):
    prev = -1
    out = []
    for token in ids:
        if token != prev and token:
            out.append("\uFFFD" if token == 1 else vocab[int(token)])
        prev = token
    return "".join(out)


def evaluate(path, audio, vocab):
    opts = ort.SessionOptions()
    opts.graph_optimization_level = ort.GraphOptimizationLevel.ORT_DISABLE_ALL
    opts.intra_op_num_threads = 2
    opts.inter_op_num_threads = 1
    opts.enable_cpu_mem_arena = False
    start = time.monotonic()
    model = ort.InferenceSession(str(path), sess_options=opts, providers=["CPUExecutionProvider"])
    print(f"{path.name}: {path.stat().st_size} bytes, load {(time.monotonic()-start)*1000:.1f} ms")
    elapsed = []
    for _ in range(5):
        start = time.monotonic()
        frames = model.run(["ids"], {"audio": audio.reshape(1, -1)})[0].flatten()
        elapsed.append((time.monotonic()-start)*1000)
    text = decode(frames, vocab)
    if not text or "\uFFFD" in text:
        raise RuntimeError("No clean transcript for the public reference sample")
    print(f"  {frames.size} frames, p50 {statistics.median(elapsed):.1f} ms: {text}")
    return text


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("reference", type=Path)
    parser.add_argument("example", type=Path)
    args = parser.parse_args()
    for path, digest in (
        (args.example, "95a05898f25ec3e5a150710efe4c4032f678b6367c1236645ea057238bb3a140"),
        (args.reference, "07f445eb6fd7b558e3d59accd8bdbd579f4af13ef15cd2efb8d271eca0209a3c"),
    ):
        if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
            raise ValueError("Expected the exact published reference files")
    vocabulary = json.loads((assets / "vocab.json").read_text())
    vocab = {i: syllable for syllable, i in vocabulary.items()}
    raw = subprocess.check_output(["ffmpeg", "-v", "error", "-i", str(args.example),
                                   "-f", "s16le", "-ac", "1", "-ar", "16000", "-"])
    audio = np.frombuffer(raw, dtype="<i2").astype(np.float32) / 32768.0
    print(f"ONNX Runtime {ort.__version__}, public recording {audio.size/16000:.3f} s")
    reference = evaluate(args.reference, audio, vocab)
    actual = evaluate(assets / "speech.ort", audio, vocab)
    print("Exact reference-model match:", reference == actual)
    if reference != actual:
        raise SystemExit("Reference transcript differs from the APK graph")


if __name__ == "__main__":
    main()
