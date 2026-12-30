import Foundation
import CoreBluetooth
import SwiftUI

enum AOHIConstants {
    static let serviceUUID = CBUUID(string: "FFFF")
    static let rxCharUUID  = CBUUID(string: "1234")
    static let txCharUUID  = CBUUID(string: "07AF27A5-9C22-11EA-9AFE-02FCDC4E7412")
}

enum ChargerModelProfile: String, CaseIterable, Identifiable {
    case c024 = "C024"
    case c025 = "C025"
    case p017 = "P017"
    case p100 = "P100"
    case p310 = "P310"

    var id: String { rawValue }

    var title: String {
        switch self {
        case .c024: return "170W Smart Charger"
        case .c025: return "240W Smart Charger"
        case .p017: return "170W 2-in-1 Charger"
        case .p100: return "100W 2-in-1 Charger"
        case .p310: return "310W Smart Powerbank"
        }
    }

    var maxWatts: Double {
        switch self {
        case .c024, .p017: return 170.0
        case .c025: return 240.0
        case .p100: return 100.0
        case .p310: return 310.0
        }
    }

    var ports: [PortID] {
        switch self {
        case .c024, .p017, .p100: return [.c1, .c2, .a]
        case .c025, .p310: return [.c1, .c2, .c3, .a]
        }
    }
}

enum ChargerMode: Int, CaseIterable, Identifiable {
    case turbo = 1
    case smart = 2
    case custom = 3

    var id: Int { rawValue }

    var title: String {
        switch self {
        case .turbo:  return "Turbo Mode"
        case .smart:  return "Smart Mode"
        case .custom: return "Custom Mode"
        }
    }

    var subtitle: String {
        switch self {
        case .turbo:  return "Ưu tiên tối đa"
        case .smart:  return "Tự cân bằng"
        case .custom: return "Tùy chỉnh"
        }
    }

    var symbolName: String {
        switch self {
        case .turbo:  return "bolt.fill"
        case .smart:  return "cpu"
        case .custom: return "slider.horizontal.3"
        }
    }
}

enum PortID: String, CaseIterable, Identifiable {
    case c1 = "C1"
    case c2 = "C2"
    case c3 = "C3"
    case a  = "A"

    var id: String { rawValue }

    var label: String {
        switch self {
        case .c1: return "USB-C1"
        case .c2: return "USB-C2"
        case .c3: return "USB-C3"
        case .a:  return "USB-A"
        }
    }

    var shortLabel: String { rawValue }

    var isUSBA: Bool { self == .a }

    var color: Color {
        switch self {
        case .c1: return Color(red: 0.910, green: 0.710, blue: 0.298) // #E8B54C Champagne
        case .c2: return Color(red: 0.376, green: 0.647, blue: 0.980) // #60A5FA Sapphire
        case .c3: return Color(red: 0.941, green: 0.576, blue: 0.384) // #F09362 Copper
        case .a:  return Color(red: 0.204, green: 0.827, blue: 0.600) // #34D399 Mint
        }
    }

    // Universal verified hardware TLV mapping across all AOHI BLE models:
    // C1=0x03..0x07, C2=0x08..0x0C, A1(USB-A)=0x0D..0x11, C3(USB-C3)=0x15..0x19
    func vTag(for profile: ChargerModelProfile) -> UInt8 {
        switch self {
        case .c1: return 0x03
        case .c2: return 0x08
        case .a:  return 0x0D
        case .c3: return 0x15
        }
    }

    func iTag(for profile: ChargerModelProfile) -> UInt8 { vTag(for: profile) &+ 1 }
    func pTag(for profile: ChargerModelProfile) -> UInt8 { vTag(for: profile) &+ 2 }
    func capTag(for profile: ChargerModelProfile) -> UInt8 { vTag(for: profile) &+ 3 }
    func stTag(for profile: ChargerModelProfile) -> UInt8 { vTag(for: profile) &+ 4 }

