#!/usr/bin/env bash
# Local CI entry: JS syntax check, JVM unit tests, both flavor debug builds.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

node --check app/src/main/assets/www/app.js
node --check app/src/main/assets/www/ocr.js
node --check scripts/smoke/check_ui.js
node --check scripts/smoke/check_translate.js
node --check scripts/smoke/check_intercom.js
node --check scripts/smoke/check_runtime.js
node --check scripts/smoke/run.js
echo "JS syntax OK"

./gradlew --no-daemon --console=plain test assembleHymtDebug assembleVoxnexusDebug
echo "CI build & tests OK"
