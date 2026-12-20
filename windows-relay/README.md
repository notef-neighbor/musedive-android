# MuseDive setup relay for Windows

[한국어](README.ko.md)

A Windows port of [mac-relay](../mac-relay/README.md): pair MuseDive and Muse on one Android phone without a Mac.
The PC is needed only once, during registration. Afterwards MuseDive talks to Muse over the internet and the PC,
the USB cable and Bluetooth are no longer involved.

## How it works

Muse registers gadgets over Bluetooth LE, and a phone cannot connect to its own advertisement. The relay lends the
PC's Bluetooth radio: it publishes the MuseDive setup service, and every packet Muse writes is carried to MuseDive
through a temporary ADB forward (and back). The relay only moves packets. The SDK token, the pairing keys and the
Muse credentials stay on the phone, and no pairing file is written.

## Requirements

- Windows 10 version 2004 or later, or Windows 11.
- A Bluetooth adapter that can act as an LE peripheral. Check in PowerShell:

  ```powershell
  Add-Type -AssemblyName System.Runtime.WindowsRuntime
  $op = [Windows.Devices.Bluetooth.BluetoothAdapter,Windows.Devices.Bluetooth,ContentType=WindowsRuntime]::GetDefaultAsync()
  $task = ([System.WindowsRuntimeSystemExtensions].GetMethods() | ? { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0].MakeGenericMethod([Windows.Devices.Bluetooth.BluetoothAdapter]).Invoke($null, @($op))
  $task.Result.IsPeripheralRoleSupported   # must be True
  ```

- [.NET 8 SDK](https://dotnet.microsoft.com/download) or newer (`dotnet --list-sdks`).
- [Android SDK Platform Tools](https://developer.android.com/tools/releases/platform-tools) (`adb`). The script looks
  on `PATH`, then in `ANDROID_HOME`, `ANDROID_SDK_ROOT` and `%LOCALAPPDATA%\Android\Sdk`.
- MuseDive installed on the phone, with the in-app setup done up to **Pair with Muse**.
- The Muse app on the same phone, signed in, with **Settings › Devices › Allow community devices** on.
- An SDK token from [Muse Gadgets](https://gadgets.muse.ai/settings/sdk-tokens). Create it on the phone so that it
  goes straight to the phone's clipboard and never passes through the PC.

## Set up

### 1. Give the Bluetooth radio a gadget name (once, needs a restart)

Muse lists only gadgets whose Bluetooth name starts with `MuseGadget`. Windows does not let an app choose the name it
advertises: it always uses the radio name, which is the computer name. `bt-name.ps1` gives the radio its own name
without renaming the computer. In an administrator PowerShell window, from the project root:

```powershell
powershell -ExecutionPolicy Bypass -File windows-relay\bt-name.ps1
```

Then **restart Windows**. Restarting the adapter is not enough: the radio reads the name only when Windows starts.
The relay prints the name it advertises, and warns when it does not start with `MuseGadget`.

### 2. Connect the phone

Enable USB debugging in Developer options, connect the phone by USB and authorize this PC. `adb devices` must show
the phone as `device`.

### 3. Run the relay

From the project root in PowerShell:

```powershell
$env:ANDROID_SERIAL = '<serial from adb devices>'   # optional; otherwise the script asks
powershell -ExecutionPolicy Bypass -File windows-relay\start.ps1
```

The script builds the relay, opens the ADB forward and waits up to five minutes for MuseDive. No SDK token belongs in
the terminal.

### 4. Pair on the phone

1. Keep the phone screen on (the setup stops if the phone locks).
2. Copy your SDK token on the phone, then in MuseDive tap **Pair with Muse › Use Muse on this phone › Paste and start**.
3. When MuseDive says to add the device in Muse, open **Muse › Settings › Devices**, add **MuseGadget-win** (the name
   from step 1; MuseDive's text says `MG-mac` because it was written for the Mac relay). If Muse asks about Wi-Fi,
   choose **Use current connection**.
4. Return to MuseDive. It shows "Paired with Muse" and the VM it checked. The relay exits with code 0.
5. Finish the remaining MuseDive steps and tap **Start**. The notification says "Ready — Muse can use this phone".

### 5. Clean up

- Unplug USB and turn off USB debugging if you enabled it only for this.
- Restore the Bluetooth name in an administrator PowerShell window, then restart Windows:

  ```powershell
  powershell -ExecutionPolicy Bypass -File windows-relay\bt-name.ps1 -Restore
  ```

## Security

- **Pair in a private place.** The community pairing protocol trusts the first Bluetooth client that connects. Cancel
  in MuseDive if a device you do not recognise is involved, or if you did not start the pairing.
- **Community gadgets get full access to your Muse agent**, without Meta's review, as Muse itself warns under
  Allow community devices. Check the VM name MuseDive shows before you continue.
- **Keep the SDK token on the phone.** Do not paste it into the terminal, a chat or a file. The relay never asks for it.
- The relay accepts only one central and only on the forwarded loopback port. MuseDive accepts the forward only from
  the ADB shell user, so other apps on the phone cannot pose as the relay.
- The ADB forward is removed when the relay exits, and the relay stops by itself after five minutes.

## Troubleshooting

| What you see | Cause and fix |
|---|---|
| Relay warns that the Bluetooth name does not start with `MuseGadget` | Run `bt-name.ps1` as administrator and restart Windows. |
| Relay exits with "Cannot advertise" | Windows sometimes cannot advertise after the adapter was restarted. Turn Bluetooth off and on in Windows Settings (or restart), then run the relay again. |
| Muse says no devices were found | The name does not start with `MuseGadget` yet (see above), or Allow community devices is off. |
| MuseDive stays on "Waiting for the Mac relay" | The relay is not running, or the phone locked. Tap Cancel in MuseDive, keep the screen on, run the relay, then Paste and start again. |
| MuseDive says the relay disconnected or timed out | Run the relay again, tap Try again, copy the token again and tap Paste and start. |
| "Restart pending" while changing the Bluetooth name | Expected: restart Windows. |

## Differences from the Mac relay

- The advertised name is the radio name (see step 1) rather than `MG-mac`. The Muse manufacturer flag
  (`0xFFFF: 00`) is advertised alongside; pass `-NoMfg` to leave it out.
- The relay keeps advertising after Muse subscribes. On Windows, `GattServiceProvider.StopAdvertising` also removes
  the service from the GATT database, which would end the session Muse just opened.
- Writes are forwarded as they arrive. Muse frames its messages in packets of at most 160 bytes, so long (offset)
  writes are refused.

## Tested with

Windows 11 Pro 23H2 with an Intel Wireless Bluetooth adapter, .NET SDK 10, a Samsung Galaxy A20e on Android 11,
MuseDive 0.1.0 and the Muse Android app 21.0.0.12.138. After pairing, Muse read the screen, opened Settings, navigated
to Display and typed Korean text into Samsung Notes through MuseDive.

## Probe

With the debug APK and its test APK installed on emulator-5556, run the `MacRelayTest#hostDiscovery` instrumentation
from the [Mac relay instructions](../mac-relay/README.md#emulator-probe), then
`$env:ANDROID_SERIAL='emulator-5556'; .\windows-relay\start.ps1 -Probe`.