    func maxWatts(for profile: ChargerModelProfile) -> Int {
        switch self {
        case .c1: return profile == .p100 ? 100 : 140
        case .c2: return (profile == .c025 || profile == .p310) ? 140 : 100
        case .c3: return 65
        case .a:  return (profile == .c025 || profile == .p310) ? 33 : 22
        }
    }

    func fwTag(for profile: ChargerModelProfile) -> UInt8 {
        switch self {
        case .c1: return 1
        case .c2: return 2
        case .a:  return 3
        case .c3: return 4
        }
    }
}

enum PortStatus: Equatable {
    case empty
    case attached
    case charging

    var label: String {
        switch self {
        case .empty:    return "Trống"
        case .attached: return "Đã cắm · Chờ"
        case .charging: return "Đang sạc"
        }
    }
}

enum ChargingPreset: String, CaseIterable, Identifiable {
    case day
    case night
    case laptop

    var id: String { rawValue }

    var title: String {
        switch self {
        case .day:    return "Ban ngày"
        case .night:  return "Qua đêm"
        case .laptop: return "Ưu tiên C1"
        }
    }

    var subtitle: String {
        switch self {
        case .day:    return "Turbo · Bật hết"
        case .night:  return "Smart · Tự ngắt"
        case .laptop: return "Turbo · Chỉ C1"
        }
    }

    var symbolName: String {
        switch self {
        case .day:    return "sun.max.fill"
        case .night:  return "moon.stars.fill"
        case .laptop: return "laptopcomputer"
        }
    }
}

struct PortReading: Identifiable {
    let id: PortID
    var voltageV: Double = 0
    var currentA: Double = 0
    var powerW: Double = 0
    var status: PortStatus = .empty
    var protocolBadge: String = "–"
    var peakW: Double = 0
    var peakV: Double = 0
    var peakA: Double = 0
    var prevW: Double = 0
    var energyWh: Double = 0
    var chargeMah: Double = 0
    var activeSec: Double = 0
    var sparkline: [Double] = []
    var voltageRing: [Double] = []
    var wasCharging: Bool = false
    var lowPowerSince: Date? = nil
}

struct DeviceHardwareInfo {
    var chip: String = ""
    var model: String = ""
    var firmware: String = ""
    var serial: String = ""
    var mac: String = ""
    var platform: String = ""
    var hwRev: String = ""
    var protoVer: String = ""
    var portFws: [UInt8: String] = [:]

    var isLoaded: Bool {
        !model.isEmpty || !firmware.isEmpty || !platform.isEmpty
    }
}

struct TelemetrySample: Identifiable {
    let id = UUID()
    let timestamp: Date
    let totalW: Double
    let c1W: Double
    let c2W: Double
    let c3W: Double
    let aW: Double
    let v1: Double; let i1: Double
    let v2: Double; let i2: Double
    let v3: Double; let i3: Double
    let va: Double; let ia: Double
    let tempC: Int?
    let mode: ChargerMode?
}

struct SavedChargingSession: Identifiable, Codable {
    let id: UUID
    let dateText: String
    let title: String
    let reason: String
    let energyWh: Double
    let peakW: Double
    let durationSec: Int
    let costText: String
}

struct FrameLogEntry: Identifiable {
    let id = UUID()
    let timeText: String
    let isTX: Bool
    let cmd: UInt8
    let length: Int
    let hexPreview: String
    let note: String
}

struct DiscoveredCharger: Identifiable {
    let id: UUID
    let peripheral: CBPeripheral
    var name: String
    var rssi: Int
}

enum AOHIProtocol {
    static func buildFrame(seq: UInt8, cmd: UInt8, data: [UInt8] = []) -> Data {
        var bytes: [UInt8] = [
            0x55, 0xAA, 0x00, seq, cmd, 0x00,
            UInt8((data.count >> 8) & 0xFF),
            UInt8(data.count & 0xFF)
        ]
        bytes.append(contentsOf: data)
        let checksum: UInt8 = bytes.reduce(0) { ($0 &+ $1) }
        bytes.append(checksum)
        return Data(bytes)
    }

