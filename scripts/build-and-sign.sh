#!/usr/bin/env bash
# Build HyTrans debug APK, align to 16 KB page size and re-sign with the dev keystore.
# Requirements: JDK 17 (JAVA_HOME), Android SDK (ANDROID_HOME or ANDROID_SDK_ROOT) with platform 35 + build-tools 35.0.0.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

if [ -z "${JAVA_HOME:-}" ]; then
  echo "ERROR: JAVA_HOME is not set (need JDK 17)" >&2
  exit 1
fi

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ]; then
  echo "ERROR: ANDROID_HOME / ANDROID_SDK_ROOT is not set" >&2
  exit 1
fi

BT="$SDK/build-tools/35.0.0"
if [ ! -f "$BT/zipalign" ] && [ ! -f "$BT/zipalign.exe" ]; then
  BT="$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1 || true)"
fi
if [ -z "$BT" ] || [ ! -d "$BT" ]; then
  echo "ERROR: Android build-tools not found under $SDK/build-tools" >&2
  exit 1
fi

ZIPALIGN=""
for cand in "$BT/zipalign" "$BT/zipalign.exe"; do
  if [ -f "$cand" ]; then ZIPALIGN="$cand"; break; fi
done
APKSIGNER=""
for cand in "$BT/apksigner" "$BT/apksigner.bat"; do
  if [ -f "$cand" ]; then APKSIGNER="$cand"; break; fi
done
if [ -z "$ZIPALIGN" ] || [ -z "$APKSIGNER" ]; then
  echo "ERROR: zipalign/apksigner not found in $BT" >&2
  exit 1
fi

KEYSTORE="${HYTRANS_KEYSTORE:-keystore/debug.keystore}"
KEYSTORE_PASS="${HYTRANS_KEYSTORE_PASS:-android}"
KEY_ALIAS="${HYTRANS_KEY_ALIAS:-androiddebugkey}"
if [ ! -f "$KEYSTORE" ]; then
  mkdir -p "$(dirname "$KEYSTORE")"
  KEYTOOL="$JAVA_HOME/bin/keytool"
  if [ ! -x "$KEYTOOL" ] && [ -x "$KEYTOOL.exe" ]; then KEYTOOL="$KEYTOOL.exe"; fi
  "$KEYTOOL" -genkeypair -keystore "$KEYSTORE" -storepass "$KEYSTORE_PASS" -keypass "$KEYSTORE_PASS" \
    -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
  echo "created local debug keystore: $KEYSTORE (untracked)"
fi

if [ ! -f local.properties ]; then
  printf 'sdk.dir=%s\n' "$(printf '%s' "$SDK" | sed 's#\\#/#g')" > local.properties
  echo "created local.properties -> $SDK"
fi

if command -v node >/dev/null 2>&1; then
  node --check app/src/main/assets/www/app.js
  node --check app/src/main/assets/www/ocr.js
  node --check app/src/main/assets/serverweb/app.js
  echo "JS syntax OK"
fi

if [ -x ./gradlew ]; then
  ./gradlew --no-daemon --console=plain assembleHymtDebug assembleVoxnexusDebug
else
  gradle --no-daemon --console=plain assembleHymtDebug assembleVoxnexusDebug
fi

if [ ! -f version.properties ]; then
  echo "ERROR: version.properties missing" >&2
  exit 1
fi
ver_prop() { grep -m1 "^$1=" version.properties | cut -d= -f2- | tr -d '\r'; }
HY_VER="$(ver_prop hymt.versionName)"
VOX_VER="$(ver_prop voxnexus.versionName)"
OUT_DIR="dist"
mkdir -p "$OUT_DIR"

sign_apk() {
  local src="$1" out="$2" tmp="$3"
  "$ZIPALIGN" -f -P 16 4 "$src" "$tmp"
  "$APKSIGNER" sign     --ks "$KEYSTORE"     --ks-pass "pass:$KEYSTORE_PASS"     --key-pass "pass:$KEYSTORE_PASS"     --ks-key-alias "$KEY_ALIAS"     --out "$out" "$tmp"
  rm -f "$tmp" 2>/dev/null || true
  "$ZIPALIGN" -c -P 16 4 "$out"
  echo "OK: $out"
}

HY_OUT="$OUT_DIR/HyTrans-${HY_VER}-debug.apk"
VOX_OUT="$OUT_DIR/VoxTrans-${VOX_VER}-debug.apk"
sign_apk "app/build/outputs/apk/hymt/debug/app-hymt-debug.apk" "$HY_OUT" "$OUT_DIR/.hytrans-align.tmp.apk"
sign_apk "app/build/outputs/apk/voxnexus/debug/app-voxnexus-debug.apk" "$VOX_OUT" "$OUT_DIR/.voxtrans-align.tmp.apk"

echo "SHA-256:"
sha256sum "$HY_OUT" "$VOX_OUT" 2>/dev/null || shasum -a 256 "$HY_OUT" "$VOX_OUT"
if [ "${VERIFY_DOCS:-0}" = "1" ]; then
  bash "$ROOT/scripts/verify-release.sh"
fi
