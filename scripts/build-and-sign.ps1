# Build HyTrans + VoxTrans debug APKs, align to 16 KB page size and re-sign with the dev keystore.
# Requirements: JDK 17 (JAVA_HOME), Android SDK (ANDROID_HOME or ANDROID_SDK_ROOT) with platform 35 + build-tools 35.0.0+.
$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

if (-not $env:JAVA_HOME) { throw "JAVA_HOME is not set (need JDK 17)" }
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { $null }
if (-not $sdk) { throw "ANDROID_HOME / ANDROID_SDK_ROOT is not set" }

$bt = Join-Path $sdk "build-tools\35.0.0"
if (-not (Test-Path (Join-Path $bt "zipalign.exe"))) {
  $cand = Get-ChildItem (Join-Path $sdk "build-tools") -Directory -ErrorAction SilentlyContinue | Sort-Object Name | Select-Object -Last 1
  if (-not $cand) { throw "Android build-tools not found under $sdk\build-tools" }
  $bt = $cand.FullName
}

if (-not (Test-Path "local.properties")) {
  $sdkPosix = $sdk -replace "\\", "/"
  Set-Content -Path "local.properties" -Value "sdk.dir=$sdkPosix" -Encoding Ascii
  Write-Output "created local.properties -> $sdk"
}

$jsOk = $true
if (Get-Command node -ErrorAction SilentlyContinue) {
  node --check app/src/main/assets/www/app.js
  if ($LASTEXITCODE -ne 0) { $jsOk = $false }
  node --check app/src/main/assets/www/ocr.js
  if ($LASTEXITCODE -ne 0) { $jsOk = $false }
  if (-not $jsOk) { throw "JS syntax check failed" }
  Write-Output "JS syntax OK"
}

if (Test-Path ".\gradlew.bat") {
  & .\gradlew.bat --no-daemon --console=plain assembleHymtDebug assembleVoxnexusDebug
} else {
  & gradle --no-daemon --console=plain assembleHymtDebug assembleVoxnexusDebug
}
if ($LASTEXITCODE -ne 0) { throw "Gradle build failed" }

$props = @{}
Get-Content "version.properties" | ForEach-Object {
  if ($_ -match '^\s*([^#=]+?)\s*=\s*(.*?)\s*$') { $props[$matches[1]] = $matches[2] }
}
$hyVer = $props["hymt.versionName"]
$voxVer = $props["voxnexus.versionName"]
if (-not $hyVer -or -not $voxVer) { throw "version.properties missing version entries" }

$outDir = "dist"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$keystore = if ($env:HYTRANS_KEYSTORE) { $env:HYTRANS_KEYSTORE } else { "keystore\debug.keystore" }
$keystorePass = if ($env:HYTRANS_KEYSTORE_PASS) { $env:HYTRANS_KEYSTORE_PASS } else { "android" }
$keyAlias = if ($env:HYTRANS_KEY_ALIAS) { $env:HYTRANS_KEY_ALIAS } else { "androiddebugkey" }
if (-not (Test-Path $keystore)) {
  New-Item -ItemType Directory -Force -Path (Split-Path -Parent $keystore) | Out-Null
  & (Join-Path $env:JAVA_HOME "bin\keytool.exe") -genkeypair -keystore $keystore -storepass $keystorePass `
    -keypass $keystorePass -alias $keyAlias -keyalg RSA -keysize 2048 -validity 10000 `
    -dname "CN=Android Debug,O=Android,C=US" | Out-Null
  if ($LASTEXITCODE -ne 0) { throw "failed to create local debug keystore" }
  Write-Output "created local debug keystore: $keystore (untracked)"
}

function Sign-Apk([string]$src, [string]$out) {
  $tmp = Join-Path $env:TEMP ("hytrans-align-" + [guid]::NewGuid().ToString("N") + ".apk")
  & (Join-Path $bt "zipalign.exe") -f -P 16 4 $src $tmp
  if ($LASTEXITCODE -ne 0) { throw "zipalign failed: $src" }
  & (Join-Path $bt "apksigner.bat") sign `
    --ks $keystore `
    --ks-pass "pass:$keystorePass" `
    --key-pass "pass:$keystorePass" `
    --ks-key-alias $keyAlias `
    --out $out $tmp
  if ($LASTEXITCODE -ne 0) { Remove-Item $tmp -Force -ErrorAction SilentlyContinue; throw "apksigner failed: $src" }
  Remove-Item $tmp -Force -ErrorAction SilentlyContinue
  & (Join-Path $bt "zipalign.exe") -c -P 16 4 $out
  if ($LASTEXITCODE -ne 0) { throw "16 KB alignment verification failed: $out" }
  Write-Output "OK: $out"
}

Sign-Apk "app\build\outputs\apk\hymt\debug\app-hymt-debug.apk" (Join-Path $outDir "HyTrans-$hyVer-debug.apk")
Sign-Apk "app\build\outputs\apk\voxnexus\debug\app-voxnexus-debug.apk" (Join-Path $outDir "VoxTrans-$voxVer-debug.apk")

Write-Output "SHA-256:"
Get-FileHash (Join-Path $outDir "HyTrans-$hyVer-debug.apk") -Algorithm SHA256 | ForEach-Object { Write-Output ($_.Hash.ToLower() + "  " + $_.Path) }
Get-FileHash (Join-Path $outDir "VoxTrans-$voxVer-debug.apk") -Algorithm SHA256 | ForEach-Object { Write-Output ($_.Hash.ToLower() + "  " + $_.Path) }
if ($env:VERIFY_DOCS -eq "1") {
  if (Get-Command bash -ErrorAction SilentlyContinue) {
    & bash "scripts/verify-release.sh"
    if ($LASTEXITCODE -ne 0) { throw "verify-release.sh failed" }
  } else {
    Write-Warning "VERIFY_DOCS=1 but bash not found; skipping verify-release.sh"
  }
}
