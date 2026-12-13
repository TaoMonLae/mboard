#!/usr/bin/env python3
"""Android port of MBoard's Scripts/prepare-dictation.sh conversion.
Input from https://huggingface.co/thura2/freococo-myanmar-asr-onnx/resolve/e5041e673745d9fcd62872710820c22d8ccb9307/freococo.onnx
"""
import logging, os, sys, tempfile
from pathlib import Path
import numpy as np
import onnx
from onnx import helper, numpy_helper, TensorProto
import onnxruntime as ort
from onnxruntime.quantization import matmul_nbits_quantizer
import hashlib

if ort.__version__ != "1.24.2":
    raise SystemExit("Install onnxruntime==1.24.2 for model conversion.")

logging.getLogger("onnxruntime.quantization").setLevel(logging.WARNING)
if len(sys.argv) != 3:
    raise SystemExit("Usage: prepare_speech.py freococo.onnx output.ort")
src_model, out_ort = sys.argv[1], Path(sys.argv[2])
if hashlib.sha256(Path(src_model).read_bytes()).hexdigest() != "07f445eb6fd7b558e3d59accd8bdbd579f4af13ef15cd2efb8d271eca0209a3c":
    raise SystemExit("Incorrect model digest")


with tempfile.TemporaryDirectory() as tmp:
    # 1. Run target-independent graph optimizations (FusedConv, FusedMatMul, QuickGelu, constant folding).
    opt_onnx = os.path.join(tmp, "opt.onnx")
    opts = ort.SessionOptions()
    opts.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_EXTENDED
    opts.optimized_model_filepath = opt_onnx
    ort.InferenceSession(src_model, sess_options=opts, providers=["CPUExecutionProvider"])

    # 2. Quantize MatMul weights to 4-bit asymmetric (block_size=32) while keeping activations in FP32.
    q_onnx = os.path.join(tmp, "q.onnx")
    quantizer = matmul_nbits_quantizer.MatMulNBitsQuantizer(
        opt_onnx, bits=4, block_size=32, is_symmetric=False
    )
    quantizer.process()
    quantizer.model.save_model_to_file(q_onnx)

    # 3. Store Conv/FusedConv weights in FP16 with an explicit Cast to FP32 at runtime.
    m = onnx.load(q_onnx)
    init_map = {t.name: t for t in m.graph.initializer}
    conv_weight_names = {
        n.input[1]
        for n in m.graph.node
        if n.op_type in ("Conv", "FusedConv")
        and len(n.input) >= 2
        and n.input[1] in init_map
        and init_map[n.input[1]].data_type == TensorProto.FLOAT
    }
    new_inits = []
    renamed = {}
    for t in m.graph.initializer:
        if t.name in conv_weight_names:
            arr = numpy_helper.to_array(t).astype(np.float16)
            fp16_name = t.name + "__fp16"
            new_inits.append(numpy_helper.from_array(arr, name=fp16_name))
            renamed[t.name] = fp16_name
        else:
            new_inits.append(t)
    del m.graph.initializer[:]
    m.graph.initializer.extend(new_inits)

    new_nodes = []
    created_casts = set()
    for n in m.graph.node:
        for idx, inp in enumerate(n.input):
            if inp in renamed:
                cast_out = inp + "__f32"
                if inp not in created_casts:
                    new_nodes.append(
                        helper.make_node("Cast", [renamed[inp]], [cast_out], to=TensorProto.FLOAT)
                    )
                    created_casts.add(inp)
                n.input[idx] = cast_out
        new_nodes.append(n)
    del m.graph.node[:]
    m.graph.node.extend(new_nodes)

    fp16_onnx = os.path.join(tmp, "fp16.onnx")
    onnx.save(m, fp16_onnx)

    # 4. Serialize to ORT without constant-folding the FP16 Cast nodes back into FP32 weights.
    export_opts = ort.SessionOptions()
    export_opts.graph_optimization_level = ort.GraphOptimizationLevel.ORT_DISABLE_ALL
    export_opts.optimized_model_filepath = str(out_ort)
    ort.InferenceSession(fp16_onnx, sess_options=export_opts, providers=["CPUExecutionProvider"])
print(hashlib.sha256(out_ort.read_bytes()).hexdigest(), out_ort)
