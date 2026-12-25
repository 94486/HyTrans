#!/usr/bin/env bash
# Ensure docs headers declaring 适用版本 stay in sync with version.properties.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

[ -f version.properties ] || { echo "ERROR: version.properties missing" >&2; exit 1; }
ver_prop() { grep -m1 "^$1=" version.properties | cut -d= -f2- | tr -d '\r'; }
HY_VER="$(ver_prop hymt.versionName)"
HY_CODE="$(ver_prop hymt.versionCode)"
VOX_VER="$(ver_prop voxnexus.versionName)"
VOX_CODE="$(ver_prop voxnexus.versionCode)"
if [ -z "$HY_VER" ] || [ -z "$HY_CODE" ] || [ -z "$VOX_VER" ] || [ -z "$VOX_CODE" ]; then
  echo "ERROR: version.properties incomplete" >&2
  exit 1
fi

bad=0
for f in docs/*.md; do
  [ -f "$f" ] || continue
  line="$(grep -m1 "适用版本" "$f" || true)"
  [ -z "$line" ] && continue
  if ! printf '%s' "$line" | grep -q "HyTrans \*\*${HY_VER}\*\*（versionCode ${HY_CODE}）"; then
    echo "OUTDATED: $f (expected HyTrans **${HY_VER}**（versionCode ${HY_CODE}）)" >&2
    bad=1
  fi
  if ! printf '%s' "$line" | grep -q "VoxTrans \*\*${VOX_VER}\*\*（versionCode ${VOX_CODE}）"; then
    echo "OUTDATED: $f (expected VoxTrans **${VOX_VER}**（versionCode ${VOX_CODE}）)" >&2
    bad=1
  fi
done
if [ "$bad" != "0" ]; then
  echo "FAIL: docs 适用版本 headers do not match version.properties" >&2
  exit 1
fi
echo "Doc versions OK (HyTrans ${HY_VER}/${HY_CODE}, VoxTrans ${VOX_VER}/${VOX_CODE})"
