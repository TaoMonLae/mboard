#!/usr/bin/env bash
# Rebuild the checked-in JNI libraries or the Linux host harness without a network connection.
set -euo pipefail
cd "$(dirname "$0")/.."
archive=$(realpath "${1:?Path to sentencepiece v0.2.1 source tarball}")
out=$(realpath -m "${2:?Scratch build directory outside the source tree}")
mode=${3:-android}
echo "c1a59e9259c9653ad0ade653dadff074cd31f0a6ff2a11316f67bee4189a8f1b  $archive" | sha256sum -c -
mkdir -p "$out/spm"
tar -xzf "$archive" --strip-components=1 -C "$out/spm"
build() {
    local abi=$1
    shift
    local dest="$out/$abi"
    local flags="-fPIC -fvisibility=hidden -ffile-prefix-map=$out=/build -ffile-prefix-map=$PWD=/mboard"
    cmake -G Ninja -S "$out/spm" -B "$dest" -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DSPM_ENABLE_SHARED=OFF \
        -DSPM_ENABLE_TCMALLOC=OFF -DSPM_DISABLE_EMBEDDED_DATA=ON \
        -DCMAKE_CXX_FLAGS="$flags" "$@"
    cmake --build "$dest" --parallel "${JOBS:-2}" --target sentencepiece-static
    if [[ $mode = spm ]]; then return; fi
    cmake -G Ninja -S native -B "$dest/bridge" -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_CXX_FLAGS="$flags" -DSPM_INCLUDE="$out/spm/src" \
        -DSPM_STATIC="$dest/src/libsentencepiece.a" "$@"
    cmake --build "$dest/bridge" --parallel "${JOBS:-2}"
    if [[ $abi != host ]]; then
        local tools="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
        local target=app/src/main/jniLibs/$abi/libmbtranslate.so
        mkdir -p "$(dirname "$target")"
        "$tools/llvm-strip" --strip-unneeded "$dest/bridge/libmbtranslate.so" -o "$target"
        sha256sum "$target"
    fi
}
if [[ $mode = host ]]; then
    build host
    exit 0
fi
[[ $mode = android || $mode = spm ]] || exit 2
grep -q 'Pkg.Revision = 28.2.13676358' "${ANDROID_NDK_HOME:?Use Android NDK r28c}/source.properties"
for abi in arm64-v8a x86_64; do
    build "$abi" -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-26 -DANDROID_STL=c++_static \
        -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON
done
