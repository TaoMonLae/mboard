#!/bin/bash
# Copy only executable renderer assets, never legacy model files from an older build.
set -euo pipefail
src="$SCRIPT_INPUT_FILE_0"
dest="$TARGET_BUILD_DIR/$UNLOCALIZED_RESOURCES_FOLDER_PATH/nara"
mkdir -p "$dest/pack"
for file in index.html frontend.js render.js pack/{english.js,rules.json,ort.wasm.min.js,ort-wasm-simd-threaded.mjs,ort-wasm-simd-threaded.wasm}; do
    if [[ ! -s "$src/$file" ]]; then
        echo "error: Missing $file. Prepare Read Aloud as described in CONTRIBUTING.md."
        exit 1
    fi
    cp "$src/$file" "$dest/$file"
done
# Incremental builds may retain the former folder reference.
rm -f "$dest"/pack/{encoder.bin,encoder.onnx,decoder.bin,decoder.onnx,voice.json}
