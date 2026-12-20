// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

// Windows port of mac-relay/Relay.swift. It only carries BLE packets between Muse and MuseDive over an
// adb-forwarded loopback socket; pairing keys and the Muse HTTP check stay on Android.

using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Runtime.InteropServices.WindowsRuntime;
using System.Text;
using System.Text.Json;
using Windows.Devices.Bluetooth;
using Windows.Devices.Bluetooth.Advertisement;
using Windows.Devices.Bluetooth.GenericAttributeProfile;
using Windows.Storage.Streams;

static class Program
{
    static readonly Guid ServiceId = Guid.Parse("7fdd3d1c-38ea-46cf-8b46-314ecf5f240c");
    static readonly Guid RxId = Guid.Parse("4d593029-28a2-4a6e-a1f0-3c2d5e8f9b01");
    static readonly Guid TxId = Guid.Parse("d75dc4ca-7b2b-4e9c-8f0a-1d2e3f4a5b6c");
    // Manufacturer data Muse reads as the gadget's "unpaired" flag (muse-gadget-sdk ble_server.py).
    const ushort PairedFlagCompanyId = 0xFFFF;

    static readonly object Gate = new();
    static Pipe pipe = null!;
    static GattServiceProvider? provider;
    static BluetoothLEAdvertisementPublisher? publisher;
    static GattLocalCharacteristic tx = null!;
    static string? owner;
    static GattSubscribedClient? central;
    static readonly Queue<byte[]> queue = new();
    static byte[] last = [];
    static int? result;
    static bool announced;
    static readonly SemaphoreSlim draining = new(1, 1);

    static async Task<int> Main(string[] args)
    {
        Console.OutputEncoding = Encoding.UTF8;
        // start.ps1 asks for the radio name before it opens the forward.
        if (args.Length == 1 && args[0] == "--name") { Console.WriteLine(RadioName() ?? ""); return 0; }
        if (args.Length < 1 || !ushort.TryParse(args[0], out var port)) { Fail("Missing forwarded port."); return 1; }
        _ = Task.Delay(TimeSpan.FromMinutes(5)).ContinueWith(_ => Fail("Timed out after five minutes."));
        Console.CancelKeyPress += (_, e) => { e.Cancel = true; Fail("Cancelled."); };

        Console.WriteLine("Waiting for MuseDive on Android…");
        Pipe? connection = null;
        while ((connection = Pipe.Open(port)) == null) await Task.Delay(400);
        pipe = connection;
        if (args.Contains("--probe")) { pipe.Probe(); return 0; }

        var adapter = await BluetoothAdapter.GetDefaultAsync();
        if (adapter == null || !adapter.IsLowEnergySupported) Fail("No Bluetooth LE adapter. Turn on Bluetooth.");
        if (!adapter!.IsPeripheralRoleSupported) Fail("This Bluetooth adapter cannot act as a BLE peripheral.");
        var radio = await adapter.GetRadioAsync();
        if (radio.State != Windows.Devices.Radios.RadioState.On) Fail("Turn on Bluetooth in Windows Settings.");

        // Muse lists only gadgets whose Bluetooth name starts with "MuseGadget"; Windows always advertises the radio name.
        var name = RadioName();
        if (name != null && !name.StartsWith("MuseGadget", StringComparison.Ordinal))
        {
            Console.WriteLine($"Warning: this PC's Bluetooth name is \"{name}\". Muse will not list it.");
            Console.WriteLine("Run windows-relay\\bt-name.ps1 as administrator, restart Windows, then run the relay again.");
        }
        bool mfg = !args.Contains("--no-mfg");
        if (!await Publish(mfg))
        {
            // After an adapter restart Windows can leave advertising stuck without an error. Turning the radio
            // off and on clears it, and needs no administrator rights.
            Console.WriteLine("Bluetooth did not start advertising. Turning Bluetooth off and on…");
            StopAdvertising();
            if (!await Restart(radio) || !await Publish(mfg))
                Fail("Cannot advertise. Turn Bluetooth off and on in Windows Settings or restart Windows, then try again.");
        }
        _ = Task.Run(ReadAndroid);
        await Task.Delay(Timeout.Infinite);
        return 0;
    }

