#!/usr/bin/env bash
# Extra Linux validation of the ARM64 path. Does not install or change any APK.
set -euo pipefail
cd "$(dirname "$0")/.."
tree=$(realpath "${1:?Output of build_translator.sh in android or spm mode}")
model=$(realpath "${2:?Directory containing both original translation files}")
reference=$(realpath "${3:?Path to host/bridge/benchmark from the host build}")
tools="${ANDROID_NDK_HOME:?Use Android NDK r28c}/toolchains/llvm/prebuilt/linux-x86_64/bin"
qemu="${QEMU_AARCH64:-qemu-aarch64}"
"$qemu" --version
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
# Static bionic binaries run without Android logd. Route the embedded
# protobuf library's diagnostic handler to stderr for this benchmark only.
cat > "$scratch/log.cpp" <<'EOF'
#include <stdio.h>
extern "C" int __android_log_write(int, const char *tag, const char *msg) {
    return fprintf(stderr, "%s: %s\n", tag ? tag : "", msg ? msg : "");
}
EOF
"$tools/aarch64-linux-android26-clang++" -static -std=c++17 -O3 -ffp-contract=fast \
    -fno-math-errno -Wall -Wextra -I "$tree/spm/src" native/benchmark.cpp "$scratch/log.cpp" \
    "$tree/arm64-v8a/src/libsentencepiece.a" -o "$scratch/benchmark-arm64" -ldl -lm
echo "Linux host reference"
"$reference" "$model" | tee "$scratch/host.log"
echo "Android ARM64 binary under CPU emulation. Durations are not device measurements."
"$qemu" "$scratch/benchmark-arm64" "$model" | tee "$scratch/arm64.log"
python3 - "$scratch" <<'PY'
from pathlib import Path
import sys
def prompts(name):
    lines = (Path(sys.argv[1]) / name).read_text(encoding="utf-8").splitlines()
    return [line.rsplit(" [", 1)[0] for line in lines if " -> " in line]
arm = prompts("arm64.log")
if len(arm) != 14 or arm != prompts("host.log"):
    raise SystemExit("Decoded output differs or benchmark incomplete")
print("PASS all 14 raw outputs matched across host and emulated ARM64")
PY
