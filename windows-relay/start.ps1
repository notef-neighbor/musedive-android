# Copyright 2026 notef
# SPDX-License-Identifier: Apache-2.0
param([switch]$Probe, [switch]$NoMfg)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

function Stop-Setup([string]$Message) {
    Write-Host $Message -ForegroundColor Yellow
    exit 1
}

function Ask([string]$Question) {
    (Read-Host "$Question [Y/n]") -notmatch '^[nN]'
}

# 1. Tools
$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
foreach ($sdk in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, "$env:LOCALAPPDATA\Android\Sdk")) {
    if (-not $adb -and $sdk -and (Test-Path "$sdk\platform-tools\adb.exe")) { $adb = "$sdk\platform-tools\adb.exe" }
}
if (-not $adb) {
    Stop-Setup 'adb was not found. Install Android SDK Platform Tools and put adb on PATH: https://developer.android.com/tools/releases/platform-tools'
}
$sdks = if (Get-Command dotnet -ErrorAction SilentlyContinue) { & dotnet --list-sdks 2>$null } else { @() }
if (-not ($sdks | Where-Object { [int]($_ -split '\.')[0] -ge 8 })) {
    Stop-Setup 'The .NET 8 SDK or newer was not found. Install it, then run this again: https://dotnet.microsoft.com/download'
}

# 2. Phone: use the only connected one, or ask when there are several
$serial = $env:ANDROID_SERIAL
if (-not $serial) {
    $phones = @(& $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\tdevice$' } | ForEach-Object { ($_ -split '\t')[0] })
    if ($phones.Count -eq 1) {
        $serial = $phones[0]
    } elseif ($phones.Count -eq 0) {
        Stop-Setup 'No phone found. Connect it by USB, turn on USB debugging and allow this PC on the phone. "adb devices" must list it as device.'
    } else {
        Write-Host "Several phones are connected: $($phones -join ', ')"
        $serial = Read-Host 'Enter the serial of the phone to pair'
    }
}
if ($serial -notmatch '^[A-Za-z0-9._:-]+$') { Stop-Setup 'Invalid serial.' }
if ($Probe -and $serial -ne 'emulator-5556') { exit 1 }
if ((& $adb -s $serial get-state 2>$null) -ne 'device') {
    Stop-Setup 'The phone is not ready. Connect USB and allow USB debugging for this PC.'
}

# 3. Build
& dotnet build MuseDiveRelay.csproj -c Release -o ..\build\windows-relay --nologo -v q | Out-Null
if ($LASTEXITCODE -ne 0) { Stop-Setup 'Build failed. Run "dotnet build windows-relay\MuseDiveRelay.csproj" to see why.' }
$relay = Resolve-Path ..\build\windows-relay\MuseDiveRelay.exe

# 4. Bluetooth name: Muse lists only gadgets named MuseGadget
if (-not $Probe) {
    $name = (& $relay --name | Out-String).Trim()
    if ($name -and -not $name.StartsWith('MuseGadget')) {
        Write-Host "This PC's Bluetooth name is ""$name"". Muse lists only devices whose name starts with MuseGadget."
        if (Ask 'Rename the Bluetooth radio to MuseGadget-win now? Windows asks for administrator rights') {
            $p = Start-Process powershell -Verb RunAs -Wait -PassThru -ArgumentList @(
                '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', (Join-Path $PSScriptRoot 'bt-name.ps1'))
            if ($p.ExitCode -eq 0) {
                Stop-Setup 'Done. Restart Windows (the radio reads its name only at startup), then run this again.'
            }
            Stop-Setup 'The name was not changed. Run windows-relay\bt-name.ps1 from an administrator PowerShell window.'
        }
        Write-Host 'Continuing with the current name. Muse will probably not find this PC.' -ForegroundColor Yellow
    }
}

# 5. Relay. Keep the phone screen on meanwhile: setup stops if the phone locks.
$stayOn = (& $adb -s $serial shell settings get global stay_on_while_plugged_in 2>$null | Out-String).Trim()
& $adb -s $serial shell svc power stayon usb 2>$null | Out-Null
$port = (& $adb -s $serial forward tcp:0 localabstract:gg.neighbor.musedive.setup.v1).Trim()
$code = 1
try {
    Write-Host ''
    Write-Host 'On the phone: copy your SDK token, then in MuseDive tap Pair with Muse > Use Muse on this phone > Paste and start.'
    Write-Host "When MuseDive asks, open Muse > Settings > Devices and add ""$name"" (MuseDive's text says MG-mac)."
    Write-Host ''
    $relayArgs = @($port)
    if ($Probe) { $relayArgs += '--probe' }
    if ($NoMfg) { $relayArgs += '--no-mfg' }
    & $relay @relayArgs
    $code = $LASTEXITCODE
}
finally {
    & $adb -s $serial forward --remove "tcp:$port" 2>$null | Out-Null
    if ($stayOn -match '^\d+$') { & $adb -s $serial shell settings put global stay_on_while_plugged_in $stayOn 2>$null | Out-Null }
}

# 6. Afterwards
if ($code -eq 0 -and -not $Probe) {
    Write-Host ''
    Write-Host 'Paired. Check MuseDive on the phone, finish its last steps and tap Start.' -ForegroundColor Green
    Write-Host 'You can unplug USB and turn off USB debugging if you turned it on only for this.'
    if ($name.StartsWith('MuseGadget') -and (Ask 'Restore the Bluetooth name now? Windows asks for administrator rights and applies it at the next restart')) {
        Start-Process powershell -Verb RunAs -Wait -ArgumentList @(
            '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', (Join-Path $PSScriptRoot 'bt-name.ps1'), '-Restore')
    }
} elseif (-not $Probe) {
    Write-Host 'Pairing did not finish. Check MuseDive on the phone, then run this again.' -ForegroundColor Yellow
}
exit $code