    static async Task<bool> Restart(Windows.Devices.Radios.Radio radio)
    {
        try
        {
            if (await radio.SetStateAsync(Windows.Devices.Radios.RadioState.Off) != Windows.Devices.Radios.RadioAccessStatus.Allowed)
                return false;
            await Task.Delay(3000);
            if (await radio.SetStateAsync(Windows.Devices.Radios.RadioState.On) != Windows.Devices.Radios.RadioAccessStatus.Allowed)
                return false;
            await Task.Delay(5000);
            return radio.State == Windows.Devices.Radios.RadioState.On;
        }
        catch (Exception) { return false; }
    }

    /// Publishes the setup service and reports whether Windows actually started advertising it.
    static async Task<bool> Publish(bool useManufacturerData)
    {
        var created = await GattServiceProvider.CreateAsync(ServiceId);
        if (created.Error != BluetoothError.Success) Fail($"Cannot publish setup service ({created.Error}).");
        provider = created.ServiceProvider;

        var rxResult = await provider.Service.CreateCharacteristicAsync(RxId, new GattLocalCharacteristicParameters
        {
            CharacteristicProperties = GattCharacteristicProperties.Write | GattCharacteristicProperties.WriteWithoutResponse,
            WriteProtectionLevel = GattProtectionLevel.Plain,
        });
        var txResult = await provider.Service.CreateCharacteristicAsync(TxId, new GattLocalCharacteristicParameters
        {
            CharacteristicProperties = GattCharacteristicProperties.Read | GattCharacteristicProperties.Notify,
            ReadProtectionLevel = GattProtectionLevel.Plain,
        });
        if (rxResult.Error != BluetoothError.Success || txResult.Error != BluetoothError.Success)
            Fail("Cannot publish setup service.");
        rxResult.Characteristic.WriteRequested += OnWrite;
        tx = txResult.Characteristic;
        tx.ReadRequested += OnRead;
        tx.SubscribedClientsChanged += OnSubscribers;

        provider.AdvertisementStatusChanged += (_, e) =>
        {
            if (e.Status == GattServiceProviderAdvertisementStatus.Started) Announce();
        };
        provider.StartAdvertising(new GattServiceProviderAdvertisingParameters { IsConnectable = true, IsDiscoverable = true });
        // Windows reports no error when the radio refuses to advertise; it only never reaches Started.
        for (int i = 0; i < 40 && provider.AdvertisementStatus != GattServiceProviderAdvertisementStatus.Started; i++)
            await Task.Delay(200);
        if (provider.AdvertisementStatus != GattServiceProviderAdvertisementStatus.Started) return false;

        // Windows does not let an app set the advertised local name; the manufacturer flag goes out separately.
        if (useManufacturerData)
        {
            var advertisement = new BluetoothLEAdvertisement();
            advertisement.ManufacturerData.Add(new BluetoothLEManufacturerData(PairedFlagCompanyId, new byte[] { 0 }.AsBuffer()));
            publisher = new BluetoothLEAdvertisementPublisher(advertisement);
            publisher.Start();
        }
        return true;
    }

