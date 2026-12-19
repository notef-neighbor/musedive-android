#!/usr/bin/env python3
# Copyright 2026 zlobonski
# Portions adapted from mac-relay/Relay.swift (Copyright 2026 notef, Apache-2.0)
# and the Muse Gadget SDK (linux/src/musegadget/ble_server.py and ble_framing.py,
# Copyright (c) Meta Platforms, Inc. and affiliates, Apache-2.0).
# SPDX-License-Identifier: Apache-2.0
#
# Linux (BlueZ) setup relay for MuseDive for Android.
# Same BLE setup service and adb pipe protocol as mac-relay/Relay.swift.
#
#   python3 relay.py <forwarded-port>
#
# Requires: python3-dbus, python3-gi, BlueZ (bluetoothd running), adb, and a
# Bluetooth adapter that supports peripheral role and LE advertising.
import argparse
import collections
import signal
import socket
import struct
import sys
import threading
import time

SERVICE_UUID = "7fdd3d1c-38ea-46cf-8b46-314ecf5f240c"
RX_UUID = "4d593029-28a2-4a6e-a1f0-3c2d5e8f9b01"   # Muse writes, we forward to Android
TX_UUID = "d75dc4ca-7b2b-4e9c-8f0a-1d2e3f4a5b6c"   # we notify, Muse reads
DEFAULT_LOCAL_NAME = "MuseGadget-linux"
PAIRED_FLAG_COMPANY_ID = 0xFFFF
MAGIC = b"MD01"
MAX_TX_PACKET = 160       # MuseBleFraming.MAX_PACKET_BYTES (Android -> BLE notify)
MAX_RX_MESSAGE = 8192     # MuseBleFraming.MAX_MESSAGE_BYTES (BLE write -> Android)
MIN_LIMIT, MAX_LIMIT = 20, 160
CHUNK_STAGGER_MS = 50     # matches muse-gadget-sdk CHUNK_STAGGER_S (0.05s)
EXIT_LINGER_MS = 2000     # matches Relay.swift 2s drain linger after final result


def log(msg):
    print(msg, flush=True)


def die(msg):
    print(msg, file=sys.stderr, flush=True)
    sys.exit(1)


class Pipe:
    """TCP side: adb forward tcp:<port> localabstract:gg.neighbor.musedive.setup.v1"""

    def __init__(self, port):
        self.sock = socket.create_connection(("127.0.0.1", port), timeout=5)
        self.sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
        self._send_lock = threading.Lock()
        try:
            head = self._read(4)
        except (OSError, RuntimeError):
            self.close()
            raise
        if head != MAGIC:
            self.close()
            raise RuntimeError("Android did not greet with MD01")
        self.sock.settimeout(None)

    def _read(self, n):
        buf = b""
        while len(buf) < n:
            part = self.sock.recv(n - len(buf))
            if not part:
                raise RuntimeError("Android closed the setup window")
            buf += part
        return buf

    def next_size(self):
        head = b""
        while len(head) < 2:
            more = self.sock.recv(2 - len(head))
            if not more:
                return None
            head += more
        return (head[0] << 8) | head[1]

    def read(self, n):
        return self._read(n)

    def send(self, data):
        with self._send_lock:
            self.sock.sendall(data)

    def ready(self):
        self.send(struct.pack(">H", 0))

    def write(self, payload, limit):
        if len(payload) > MAX_RX_MESSAGE:
            raise ValueError("Oversized write from Muse: %d bytes" % len(payload))
        limit = max(MIN_LIMIT, min(MAX_LIMIT, int(limit)))
        self.send(struct.pack(">HH", len(payload), limit) + payload)

    def close(self):
        try:
            self.sock.close()
        except OSError:
            pass


