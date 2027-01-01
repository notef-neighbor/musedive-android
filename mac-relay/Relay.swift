// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

import CoreBluetooth
import Foundation
import Darwin

func fail(_ message: String) -> Never {
    fputs(message + "\n", stderr)
    exit(1)
}

func word(_ value: Int) -> Data { Data([UInt8(value >> 8), UInt8(value & 255)]) }

final class Pipe {
    private let handle: FileHandle

    init?(_ port: UInt16) {
        let fd = socket(AF_INET, SOCK_STREAM, 0)
        guard fd >= 0 else { return nil }
        handle = FileHandle(fileDescriptor: fd, closeOnDealloc: true)
        var addr = sockaddr_in()
        addr.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = port.bigEndian
        addr.sin_addr.s_addr = inet_addr("127.0.0.1")
        let result = withUnsafePointer(to: &addr) { ptr in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                connect(fd, $0, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }
        guard result == 0, read(4) == Data("MD01".utf8) else { return nil }
    }

    func read(_ n: Int) -> Data? {
        var data = Data()
        while data.count < n {
            guard let part = try? handle.read(upToCount: n - data.count), !part.isEmpty else { return nil }
            data.append(part)
        }
        return data
    }

    func next() -> Int? { read(2).map { Int($0[0]) * 256 + Int($0[1]) } }

    func send(_ data: Data) {
        do { try handle.write(contentsOf: data) } catch { fail("USB disconnected.") }
    }

    func write(_ bytes: Data, limit: Int) {
        send(word(bytes.count) + word(min(160, max(20, limit))) + bytes)
    }

    func probe() {
        send(word(0))
        write(Data(#"{"action":"get_device_info"}"#.utf8), limit: 20)
        var body = Data()
        for index in 0..<255 {
            guard let size = next(), (4...20).contains(size), let data = read(size),
                  data[0] == 254, data[1] == index else { fail("Invalid response.") }
            body.append(data.dropFirst(3))
            if index + 1 == data[2] {
                guard let info = try? JSONSerialization.jsonObject(with: body) as? [String: Any],
                      info["type"] as? String == "device_info", info["sdk_token"] == nil else { fail("Invalid device info.") }
                print("Relay discovery passed.")
                return
            }
        }
        fail("Too many packets.")
    }
}

final class Relay: NSObject, CBPeripheralManagerDelegate {
    let pipe: Pipe
    let serviceID = CBUUID(string: "7fdd3d1c-38ea-46cf-8b46-314ecf5f240c")
    let rx = CBMutableCharacteristic(type: CBUUID(string: "4d593029-28a2-4a6e-a1f0-3c2d5e8f9b01"),
                                     properties: [.write, .writeWithoutResponse], value: nil, permissions: [.writeable])
    let tx = CBMutableCharacteristic(type: CBUUID(string: "d75dc4ca-7b2b-4e9c-8f0a-1d2e3f4a5b6c"),
                                     properties: [.read, .notify], value: nil, permissions: [.readable])
    var manager: CBPeripheralManager!
    var central: CBCentral?
    var owner: UUID?
    var queue = [Data]()
    var last = Data()
    var result: Int?

    init(_ pipe: Pipe) {
        self.pipe = pipe
        super.init()
        manager = CBPeripheralManager(delegate: self, queue: .main)
        DispatchQueue.global().async { [self] in
            while let size = pipe.next() {
                if size == 0 || size == 65535 {
                    DispatchQueue.main.async { self.result = size; self.drain() }
                    return
                }
                guard size <= 160, let bytes = pipe.read(size) else { break }
                DispatchQueue.main.sync {
                    guard self.queue.count < 512 else { fail("Notification queue full.") }
                    self.queue.append(bytes)
                    self.drain()
                }
            }
            fail("Android closed the setup window.")
        }
    }

    func peripheralManagerDidUpdateState(_ peripheral: CBPeripheralManager) {
        switch peripheral.state {
        case .unknown, .resetting: break
        case .poweredOn:
            let service = CBMutableService(type: serviceID, primary: true)
            service.characteristics = [rx, tx]
            peripheral.add(service)
        default: fail("Enable Bluetooth and allow Bluetooth access on the Mac.")
        }
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didAdd service: CBService, error: Error?) {
        guard error == nil else { fail("Cannot publish setup service.") }
        peripheral.startAdvertising([CBAdvertisementDataServiceUUIDsKey: [serviceID],
                                     CBAdvertisementDataLocalNameKey: "MuseGadget-mac"])
    }

    func peripheralManagerDidStartAdvertising(_ peripheral: CBPeripheralManager, error: Error?) {
        guard error == nil else { fail("Cannot advertise.") }
        pipe.send(word(0))
        print("Open Muse on this Android phone and add MuseGadget-mac. Keep USB connected.")
        fflush(stdout)
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, central: CBCentral, didSubscribeTo characteristic: CBCharacteristic) {
        guard owner == nil || owner == central.identifier else { return }
        owner = central.identifier
        self.central = central
        peripheral.stopAdvertising()
        drain()
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, central: CBCentral, didUnsubscribeFrom characteristic: CBCharacteristic) {
        guard owner == central.identifier else { return }
        if let result { exit(result == 0 ? 0 : 1) }
        fail("Muse disconnected. Restart pairing to try again.")
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didReceiveRead request: CBATTRequest) {
        guard owner == request.central.identifier, request.offset <= last.count else {
            peripheral.respond(to: request, withResult: .readNotPermitted)
            return
        }
        request.value = last.dropFirst(request.offset)
        peripheral.respond(to: request, withResult: .success)
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didReceiveWrite requests: [CBATTRequest]) {
        guard let first = requests.first else { return }
        var writes = [Data]()
        for request in requests {
            guard request.characteristic.uuid == rx.uuid, request.central.identifier == first.central.identifier,
                  owner == nil || owner == request.central.identifier,
                  let data = request.value, !data.isEmpty else {
                peripheral.respond(to: first, withResult: .writeNotPermitted)
                return
            }
            if request.offset == 0 { writes.append(data) }
            else if request.offset == writes.last?.count { writes[writes.count - 1].append(data) }
            else { peripheral.respond(to: first, withResult: .invalidOffset); return }
        }
        guard writes.allSatisfy({ $0.count <= 8192 }) else {
            peripheral.respond(to: first, withResult: .invalidAttributeValueLength)
            return
        }
        owner = first.central.identifier
        peripheral.respond(to: first, withResult: .success)
        for data in writes { pipe.write(data, limit: first.central.maximumUpdateValueLength) }
    }

    func peripheralManagerIsReady(toUpdateSubscribers peripheral: CBPeripheralManager) { drain() }

    func drain() {
        guard let central else { return }
        while let data = queue.first {
            guard manager.updateValue(data, for: tx, onSubscribedCentrals: [central]) else { return }
            last = queue.removeFirst()
        }
        if let result {
            DispatchQueue.main.asyncAfter(deadline: .now() + 2) { exit(result == 0 ? 0 : 1) }
        }
    }
}

signal(SIGPIPE, SIG_IGN)
alarm(300)
guard CommandLine.arguments.count >= 2, let port = UInt16(CommandLine.arguments[1]) else { fail("Missing forwarded port.") }
print("Waiting for MuseDive on Android…")
fflush(stdout)
var connection: Pipe?
while connection == nil {
    connection = Pipe(port)
    if connection == nil { usleep(400_000) }
}
if CommandLine.arguments.contains("--probe") { connection!.probe(); exit(0) }
let relay = Relay(connection!)
dispatchMain()
