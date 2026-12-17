#!/usr/bin/env bash
# Download and stage the official sherpa-onnx QNN Parakeet TDT 0.6B v3 model (VoxTrans Snapdragon HTP v75 only).
# Usage: ./scripts/fetch-parakeet-qnn-model.sh [output-dir]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="${1:-$ROOT/resources/models/parakeet_qnn}"
URL="${PARAKEET_QNN_URL:-https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models-qnn-2/sherpa-onnx-qnn-parakeet-tdt-0.6b-v3-10s-android-aarch64.tar.bz2}"

mkdir -p "$OUT"
if [ -f "$OUT/libencoder.so" ] && [ -f "$OUT/libdecoder.so" ] && [ -f "$OUT/libjoiner.so" ] && [ -f "$OUT/tokens.txt" ]; then
  echo "QNN model already present in $OUT"
else
  command -v curl >/dev/null 2>&1 || { echo "ERROR: curl not found" >&2; exit 1; }
  command -v tar >/dev/null 2>&1 || { echo "ERROR: tar not found" >&2; exit 1; }
  TMP="$(mktemp -d)"
  trap 'rm -rf "$TMP"' EXIT
  echo "Downloading $URL"
  curl -L --fail --retry 5 --retry-delay 3 --max-time 1200 -o "$TMP/parakeet-qnn.tar.bz2" "$URL"
  tar -xjf "$TMP/parakeet-qnn.tar.bz2" -C "$TMP"
  SRC="$TMP/sherpa-onnx-qnn-parakeet-tdt-0.6b-v3-10s-android-aarch64"
  [ -d "$SRC" ] || SRC="$(find "$TMP" -maxdepth 2 -type d -name 'sherpa-onnx-qnn-parakeet*' | head -1)"
  [ -d "$SRC" ] || { echo "ERROR: extracted model directory not found" >&2; exit 1; }
  cp "$SRC/libencoder.so" "$SRC/libdecoder.so" "$SRC/libjoiner.so" "$SRC/tokens.txt" "$OUT/"
  [ -f "$SRC/info.txt" ] && cp "$SRC/info.txt" "$OUT/"
  cp "$SRC/LICENSE" "$OUT/" 2>/dev/null || true
fi

echo "Staged in $OUT:"
ls -lh "$OUT"
echo "SHA-256:"
sha256sum "$OUT/libencoder.so" "$OUT/libdecoder.so" "$OUT/libjoiner.so" "$OUT/tokens.txt"
cat <<'TIP'
Next steps (VoxTrans only, Snapdragon SM8650/SM8635/SM7675 / HTP v75):
  1. Push the 4 files to the phone Download folder:
     adb push <dir>/libencoder.so <dir>/libdecoder.so <dir>/libjoiner.so <dir>/tokens.txt /sdcard/Download/
  2. In VoxTrans: Settings -> Speech recognition -> Parakeet QNN -> Import QNN, multi-select all 4 files.
     (Android linker requires QNN model .so files inside app internal storage; the app copies them to files/parakeet_qnn.)
  3. First load compiles the NPU context cache (~30 s, ~617 MB); keep ~1.2 GB free. CPU Parakeet remains as fallback.
TIP
