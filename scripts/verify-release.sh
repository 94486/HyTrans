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
APKSIGNER=""
for cand in "$BT/apksigner" "$BT/apksigner.bat"; do [ -f "$cand" ] && APKSIGNER="$cand" && break; done
if [ -z "$APKSIGNER" ]; then echo "ERROR: apksigner not found" >&2; exit 1; fi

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
  "$APKSIGNER" verify "$f" || fail "APK signature verification failed: $f"
done

file_sha256() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | awk '{print $1}'
  else
    shasum -a 256 "$1" | awk '{print $1}'
  fi
}
HY_HASH="$(file_sha256 "$HY_OUT")"
VOX_HASH="$(file_sha256 "$VOX_OUT")"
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

command -v unzip >/dev/null 2>&1 || fail "unzip not found (needed to verify APK contents)"
if unzip -Z1 "$HY_OUT" | grep -q "^assets/bundled/"; then
  fail "HyTrans APK still contains bundled model assets"
fi
if unzip -Z1 "$VOX_OUT" | grep -q "^assets/bundled/"; then
  fail "VoxTrans APK still contains bundled model assets"
fi
if [ -f resources/packs/index.json ]; then
  grep -q "HyTrans-FullPack-1.0.0.zip" resources/packs/index.json || fail "model pack index missing HyTrans-FullPack"
  grep -q "VoxTrans-FullPack-1.0.0.zip" resources/packs/index.json || fail "model pack index missing VoxTrans-FullPack"
  if grep -Eq "Huihui-HY-MT1.5-1.8B-Pack|Parakeet-CPU-Pack|Parakeet-QNN-v75-Pack" resources/packs/index.json; then
    fail "model pack index still contains obsolete standalone packs"
  fi
fi

if [ -f resources/packs/SHA256SUMS ]; then
  while IFS= read -r line || [ -n "$line" ]; do
    [ -z "$line" ] && continue
    expected="${line%% *}"
    rel="${line#* }"
    rel="${rel#\*}"
    [ -f "resources/packs/$rel" ] || fail "model pack file missing: resources/packs/$rel"
    actual="$(file_sha256 "resources/packs/$rel")"
    [ "$actual" = "$expected" ] || fail "model pack checksum mismatch: $rel (expected $expected, got $actual)"
  done < resources/packs/SHA256SUMS
  echo "Model pack SHA-256SUMS verification OK"
fi

bash scripts/check-doc-versions.sh || fail "documentation version headers are out of date"

echo "Release verification OK"
