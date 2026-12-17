#!/usr/bin/env bash
# Build libparakeet_jni.so (ARMv8.2 dotprod+i8mm+fp16) and libparakeet_jni_base.so (ARMv8-A fallback)
# from transcribe.cpp v0.6.0 + Android NDK r29.
# Requirements: git, cmake>=3.16, ninja, Android NDK r29 at $ANDROID_NDK_HOME (or $ANDROID_HOME/ndk/29.*).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
NDK="${ANDROID_NDK_HOME:-}"
if [ -z "$NDK" ] && [ -n "$SDK" ]; then
  NDK="$(ls -d "$SDK"/ndk/29* 2>/dev/null | head -1 || true)"
fi
if [ -z "$NDK" ] || [ ! -d "$NDK" ]; then
  echo "ERROR: Android NDK r29 not found (set ANDROID_NDK_HOME)" >&2
  exit 1
fi
CMAKE="${CMAKE_BIN:-cmake}"
NINJA="${NINJA_BIN:-ninja}"
SRC_DIR="${TRANSCRIBE_SRC_DIR:-$ROOT/third_party/transcribe.cpp}"
BUILD_ROOT="${BUILD_ROOT:-$ROOT/build-parakeet}"
STRIP="$(find "$NDK/toolchains/llvm/prebuilt" -name llvm-strip -type f 2>/dev/null | head -1)"

if [ ! -f "$SRC_DIR/CMakeLists.txt" ]; then
  git clone --depth 1 --branch v0.6.0 https://github.com/handy-computer/transcribe.cpp "$SRC_DIR"
fi

TCOMMON=(
  -G Ninja
  -DCMAKE_MAKE_PROGRAM="$NINJA"
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake"
  -DANDROID_ABI=arm64-v8a
  -DANDROID_PLATFORM=29
  -DANDROID_STL=c++_shared
  -DCMAKE_BUILD_TYPE=Release
  -DCMAKE_C_FLAGS="-fPIC -O3"
  -DCMAKE_CXX_FLAGS="-fPIC -O3"
)

build_variant() {
  local name="$1" arch="$2" out_name="$3"
  local tb="$BUILD_ROOT/transcribe-$name"
  local jb="$BUILD_ROOT/jni-$name"
  local arch_opt=()
  if [ -n "$arch" ]; then arch_opt=(-DGGML_CPU_ARM_ARCH="$arch"); fi
  "$CMAKE" -S "$SRC_DIR" -B "$tb" "${TCOMMON[@]}" "${arch_opt[@]}" \
    -DBUILD_SHARED_LIBS=OFF \
    -DTRANSCRIBE_BUILD_SHARED=OFF \
    -DTRANSCRIBE_BUILD_TESTS=OFF \
    -DTRANSCRIBE_BUILD_EXAMPLES=OFF \
    -DTRANSCRIBE_BUILD_TOOLS=OFF \
    -DTRANSCRIBE_METAL=OFF -DTRANSCRIBE_VULKAN=OFF -DTRANSCRIBE_CUDA=OFF \
    -DTRANSCRIBE_USE_OPENMP=OFF -DTRANSCRIBE_USE_SYSTEM_BLAS=OFF \
    -DGGML_NATIVE=OFF -DGGML_OPENMP=OFF -DGGML_CCACHE=OFF
  "$CMAKE" --build "$tb" --target transcribe
  "$CMAKE" -S "$ROOT/third_party/parakeet_jni" -B "$jb" "${TCOMMON[@]}" \
    -DTRANSCRIBE_SRC_DIR="$SRC_DIR" -DTRANSCRIBE_BUILD_DIR="$tb"
  "$CMAKE" --build "$jb" --target parakeet_jni
  local out="$BUILD_ROOT/$out_name"
  cp "$jb/libparakeet_jni.so" "$out"
  "$STRIP" --strip-unneeded "$out"
  cp "$out" "$ROOT/app/src/hymt/jniLibs/arm64-v8a/$out_name"
  cp "$out" "$ROOT/app/src/voxnexus/jniLibs/arm64-v8a/$out_name"
  echo "OK: $out"
}

# Optimized: ARMv8.2-A + dotprod + i8mm + fp16 (Snapdragon 8 Gen 3 / Dimensity 9400+ etc.)
build_variant opt "armv8.2-a+dotprod+i8mm+fp16" libparakeet_jni.so
# Baseline fallback: plain ARMv8-A for older arm64 devices
build_variant base "" libparakeet_jni_base.so