    static func parseTlvRaw(_ data: Data) -> [UInt8: Data] {
        let bytes = [UInt8](data)
        var result: [UInt8: Data] = [:]
        var idx = 0
        while idx + 2 <= bytes.count {
            let tag = bytes[idx]
            let len = Int(bytes[idx + 1])
            if idx + 2 + len > bytes.count { break }
            result[tag] = Data(bytes[(idx + 2)..<(idx + 2 + len)])
            idx += 2 + len
        }
        return result
    }

    static func parseTlvUint(_ data: Data) -> [UInt8: UInt64] {
        let raw = parseTlvRaw(data)
        var out: [UInt8: UInt64] = [:]
        for (tag, val) in raw {
            var n: UInt64 = 0
            for b in val { n = (n << 8) | UInt64(b) }
            out[tag] = n
        }
        return out
    }

    static func toAscii(_ data: Data?) -> String {
        guard let data = data else { return "" }
        let filtered = data.filter { $0 >= 0x20 && $0 < 0x7F }
        return String(bytes: filtered, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    }

    static func toMac(_ data: Data?) -> String {
        guard let data = data, !data.isEmpty else { return "" }
        return data.map { String(format: "%02X", $0) }.joined(separator: ":")
    }

    static func toHex(_ data: Data, maxBytes: Int = 20) -> String {
        guard !data.isEmpty else { return "(trống)" }
        let slice = data.prefix(maxBytes)
        let hex = slice.map { String(format: "%02x", $0) }.joined(separator: " ")
        return data.count > maxBytes ? hex + " …" : hex
    }

    static func detectProtocol(port: PortID, mV: UInt64, mA: UInt64, watts: Double) -> String {
        if watts <= 0.5 && mV < 1000 { return "Trống" }
        let v = Double(mV) / 1000.0
        if watts <= 0.5 { return String(format: "%.1fV Chờ", v) }
        if port.isUSBA {
            if v > 10.5 { return "QC 12V" }
            if v > 7.5  { return "QC 9V" }
            return "USB 5V"
        }
        let standardVolts: [Double] = [5, 9, 12, 15, 20, 28]
        let nearest = standardVolts.first(where: { abs(v - $0) <= 0.45 })
        if nearest == nil && v >= 3.3 && v <= 21.5 {
            return mA >= 3500 ? "PPS 5A" : "PPS"
        }
        switch nearest {
        case 28: return "PD EPR 28V"
        case 20: return mA >= 3500 ? "PD 20V 5A" : "PD 20V"
        case 15: return "PD 15V"
        case 12: return "PD 12V"
        case 9:  return "PD 9V"
        default: return "USB-C 5V"
        }
    }

    static func detectDeviceType(voltageV: Double, currentA: Double, watts: Double, proto: String) -> String {
        guard watts > 0.5 else { return "" }
        if voltageV > 21.0 || watts > 102.0 { return "Laptop EPR" }
        if voltageV >= 18.5 && watts >= 25.0 { return "Laptop PD" }
        if voltageV >= 13.5 && watts >= 15.0 { return "iPad / Tablet" }
        if (voltageV >= 7.5 && voltageV <= 11.5 && currentA >= 3.1) || (proto.contains("PPS") && watts >= 22.0) {
            return "Android PPS"
        }
        if watts >= 10.0 { return "Điện thoại PD" }
        return "Tai nghe / Phụ kiện"
    }
}

enum DeskOLEDTheme: String, CaseIterable, Identifiable {
    case gold
    case gauge
    case red

    var id: String { rawValue }

