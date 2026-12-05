<#
.SYNOPSIS
  NearSentry - compile the Garmin Fenix 7X app and install it on the watch.

.DESCRIPTION
  1. Finds the active Garmin Connect IQ SDK (SDK Manager "current-sdk.cfg").
  2. Finds your Garmin developer key (watch\garmin\developer_key[.der] or $env:CIQ_DEVELOPER_KEY).
  3. Deletes the old PRG and compiles a fresh one for fenix7x.
  4. Copies it to GARMIN\APPS on the watch (USB drive letter, or MTP "This PC" device).
     If the watch cannot be found it opens the PRG folder and tells you what to copy.

  Plug the watch in with USB first. After copying: unplug, the app appears in the watch
  activity/app list after the watch finishes "Updating".

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\scripts\install-watch.ps1
  powershell -ExecutionPolicy Bypass -File .\scripts\install-watch.ps1 -BuildOnly
  powershell -ExecutionPolicy Bypass -File .\scripts\install-watch.ps1 -WatchAppsPath E:\GARMIN\APPS
#>
[CmdletBinding()]
param(
    [switch]$BuildOnly,
    [string]$WatchAppsPath = ""
)

$ErrorActionPreference = "Stop"
$root     = Split-Path -Parent $PSScriptRoot
$watchDir = Join-Path $root "watch\garmin"
$buildDir = Join-Path $watchDir "build"
$prg      = Join-Path $buildDir "NearSentry-fenix7x.prg"
$prgName  = "NearSentry.prg"

function Fail([string]$message) {
    Write-Host ""
    Write-Host "============================================================" -ForegroundColor Red
    Write-Host " FAILED" -ForegroundColor Red
    Write-Host "============================================================" -ForegroundColor Red
    Write-Host " $message" -ForegroundColor Red
    exit 1
}

function Step([string]$text) {
    Write-Host ""
    Write-Host $text -ForegroundColor Cyan
}

$version = (Get-Content (Join-Path $root "VERSION") -TotalCount 1).Trim()
$branch  = ""
try { $branch = (& git -C $root branch --show-current 2>$null) } catch { }
Write-Host ""
Write-Host "============================================================"
Write-Host " NearSentry $version - GARMIN FENIX 7X BUILD + INSTALL"
Write-Host " Branch: $branch"
Write-Host "============================================================"

