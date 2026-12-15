"""Pack the original Freococo comparison voice for the Mac Voice Lab only."""
import hashlib
import pathlib
import sys
import tempfile
import urllib.request

import torch
from myanmar_tts.api import StableTTSAPI, load_and_resample_audio
from myanmar_tts.text import symbols

REV = "462c8b95b7dc50fb4d1cbf18c49642e247c75ec8"
ASSETS = pathlib.Path(__file__).resolve().parent / ".build"
CACHE = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else pathlib.Path.home() / ".cache/mboard-tts"


def fetch(name, sha):
    path = CACHE / pathlib.Path(name).name
    if not path.exists():
        CACHE.mkdir(exist_ok=True, parents=True)
        urllib.request.urlretrieve(f"https://huggingface.co/freococo/MyanmarTTS/resolve/{REV}/{name}", path)
    if hashlib.sha256(path.read_bytes()).hexdigest() != sha:
        raise ValueError(f"Hash mismatch for {name}")
    return str(path)


@torch.inference_mode()
def pack():
    ASSETS.mkdir(exist_ok=True)
    torch.set_num_threads(1)
    api = StableTTSAPI(
        fetch("model_fp16.pt", "48c778d162141ed399a17be67c1fa5bbd15377fbf26e319cf5189f2080a71ef3"),
        fetch("vocos.pt", "0cfbc25b8ac9e2994867af215b4cb5577cf60a52556c3bd1156b6954d0e9db98"))
    ref = fetch("samples/sample_0.wav", "4293f6cece8a82583ffc11f6a74075fbd19297bdeab5c1d6407700b4b48e9d72")
    model, voc = api.tts_model, api.vocoder_model
    speaker = model.ref_encoder(api.mel_extractor(load_and_resample_audio(ref, 44100)), None)
    enc, dp, dec = model.encoder, model.dp, model.decoder.estimator

    # Keep only the fixed voice, precomputing all time and speaker conditioning.
    with tempfile.NamedTemporaryFile(dir=ASSETS, delete=False) as out:
        def floats(*tensors):
            for tensor in tensors:
                out.write(tensor.numpy().astype("<f4").tobytes())

        def linear(layer):
            w = layer.weight
            w = w.permute(2, 1, 0) if w.dim() == 3 else w.T
            out.write(w.numpy().astype("<f2").tobytes())
            floats(layer.bias)

        def block(b, decoder=False):
            floats(b.adaLN_modulation(speaker))
            if decoder:
                floats(b.adaLN_modulation(model.fake_speaker))
            for layer in (b.attn.conv_q, b.attn.conv_k, b.attn.conv_v, b.attn.conv_o,
                          b.mlp.conv_1, b.mlp.conv_2):
                linear(layer)

        assert len(symbols) == 98
        out.write(b"MBT1" + "".join(symbols).encode("utf-16-le"))
        floats(enc.emb.weight * enc.scale)
        for b in enc.encoder:
            block(b)
        linear(enc.proj)
        floats(dp.cond(speaker.unsqueeze(-1)))
        for conv, norm in ((dp.conv1, dp.norm1), (dp.conv2, dp.norm2)):
            linear(conv)
            floats(norm.weight, norm.bias)
        linear(dp.proj)
        floats(model.fake_content)
        for layer in dec.cond_proj[::2]:
            linear(layer)
        linear(dec.in_proj)
        for layer in dec.lsc_layers:
            linear(layer)
        times = dec.time_mlp(dec.time_embeddings(torch.arange(8) / 8))
        for layer in dec.blocks:
            floats(layer.time_fusion.film(times.unsqueeze(-1)))
            block(layer.block, True)
        linear(dec.final_proj)
        v = voc.backbone
        linear(v.embed)
        floats(v.norm.weight, v.norm.bias)
        for b in v.convnext:
            floats(b.dwconv.weight.squeeze(1).T, b.dwconv.bias, b.norm.weight, b.norm.bias, b.gamma)
            linear(b.pwconv1)
            linear(b.pwconv2)
        floats(v.final_layer_norm.weight, v.final_layer_norm.bias)
        linear(voc.head.out)
        print("Packed voice bytes:", out.tell())
    pathlib.Path(out.name).replace(ASSETS / "Burmese.mbt")


if __name__ == "__main__":
    pack()
