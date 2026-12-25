#!/usr/bin/env bash
# Update version.properties (single version source for both flavors).
# Usage: scripts/bump-version.sh <hyVersionName> <hyVersionCode> <voxVersionName> <voxVersionCode>
set -euo pipefail
if [ "$#" -ne 4 ]; then
  echo "Usage: $0 <hyVersionName> <hyVersionCode> <voxVersionName> <voxVersionCode>" >&2
  exit 1
fi
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cat > "$ROOT/version.properties" <<EOF
# 单一版本来源：Gradle、构建脚本与发布校验统一读取此文件
hymt.versionName=$1
hymt.versionCode=$2
voxnexus.versionName=$3
voxnexus.versionCode=$4
EOF
echo "version.properties updated: HyTrans v$1 ($2) / VoxTrans v$3 ($4)"
if ! bash "$ROOT/scripts/check-doc-versions.sh"; then
  echo "提示：请同步更新 docs/ 中 '适用版本' 行及版本产物说明；scripts/verify-release.sh 与 CI 会强制校验。" >&2
fi
