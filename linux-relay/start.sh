#!/usr/bin/env bash
# Copyright 2026 zlobonski
# Adapted from mac-relay/start.command (Copyright 2026 notef, Apache-2.0).
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail
cd "$(dirname "$0")"

command -v python3 >/dev/null 2>&1 || { echo "python3 is required." >&2; exit 1; }

if [[ "${1:-}" == --test-ble ]]; then
    exec python3 relay.py "$@"
fi

command -v adb >/dev/null 2>&1 || { echo "adb (Android SDK Platform Tools) is required." >&2; exit 1; }

serial="${ANDROID_SERIAL:-}"
if [[ -z "$serial" ]]; then
    mapfile -t devices < <(adb devices | awk 'NR>1 && $2=="device" {print $1}')
    if [[ ${#devices[@]} -eq 1 ]]; then
        serial="${devices[0]}"
    else
        echo "Enter the ADB serial from 'adb devices' (or set ANDROID_SERIAL):"
        read -r serial
    fi
fi
[[ "$serial" =~ ^[A-Za-z0-9._:-]+$ ]] || { echo "Invalid ADB serial." >&2; exit 1; }
if [[ "$(adb -s "$serial" get-state 2>/dev/null || true)" != "device" ]]; then
    echo "Connect USB (or wireless ADB) and authorize this computer." >&2
    exit 1
fi

port=$(adb -s "$serial" forward tcp:0 localabstract:gg.neighbor.musedive.setup.v1)
trap 'adb -s "$serial" forward --remove "tcp:$port" >/dev/null 2>&1 || true' EXIT
python3 relay.py "$port" "$@"
echo "Check MuseDive on Android to confirm the connection."
