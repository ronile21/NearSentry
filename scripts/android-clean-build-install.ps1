<#
.SYNOPSIS
  NearSentry - clean build of the Android app and install on the connected phone.

.DESCRIPTION
  1. Checks flutter, dart, adb, java and the connected phone.
  2. Optionally uninstalls the existing app (-Uninstall: wipes the enrolled watch and settings).
  3. Cleans everything (flutter clean, .dart_tool, android\.gradle, build folders).
  4. Restores dependencies and runs the unit tests (skip with -SkipTests).
  5. Builds a fresh debug APK, installs it over the old one and launches it.

  Default keeps the app data (enrolled watch, settings). Use -Uninstall for a true factory-fresh install.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\scripts\android-clean-build-install.ps1
  powershell -ExecutionPolicy Bypass -File .\scripts\android-clean-build-install.ps1 -Uninstall
  powershell -ExecutionPolicy Bypass -File .\scripts\android-clean-build-install.ps1 -SkipTests -Serial R58M123ABC
#>
[CmdletBinding()]
param(
    [switch]$Uninstall,
    [switch]$SkipTests,
    [string]$Serial = ""
)

$ErrorActionPreference = "Stop"
$root      = Split-Path -Parent $PSScriptRoot
$appDir    = Join-Path $root "app"
$domainDir = Join-Path $root "packages\domain"
$package   = "com.nearsentry.app"
$apk       = Join-Path $appDir "build\app\outputs\flutter-apk\app-debug.apk"

function Fail([string]$message) {
    Write-Host ""
    Write-Host "============================================================" -ForegroundColor Red
    Write-Host " FAILED" -ForegroundColor Red
    Write-Host "============================================================" -ForegroundColor Red
    Write-Host " $message" -ForegroundColor Red
    Write-Host " Review the FIRST error above; later errors may be cascading." -ForegroundColor Red
    exit 1
}

function Step([string]$text) {
    Write-Host ""
    Write-Host $text -ForegroundColor Cyan
}

# Runs a native command and stops on a non-zero exit code.
function Run([string]$what, [scriptblock]$command) {
    & $command
    if ($LASTEXITCODE -ne 0) { Fail "$what failed (exit $LASTEXITCODE)." }
}

$version = (Get-Content (Join-Path $root "VERSION") -TotalCount 1).Trim()
$branch  = ""
try { $branch = (& git -C $root branch --show-current 2>$null) } catch { }
Write-Host ""
Write-Host "============================================================"
Write-Host " NearSentry $version - ANDROID CLEAN BUILD + INSTALL"
Write-Host " Branch: $branch"
if ($Uninstall) { Write-Host " MODE: uninstall first (app data will be DELETED)" -ForegroundColor Yellow }
else            { Write-Host " MODE: install over existing app (app data preserved)" }
Write-Host "============================================================"

# ---------------------------------------------------------------- tools
Step "[1/7] Checking tools and the phone..."
foreach ($tool in @("flutter", "dart", "adb", "java")) {
    if (-not (Get-Command $tool -ErrorAction SilentlyContinue)) { Fail "$tool is not available on PATH." }
}
if (-not (Test-Path (Join-Path $appDir "pubspec.yaml"))) { Fail "Flutter app not found at $appDir" }

$adbArgs = @()
if ($Serial) {
    $adbArgs = @("-s", $Serial)
} else {
    $devices = @(& adb devices | Select-Object -Skip 1 | Where-Object { $_ -match "\sdevice$" })
    if ($devices.Count -eq 0) { Fail "No authorized Android device. Unlock the phone, enable USB debugging and approve 'Allow USB debugging'." }
    if ($devices.Count -gt 1) { Fail "More than one device connected. Re-run with -Serial <serial> (see 'adb devices')." }
}
& adb @adbArgs get-state | Out-Null
if ($LASTEXITCODE -ne 0) { Fail "The phone is not available to ADB." }
$model = (& adb @adbArgs shell getprop ro.product.model).Trim()
$sdk   = (& adb @adbArgs shell getprop ro.build.version.sdk).Trim()
Write-Host "      Phone: $model (API $sdk)"

# ---------------------------------------------------------------- uninstall
Step "[2/7] Stopping the app$(if ($Uninstall) { ' and uninstalling it' })..."
# Windows PowerShell 5.1 turns redirected error output of a program into a terminating error when the preference
# is "Stop"; "not installed" is not a reason to stop here.
$ErrorActionPreference = "Continue"
& adb @adbArgs shell am force-stop $package 2>$null | Out-Null
if ($Uninstall) { & adb @adbArgs uninstall $package 2>$null | Out-Null }
$ErrorActionPreference = "Stop"
if ($Uninstall) {
    Write-Host "      Old installation removed (or was not installed)."
} else {
    Write-Host "      Stopped. Existing data is kept."
}

# ---------------------------------------------------------------- clean
Step "[3/7] Cleaning build output..."
Push-Location $appDir
try { Run "flutter clean" { flutter clean } } finally { Pop-Location }
foreach ($dir in @(
        (Join-Path $root "build"),
        (Join-Path $appDir "build"),
        (Join-Path $appDir ".dart_tool"),
        (Join-Path $appDir "android\.gradle"),
        (Join-Path $domainDir ".dart_tool"))) {
    if (Test-Path $dir) { Remove-Item $dir -Recurse -Force -ErrorAction SilentlyContinue }
}

# ---------------------------------------------------------------- dependencies + tests
Step "[4/7] Restoring dependencies..."
Push-Location $domainDir
try { Run "dart pub get (domain)" { dart pub get } } finally { Pop-Location }
Push-Location $appDir
try { Run "flutter pub get" { flutter pub get } } finally { Pop-Location }

if ($SkipTests) {
    Step "[5/7] Tests skipped (-SkipTests)."
} else {
    Step "[5/7] Running domain and app tests..."
    Push-Location $domainDir
    try { Run "domain tests" { dart test } } finally { Pop-Location }
    Push-Location $appDir
    try { Run "app tests" { flutter test } } finally { Pop-Location }
}

# ---------------------------------------------------------------- build
Step "[6/7] Building a fresh debug APK..."
Push-Location $appDir
try { Run "flutter build apk --debug" { flutter build apk --debug } } finally { Pop-Location }
if (-not (Test-Path $apk)) { Fail "Build finished but the APK does not exist: $apk" }
$hash = (Get-FileHash $apk -Algorithm SHA256).Hash
Write-Host "      APK    : $apk"
Write-Host "      SHA-256: $hash"

# ---------------------------------------------------------------- install
Step "[7/7] Installing and launching..."
Run "adb install" { adb @adbArgs install -r -d $apk }
& adb @adbArgs shell am force-stop $package | Out-Null
Run "launching the app" { adb @adbArgs shell am start -n "$package/.MainActivity" }

Write-Host ""
Write-Host "============================================================" -ForegroundColor Green
Write-Host " SUCCESS - NearSentry $version installed on $model" -ForegroundColor Green
Write-Host "============================================================" -ForegroundColor Green
if ($Uninstall) { Write-Host " Fresh install: enroll the watch again and re-grant permissions." }
else            { Write-Host " Existing app data was preserved." }
exit 0
