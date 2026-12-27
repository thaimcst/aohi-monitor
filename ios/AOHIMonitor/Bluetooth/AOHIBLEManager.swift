import Foundation
import CoreBluetooth
import SwiftUI
import UIKit
import UserNotifications

enum ConnectionState: Equatable {
    case idle
    case scanning
    case connecting
    case connected(String)
    case reconnecting
    case demo
    case bluetoothUnavailable(String)

    var isConnected: Bool {
        if case .connected = self { return true }
        return false
    }

    var isBusy: Bool {
        switch self {
        case .scanning, .connecting, .reconnecting: return true
        default: return false
        }
    }
}

final class AOHIBLEManager: NSObject, ObservableObject {
    // MARK: - Published UI State
    @Published var connectionState: ConnectionState = .idle
    @Published var statusMessage: String = "Tắt hẳn app AOHI trước khi kết nối Bluetooth."
    @Published var syncModeBadge: String = "Chưa nối"
    @Published var updateRateHz: Double = 0

    @Published var discovered: [DiscoveredCharger] = []
    @Published var showScannerSheet: Bool = false

    @Published var totalWatts: Double = 0
    @Published var totalAmps: Double = 0
    @Published var activePortCount: Int = 0
    @Published var peakWatts: Double = 0
    @Published var totalWh: Double = 0
    @Published var activeSeconds: Double = 0
    @Published var temperatureC: Int? = nil
    @Published var currentMode: ChargerMode? = nil
    @Published var pendingMode: ChargerMode? = nil

    @Published var ports: [PortID: PortReading] = [
        .c1: PortReading(id: .c1),
        .c2: PortReading(id: .c2),
        .a:  PortReading(id: .a)
    ]
    @Published var portLabels: [PortID: String] = [:]
    @Published var portEnabled: [PortID: Bool] = [.c1: true, .c2: true, .a: true]
    @Published var pendingPortSwitch: PortID? = nil

    @Published var deviceInfo = DeviceHardwareInfo()
    @Published var history: [TelemetrySample] = []
    @Published var totalSparkline: [Double] = []
    @Published var tempSparkline: [Double] = []
    @Published var registers: [UInt8: UInt64] = [:]
    @Published var frameLogs: [FrameLogEntry] = []

    @Published var rxCount: Int = 0
    @Published var txCount: Int = 0
    @Published var errorCount: Int = 0
    @Published var toastMessage: String? = nil

    // MARK: - Persistent Settings
    @Published var hotThresholdC: Int {
        didSet { UserDefaults.standard.set(hotThresholdC, forKey: "aohi_hot_c") }
    }
    @Published var notifyNearFull: Bool {
        didSet {
            UserDefaults.standard.set(notifyNearFull, forKey: "aohi_notify_full")
            if notifyNearFull { requestNotificationPermission() }
        }
    }
    @Published var ecoMode: Bool {
        didSet {
            UserDefaults.standard.set(ecoMode, forKey: "aohi_eco")
            updateIdleTimer()
        }
    }
    @Published var keepScreenAwake: Bool {
        didSet {
            UserDefaults.standard.set(keepScreenAwake, forKey: "aohi_awake")
            updateIdleTimer()
        }
    }
    @Published var accentHex: String {
        didSet { UserDefaults.standard.set(accentHex, forKey: "aohi_accent") }
    }

    var accentColor: Color {
        switch accentHex {
        case "#22D3EE", "#38BDF8": return Color(red: 0.133, green: 0.827, blue: 0.933)
        case "#34D399", "#2DD4BF": return Color(red: 0.204, green: 0.827, blue: 0.600)
        case "#FB7185":            return Color(red: 0.984, green: 0.443, blue: 0.522)
        default:                   return UITheme.gold
        }
    }

    var isOverheated: Bool {
        guard let t = temperatureC else { return false }
        return t >= hotThresholdC
    }

    // MARK: - Private BLE Internals
    private var central: CBCentralManager!
    private var activePeripheral: CBPeripheral?
    private var rxCharacteristic: CBCharacteristic?
    private var txCharacteristic: CBCharacteristic?

