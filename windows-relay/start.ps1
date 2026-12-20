# Copyright 2026 notef
# SPDX-License-Identifier: Apache-2.0
param([switch]$Probe, [switch]$NoMfg)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
foreach ($sdk in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, "$env:LOCALAPPDATA\Android\Sdk")) {
    if (-not $adb -and $sdk -and (Test-Path "$sdk\platform-tools\adb.exe")) { $adb = "$sdk\platform-tools\adb.exe" }
}
if (-not $adb) { Write-Error 'Install Android SDK Platform Tools and put adb on PATH.' }

$serial = $env:ANDROID_SERIAL
if (-not $serial) {
    Write-Host 'Enter the USB serial from Android Settings → About phone → Serial number (or from "adb devices").'
    $serial = Read-Host
}
if ($serial -notmatch '^[A-Za-z0-9._-]+$') { exit 1 }
if ($Probe -and $serial -ne 'emulator-5556') { exit 1 }
if ((& $adb -s $serial get-state 2>$null) -ne 'device') {
    Write-Host 'Connect USB and authorize this PC for USB debugging.'
    exit 1
}

& dotnet build MuseDiveRelay.csproj -c Release -o ..\build\windows-relay --nologo -v q
if ($LASTEXITCODE -ne 0) { exit 1 }

$port = (& $adb -s $serial forward tcp:0 localabstract:gg.neighbor.musedive.setup.v1).Trim()
try {
    Write-Host 'On Android, tap Paste and start, then add this PC in Muse when MuseDive asks.'
    $relayArgs = @($port)
    if ($Probe) { $relayArgs += '--probe' }
    if ($NoMfg) { $relayArgs += '--no-mfg' }
    & ..\build\windows-relay\MuseDiveRelay.exe @relayArgs
    $code = $LASTEXITCODE
    Write-Host 'Check MuseDive on Android.'
    exit $code
}
finally {
    & $adb -s $serial forward --remove "tcp:$port" 2>$null | Out-Null
}