    static void Announce()
    {
        lock (Gate)
        {
            if (announced) return;
            announced = true;
        }
        pipe.Send(Word(0));
        Console.WriteLine($"Advertising as \"{RadioName() ?? "this PC's Bluetooth name"}\".");
        Console.WriteLine("Open Muse on this Android phone and add the device. Keep USB connected.");
    }

    static void StopAdvertising()
    {
        try { provider?.StopAdvertising(); } catch { }
        try { publisher?.Stop(); } catch { }
    }

    static void OnSubscribers(GattLocalCharacteristic sender, object _)
    {
        var clients = sender.SubscribedClients;
        lock (Gate)
        {
            if (central != null)
            {
                if (clients.Any(c => c.Session.DeviceId.Id == owner)) return;
                if (result is int done) Exit(done == 0 ? 0 : 1);
                Fail("Muse disconnected. Restart pairing to try again.");
            }
            var client = clients.FirstOrDefault(c => owner == null || c.Session.DeviceId.Id == owner);
            if (client == null) return;
            owner = client.Session.DeviceId.Id;
            central = client;
        }
        // Unlike CoreBluetooth, GattServiceProvider.StopAdvertising also removes the service from the GATT
        // database, which would break the session that just subscribed. Only the extra flag goes quiet.
        try { publisher?.Stop(); } catch { }
        _ = Drain();
    }

    static async void OnRead(GattLocalCharacteristic sender, GattReadRequestedEventArgs args)
    {
        using var deferral = args.GetDeferral();
        var request = await args.GetRequestAsync();
        if (request == null) return;
        byte[] value;
        lock (Gate)
        {
            if (args.Session.DeviceId.Id != owner || request.Offset > last.Length)
            {
                request.RespondWithProtocolError(GattProtocolError.ReadNotPermitted);
                return;
            }
            value = last[(int)request.Offset..];
        }
        request.RespondWithValue(value.AsBuffer());
    }

    static async void OnWrite(GattLocalCharacteristic sender, GattWriteRequestedEventArgs args)
    {
        using var deferral = args.GetDeferral();
        var request = await args.GetRequestAsync();
        if (request == null) return;
        var id = args.Session.DeviceId.Id;
        var data = request.Value?.ToArray() ?? [];
        bool reply = request.Option == GattWriteOption.WriteWithResponse;
        lock (Gate)
        {
            if ((owner != null && owner != id) || data.Length == 0)
            {
                if (reply) request.RespondWithProtocolError(GattProtocolError.WriteNotPermitted);
                return;
            }
            // Muse frames its messages in packets of at most 160 bytes, so every write starts at offset 0.
            if (request.Offset != 0)
            {
                if (reply) request.RespondWithProtocolError(GattProtocolError.InvalidOffset);
                return;
            }
            if (data.Length > 8192)
            {
                if (reply) request.RespondWithProtocolError(GattProtocolError.InvalidAttributeValueLength);
                return;
            }
            owner = id;
        }
        if (reply) request.Respond();
        int limit = Math.Min(160, Math.Max(20, args.Session.MaxPduSize - 3));
        pipe.Send([.. Word(data.Length), .. Word(limit), .. data]);
    }

    static void ReadAndroid()
    {
        while (pipe.Next() is int size)
        {
            if (size == 0 || size == 65535)
            {
                lock (Gate) result = size;
                _ = Drain();
                return;
            }
            if (size > 160 || pipe.Read(size) is not byte[] bytes) break;
            lock (Gate)
            {
                if (queue.Count >= 512) Fail("Notification queue full.");
                queue.Enqueue(bytes);
            }
            _ = Drain();
        }
        Fail("Android closed the setup window.");
    }

    static async Task Drain()
    {
        await draining.WaitAsync();
        try
        {
            while (true)
            {
                GattSubscribedClient? client;
                byte[]? next;
                lock (Gate)
                {
                    client = central;
                    if (client == null) return;
                    if (!queue.TryPeek(out next)) break;
                }
                var sent = await tx.NotifyValueAsync(next.AsBuffer(), client);
                if (sent.Status != GattCommunicationStatus.Success) Fail("Muse stopped receiving. Restart pairing to try again.");
                lock (Gate) last = queue.Dequeue();
            }
            int? done;
            lock (Gate) done = result;
            if (done is int value)
            {
                await Task.Delay(2000);
                Exit(value == 0 ? 0 : 1);
            }
        }
        finally { draining.Release(); }
    }

    [StructLayout(LayoutKind.Sequential)]
    struct RadioFind { public int Size; }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    struct RadioInfo
    {
        public int Size;
        public long Address;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 248)] public string Name;
        public uint ClassOfDevice;
        public ushort LmpSubversion;
        public ushort Manufacturer;
    }

    [DllImport("bthprops.cpl", SetLastError = true)]
    static extern IntPtr BluetoothFindFirstRadio(ref RadioFind find, out IntPtr radio);
    [DllImport("bthprops.cpl", SetLastError = true)]
    static extern int BluetoothGetRadioInfo(IntPtr radio, ref RadioInfo info);
    [DllImport("bthprops.cpl", SetLastError = true)]
    static extern bool BluetoothFindRadioClose(IntPtr find);
    [DllImport("kernel32.dll", SetLastError = true)]
    static extern bool CloseHandle(IntPtr handle);

    /// The name the radio advertises, which is the computer name unless bt-name.ps1 changed it.
    static string? RadioName()
    {
        try
        {
            var find = new RadioFind { Size = Marshal.SizeOf<RadioFind>() };
            var search = BluetoothFindFirstRadio(ref find, out var radio);
            if (search == IntPtr.Zero) return null;
            try
            {
                var info = new RadioInfo { Size = Marshal.SizeOf<RadioInfo>() };
                return BluetoothGetRadioInfo(radio, ref info) == 0 ? info.Name : null;
            }
            finally { CloseHandle(radio); BluetoothFindRadioClose(search); }
        }
        catch (Exception e) when (e is DllNotFoundException or EntryPointNotFoundException) { return null; }
    }

    static byte[] Word(int value) => [(byte)(value >> 8), (byte)(value & 255)];

    static void Exit(int code)
    {
        StopAdvertising();
        Console.Out.Flush();
        Environment.Exit(code);
    }

    public static void Fail(string message)
    {
        Console.Error.WriteLine(message);
        Exit(1);
    }

    sealed class Pipe
    {
        readonly NetworkStream stream;
        readonly object writeGate = new();

        Pipe(NetworkStream stream) { this.stream = stream; }

        public static Pipe? Open(ushort port)
        {
            try
            {
                var client = new TcpClient { NoDelay = true };
                client.Connect("127.0.0.1", port);
                var pipe = new Pipe(client.GetStream());
                if (pipe.Read(4) is byte[] magic && Encoding.ASCII.GetString(magic) == "MD01") return pipe;
                client.Dispose();
            }
            catch (SocketException) { }
            catch (IOException) { }
            return null;
        }

        public byte[]? Read(int n)
        {
            var data = new byte[n];
            int done = 0;
            try
            {
                while (done < n)
                {
                    int got = stream.Read(data, done, n - done);
                    if (got <= 0) return null;
                    done += got;
                }
            }
            catch (IOException) { return null; }
            return data;
        }

        public int? Next() => Read(2) is byte[] b ? b[0] * 256 + b[1] : null;

        public void Send(byte[] data)
        {
            try { lock (writeGate) { stream.Write(data); stream.Flush(); } }
            catch (IOException) { Fail("USB disconnected."); }
        }

        public void Probe()
        {
            Send(Word(0));
            var request = Encoding.UTF8.GetBytes("{\"action\":\"get_device_info\"}");
            Send([.. Word(request.Length), .. Word(20), .. request]);
            var body = new List<byte>();
            for (int index = 0; index < 255; index++)
            {
                if (Next() is not int size || size < 4 || size > 20 || Read(size) is not byte[] data
                    || data[0] != 254 || data[1] != index) { Fail("Invalid response."); return; }
                body.AddRange(data.Skip(3));
                if (index + 1 == data[2])
                {
                    try
                    {
                        using var info = JsonDocument.Parse(body.ToArray());
                        var root = info.RootElement;
                        if (root.TryGetProperty("type", out var type) && type.GetString() == "device_info"
                            && !root.TryGetProperty("sdk_token", out _))
                        {
                            Console.WriteLine("Relay discovery passed.");
                            return;
                        }
                    }
                    catch (JsonException) { }
                    Fail("Invalid device info.");
                }
            }
            Fail("Too many packets.");
        }
    }
}