    private let parser = AOHIFrameParser()
    private var seq: UInt8 = 0
    private var wantReconnect = false
    private var pollInFlight = false
    private var lastCmd4TxDate = Date.distantPast
    private var lastCmd6RxDate = Date.distantPast
    private var lastTelemetryTick: Date? = nil
    private var rxTimestamps: [Date] = []
    private var lastHeatAlertDate = Date.distantPast

    private var watchdogTimer: Timer?
    private var demoTimer: Timer?
    private var demoStep: Int = 0
    private var pendingModeWorkItem: DispatchWorkItem?
    private var toastWorkItem: DispatchWorkItem?

    private let timeFormatter: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss.SSS"
        return f
    }()

    private let csvTimeFormatter: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss"
        return f
    }()

    override init() {
        let defaults = UserDefaults.standard
        let savedHot = defaults.integer(forKey: "aohi_hot_c")
        self.hotThresholdC = savedHot > 0 ? savedHot : 60
        self.notifyNearFull = defaults.object(forKey: "aohi_notify_full") == nil ? true : defaults.bool(forKey: "aohi_notify_full")
        self.ecoMode = defaults.bool(forKey: "aohi_eco")
        self.keepScreenAwake = defaults.object(forKey: "aohi_awake") == nil ? true : defaults.bool(forKey: "aohi_awake")
        self.accentHex = defaults.string(forKey: "aohi_accent") ?? "#FFB800"

        super.init()

        for p in PortID.allCases {
            portLabels[p] = defaults.string(forKey: "aohi_port_name_\(p.rawValue)") ?? ""
        }

        parser.onFrame = { [weak self] cmd, payload, _ in
            self?.handleParsedFrame(cmd: cmd, payload: payload)
        }
        parser.onChecksumError = { [weak self] in
            self?.errorCount += 1
        }

        central = CBCentralManager(delegate: self, queue: .main)
    }

    // MARK: - User Actions
    func setPortLabel(_ port: PortID, text: String) {
        let trimmed = String(text.prefix(28))
        portLabels[port] = trimmed
        UserDefaults.standard.set(trimmed, forKey: "aohi_port_name_\(port.rawValue)")
    }

    func startScan() {
        stopDemo()
        guard central.state == .poweredOn else {
            showToast("Hãy bật Bluetooth trên iPhone trước.")
            return
        }
        discovered.removeAll()
        showScannerSheet = true
        connectionState = .scanning
        statusMessage = "Đang tìm củ sạc AOHI (AOC-*)…"

        // Check if previously connected peripheral is known
        if let savedId = UserDefaults.standard.string(forKey: "aohi_last_uuid"),
           let uuid = UUID(uuidString: savedId) {
            let known = central.retrievePeripherals(withIdentifiers: [uuid])
            for p in known {
                discovered.append(DiscoveredCharger(
                    id: p.identifier,
                    peripheral: p,
                    name: p.name ?? "AOHI (đã lưu)",
                    rssi: -50
                ))
            }
        }

        central.scanForPeripherals(withServices: [AOHIConstants.serviceUUID], options: [
            CBCentralManagerScanOptionAllowDuplicatesKey: false
        ])
        // Also scan unfiltered briefly in case advertising omits 0xFFFF until scan response
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.2) { [weak self] in
            guard let self = self, self.connectionState == .scanning, self.discovered.isEmpty else { return }
            self.central.scanForPeripherals(withServices: nil, options: [
                CBCentralManagerScanOptionAllowDuplicatesKey: false
            ])
        }
    }

    func stopScan() {
        central.stopScan()
        if connectionState == .scanning {
            connectionState = .idle
            statusMessage = "Đã dừng quét thiết bị."
        }
    }

    func connect(to item: DiscoveredCharger) {
        stopDemo()
        central.stopScan()
        showScannerSheet = false
        wantReconnect = true
        activePeripheral = item.peripheral
        activePeripheral?.delegate = self
        UserDefaults.standard.set(item.id.uuidString, forKey: "aohi_last_uuid")
        connectionState = .connecting
        statusMessage = "Đang kết nối tới \(item.name)…"
        syncModeBadge = "Đang nối"
        central.connect(item.peripheral, options: nil)
    }

    func disconnect() {
        wantReconnect = false
        stopWatchdog()
        stopDemo()
        central.stopScan()
        if let p = activePeripheral {
            central.cancelPeripheralConnection(p)
        }
        activePeripheral = nil
        rxCharacteristic = nil
        txCharacteristic = nil
        parser.reset()
        connectionState = .idle
        syncModeBadge = "Đã ngắt"
        updateRateHz = 0
        statusMessage = "Đã ngắt kết nối. Có thể mở lại app AOHI."
        updateIdleTimer()
    }

    func switchMode(_ mode: ChargerMode) {
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        if connectionState == .demo {
            registers[1] = UInt64(mode.rawValue)
            currentMode = mode
            showToast("Xem thử: Đã chuyển sang chế độ \(mode.title)")
            return
        }
        guard connectionState.isConnected, txCharacteristic != nil else {
            showToast("Hãy kết nối với củ sạc trước khi đổi chế độ.")
            return
        }
        pendingMode = mode
        pendingModeWorkItem?.cancel()
        let item = DispatchWorkItem { [weak self] in
            if self?.pendingMode == mode {
                self?.pendingMode = nil
            }
        }
        pendingModeWorkItem = item
        DispatchQueue.main.asyncAfter(deadline: .now() + 4.0, execute: item)
        sendFrame(cmd: 5, data: [0x01, 0x01, UInt8(mode.rawValue)])
    }

    func setPortPower(_ port: PortID, enabled: Bool) {
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        if connectionState == .demo {
            portEnabled[port] = enabled
            if !enabled {
                registers[port.vTag] = 0
                registers[port.iTag] = 0
                registers[port.pTag] = 0
                registers[port.stTag] = 0
            } else {
                registers[port.stTag] = 1
            }
            applyTelemetrySnapshot(now: Date())
            showToast("Xem thử: Đã \(enabled ? "bật" : "tắt") nguồn \(port.label)")
            return
        }
        guard connectionState.isConnected, txCharacteristic != nil else {
            showToast("Hãy kết nối với củ sạc trước khi bật/tắt cổng.")
            return
        }
        portEnabled[port] = enabled
        pendingPortSwitch = port
        DispatchQueue.main.asyncAfter(deadline: .now() + 3.5) { [weak self] in
            if self?.pendingPortSwitch == port {
                self?.pendingPortSwitch = nil
            }
        }
        sendFrame(cmd: 5, data: [port.stTag, 0x01, enabled ? 1 : 0])
        showToast("Đang \(enabled ? "bật" : "tắt") nguồn \(port.label) (CMD 5 · 0x\(String(format: "%02X", port.stTag))=\(enabled ? 1 : 0))")
    }

    func resetSession() {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        peakWatts = 0
        totalWh = 0
        activeSeconds = 0
        lastTelemetryTick = nil
        history.removeAll()
        totalSparkline.removeAll()
        tempSparkline.removeAll()
        for p in PortID.allCases {
            var r = ports[p] ?? PortReading(id: p)
            r.peakW = 0
            r.energyWh = 0
            r.chargeMah = 0
            r.activeSec = 0
            r.sparkline.removeAll()
            r.wasCharging = false
            r.lowPowerSince = nil
            ports[p] = r
        }
        showToast("Đã đặt lại toàn bộ số đo phiên.")
    }

    func clearLogs() {
        frameLogs.removeAll()
    }

    // MARK: - Demo Mode (Real AOC-C024 Profile)
    func toggleDemo() {
        if connectionState == .demo {
            stopDemo()
            connectionState = .idle
            syncModeBadge = "Chưa nối"
            updateRateHz = 0
            statusMessage = "Đã dừng chế độ xem thử."
            return
        }
        if wantReconnect || connectionState.isConnected {
            disconnect()
        }

        func encTlv(_ items: [(UInt8, [UInt8])]) -> [UInt8] {
            var out: [UInt8] = []
            for (tag, val) in items {
                out.append(tag)
                out.append(UInt8(val.count))
                out.append(contentsOf: val)
            }
            return out
        }
        func strBytes(_ s: String) -> [UInt8] { Array(s.utf8) }
        func u32Bytes(_ n: UInt32) -> [UInt8] {
            [UInt8((n >> 24) & 0xFF), UInt8((n >> 16) & 0xFF), UInt8((n >> 8) & 0xFF), UInt8(n & 0xFF)]
        }

        parser.reset()
        registers.removeAll()
        lastTelemetryTick = nil
        demoStep = 0
        connectionState = .demo
        syncModeBadge = "Mô phỏng AOC-C024"
        statusMessage = "Đang chạy dữ liệu mẫu thực tế AOC-C024."

        parser.push(AOHIProtocol.buildFrame(seq: 0, cmd: 1, data: encTlv([
            (1, strBytes("INJOINIC")), (2, strBytes("AOC-C024")), (3, strBytes("1.0.12")),
            (4, strBytes("C7090502F833")), (5, [0xC7, 0x09, 0x05, 0x02, 0xF8, 0x33])
        ])))
        parser.push(AOHIProtocol.buildFrame(seq: 0, cmd: 2, data: encTlv([
            (1, strBytes("MISSION")), (2, strBytes("00")), (3, strBytes("0.2.1"))
        ])))
        parser.push(AOHIProtocol.buildFrame(seq: 0, cmd: 3, data: encTlv([
            (1, strBytes("0.7.7")), (2, strBytes("0.7.9")), (3, strBytes("0.5.3"))
        ])))

        currentMode = .smart
        registers[1] = 2

        let emitTick = { [weak self] in
            guard let self = self else { return }
            let m = self.currentMode ?? .smart
            let x = Double(self.demoStep)
            self.demoStep += 1

            let c1On = self.portEnabled[.c1] ?? true
            let c2On = self.portEnabled[.c2] ?? true
            let aOn  = self.portEnabled[.a]  ?? true

            let c1V: UInt32 = c1On ? ((m == .custom) ? 15150 : (m == .turbo ? 20020 : 11190)) : 0
            let c1I: UInt32 = c1On ? ((m == .custom)
                ? UInt32(max(0, 3005 + Int(sin(x / 3.0) * 28)))
                : (m == .turbo ? UInt32(max(0, 4780 + Int(sin(x / 2.5) * 140))) : UInt32(max(0, 4990 + Int(sin(x / 3.0) * 45))))) : 0
            let c1P = UInt32((UInt64(c1V) * UInt64(c1I)) / 100_000)

            let c2V: UInt32 = c2On ? ((m == .custom) ? 9020 : 15040) : 0
            let c2I: UInt32 = c2On ? UInt32(max(0, 1830 + Int(cos(x / 2.5) * 75))) : 0
            let c2P = UInt32((UInt64(c2V) * UInt64(c2I)) / 100_000)

            let aV: UInt32 = aOn ? UInt32(5007 + Int(sin(x / 4.0) * 15)) : 0
            let aI: UInt32 = (aOn && m == .turbo) ? 1500 : 0
            let aP = UInt32((UInt64(aV) * UInt64(aI)) / 100_000)
            let temp = UInt8(min(54, 28 + Int((c1P + c2P) / 65) + Int(sin(x / 10.0))))

            let payload = encTlv([
                (1, [UInt8(m.rawValue)]), (2, [temp]),
                (3, u32Bytes(c1V)), (4, u32Bytes(c1I)), (5, u32Bytes(c1P)), (7, [c1On ? 1 : 0]),
                (8, u32Bytes(c2V)), (9, u32Bytes(c2I)), (10, u32Bytes(c2P)), (12, [c2On ? 1 : 0]),
                (13, u32Bytes(aV)), (14, u32Bytes(aI)), (15, u32Bytes(aP)), (17, [aOn ? 1 : 0])
            ])
            self.parser.push(AOHIProtocol.buildFrame(seq: 0, cmd: 4, data: payload))
        }

        emitTick()
        demoTimer = Timer.scheduledTimer(withTimeInterval: 0.6, repeats: true) { _ in emitTick() }
    }

    private func stopDemo() {
        demoTimer?.invalidate()
        demoTimer = nil
    }

    // MARK: - CSV Generation
    func generateCSV() -> String {
        var lines = ["Thời gian,Chế độ,Nhiệt độ (°C),Tổng (W),C1 (V),C1 (A),C1 (W),C2 (V),C2 (A),C2 (W),A (V),A (A),A (W)"]
        for r in history {
            let t = csvTimeFormatter.string(from: r.timestamp)
            let m = r.mode?.title ?? ""
            let tmp = r.tempC.map(String.init) ?? ""
            lines.append(String(
                format: "%@,%@,%@,%.1f,%.2f,%.2f,%.1f,%.2f,%.2f,%.1f,%.2f,%.2f,%.1f",
                t, m, tmp, r.totalW, r.v1, r.i1, r.c1W, r.v2, r.i2, r.c2W, r.va, r.ia, r.aW
            ))
        }
        return "\u{FEFF}" + lines.joined(separator: "\n")
    }

    // MARK: - Protocol TX / RX
    private func sendFrame(cmd: UInt8, data: [UInt8] = []) {
        guard let p = activePeripheral, let tx = txCharacteristic else { return }
        let frame = AOHIProtocol.buildFrame(seq: seq, cmd: cmd, data: data)
        seq = seq &+ 1
        let writeType: CBCharacteristicWriteType = tx.properties.contains(.writeWithoutResponse) ? .withoutResponse : .withResponse
        p.writeValue(frame, for: tx, type: writeType)
        txCount += 1
        if cmd != 4 {
            appendLog(isTX: true, cmd: cmd, payload: Data(data), note: cmd == 5 ? "Đổi chế độ" : "")
        }
    }

    private func requestTelemetry(force: Bool = false) {
        guard connectionState.isConnected, txCharacteristic != nil else { return }
        let now = Date()
        let minGap: TimeInterval = ecoMode ? 2.4 : 0.42
        if !force {
            if pollInFlight && now.timeIntervalSince(lastCmd4TxDate) < 1.5 { return }
            if now.timeIntervalSince(lastCmd4TxDate) < minGap { return }
        }
        pollInFlight = true
        lastCmd4TxDate = now
        sendFrame(cmd: 4)
    }

    private func startWatchdog() {
        stopWatchdog()
        watchdogTimer = Timer.scheduledTimer(withTimeInterval: 0.6, repeats: true) { [weak self] _ in
            guard let self = self, self.connectionState.isConnected else { return }
            let now = Date()
            let fallback: TimeInterval = self.ecoMode ? 3.0 : 1.8
            if now.timeIntervalSince(self.lastCmd6RxDate) > fallback &&
               now.timeIntervalSince(self.lastCmd4TxDate) >= fallback {
                self.syncModeBadge = self.ecoMode ? "Eco · Poll" : "Dự phòng · Poll"
                self.requestTelemetry(force: true)
            }
        }
    }

    private func stopWatchdog() {
        watchdogTimer?.invalidate()
        watchdogTimer = nil
    }

    private func handleParsedFrame(cmd: UInt8, payload: Data) {
        rxCount += 1
        let now = Date()
        rxTimestamps.append(now)
        rxTimestamps.removeAll { now.timeIntervalSince($0) > 5.0 }
        updateRateHz = Double(rxTimestamps.count) / 5.0

        switch cmd {
        case 1:
            let t = AOHIProtocol.parseTlvRaw(payload)
            deviceInfo.chip = AOHIProtocol.toAscii(t[1])
            deviceInfo.model = AOHIProtocol.toAscii(t[2])
            deviceInfo.firmware = AOHIProtocol.toAscii(t[3])
            deviceInfo.serial = AOHIProtocol.toAscii(t[4])
            deviceInfo.mac = AOHIProtocol.toMac(t[5])
            appendLog(isTX: false, cmd: cmd, payload: payload, note: "\(deviceInfo.model) FW \(deviceInfo.firmware)")

        case 2:
            let t = AOHIProtocol.parseTlvRaw(payload)
            deviceInfo.platform = AOHIProtocol.toAscii(t[1])
            deviceInfo.hwRev = AOHIProtocol.toAscii(t[2])
            deviceInfo.protoVer = AOHIProtocol.toAscii(t[3])
            appendLog(isTX: false, cmd: cmd, payload: payload, note: "\(deviceInfo.platform) v\(deviceInfo.protoVer)")

        case 3:
            let t = AOHIProtocol.parseTlvRaw(payload)
            deviceInfo.portFwC1 = AOHIProtocol.toAscii(t[1])
            deviceInfo.portFwC2 = AOHIProtocol.toAscii(t[2])
            deviceInfo.portFwA  = AOHIProtocol.toAscii(t[3])
            appendLog(isTX: false, cmd: cmd, payload: payload, note: "MCU \(deviceInfo.portFwC1)/\(deviceInfo.portFwC2)/\(deviceInfo.portFwA)")

        case 4:
            pollInFlight = false
            let delta = AOHIProtocol.parseTlvUint(payload)
            for (k, v) in delta { registers[k] = v }
            applyTelemetrySnapshot(now: now)
            appendLog(isTX: false, cmd: cmd, payload: payload, note: delta.isEmpty ? "không đổi" : "\(delta.count) trường")

        case 5:
            pendingPortSwitch = nil
            appendLog(isTX: false, cmd: cmd, payload: payload, note: "ACK lệnh CMD 5")
            if connectionState.isConnected {
                requestTelemetry(force: true)
            }

        case 6:
            // Event-driven sync discovered in bluetoothd-hci-latest.pklg
            lastCmd6RxDate = now
            if connectionState.isConnected {
                syncModeBadge = ecoMode ? "Eco · cmd=6" : "Tức thì · cmd=6"
                requestTelemetry(force: false)
            }

        default:
            appendLog(isTX: false, cmd: cmd, payload: payload, note: "khung khác")
        }
    }

    private func applyTelemetrySnapshot(now: Date) {
        let dt = lastTelemetryTick.map { min(5.0, max(0.0, now.timeIntervalSince($0))) } ?? 0
        lastTelemetryTick = now

        var sumW: Double = 0
        var sumA: Double = 0
        var activeCount = 0

        for p in PortID.allCases {
            let mV = registers[p.vTag] ?? 0
            let mA = registers[p.iTag] ?? 0
            let pRaw = registers[p.pTag]
            let stFlag = registers[p.stTag]
            if stFlag == 1 { portEnabled[p] = true }

            let w = Double(pRaw ?? 0) / 10.0
            let v = Double(mV) / 1000.0
            let a = Double(mA) / 1000.0

            sumW += w
            sumA += a

            let status: PortStatus
            if w > 0.5 {
                status = .charging
                activeCount += 1
            } else if stFlag == 1 || mV > 1000 {
                status = .attached
            } else {
                status = .empty
            }

            var reading = ports[p] ?? PortReading(id: p)
            reading.voltageV = v
            reading.currentA = a
            reading.powerW = w
            reading.status = status
            reading.protocolBadge = pRaw == nil ? "–" : AOHIProtocol.detectProtocol(port: p, mV: mV, mA: mA, watts: w)
            if w > reading.peakW { reading.peakW = w }

            if dt > 0 && status == .charging {
                reading.energyWh += (w * dt) / 3600.0
                reading.chargeMah += (Double(mA) * dt) / 3600.0
                reading.activeSec += dt
            }

            // Near-full detection
            if w > 5.0 {
                reading.wasCharging = true
                reading.lowPowerSince = nil
            } else if reading.wasCharging && w < 2.0 {
                let start = reading.lowPowerSince ?? now
                reading.lowPowerSince = start
                if now.timeIntervalSince(start) > 300.0 {
                    reading.wasCharging = false
                    reading.lowPowerSince = nil
                    if notifyNearFull {
                        let name = (portLabels[p]?.isEmpty == false) ? portLabels[p]! : "Thiết bị ở \(p.label)"
                        let msg = "\(name) có vẻ đã sạc gần đầy (\(String(format: "%.1f", w)) W)"
                        showToast(msg)
                        sendLocalNotification(title: "Thiết bị sắp đầy pin", body: msg)
                    }
                }
            } else {
                reading.lowPowerSince = nil
            }

            reading.sparkline.append(w)
            if reading.sparkline.count > 60 { reading.sparkline.removeFirst() }
            ports[p] = reading
        }

        if dt > 0 {
            totalWh += (sumW * dt) / 3600.0
            if sumW > 0.5 { activeSeconds += dt }
        }
        if sumW > peakWatts { peakWatts = sumW }
        totalWatts = sumW
        totalAmps = sumA
        activePortCount = activeCount

        if let rawTemp = registers[2] {
            let t = Int(rawTemp)
            temperatureC = t
            tempSparkline.append(Double(t))
            if tempSparkline.count > 40 { tempSparkline.removeFirst() }
            if t >= hotThresholdC && now.timeIntervalSince(lastHeatAlertDate) > 120 {
                lastHeatAlertDate = now
                sendLocalNotification(title: "Cảnh báo nhiệt độ củ sạc", body: "Củ sạc AOHI đang ở \(t) °C (vượt ngưỡng \(hotThresholdC) °C).")
            }
        }

        if registers[3] != nil || registers[8] != nil || registers[13] != nil {
            totalSparkline.append(sumW)
            if totalSparkline.count > 40 { totalSparkline.removeFirst() }
        }

        if let rawMode = registers[1], let m = ChargerMode(rawValue: Int(rawMode)) {
            currentMode = m
            if pendingMode == m {
                pendingMode = nil
                pendingModeWorkItem?.cancel()
            }
        }

        if registers[3] != nil || registers[8] != nil || registers[13] != nil {
            if let last = history.last, now.timeIntervalSince(last.timestamp) < 0.45 {
                // throttle history points
            } else {
                history.append(TelemetrySample(
                    timestamp: now,
                    totalW: sumW,
                    c1W: ports[.c1]?.powerW ?? 0,
                    c2W: ports[.c2]?.powerW ?? 0,
                    aW:  ports[.a]?.powerW ?? 0,
                    v1:  ports[.c1]?.voltageV ?? 0,
                    i1:  ports[.c1]?.currentA ?? 0,
                    v2:  ports[.c2]?.voltageV ?? 0,
                    i2:  ports[.c2]?.currentA ?? 0,
                    va:  ports[.a]?.voltageV ?? 0,
                    ia:  ports[.a]?.currentA ?? 0,
                    tempC: temperatureC,
                    mode: currentMode
                ))
                if history.count > 7200 { history.removeFirst() }
            }
        }
    }

    private func appendLog(isTX: Bool, cmd: UInt8, payload: Data, note: String) {
        let entry = FrameLogEntry(
            timeText: timeFormatter.string(from: Date()),
            isTX: isTX,
            cmd: cmd,
            length: payload.count,
            hexPreview: AOHIProtocol.toHex(payload),
            note: note
        )
        frameLogs.insert(entry, at: 0)
        if frameLogs.count > 30 { frameLogs.removeLast() }
    }

    // MARK: - Helpers
    func showToast(_ message: String) {
        toastMessage = message
        toastWorkItem?.cancel()
        let item = DispatchWorkItem { [weak self] in
            withAnimation { self?.toastMessage = nil }
        }
        toastWorkItem = item
        DispatchQueue.main.asyncAfter(deadline: .now() + 4.0, execute: item)
    }

    private func updateIdleTimer() {
        let shouldStayAwake = connectionState.isConnected && keepScreenAwake && !ecoMode
        UIApplication.shared.isIdleTimerDisabled = shouldStayAwake
    }

    private func requestNotificationPermission() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
    }

    private func sendLocalNotification(title: String, body: String) {
        UINotificationFeedbackGenerator().notificationOccurred(.warning)
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        let req = UNNotificationRequest(identifier: UUID().uuidString, content: content, trigger: nil)
        UNUserNotificationCenter.current().add(req)
    }
}