    var title: String {
        switch self {
        case .gold:  return "AOHI Gold"
        case .gauge: return "Tốc độ"
        case .red:   return "Đêm đỏ"
        }
    }
}

struct DailyEnergyRecord: Codable {
    var wh: Double
    var peakW: Double
    var sec: Double
}

struct DailyBarPoint: Identifiable {
    let id: String
    let label: String
    let wh: Double
    let isToday: Bool
}

struct CableBenchResult {
    let avgW: Double
    let peakW: Double
    let peakV: Double
    let peakA: Double
    let rippleV: Double
    let grade: String
    let score: Int
    let sampleCount: Int
}

struct SavedCableRecord: Identifiable, Codable {
    let id: String
    let name: String
    let avgW: Double
    let peakW: Double
    let rippleV: Double
    let grade: String
    let score: Int
}

struct QuickDevicePreset: Identifiable {
    let id: String
    let name: String
    let wh: Double
    let shortTitle: String

    static let all: [QuickDevicePreset] = [
        QuickDevicePreset(id: "macbook", name: "MacBook Pro", wh: 72, shortTitle: "MacBook"),
        QuickDevicePreset(id: "iphone", name: "iPhone", wh: 18, shortTitle: "iPhone"),
        QuickDevicePreset(id: "android", name: "Android", wh: 20, shortTitle: "Android"),
        QuickDevicePreset(id: "ipad", name: "iPad", wh: 32, shortTitle: "iPad"),
        QuickDevicePreset(id: "laptop", name: "Laptop", wh: 58, shortTitle: "Laptop"),
        QuickDevicePreset(id: "powerbank", name: "Pin dự phòng", wh: 99, shortTitle: "Sạc dự phòng"),
        QuickDevicePreset(id: "earbuds", name: "Tai nghe", wh: 5, shortTitle: "Tai nghe")
    ]
}

struct ClockScheduleRule: Identifiable, Codable {
    let id: UUID
    var enabled: Bool
    var hour: Int
    var minute: Int
    var portCode: String // "ALL", "C1", "C2", "C3", "A"
    var turnOn: Bool
    var lastFiredDay: String

    var timeLabel: String { String(format: "%02d:%02d", hour, minute) }
    var portLabel: String { portCode == "ALL" ? "Tất cả cổng" : "Cổng \(portCode)" }
    var actionLabel: String { turnOn ? "Bật nguồn" : "Tắt nguồn" }
}

struct SessionReportSummary {
    let sampleCount: Int
    let avgWatts: Double
    let peakWatts: Double
    let avgTempC: Double?
    let maxTempC: Int?
    let fastPct: Int
    let mediumPct: Int
    let tricklePct: Int
    let grade: String
    let gradeNote: String
}

struct PdEventEntry: Identifiable {
    let id = UUID()
    let timeText: String
    let tag: String
    let message: String
    let severity: String // "info", "ok", "warn", "bad"
}

struct SavedChargerProfile: Identifiable, Codable {
    var id: String { uuidString }
    let uuidString: String
    var defaultName: String
    var nickname: String
    var modelCode: String

    var displayName: String { nickname.trimmingCharacters(in: .whitespaces).isEmpty ? defaultName : nickname }
}

final class AOHIFrameParser {
    private var buffer: [UInt8] = []
    var onFrame: ((UInt8, Data, UInt8, UInt8) -> Void)?
    var onChecksumError: (() -> Void)?

    func reset() { buffer.removeAll(keepingCapacity: true) }

    func push(_ chunk: Data) {
        buffer.append(contentsOf: chunk)
        var head = 0
        while buffer.count - head >= 9 {
            if buffer[head] != 0x55 || buffer[head + 1] != 0xAA { head += 1; continue }
            let plen = (Int(buffer[head + 6]) << 8) | Int(buffer[head + 7])
            let total = 9 + plen
            if total > 512 { head += 1; continue }
            if buffer.count - head < total { break }
            var sum: UInt8 = 0
            for i in head..<(head + total - 1) { sum = sum &+ buffer[i] }
            if sum == buffer[head + total - 1] {
                let seq = buffer[head + 3]
                let cmd = buffer[head + 4]
                let status = buffer[head + 5]
                let payload = Data(buffer[(head + 8)..<(head + total - 1)])
                onFrame?(cmd, payload, seq, status)
            } else {
                onChecksumError?()
            }
            head += total
        }
        if head > 0 { buffer.removeFirst(head) }
    }
}
