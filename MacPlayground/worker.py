"""One process per voice. Only the pinned model files are used at inference time."""
import contextlib
import json
import os
from pathlib import Path
import re
import resource
import sys
import time
import wave

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT))
import packs
MODELS = ROOT / ".build" / "models"
os.environ.update(HF_HUB_OFFLINE="1", TRANSFORMERS_OFFLINE="1", HF_HUB_DISABLE_TELEMETRY="1",
                  HF_DATASETS_OFFLINE="1", WANDB_MODE="disabled",
                  TOKENIZERS_PARALLELISM="false", PYTORCH_ENABLE_MPS_FALLBACK="1",
                  NUMBA_CACHE_DIR=str(ROOT / ".build" / "numba"), OMP_NUM_THREADS="4")


def chunks(text, limit):
    """Keep paragraphs bounded for the generative models."""
    parts, part = [], ""
    for piece in re.split(r"(?<=[။!?\n])", text):
        if not piece.strip():
            continue
        if part and len(part + piece) > limit:
            parts.append(part.strip())
            part = ""
        part += piece
        while len(part) > limit:
            cut = max(part.rfind(" ", 0, limit), part.rfind("၊", 0, limit))
            if cut < limit // 2:
                cut = limit
                while cut > 1 and not ("က" <= part[cut] <= "ဪ" and part[cut-1] != "္"):
                    cut -= 1
                if cut <= limit // 2:
                    cut = limit
            parts.append(part[:cut].strip())
            part = part[cut:]
    if part.strip():
        parts.append(part.strip())
    return [s for s in parts if s]


def session(path, compact=False):
    import onnxruntime as ort
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = 4
    opts.inter_op_num_threads = 1
    opts.log_severity_level = 3
    if compact:
        # Don't retain allocation plans for earlier frame counts.
        opts.enable_mem_pattern = False
    return ort.InferenceSession(str(path), opts, providers=["CPUExecutionProvider"])


def windowed_audio(decoder, inputs):
    """Keep the full timing prediction. Blend adjacent decodes inside their overlap."""
    import numpy as np
    frames = inputs["prosody"].shape[2]
    step, context, hop = 88, 10, 600  # Nara Mini v1 yields 600 samples per 25 ms frame.
    fade = 240
    ramp = np.linspace(0, 1, 2 * fade, dtype=np.float32)
    result = np.empty(frames * hop, dtype=np.float32)
    for pos in range(0, frames, step):
        end = min(frames, pos + step)
        left, right = max(0, pos - context), min(frames, end + context)
        chunk = {k: v if k == "style" else v[:, :, left:right] for k, v in inputs.items()}
        audio = decoder.run(None, chunk)[0].ravel()
        if audio.size != (right - left) * hop:
            raise ValueError("Unexpected Nara hop size")
        start = pos * hop
        stop = end * hop + (fade if end < frames else 0)
        if pos:
            overlap = slice(start - fade, start + fade)
            offset = start - left * hop
            result[overlap] *= 1 - ramp
            result[overlap] += ramp * audio[offset-fade:offset+fade]
            start += fade
        result[start:stop] = audio[start-left*hop:stop-left*hop]
    return result


