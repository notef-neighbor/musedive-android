# MuseDive setup relay for Linux

Pair MuseDive and Muse on one Android phone using a Linux machine instead of a Mac. The Linux host
is needed only during the one-time registration.

It publishes the same BLE setup service as `mac-relay/Relay.swift` via BlueZ and forwards packets
over a temporary loopback `adb forward` socket to MuseDive's `LocalServerSocket`. Pairing keys,
SDK tokens, and the Muse verification check stay on the phone.

## Requirements

- Python 3 with `dbus-python` and PyGObject (`gi.repository.GLib`)
  - Debian / Ubuntu: `sudo apt install python3-dbus python3-gi bluez android-tools-adb`
  - Fedora: `sudo dnf install python3-dbus python3-gobject bluez android-tools`
  - Arch: `sudo pacman -S python-dbus python-gobject bluez bluez-utils android-tools`
- `bluetoothd` running (`systemctl status bluetooth`)
- A Bluetooth adapter that supports **peripheral** role and LE advertising:
  `bluetoothctl show | grep -i roles` should include `peripheral` (most built-in laptop/desktop
  adapters support this; some USB dongles do not).

You can verify BlueZ GATT and LE advertising registration locally without connecting a phone:

```sh
./linux-relay/start.sh --test-ble
```

## Pair with Muse

1. Use a trusted Linux machine with Bluetooth and `adb`. Connect the phone by USB (or wireless
   ADB), enable Developer options and USB debugging, and authorize this computer (`adb devices`
   should list it as `device`). Use a private location — the community pairing protocol trusts the
   first Bluetooth client.
2. Run `./linux-relay/start.sh` from the repository root (set `ANDROID_SERIAL` if multiple devices
   are connected). No SDK token belongs on the command line.
3. On Android, open **MuseDive → Pair with Muse → Use Muse on this phone**. Copy an SDK token from
   [Muse Gadgets](https://gadgets.muse.ai/settings/sdk-tokens), then tap **Paste and start**.
4. Once the relay prints `Open Muse on this Android phone and add "MuseGadget-linux"`, switch to
   the **Muse** app on the same phone, enable community devices under **Settings → Devices**, and
   add **MuseGadget-linux**. If prompted for Wi-Fi, choose **Use current connection**.
5. Return to MuseDive and confirm the VM name. Cancel immediately if you did not initiate the
   connection.
6. Wait for `Pairing finished, result=saved` (exit code 0), unplug USB, and turn off USB debugging
   if you only enabled it for setup. Start the link from MuseDive if it is not running.

## Options and manual usage

`start.sh` forwards extra flags to `relay.py`:

- `--test-ble`: verify BlueZ GATT and LE advertisement registration locally and exit.
- `--name <name>`: override the advertised BLE local name (default: `MuseGadget-linux`, 1–29 UTF-8 bytes).
- `--mfg-byte <byte>` / `--no-mfg`: customize or omit the `0xFFFF` Link manufacturer flag byte (default: `0x00`).
- `--probe`: verify `get_device_info` over the `adb` pipe without touching Bluetooth (mirrors `Relay.swift --probe`).

To run `relay.py` directly without `start.sh`:

```sh
port=$(adb forward tcp:0 localabstract:gg.neighbor.musedive.setup.v1)
python3 linux-relay/relay.py "$port"
adb forward --remove "tcp:$port"
```

## Notes

- The relay waits up to 5 minutes for MuseDive and pins the first connecting BLE central.
- Adapter `Alias` and `Pairable` are temporarily set to the advertised name and `false` while
  advertising, and restored on exit or `Ctrl+C`.
- If `RegisterAdvertisement` fails with `NotSupported`, the Bluetooth adapter does not support
  peripheral advertising in hardware.
- If the Muse app reports "No devices found", confirm community devices are enabled in Muse
  Settings → Devices and that your adapter is powered on (`bluetoothctl show`).
