"""Build mixed INT4/INT8 ONNX packs from pinned Nara Mini v1 voices."""
import argparse
from pathlib import Path
import shutil
import tempfile

import numpy as np
import onnx as ox
from onnx import TensorProto as T, helper, numpy_helper as tensor

CACHE = Path(__file__).resolve().parent / ".build"
NARA = CACHE / "nara/onnx"
OUTPUT = CACHE / "packs"
VOICES = ("htet-myat", "shoon", "thazin", "ko-banyar")


def quantize(weight):
    """Symmetric quantization with independent scales per contiguous weight group."""
    name = weight.name
    values = tensor.to_array(weight).astype(np.float32)
    group = 64
    while values.size % group:
        group //= 2
    rows = values.reshape(-1, group)
    bound = 7
    scales = np.abs(rows).max(axis=1) / bound
    scales[scales == 0] = 1
    q = np.rint(rows / scales[:, None]).clip(-bound, bound).astype(np.int8)
    # ONNX INT4 stores the first element in the low nibble.
    packed = (q[:, 0::2] & 15) | ((q[:, 1::2] & 15) << 4)
    data = helper.make_tensor(name + ".q", T.INT4, q.shape, packed.tobytes(), raw=True)
    params = [data, tensor.from_array(scales, name + ".scale"),
              tensor.from_array(np.array(values.shape, dtype=np.int64), name + ".shape")]
    decoded = name + ".dq"
    nodes = [helper.make_node("DequantizeLinear", [data.name, params[1].name], [decoded], axis=0)]
    nodes.append(helper.make_node("Reshape", [decoded, params[2].name], [name]))
    return params, nodes


def convert(model, dest):
    graph = model.graph
    arrays, decoders = [], {}
    for item in graph.initializer:
        # Keep the original INT8 convolutions and their activation calibration.
        if item.data_type == T.FLOAT and len(item.dims) >= 2 and len(item.raw_data) >= 16384:
            params, nodes = quantize(item)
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
    # This metadata is part of the published voices-v1 checksums.
    model.doc_string = "Nara Mini v1 by Nara contributors. MBoard Voice Lab mixed weight conversion."
    ox.save_model(model, dest, save_as_external_data=True, all_tensors_to_one_file=True,
                  location=dest.stem + ".bin", size_threshold=4096)
    ox.checker.check_model(str(dest))


def build(voice):
    original = NARA / voice
    target = OUTPUT / f"{voice}-mixed"
    OUTPUT.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=OUTPUT) as folder:
        folder = Path(folder)
        for name in ("encoder.onnx", "decoder.onnx"):
            model = ox.load(original / name)
            model = ox.version_converter.convert_version(model, 21)
            convert(model, folder / name)
            del model
        shutil.copyfile(original / "voice.json", folder / "voice.json")
        for name in ("LICENSE", "NOTICE"):
            shutil.copyfile(NARA.parent / name, folder / name)
        target.mkdir(exist_ok=True)
        for file in folder.iterdir():
            file.replace(target / file.name)
    print(target.name, round(sum(f.stat().st_size for f in target.iterdir()) / 2**20, 2), "MiB", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--voice", choices=VOICES, action="append")
    args = parser.parse_args()
    for voice in args.voice or VOICES:
        build(voice)