# ---------------------------------------------------------------- SDK
Step "[1/4] Locating the Connect IQ SDK..."
$sdkCfg = Join-Path $env:APPDATA "Garmin\ConnectIQ\current-sdk.cfg"
if (-not (Test-Path $sdkCfg)) {
    Fail "Active Connect IQ SDK is not configured. Open the Garmin Connect IQ SDK Manager, install an SDK and set it Active. Expected: $sdkCfg"
}
$sdkHome = (Get-Content $sdkCfg -TotalCount 1).Trim().TrimEnd('\')
$monkeyc = $null
foreach ($candidate in @("monkeyc.bat", "bin\monkeyc.bat", "monkeyc", "bin\monkeyc")) {
    $path = Join-Path $sdkHome $candidate
    if (Test-Path $path) { $monkeyc = $path; break }
}
if (-not $monkeyc) { Fail "monkeyc was not found in the active SDK: $sdkHome" }
Write-Host "      SDK     : $sdkHome"
Write-Host "      Compiler: $monkeyc"

# ---------------------------------------------------------------- key
Step "[2/4] Locating the developer key..."
$key = $null
foreach ($candidate in @((Join-Path $watchDir "developer_key.der"), (Join-Path $watchDir "developer_key"), $env:CIQ_DEVELOPER_KEY)) {
    if ($candidate -and (Test-Path $candidate)) { $key = $candidate; break }
}
if (-not $key) {
    Fail ("Garmin developer key not found. In VS Code run 'Monkey C: Generate a Developer Key' and save it in $watchDir " +
          "(file name developer_key or developer_key.der), or set CIQ_DEVELOPER_KEY to an existing key.")
}
Write-Host "      Key     : $key"

# ---------------------------------------------------------------- compile (clean)
Step "[3/4] Clean compile for fenix7x..."
if (Test-Path $buildDir) { Remove-Item $buildDir -Recurse -Force }
New-Item -ItemType Directory -Path $buildDir | Out-Null
Push-Location $watchDir
try {
    & $monkeyc -d fenix7x -f monkey.jungle -o $prg -y $key
    if ($LASTEXITCODE -ne 0) { Fail "monkeyc failed (exit $LASTEXITCODE). Read the FIRST error above." }
} finally {
    Pop-Location
}
if (-not (Test-Path $prg)) { Fail "monkeyc reported success but the PRG does not exist: $prg" }
$hash = (Get-FileHash $prg -Algorithm SHA256).Hash
Write-Host "      PRG     : $prg"
Write-Host "      SHA-256 : $hash"

if ($BuildOnly) {
    Write-Host ""
    Write-Host "Build only: not copying to the watch." -ForegroundColor Yellow
    exit 0
}

# ---------------------------------------------------------------- install
Step "[4/4] Copying to the watch (GARMIN\APPS)..."

function Copy-ToDrive([string]$appsPath) {
    if (-not (Test-Path $appsPath)) { return $false }
    Copy-Item $prg (Join-Path $appsPath $prgName) -Force
    $copied = Join-Path $appsPath $prgName
    return (Test-Path $copied) -and ((Get-FileHash $copied -Algorithm SHA256).Hash -eq $hash)
}

function Find-ShellChild($folder, [string]$name) {
    foreach ($item in $folder.Items()) {
        if ($item.Name -ieq $name) { return $item }
    }
    return $null
}

function Copy-ToMtp {
    # Fenix watches usually appear as an MTP device under "This PC" (no drive letter).
    $shell = New-Object -ComObject Shell.Application
    $thisPc = $shell.NameSpace(17)
    $device = $null
    foreach ($item in $thisPc.Items()) {
        if ($item.Name -match "fenix|garmin") { $device = $item; break }
    }
    if (-not $device) { return $false }
    Write-Host "      MTP device: $($device.Name)"

    $storage = $null
    foreach ($item in $device.GetFolder.Items()) { $storage = $item; break }   # "Primary" / "Internal Storage"
    if (-not $storage) { return $false }

    $garmin = Find-ShellChild $storage.GetFolder "GARMIN"
    if (-not $garmin) { return $false }
    $apps = Find-ShellChild $garmin.GetFolder "Apps"
    if (-not $apps) { return $false }

    $appsFolder = $apps.GetFolder
    # 4 = no progress UI, 16 = yes to all (overwrite)
    $appsFolder.CopyHere($prg, 20)
    $deadline = (Get-Date).AddSeconds(60)
    while ((Get-Date) -lt $deadline) {
        Start-Sleep -Milliseconds 700
        foreach ($item in $appsFolder.Items()) {
            # CopyHere keeps the source file name.
            if ($item.Name -ieq "NearSentry-fenix7x.prg" -or $item.Name -ieq "NearSentry-fenix7x") { return $true }
        }
    }
    return $false
}

$installed = $false
if ($WatchAppsPath) {
    $installed = Copy-ToDrive $WatchAppsPath
} else {
    foreach ($drive in (Get-PSDrive -PSProvider FileSystem)) {
        $candidate = Join-Path $drive.Root "GARMIN\APPS"
        if (Test-Path $candidate) {
            Write-Host "      Watch drive: $($drive.Root)"
            $installed = Copy-ToDrive $candidate
            break
        }
    }
    if (-not $installed) {
        try { $installed = Copy-ToMtp } catch { Write-Host "      MTP copy failed: $($_.Exception.Message)" -ForegroundColor Yellow }
    }
}

Write-Host ""
if ($installed) {
    Write-Host "============================================================" -ForegroundColor Green
    Write-Host " SUCCESS - NearSentry $version copied to the watch" -ForegroundColor Green
    Write-Host "============================================================" -ForegroundColor Green
    Write-Host " Unplug the watch and wait for it to finish updating."
    Write-Host " Then on the phone make sure Garmin Connect Mobile is running and the watch is connected."
    exit 0
}

Write-Host "============================================================" -ForegroundColor Yellow
Write-Host " BUILD OK - but the watch was not found automatically" -ForegroundColor Yellow
Write-Host "============================================================" -ForegroundColor Yellow
Write-Host " Plug the Fenix 7X in with USB, unlock it, then either re-run this script or copy by hand:"
Write-Host "   $prg"
Write-Host " into  <Fenix 7X>\Primary\GARMIN\Apps  (rename not needed)."
Start-Process explorer.exe "/select,`"$prg`""
exit 2
