#!/usr/bin/env bash
# Build libppocr_jni.so (RapidOCRLite static + JNI wrapper) for arm64-v8a.
# Requirements: git, cmake>=3.20, ninja, Android NDK r29 at $ANDROID_NDK_HOME (or $ANDROID_HOME/ndk/29.*).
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
SRC_DIR="${RAPIDOCRLITE_SRC_DIR:-$ROOT/third_party/RapidOCRLite}"
BUILD_ROOT="${BUILD_ROOT:-$ROOT/build-ppocr}"
# 固定到当前 libppocr_jni.so 验证过的 RapidOCRLite 提交，避免上游 main 变动导致不可复现
RAPIDOCRLITE_REF="${RAPIDOCRLITE_REF:-3ee105a}"
STRIP="$(find "$NDK/toolchains/llvm/prebuilt" -name llvm-strip -type f 2>/dev/null | head -1)"

if [ ! -f "$SRC_DIR/CMakeLists.txt" ]; then
  git clone --filter=blob:none --no-checkout https://github.com/RapidAI/RapidOCRLite "$SRC_DIR"
  git -C "$SRC_DIR" checkout --detach "$RAPIDOCRLITE_REF"
fi

COMMON=(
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

LIB_BUILD="$BUILD_ROOT/rapidocrlite"
JNI_BUILD="$BUILD_ROOT/jni"
mkdir -p "$BUILD_ROOT"

"$CMAKE" -S "$SRC_DIR" -B "$LIB_BUILD" "${COMMON[@]}" \
  -DPPOCR_BUILD_SHARED=OFF \
  -DPPOCR_BUILD_STATIC=ON \
  -DPPOCR_BUILD_EXAMPLES=OFF \
  -DPPOCR_BUILD_TESTS=OFF \
  -DPPOCR_ENABLE_VULKAN=OFF \
  -DPPOCR_ENABLE_METAL=OFF
"$CMAKE" --build "$LIB_BUILD" --target ppocr

"$CMAKE" -S "$ROOT/third_party/ppocr_jni" -B "$JNI_BUILD" "${COMMON[@]}" \
  -DRAPIDOCRLITE_SRC_DIR="$SRC_DIR" \
  -DRAPIDOCRLITE_BUILD_DIR="$LIB_BUILD"
"$CMAKE" --build "$JNI_BUILD" --target ppocr_jni

out="$BUILD_ROOT/libppocr_jni.so"
cp "$JNI_BUILD/libppocr_jni.so" "$out"
"$STRIP" --strip-unneeded "$out"
cp "$out" "$ROOT/app/src/hymt/jniLibs/arm64-v8a/libppocr_jni.so"
cp "$out" "$ROOT/app/src/voxnexus/jniLibs/arm64-v8a/libppocr_jni.so"
echo "OK: $out (RapidOCRLite ref $RAPIDOCRLITE_REF)"