class Relay:
    """Transport-agnostic coordinator: moves packets between the pipe and BLE.

    All BLE calls and queue operations run on the transport's dispatch thread
    (GLib main loop in BlueZ mode) via ``transport.call_soon`` / ``call_later``.
    """

    def __init__(self, pipe, transport):
        self.pipe = pipe
        self.ble = transport
        self.queue = collections.deque()
        self.result = None
        self._draining = False
        self._finish_scheduled = False
        self._closed = False

    def start(self):
        self.ble.on_write = self.from_muse
        self.ble.on_subscribe = self.on_subscribe
        self.ble.on_unsubscribe = self.on_unsubscribe
        self.ble.on_disconnect = self.on_disconnect
        self.ble.start()
        threading.Thread(target=self._pump, name="adb-pipe-reader", daemon=True).start()

    def from_muse(self, data, limit):
        try:
            self.pipe.write(data, limit)
        except OSError:
            self._fail("USB disconnected.")
        except ValueError as exc:
            log("Ignoring invalid write from Muse: %s" % exc)

    def on_subscribe(self):
        self._drain()

    def on_unsubscribe(self):
        if self.result is not None and not self.queue:
            self._finish(0 if self.result == 0 else 1)

    def on_disconnect(self):
        if self.result is not None:
            self._finish(0 if self.result == 0 else 1)
            return
        # Reset Android's PairingResponder so Muse can reconnect cleanly.
        self.queue.clear()
        self._draining = False
        try:
            self.pipe.ready()
            log("Muse disconnected; responder reset and still listening.")
        except OSError:
            self._fail("USB disconnected.")

    def _pump(self):
        while not self._closed:
            try:
                size = self.pipe.next_size()
                if size is None:
                    self.ble.call_soon(self._handle_eof)
                    return
                if size in (0, 0xFFFF):
                    self.ble.call_soon(self._handle_result, size)
                    return
                if size > MAX_TX_PACKET:
                    self.ble.call_soon(self._fail, "Oversized packet from Android: %d" % size)
                    return
                payload = self.pipe.read(size)
                self.ble.call_soon(self._enqueue, payload)
            except (OSError, RuntimeError) as exc:
                self.ble.call_soon(self._fail, str(exc))
                return

    def _enqueue(self, payload):
        if len(self.queue) >= 512:
            self._fail("Notification queue full.")
            return
        self.queue.append(payload)
        self._drain()

    def _handle_result(self, size):
        self.result = size
        log("Pairing finished, result=%s" % ("saved" if size == 0 else "failed"))
        self._drain()

    def _handle_eof(self):
        if self.result is not None:
            return
        self._fail("Android closed the setup window.")

    def _drain(self):
        if self._draining:
            return
        if not self.queue:
            self._maybe_schedule_exit()
            return
        if not self.ble.can_notify():
            return
        self._draining = True
        self._send_next()

    def _send_next(self):
        if self._closed:
            self._draining = False
            return
        if not self.queue:
            self._draining = False
            self._maybe_schedule_exit()
            return
        if not self.ble.can_notify():
            self._draining = False
            return
        data = self.queue[0]
        if not self.ble.notify(data):
            self._draining = False
            return
        self.queue.popleft()
        if self.queue:
            self.ble.call_later(CHUNK_STAGGER_MS, self._send_next)
        else:
            self._draining = False
            self._maybe_schedule_exit()

    def _maybe_schedule_exit(self):
        if self.result is not None and not self.queue and not self._finish_scheduled:
            self._finish_scheduled = True
            code = 0 if self.result == 0 else 1
            self.ble.call_later(EXIT_LINGER_MS, self._finish, code)

    def _finish(self, code):
        if self._closed:
            return
        self._closed = True
        self.ble.stop(code)

    def _fail(self, msg):
        if self._closed:
            return
        self._closed = True
        print(msg, file=sys.stderr, flush=True)
        self.ble.stop(1)


