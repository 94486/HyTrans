#!/usr/bin/env bash
# Verify final APKs: existence, 16KB alignment, SHA-256 and documentation consistency.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ]; then echo "ERROR: ANDROID_HOME not set" >&2; exit 1; fi
BT="$SDK/build-tools/35.0.0"
if [ ! -f "$BT/zipalign" ] && [ ! -f "$BT/zipalign.exe" ]; then
  BT="$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1 || true)"
fi
ZIPALIGN=""
for cand in "$BT/zipalign" "$BT/zipalign.exe"; do [ -f "$cand" ] && ZIPALIGN="$cand" && break; done
if [ -z "$ZIPALIGN" ]; then echo "ERROR: zipalign not found" >&2; exit 1; fi

if [ ! -f version.properties ]; then echo "ERROR: version.properties missing" >&2; exit 1; fi
ver_prop() { grep -m1 "^$1=" version.properties | cut -d= -f2- | tr -d '\r'; }
HY_VER="$(ver_prop hymt.versionName)"
VOX_VER="$(ver_prop voxnexus.versionName)"
HY_OUT="dist/HyTrans-${HY_VER}-debug.apk"
VOX_OUT="dist/VoxTrans-${VOX_VER}-debug.apk"

fail() { echo "FAIL: $*" >&2; exit 1; }
for f in "$HY_OUT" "$VOX_OUT"; do
  [ -f "$f" ] || fail "missing $f"
  "$ZIPALIGN" -c -P 16 4 "$f" || fail "16KB alignment failed: $f"
done

if command -v sha256sum >/dev/null 2>&1; then
  HY_HASH="$(sha256sum "$HY_OUT" | awk '{print $1}')"
  VOX_HASH="$(sha256sum "$VOX_OUT" | awk '{print $1}')"
else
  HY_HASH="$(shasum -a 256 "$HY_OUT" | awk '{print $1}')"
  VOX_HASH="$(shasum -a 256 "$VOX_OUT" | awk '{print $1}')"
fi
echo "HyTrans v${HY_VER}: $HY_OUT"
echo "  SHA-256: $HY_HASH"
echo "VoxTrans v${VOX_VER}: $VOX_OUT"
echo "  SHA-256: $VOX_HASH"

[ -f docs/FINAL_REPORT.md ] || fail "docs/FINAL_REPORT.md missing"
grep -q "HyTrans-${HY_VER}-debug.apk" docs/FINAL_REPORT.md || fail "FINAL_REPORT.md missing HyTrans ${HY_VER} APK name"
grep -q "$HY_HASH" docs/FINAL_REPORT.md || fail "FINAL_REPORT.md HyTrans hash mismatch (update docs after build)"
grep -q "VoxTrans-${VOX_VER}-debug.apk" docs/FINAL_REPORT.md || fail "FINAL_REPORT.md missing VoxTrans ${VOX_VER} APK name"
grep -q "$VOX_HASH" docs/FINAL_REPORT.md || fail "FINAL_REPORT.md VoxTrans hash mismatch (update docs after build)"

[ -f docs/CHANGELOG.md ] || fail "docs/CHANGELOG.md missing"
grep -q "$HY_HASH" docs/CHANGELOG.md || fail "CHANGELOG.md missing current HyTrans hash"
grep -q "$VOX_HASH" docs/CHANGELOG.md || fail "CHANGELOG.md missing current VoxTrans hash"

[ -f README.md ] || fail "README.md missing"
grep -q "${HY_VER}" README.md || fail "README.md missing HyTrans version ${HY_VER}"
grep -q "${VOX_VER}" README.md || fail "README.md missing VoxTrans version ${VOX_VER}"

command -v unzip >/dev/null 2>&1 || fail "unzip not found (needed to verify bundled models)"
for entry in \
  assets/bundled/sensevoice/model.int8.onnx \
  assets/bundled/sensevoice/tokens.txt \
  assets/bundled/ocr/PP-OCRv6_det_small.onnx \
  assets/bundled/ocr/PP-OCRv6_rec_small.onnx \
  assets/bundled/ocr/ppocrv6_dict.txt \
  assets/bundled/ocr/ch_ppocr_mobile_v2.0_cls_mobile.onnx; do
  unzip -Z1 "$HY_OUT" | grep -qx "$entry" || fail "HyTrans APK missing bundled asset: $entry"
  unzip -Z1 "$VOX_OUT" | grep -qx "$entry" || fail "VoxTrans APK missing bundled asset: $entry"
done
unzip -Z1 "$VOX_OUT" | grep -qx "assets/bundled/voxnexus/VoxNexus-MT-0.6B-Q4_0.gguf" || fail "VoxTrans APK missing bundled VoxNexus model"
if unzip -Z1 "$HY_OUT" | grep -q "^assets/bundled/voxnexus/"; then
  fail "HyTrans APK should not bundle VoxNexus model"
fi

echo "Release verification OK"
