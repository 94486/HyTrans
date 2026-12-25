#!/usr/bin/env bash
# Local CI entry: JS syntax check, JVM unit tests, both flavor debug builds.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

node --check app/src/main/assets/www/app.js
node --check app/src/main/assets/www/ocr.js
node --check app/src/main/assets/serverweb/app.js
node --check scripts/smoke/check_ui.js
node --check scripts/smoke/check_translate.js
node --check scripts/smoke/check_intercom.js
node --check scripts/smoke/check_runtime.js
node --check scripts/smoke/run.js
node --check scripts/smoke/check_server.js
echo "JS syntax OK"

bash scripts/check-doc-versions.sh

./gradlew --no-daemon --console=plain test lint assembleHymtDebug assembleVoxnexusDebug assembleHymtRelease assembleVoxnexusRelease
echo "CI build, lint & tests OK"