def nara(name):
    import numpy as np
    folder = MODELS / "nara"
    sys.path.insert(0, str(folder))
    from frontend.english import to_tokens
    from frontend.my_numbers import verbalize
    from frontend.nara_frontend import phonemize, prepare_names

    path = packs.pack(name)
    short = name.endswith("-short")
    window = name.endswith(("-window", "-window4"))
    compact = name not in packs.VOICES and not name.endswith("-mapped")
    metadata = json.loads((path / "voice.json").read_text())
    encoder = session(path / "encoder.onnx", compact)
    decoder = None if short or window else session(path / "decoder.onnx", compact)
    vocab = metadata["vocab"]

    def render(text):
        nonlocal encoder, decoder
        def encode(piece):
            chars = phonemize(to_tokens(prepare_names(piece)))
            tokens = [vocab[ch] for ch in chars if ch in vocab]
            if not tokens:
                return
            if len(tokens) > 508:
                if len(piece) < 8:
                    raise ValueError("Phrase is too long")
                for small in chunks(piece, len(piece)//2):
                    yield from encode(small)
                return
            index = np.argmin(np.abs(np.array(metadata["centers"]) - len(tokens)))
            style = np.asarray([metadata["styles"][index]], dtype=np.float32)
            durations, prosody, features = encoder.run(["durations", "prosody", "text"], {
                "tokens": np.array([[0, *tokens, 0]], dtype=np.int64), "style": style})
            if durations.min() < 1 or not 1 <= durations.sum() <= 6000:
                raise ValueError("Invalid duration")
            yield durations[0], prosody, features, style

        phrases = (part for piece in chunks(verbalize(text), 42 if short else 155)
                   for part in encode(piece))
        if short or window:
            # Copy small feature matrices so OrtValues don't retain the session.
            phrases = [tuple(x.copy() for x in p) for p in phrases]
            encoder = None
            before = time.perf_counter()
            decoder = session(path / "decoder.onnx", compact)
            render.load_time = time.perf_counter() - before
        for durations, prosody, features, style in phrases:
            inputs = {"prosody": np.repeat(prosody, durations, axis=2),
                      "text": np.repeat(features, durations, axis=2), "style": style}
            yield windowed_audio(decoder, inputs) if window else decoder.run(None, inputs)[0].ravel()
    return 24000, render


def mms():
    import numpy as np
    path = MODELS / "mms"
    vocab = json.loads((path / "vocab.json").read_text())
    engine = session(path / "onnx/model.onnx")

    def render(text):
        for piece in chunks(text, 110):
            values = [vocab[c] for c in piece if c in vocab]
            if not values:
                continue
            ids = np.zeros((1, len(values) * 2 + 1), dtype=np.int64)
            ids[0, 1::2] = values
            yield engine.run(None, {"input_ids": ids, "attention_mask": np.ones_like(ids)})[0].ravel()
    return 16000, render


def f5():
    import torch
    import soundfile
    from f5_tts.model import CFM, DiT
    from safetensors.torch import load_file
    from vocos import Vocos
    torch.set_num_threads(4)
    torch.manual_seed(7)
    device = "mps" if torch.backends.mps.is_available() else "cpu"
    path = MODELS / "f5"
    vocab = {ch: i for i, ch in enumerate((path / "vocab.txt").read_text().splitlines())}
    with torch.inference_mode():
        net = DiT(dim=1024, depth=22, heads=16, ff_mult=2, text_dim=512, conv_layers=4,
                  text_num_embeds=len(vocab), mel_dim=100)
        model = CFM(transformer=net, vocab_char_map=vocab, odeint_kwargs={"method": "euler"})
        state = {k.removeprefix("ema_model."): v for k, v in load_file(str(path / "model.safetensors")).items()
                 if k not in ("initted", "step") and not k.startswith("ema_model.mel_spec.")}
        model.load_state_dict(state)
        del state
        model.eval().to(device)
        vocos = Vocos.from_hparams(str(MODELS / "vocos/config.yaml"))
        vocos.load_state_dict(torch.load(MODELS / "vocos/pytorch_model.bin", map_location="cpu", weights_only=True))
        vocos.eval()
        data, sr = soundfile.read(path / "ref_sample.wav", dtype="float32")
        if sr != 24000:
            raise ValueError("Unexpected F5 sample rate")
        ref = torch.from_numpy(data).reshape(1, -1)
        edges = torch.where(ref.abs()[0] > ref.abs().max() * 10 ** (-35/20))[0]
        ref = ref[:, max(0, int(edges[0])-1200):int(edges[-1])+1200].to(device)
        frames = ref.shape[-1] // 256
    prompt = "အပြင် မသွားရလို့ စိတ်ညစ်နေပါတယ် မိုးတွေ တအား ရွာနေပါတယ် "

    def render(text):
        with torch.inference_mode():
            for piece in chunks(text, 90):
                syllables = len(re.findall(r"[က-အ](?!်)", piece))
                duration = frames + int((max(1, syllables)*0.28 + 0.45) * 24000 / 256)
                pred, _ = model.sample(cond=ref, text=[prompt + piece], duration=duration, steps=24,
                                       cfg_strength=2.0, sway_sampling_coef=-1.0)
                mel = pred[:, frames:, :].float().permute(0, 2, 1).cpu()
                yield vocos.decode(mel).flatten().numpy()
    return 24000, render


def vox():
    import mlx.core as mx
    import numpy as np
    from mlx_audio.tts import load_model
    mx.random.seed(7)
    model = load_model(str(MODELS / "vox"))
    mx.eval(model.parameters())
    mx.synchronize()

    def render(text):
        for piece in chunks(text, 120):
            # Bound decoding even if the model misses its stop token.
            for result in model.generate(text=piece, inference_timesteps=7, cfg_value=2.0,
                                         max_tokens=max(60, 3 * len(piece))):
                yield np.array(result.audio).ravel()
    return model.sample_rate, render


def generate(name, text, path):
    import numpy as np
    if not 1 <= len(text) <= 600 or not re.search("[က-ဪဿ]", text):
        raise ValueError("Enter a short Burmese passage")
    engines = {"mms": mms, "f5": f5, "vox": vox}
    sr, render = engines[name]() if name in engines else nara(name)
    started = time.perf_counter()
    pieces = list(render(text))
    elapsed = time.perf_counter() - started - getattr(render, "load_time", 0)
    if not pieces:
        raise ValueError("No phonemes")
    parts = []
    for part in pieces:
        if parts:
            parts.append(np.zeros(round(sr * 0.15), np.float32))
        parts.append(part)
    audio = np.concatenate(parts)
    if not np.isfinite(audio).all() or audio.size < sr / 10 or np.max(np.abs(audio)) < 1e-4:
        raise ValueError("Invalid audio")
    audio = (audio * (30000 / np.abs(audio).max())).astype("<i2")
    with wave.open(str(path), "wb") as f:
        f.setparams((1, 2, sr, 0, "NONE", "not compressed"))
        f.writeframes(audio.tobytes())
    return dict(synthesis=elapsed, peak=resource.getrusage(resource.RUSAGE_SELF).ru_maxrss)


if __name__ == "__main__":
    with contextlib.redirect_stdout(sys.stderr):
        result = generate(sys.argv[1], sys.stdin.read().strip(), Path(sys.argv[2]))
    print(json.dumps(result))