# ---------------------------------------------------------------- BlueZ side
def run_bluez(pipe, local_name, mfg_byte=0, dry_run=False):
    import dbus
    import dbus.exceptions
    import dbus.mainloop.glib
    import dbus.service
    from gi.repository import GLib

    BLUEZ = "org.bluez"
    OM_IFACE = "org.freedesktop.DBus.ObjectManager"
    PROP_IFACE = "org.freedesktop.DBus.Properties"
    ADAPTER_IFACE = "org.bluez.Adapter1"
    DEVICE_IFACE = "org.bluez.Device1"
    GATT_MGR_IFACE = "org.bluez.GattManager1"
    GATT_SVC_IFACE = "org.bluez.GattService1"
    GATT_CHRC_IFACE = "org.bluez.GattCharacteristic1"
    LE_ADV_MGR_IFACE = "org.bluez.LEAdvertisingManager1"
    LE_ADV_IFACE = "org.bluez.LEAdvertisement1"

    dbus.mainloop.glib.DBusGMainLoop(set_as_default=True)
    bus = dbus.SystemBus()
    om = dbus.Interface(bus.get_object(BLUEZ, "/"), OM_IFACE)

    adapter_path = None
    for path, ifaces in om.GetManagedObjects().items():
        if ADAPTER_IFACE in ifaces and GATT_MGR_IFACE in ifaces and LE_ADV_MGR_IFACE in ifaces:
            adapter_path = str(path)
            break
    if not adapter_path:
        die("No Bluetooth LE peripheral adapter found. Is bluetoothd running?")

    adapter_obj = bus.get_object(BLUEZ, adapter_path)
    adapter_props = dbus.Interface(adapter_obj, PROP_IFACE)
    saved_adapter = {}
    for key in ("Alias", "Pairable"):
        try:
            saved_adapter[key] = adapter_props.Get(ADAPTER_IFACE, key)
        except dbus.exceptions.DBusException:
            pass
    try:
        adapter_props.Set(ADAPTER_IFACE, "Powered", dbus.Boolean(True))
    except dbus.exceptions.DBusException as exc:
        log("Warning: could not power adapter: %s" % exc.get_dbus_message())
    # Set GAP Alias to match LocalName and keep Pairable off (matches muse-gadget-sdk).
    for key, val in (("Alias", dbus.String(local_name)), ("Pairable", dbus.Boolean(False))):
        try:
            adapter_props.Set(ADAPTER_IFACE, key, val)
        except dbus.exceptions.DBusException as exc:
            log("Warning: could not set adapter %s: %s" % (key, exc.get_dbus_message()))

    BASE = "/gg/neighbor/musedive/relay"
    APP = BASE
    SVC = BASE + "/service0"
    RX = SVC + "/char0"
    TX = SVC + "/char1"
    ADV = BASE + "/advert"

    state = {
        "mtu": 23,
        "device_path": None,
        "exit_code": 0,
        "gatt_registered": False,
        "adv_registered": False,
    }
    loop = GLib.MainLoop()

    class BluezTransport:
        def __init__(self):
            self.on_write = None
            self.on_subscribe = None
            self.on_unsubscribe = None
            self.on_disconnect = None

        def start(self):
            pass

        def can_notify(self):
            return app.tx.notifying

        def notify(self, data):
            return app.tx.notify(data)

        def call_soon(self, fn, *args):
            def _run():
                fn(*args)
                return False
            GLib.idle_add(_run)

        def call_later(self, delay_ms, fn, *args):
            def _run():
                fn(*args)
                return False
            GLib.timeout_add(int(delay_ms), _run)

        def stop(self, exit_code=0):
            state["exit_code"] = exit_code
            GLib.idle_add(loop.quit)

    transport = BluezTransport()

    class Characteristic(dbus.service.Object):
        def __init__(self, path, uuid, flags, is_write=False):
            super().__init__(bus, path)
            self.uuid = uuid
            self.flags = flags
            self.is_write = is_write
            self.last_bytes = b""
            self.notifying = False

        def properties(self):
            return {
                "UUID": dbus.String(self.uuid),
                "Service": dbus.ObjectPath(SVC),
                "Flags": dbus.Array(self.flags, signature="s"),
                "Descriptors": dbus.Array([], signature="o"),
            }

        @dbus.service.method(PROP_IFACE, in_signature="ss", out_signature="v")
        def Get(self, iface, name):
            if iface != GATT_CHRC_IFACE:
                raise dbus.exceptions.DBusException(
                    "Unknown interface", name="org.freedesktop.DBus.Error.InvalidArgs"
                )
            return self.properties()[name]

        @dbus.service.method(PROP_IFACE, in_signature="s", out_signature="a{sv}")
        def GetAll(self, iface):
            return self.properties() if iface == GATT_CHRC_IFACE else {}

        @dbus.service.method(GATT_CHRC_IFACE, in_signature="a{sv}", out_signature="ay")
        def ReadValue(self, options):
            dev = str(options.get("device", ""))
            if not dev or state["device_path"] != dev:
                raise dbus.exceptions.DBusException(
                    "Not permitted", name="org.bluez.Error.NotPermitted"
                )
            if "mtu" in options:
                _update_mtu(int(options["mtu"]))
            offset = int(options.get("offset", 0))
            if offset < 0 or offset > len(self.last_bytes):
                raise dbus.exceptions.DBusException(
                    "Invalid offset", name="org.bluez.Error.InvalidOffset"
                )
            return dbus.Array([dbus.Byte(b) for b in self.last_bytes[offset:]], signature="y")

        @dbus.service.method(GATT_CHRC_IFACE, in_signature="aya{sv}", out_signature="")
        def WriteValue(self, value, options):
            if not self.is_write:
                raise dbus.exceptions.DBusException(
                    "Not permitted", name="org.bluez.Error.NotPermitted"
                )
            dev = str(options.get("device", ""))
            if dev:
                if state["device_path"] is None:
                    state["device_path"] = dev
                elif state["device_path"] != dev:
                    raise dbus.exceptions.DBusException(
                        "Not permitted", name="org.bluez.Error.NotPermitted"
                    )
            data = bytes(bytearray(value))
            if not data or len(data) > MAX_RX_MESSAGE:
                raise dbus.exceptions.DBusException(
                    "Invalid length", name="org.bluez.Error.InvalidValueLength"
                )
            if "mtu" in options:
                _update_mtu(int(options["mtu"]))
            offset = int(options.get("offset", 0))
            limit = max(MIN_LIMIT, min(MAX_LIMIT, state["mtu"] - 3))
            extra = ", offset=%d" % offset if offset else ""
            log("<- Muse %d bytes (mtu=%d, limit=%d%s)" % (len(data), state["mtu"], limit, extra))
            if transport.on_write:
                transport.on_write(data, limit)

        @dbus.service.method(GATT_CHRC_IFACE, out_signature="")
        def StartNotify(self):
            self.notifying = True
            log("Muse subscribed to TX notifications.")
            if transport.on_subscribe:
                transport.on_subscribe()

        @dbus.service.method(GATT_CHRC_IFACE, out_signature="")
        def StopNotify(self):
            self.notifying = False
            log("Muse unsubscribed from TX notifications.")
            if transport.on_unsubscribe:
                transport.on_unsubscribe()

        @dbus.service.signal(PROP_IFACE, signature="sa{sv}as")
        def PropertiesChanged(self, iface, changed, invalidated):
            pass

        def notify(self, data):
            if not self.notifying:
                return False
            self.last_bytes = bytes(data)
            arr = dbus.Array([dbus.Byte(b) for b in self.last_bytes], signature="y")
            self.PropertiesChanged(GATT_CHRC_IFACE, {"Value": arr}, [])
            log("-> Muse %d bytes" % len(self.last_bytes))
            return True

    class Service(dbus.service.Object):
        def __init__(self):
            super().__init__(bus, SVC)

        def properties(self):
            return {
                "UUID": dbus.String(SERVICE_UUID),
                "Primary": dbus.Boolean(True),
                "Characteristics": dbus.Array(
                    [dbus.ObjectPath(RX), dbus.ObjectPath(TX)], signature="o"
                ),
            }

        @dbus.service.method(PROP_IFACE, in_signature="ss", out_signature="v")
        def Get(self, iface, name):
            if iface != GATT_SVC_IFACE:
                raise dbus.exceptions.DBusException(
                    "Unknown interface", name="org.freedesktop.DBus.Error.InvalidArgs"
                )
            return self.properties()[name]

        @dbus.service.method(PROP_IFACE, in_signature="s", out_signature="a{sv}")
        def GetAll(self, iface):
            return self.properties() if iface == GATT_SVC_IFACE else {}

    class Application(dbus.service.Object):
        def __init__(self):
            super().__init__(bus, APP)
            self.service = Service()
            self.rx = Characteristic(
                RX, RX_UUID, ["write", "write-without-response"], is_write=True
            )
            self.tx = Characteristic(TX, TX_UUID, ["read", "notify"])

        @dbus.service.method(OM_IFACE, out_signature="a{oa{sa{sv}}}")
        def GetManagedObjects(self):
            return {
                dbus.ObjectPath(SVC): {GATT_SVC_IFACE: self.service.properties()},
                dbus.ObjectPath(RX): {GATT_CHRC_IFACE: self.rx.properties()},
                dbus.ObjectPath(TX): {GATT_CHRC_IFACE: self.tx.properties()},
            }

    class Advertisement(dbus.service.Object):
        def __init__(self):
            super().__init__(bus, ADV)

        def properties(self):
            props = {
                "Type": dbus.String("peripheral"),
                "ServiceUUIDs": dbus.Array([SERVICE_UUID], signature="s"),
                "LocalName": dbus.String(local_name),
                "Discoverable": dbus.Boolean(True),
                "Includes": dbus.Array([], signature="s"),
            }
            if mfg_byte is not None:
                props["ManufacturerData"] = dbus.Dictionary(
                    {dbus.UInt16(PAIRED_FLAG_COMPANY_ID): dbus.Array([dbus.Byte(mfg_byte)], signature="y")},
                    signature="qv",
                )
            return props

        @dbus.service.method(PROP_IFACE, in_signature="ss", out_signature="v")
        def Get(self, iface, name):
            if iface != LE_ADV_IFACE:
                raise dbus.exceptions.DBusException(
                    "Unknown interface", name="org.freedesktop.DBus.Error.InvalidArgs"
                )
            return self.properties()[name]

        @dbus.service.method(PROP_IFACE, in_signature="s", out_signature="a{sv}")
        def GetAll(self, iface):
            return self.properties() if iface == LE_ADV_IFACE else {}

        @dbus.service.method(LE_ADV_IFACE, out_signature="")
        def Release(self):
            log("Advertisement released by BlueZ.")

    def _update_mtu(new_mtu):
        if new_mtu > 0 and new_mtu != state["mtu"]:
            state["mtu"] = new_mtu
            limit = max(MIN_LIMIT, min(MAX_LIMIT, new_mtu - 3))
            log("ATT MTU negotiated: %d (notification limit %d)" % (new_mtu, limit))

    def _on_device_changed(interface, changed, invalidated, path=None):
        if "Connected" not in changed:
            return
        if not bool(changed["Connected"]) and state["device_path"] == path:
            state["device_path"] = None
            state["mtu"] = 23
            app.tx.notifying = False
            log("BLE client disconnected.")
            if transport.on_disconnect:
                transport.on_disconnect()

    app = Application()
    adv = Advertisement()
    bus.add_signal_receiver(
        _on_device_changed,
        dbus_interface=PROP_IFACE,
        signal_name="PropertiesChanged",
        arg0=DEVICE_IFACE,
        path_keyword="path",
    )

    gatt = dbus.Interface(adapter_obj, GATT_MGR_IFACE)
    le = dbus.Interface(adapter_obj, LE_ADV_MGR_IFACE)

    def on_error(stage):
        def _cb(exc):
            print(
                "BlueZ refused %s: %s (%s)"
                % (stage, exc.get_dbus_message(), exc.get_dbus_name()),
                file=sys.stderr,
                flush=True,
            )
            transport.stop(1)
        return _cb

    def advertised():
        state["adv_registered"] = True
        if dry_run:
            log('BlueZ dry-run OK: GATT registered and advertising as "%s".' % local_name)
            GLib.timeout_add(500, lambda: (transport.stop(0), False)[1])
            return
        log('Open Muse on this Android phone and add "%s". Keep USB connected.' % local_name)
        try:
            pipe.ready()
        except OSError:
            print("USB disconnected.", file=sys.stderr, flush=True)
            transport.stop(1)

    def registered():
        state["gatt_registered"] = True
        log("GATT service registered on %s." % adapter_path)
        le.RegisterAdvertisement(
            ADV, {}, reply_handler=advertised, error_handler=on_error("RegisterAdvertisement")
        )

    def teardown():
        if state["adv_registered"]:
            try:
                le.UnregisterAdvertisement(ADV)
            except dbus.exceptions.DBusException:
                pass
        if state["gatt_registered"]:
            try:
                gatt.UnregisterApplication(APP)
            except dbus.exceptions.DBusException:
                pass
        for key, val in saved_adapter.items():
            try:
                adapter_props.Set(ADAPTER_IFACE, key, val)
            except dbus.exceptions.DBusException:
                pass

    # Async registration while GLib main loop runs avoids dbus-python callback deadlock.
    gatt.RegisterApplication(
        APP, {}, reply_handler=registered, error_handler=on_error("RegisterApplication")
    )

    try:
        from gi.repository import GLibUnix
        for signum in (signal.SIGINT, signal.SIGTERM):
            GLibUnix.signal_add(GLib.PRIORITY_DEFAULT, signum, lambda: (transport.stop(130), False)[1])
    except (ImportError, AttributeError):
        for signum in (signal.SIGINT, signal.SIGTERM):
            GLib.unix_signal_add(GLib.PRIORITY_DEFAULT, signum, lambda: (transport.stop(130), False)[1])

    # Match Relay.swift 5-minute overall session timeout.
    GLib.timeout_add_seconds(300, lambda: (
        print("Timed out after 5 minutes.", file=sys.stderr, flush=True),
        transport.stop(1),
        False,
    )[2])

    return loop, transport, teardown, state


