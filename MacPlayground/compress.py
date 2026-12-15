"""Build experimental weight-only ONNX packs from pinned Nara Mini v1 voices."""
import argparse
from pathlib import Path
import shutil
import tempfile

import numpy as np
import onnx as ox
from onnx import TensorProto as T, helper, numpy_helper as tensor

from packs import NARA, OUTPUT, PROFILES, VOICES, size


def quantize(weight, bits):
    """Symmetric quantization with independent scales per contiguous weight group."""
    name = weight.name
    values = tensor.to_array(weight).astype(np.float32)
    group = 64 if bits == 4 else 256
    while values.size % group:
        group //= 2
    rows = values.reshape(-1, group)
    bound = (1 << (bits - 1)) - 1
    scales = np.abs(rows).max(axis=1) / bound
    scales[scales == 0] = 1
    q = np.rint(rows / scales[:, None]).clip(-bound, bound).astype(np.int8)
    if bits == 4:
        # ONNX INT4 stores the first element in the low nibble.
        packed = (q[:, 0::2] & 15) | ((q[:, 1::2] & 15) << 4)
        data = helper.make_tensor(name + ".q", T.INT4, q.shape, packed.tobytes(), raw=True)
    else:
        data = tensor.from_array(q, name + ".q")
    params = [data, tensor.from_array(scales, name + ".scale"),
              tensor.from_array(np.array(values.shape, dtype=np.int64), name + ".shape")]
    decoded = name + ".dq"
    nodes = [helper.make_node("DequantizeLinear", [data.name, params[1].name], [decoded], axis=0)]
    if weight.data_type == T.INT8:
        # Retain the publisher's activation calibration and quantized convolutions.
        nodes.extend([helper.make_node("Round", [decoded], [name + ".round"]),
                      helper.make_node("Cast", [name + ".round"], [name + ".i8"], to=T.INT8)])
        decoded = name + ".i8"
    nodes.append(helper.make_node("Reshape", [decoded, params[2].name], [name]))
    return params, nodes


def convert(model, profile, dest):
    graph = model.graph
    arrays, decoders = [], {}
    for item in graph.initializer:
        if profile != "mapped" and len(item.dims) >= 2 and len(item.raw_data) >= 16384 and (
            item.data_type == T.FLOAT or (item.data_type == T.INT8 and profile == "int4")
        ):
            params, nodes = quantize(item, 8 if profile == "int8" else 4)
            arrays.extend(params)
            decoders[item.name] = nodes
        else:
            arrays.append(item)

    # Insert each unpack operation immediately before the first consumer.
    nodes = []
    for node in graph.node:
        for key in node.input:
            nodes.extend(decoders.pop(key, []))
        nodes.append(node)
    if decoders:
        raise ValueError(f"Unused weights: {list(decoders)}")
    del graph.node[:]
    graph.node.extend(nodes)
    del graph.initializer[:]
    graph.initializer.extend(arrays)
    model.doc_string = f"Nara Mini v1 by Nara contributors. MBoard Voice Lab {profile} weight conversion."
    ox.save_model(model, dest, save_as_external_data=True, all_tensors_to_one_file=True,
                  location=dest.stem + ".bin", size_threshold=4096)
    ox.checker.check_model(str(dest))


def build(voice, profile):
    original = NARA / voice
    target = OUTPUT / f"{voice}-{profile}"
    OUTPUT.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=OUTPUT) as folder:
        folder = Path(folder)
        for name in ("encoder.onnx", "decoder.onnx"):
            model = ox.load(original / name)
            if profile in ("mixed", "int4"):
                model = ox.version_converter.convert_version(model, 21)
            convert(model, profile, folder / name)
            del model
        shutil.copyfile(original / "voice.json", folder / "voice.json")
        for name in ("LICENSE", "NOTICE"):
            shutil.copyfile(NARA.parent / name, folder / name)
        target.mkdir(exist_ok=True)
        for file in folder.iterdir():
            file.replace(target / file.name)
    print(target.name, round(size(target.name) / 2**20, 2), "MiB", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--voice", choices=VOICES, action="append")
    parser.add_argument("--profile", choices=PROFILES, action="append")
    args = parser.parse_args()
    for voice in args.voice or VOICES:
        for profile in args.profile or PROFILES:
            build(voice, profile)
