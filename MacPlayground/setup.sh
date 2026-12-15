#!/bin/bash
# Recreate the standalone Mac tools. No mobile project is built or installed.
set -euo pipefail
cd "$(dirname "$0")"
if [[ "$(uname -sm)" != "Darwin arm64" ]]; then
    echo "Voice Lab requires an Apple Silicon Mac." >&2
    exit 1
fi
command -v uv >/dev/null || { echo "Install uv to prepare Voice Lab." >&2; exit 1; }
mkdir -p .build
if [[ ! -f ../android/app/src/main/assets/speech/Burmese.mbt ]]; then
    uv run --no-project --python 3.12 --with torch==2.8.0 --with torchaudio==2.8.0 \
      --with myanmartts==1.0.2 python ../android/tools/prepare_read_aloud.py
fi

# Pinned environments contain the runtime dependencies only. F5's training
# and web UI extras aren't needed, and MLX uses a different Transformers.
for env in py mlx quant; do
    lock=requirements.txt
    if [[ "$env" == mlx ]]; then lock=requirements-mlx.txt; fi
    if [[ "$env" == quant ]]; then lock=requirements-quant.txt; fi
    if [[ ! -x .build/$env/bin/python ]]; then
        uv venv --python 3.12 ".build/$env"
    fi
    uv pip install --python ".build/$env/bin/python" --no-deps -r "$lock"
done
.build/py/bin/python fetch.py
.build/quant/bin/python compress.py
./build.sh
.build/py/bin/python samples.py
echo 'Ready. Open MBoard Voice Lab.app in this folder.'
