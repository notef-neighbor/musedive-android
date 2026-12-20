@echo off
rem Copyright 2026 shincad
rem SPDX-License-Identifier: Apache-2.0
rem Double-click to run the MuseDive Windows relay.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" %*
echo.
pause