// MARK: - CBCentralManagerDelegate
extension AOHIBLEManager: CBCentralManagerDelegate {
    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        switch central.state {
        case .poweredOn:
            if case .bluetoothUnavailable = connectionState {
                connectionState = .idle
                statusMessage = "Bluetooth đã sẵn sàng. Bấm Kết nối để tìm củ sạc."
            }
        case .poweredOff:
            connectionState = .bluetoothUnavailable("Bluetooth đang tắt")
            statusMessage = "Hãy bật Bluetooth trong Trung tâm điều khiển."
        case .unauthorized:
            connectionState = .bluetoothUnavailable("Chưa cấp quyền Bluetooth")
            statusMessage = "Vào Cài đặt → AOHI Monitor để bật quyền Bluetooth."
        case .unsupported:
            connectionState = .bluetoothUnavailable("Thiết bị không hỗ trợ BLE")
            statusMessage = "Thiết bị này không hỗ trợ Bluetooth Low Energy."
        default:
            break
        }
    }

    func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral, advertisementData: [String: Any], rssi RSSI: NSNumber) {
        let advName = (advertisementData[CBAdvertisementDataLocalNameKey] as? String) ?? peripheral.name ?? ""
        let services = (advertisementData[CBAdvertisementDataServiceUUIDsKey] as? [CBUUID]) ?? []
        let matches = advName.hasPrefix("AOC-") || services.contains(AOHIConstants.serviceUUID)
        guard matches else { return }

        let displayName = advName.isEmpty ? "AOHI Charger" : advName
        if let idx = discovered.firstIndex(where: { $0.id == peripheral.identifier }) {
            discovered[idx].name = displayName
            discovered[idx].rssi = RSSI.intValue
        } else {
            discovered.append(DiscoveredCharger(
                id: peripheral.identifier,
                peripheral: peripheral,
                name: displayName,
                rssi: RSSI.intValue
            ))
        }
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        statusMessage = "Đã nối GATT, đang tìm dịch vụ 0xFFFF…"
        peripheral.delegate = self
        peripheral.discoverServices([AOHIConstants.serviceUUID])
    }

    func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        statusMessage = "Kết nối thất bại: \(error?.localizedDescription ?? "không rõ")"
        connectionState = .idle
        syncModeBadge = "Lỗi"
    }

    func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        stopWatchdog()
        rxCharacteristic = nil
        txCharacteristic = nil
        parser.reset()
        updateIdleTimer()

        if wantReconnect {
            connectionState = .reconnecting
            syncModeBadge = "Đang nối lại"
            statusMessage = "Mất kết nối — CoreBluetooth đang tự động nối lại…"
            central.connect(peripheral, options: nil)
        } else {
            connectionState = .idle
            syncModeBadge = "Đã ngắt"
            updateRateHz = 0
        }
    }
}