def run_probe(pipe):
    """Matches Relay.swift --probe: verifies get_device_info over the adb pipe."""
    import json

    pipe.ready()
    pipe.write(b'{"action":"get_device_info"}', MIN_LIMIT)
    body = bytearray()
    for index in range(255):
        size = pipe.next_size()
        if size is None or not (4 <= size <= 20):
            die("Invalid probe response size: %r" % (size,))
        data = pipe.read(size)
        if data[0] != 254 or data[1] != index:
            die("Invalid probe chunk header: %r" % (data[:3],))
        body.extend(data[3:])
        if index + 1 == data[2]:
            info = json.loads(body.decode("utf-8"))
            if info.get("type") != "device_info" or "sdk_token" in info:
                die("Invalid device info.")
            log("Relay discovery passed.")
            return
    die("Too many probe packets.")


def main():
    ap = argparse.ArgumentParser(
        description="Linux (BlueZ) setup relay for MuseDive Android pairing."
    )
    ap.add_argument(
        "port",
        nargs="?",
        type=int,
        help="local TCP port from `adb forward tcp:0 localabstract:gg.neighbor.musedive.setup.v1`",
    )
    ap.add_argument(
        "--name",
        default=DEFAULT_LOCAL_NAME,
        help='advertised BLE local name (default: "%s")' % DEFAULT_LOCAL_NAME,
    )
    ap.add_argument(
        "--mfg-byte",
        type=lambda s: int(s, 0),
        default=0,
        help="0xFFFF Link manufacturer flag byte (default: 0x00; e.g. 0x02 for BLE-gadget flag)",
    )
    ap.add_argument(
        "--no-mfg",
        action="store_true",
        help="omit 0xFFFF manufacturer data flag from BLE advertisement",
    )
    ap.add_argument(
        "--test-ble",
        action="store_true",
        help="verify BlueZ GATT + LE advertisement registration and exit (no adb needed)",
    )
    ap.add_argument(
        "--probe",
        action="store_true",
        help="send get_device_info over the adb pipe without touching Bluetooth",
    )
    ap.add_argument(
        "--self-test",
        action="store_true",
        help="exercise the pipe framing only (no Bluetooth)",
    )
    args = ap.parse_args()

    mfg_byte = None if args.no_mfg else args.mfg_byte
    if mfg_byte is not None and not (0 <= mfg_byte <= 0xFF):
        ap.error("--mfg-byte must be between 0 and 255")
    name_bytes = args.name.encode("utf-8")
    if not (1 <= len(name_bytes) <= 29):
        ap.error("--name must be 1 to 29 UTF-8 bytes")

    if args.test_ble:
        loop, _transport, teardown, state = run_bluez(
            None, args.name, mfg_byte=mfg_byte, dry_run=True
        )
        try:
            loop.run()
        finally:
            teardown()
        sys.exit(state["exit_code"])

    if args.port is None:
        ap.error("port is required unless --test-ble is set")
    if not (1 <= args.port <= 65535):
        ap.error("port must be between 1 and 65535")

    # adb accepts the local connection even when MuseDive is not listening yet, so a
    # failed handshake is normal until the app reaches "Paste and start". Keep retrying.
    log("Waiting for MuseDive on Android...")
    pipe = None
    deadline = time.time() + 300
    last_note = 0.0
    while time.time() < deadline:
        try:
            pipe = Pipe(args.port)
            break
        except (OSError, RuntimeError):
            if time.time() - last_note > 15:
                log("  ...still waiting. In MuseDive open Pair with Muse and tap Paste and start.")
                last_note = time.time()
            time.sleep(0.4)
    if pipe is None:
        die("No MuseDive pairing session after 5 minutes. Is `adb forward` still up?")

    log("Connected to MuseDive on Android (MD01 handshake OK).")

    if args.probe:
        try:
            run_probe(pipe)
        finally:
            pipe.close()
        return

    if args.self_test:
        done = threading.Event()
        result_code = [0]

        class EchoTransport:
            def __init__(self):
                self.on_write = None
                self.on_subscribe = None
                self.on_unsubscribe = None
                self.on_disconnect = None

            def start(self):
                pass

            def can_notify(self):
                return True

            def notify(self, data):
                log("notify %d bytes" % len(data))
                return True

            def call_soon(self, fn, *args):
                fn(*args)

            def call_later(self, delay_ms, fn, *args):
                threading.Timer(delay_ms / 1000.0, fn, args=args).start()

            def stop(self, exit_code=0):
                result_code[0] = exit_code
                done.set()

        relay = Relay(pipe, EchoTransport())
        relay.start()
        pipe.ready()
        done.wait(timeout=5)
        pipe.close()
        sys.exit(result_code[0])

    loop, transport, teardown, state = run_bluez(
        pipe, args.name, mfg_byte=mfg_byte, dry_run=False
    )
    relay = Relay(pipe, transport)
    relay.start()
    try:
        loop.run()
    finally:
        teardown()
        pipe.close()
    sys.exit(state["exit_code"])


if __name__ == "__main__":
    main()
