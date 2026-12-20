# Copyright 2026 shincad
# SPDX-License-Identifier: Apache-2.0
# Sets or restores the name this PC's Bluetooth radio advertises. The computer name is left alone.
# Run as administrator, then restart Windows: the radio reads the name only when it starts.
param([string]$Name = 'MuseGadget-win', [switch]$Restore)
$ErrorActionPreference = 'Stop'
$principal = [Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    Write-Error 'Run this script from an administrator PowerShell window.'
}
if (-not $Restore -and $Name -notmatch '^MuseGadget[A-Za-z0-9 ._-]{0,20}$') {
    Write-Error 'The name must start with MuseGadget and use only letters, digits, space, dot, underscore or hyphen.'
}
# The radio is the parent of the Microsoft Bluetooth enumerator.
$enumerator = Get-PnpDevice -Class Bluetooth -PresentOnly | Where-Object { $_.InstanceId -like 'BTH\MS_BTHBRB\*' } | Select-Object -First 1
if (-not $enumerator) { Write-Error 'No Bluetooth radio found. Turn on Bluetooth.' }
$radio = (Get-PnpDeviceProperty -InstanceId $enumerator.InstanceId -KeyName DEVPKEY_Device_Parent).Data
$key = "HKLM:\SYSTEM\CurrentControlSet\Enum\$radio\Device Parameters"
if (-not (Test-Path $key)) { Write-Error "Registry key not found for $radio." }
if ($Restore) {
    Remove-ItemProperty -Path $key -Name 'Local Name' -ErrorAction SilentlyContinue
    Write-Host "Removed the custom Bluetooth name of $radio. Restart Windows to advertise the computer name again."
} else {
    New-ItemProperty -Path $key -Name 'Local Name' -PropertyType Binary -Value ([Text.Encoding]::UTF8.GetBytes($Name)) -Force | Out-Null
    Write-Host "Set the Bluetooth name of $radio to '$Name'. Restart Windows, then run start.ps1."
    Write-Host 'Afterwards run this script with -Restore and restart again to undo it.'
}