// MARK: - CBPeripheralDelegate
extension AOHIBLEManager: CBPeripheralDelegate {
    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        if let error = error {
            statusMessage = "Lỗi đọc dịch vụ: \(error.localizedDescription)"
            return
        }
        guard let svc = peripheral.services?.first(where: { $0.uuid == AOHIConstants.serviceUUID }) else {
            statusMessage = "Không tìm thấy dịch vụ 0xFFFF trên thiết bị này."
            disconnect()
            return
        }
        peripheral.discoverCharacteristics([AOHIConstants.rxCharUUID, AOHIConstants.txCharUUID], for: svc)
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        if let error = error {
            statusMessage = "Lỗi đọc characteristic: \(error.localizedDescription)"
            return
        }
        guard let chars = service.characteristics else { return }
        for c in chars {
            if c.uuid == AOHIConstants.rxCharUUID { rxCharacteristic = c }
            if c.uuid == AOHIConstants.txCharUUID { txCharacteristic = c }
        }
        guard let rx = rxCharacteristic, txCharacteristic != nil else {
            statusMessage = "Thiết bị thiếu kênh giao tiếp RX/TX của AOHI."
            disconnect()
            return
        }
        parser.reset()
        seq = 0
        pollInFlight = false
        lastTelemetryTick = nil
        lastCmd6RxDate = .distantPast
        peripheral.setNotifyValue(true, for: rx)
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateNotificationStateFor characteristic: CBCharacteristic, error: Error?) {
        if let error = error {
            statusMessage = "Không bật được thông báo RX: \(error.localizedDescription)"
            return
        }
        guard characteristic.isNotifying else { return }
        let name = peripheral.name ?? "AOHI 170W"
        connectionState = .connected(name)
        statusMessage = "Đã kết nối: \(name)"
        syncModeBadge = "Đang đồng bộ"
        updateIdleTimer()
        UINotificationFeedbackGenerator().notificationOccurred(.success)

        // Official handshake verified from bluetoothd-hci-latest.pklg
        sendFrame(cmd: 1)
        sendFrame(cmd: 4)
        sendFrame(cmd: 2)
        sendFrame(cmd: 3)
        startWatchdog()
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard error == nil, let data = characteristic.value else { return }
        parser.push(data)
    }
}
