import Foundation
import AVFoundation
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
}

struct AutoRuleItem: Identifiable, Codable, Equatable {
    let id: UUID
    let cond: String   // "temp_gte", "tot_gte", "tot_lt", "c1_gte"
    let threshold: Int
    let action: String // "smart", "turbo", "off_c2", "alloff", "notify"

    var summary: String {
        let c: String
        switch cond {
        case "temp_gte": c = "Nhiệt ≥ \(threshold)°C"
        case "tot_gte": c = "Tổng ≥ \(threshold)W"
        case "tot_lt": c = "Tổng < \(threshold)W"
        case "c1_gte": c = "C1 ≥ \(threshold)W"
        default: c = "\(cond) \(threshold)"
        }
        let a: String
        switch action {
        case "smart": a = "Hạ Smart"
        case "turbo": a = "Bật Turbo"
        case "off_c2": a = "Tắt C2"
        case "alloff": a = "Tắt hết"
        default: a = "Cảnh báo"
        }
        return "Nếu \(c) → \(a)"
    }
}

final class AOHIBLEManager: NSObject, ObservableObject {
    // MARK: - Profile & Connection
    @Published var profile: ChargerModelProfile = .c024
    @Published var demoProfile: ChargerModelProfile = .c024
    @Published var connectionState: ConnectionState = .idle
    @Published var statusMessage: String = "Tắt hẳn app AOHI trước khi kết nối Bluetooth."
    @Published var syncModeBadge: String = "Chưa nối"
    @Published var updateRateHz: Double = 0

    @Published var discovered: [DiscoveredCharger] = []
    @Published var showScannerSheet: Bool = false

    // MARK: - Live Telemetry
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
        .c3: PortReading(id: .c3),
        .a:  PortReading(id: .a)
    ]
    @Published var portLabels: [PortID: String] = [:]
    @Published var portEnabled: [PortID: Bool] = [.c1: true, .c2: true, .c3: true, .a: true]
    @Published var portAutoCutoff: [PortID: Bool] = [.c1: false, .c2: false, .c3: false, .a: false]
    @Published var portTargetPct: [PortID: Int] = [.c1: 0, .c2: 0, .c3: 0, .a: 0]
    @Published var portTimerEnd: [PortID: Date] = [:]
    @Published var portTimerMinutes: [PortID: Int] = [:]
    @Published var portBatteryWh: [PortID: Double] = [.c1: 72, .c2: 18, .c3: 32, .a: 20]
    @Published var timerTickNow: Date = Date()
    @Published var pendingPortSwitch: PortID? = nil

    @Published var dailyEnergy: [String: DailyEnergyRecord] = [:]
    @Published var benchPort: PortID = .c1
    @Published var benchRunningSlot: String? = nil
    @Published var benchRemainingSec: Int = 0
    @Published var benchSlotA: CableBenchResult? = nil
    @Published var benchSlotB: CableBenchResult? = nil

    @Published var deviceInfo = DeviceHardwareInfo()
    @Published var history: [TelemetrySample] = []
    @Published var totalSparkline: [Double] = []
    @Published var tempSparkline: [Double] = []
    @Published var savedSessions: [SavedChargingSession] = []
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
    @Published var thermalAutoProtect: Bool {
        didSet { UserDefaults.standard.set(thermalAutoProtect, forKey: "aohi_tguard") }
    }
    @Published var cutoffDelayMinutes: Int {
        didSet { UserDefaults.standard.set(cutoffDelayMinutes, forKey: "aohi_cut_min") }
    }
    @Published var kwhPriceVND: Int {
        didSet { UserDefaults.standard.set(kwhPriceVND, forKey: "aohi_kwh_vnd") }
    }
    @Published var notifyNearFull: Bool {
        didSet {
            UserDefaults.standard.set(notifyNearFull, forKey: "aohi_notify_full")
            if notifyNearFull { requestNotificationPermission() }
        }
    }
    @Published var unplugAlertEnabled: Bool {
        didSet {
            UserDefaults.standard.set(unplugAlertEnabled, forKey: "aohi_unplug")
            if unplugAlertEnabled { requestNotificationPermission() }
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
    @Published var isDeskModeActive: Bool = false {
        didSet { updateIdleTimer() }
    }
    @Published var deskTheme: DeskOLEDTheme {
        didSet { UserDefaults.standard.set(deskTheme.rawValue, forKey: "aohi_desk_theme") }
    }
    @Published var accentHex: String {
        didSet { UserDefaults.standard.set(accentHex, forKey: "aohi_accent") }
    }
    @Published var autoConnectEnabled: Bool {
        didSet { UserDefaults.standard.set(autoConnectEnabled, forKey: "aohi_auto_connect") }
    }
    @Published var autoStandbySec: Int {
        didSet { UserDefaults.standard.set(autoStandbySec, forKey: "aohi_auto_standby_sec") }
    }
    @Published var savedChargerName: String = ""
    @Published var savedChargers: [SavedChargerProfile] = []
    @Published var clockSchedules: [ClockScheduleRule] = []
    @Published var powerCapWatts: Int {
        didSet {
            UserDefaults.standard.set(powerCapWatts, forKey: "aohi_power_cap_w")
            powerCapOverSince = nil
            powerCapExceeded = false
        }
    }
    @Published var powerCapExceeded: Bool = false
    @Published var quietHoursEnabled: Bool {
        didSet { UserDefaults.standard.set(quietHoursEnabled, forKey: "aohi_quiet_hours") }
    }
    @Published var pdEvents: [PdEventEntry] = []
    @Published var appLanguage: String {
        didSet { UserDefaults.standard.set(appLanguage, forKey: "aohi_lang") }
    }
    @Published var telegramBotToken: String {
        didSet { UserDefaults.standard.set(telegramBotToken, forKey: "aohi_tg_token") }
    }
    @Published var telegramChatId: String {
        didSet { UserDefaults.standard.set(telegramChatId, forKey: "aohi_tg_chat") }
    }
    @Published var webhookUrl: String {
        didSet { UserDefaults.standard.set(webhookUrl, forKey: "aohi_webhook_url") }
    }
    @Published var webhookPushEnabled: Bool {
        didSet { UserDefaults.standard.set(webhookPushEnabled, forKey: "aohi_webhook_en") }
    }
    @Published var safetyLocked: Bool {
        didSet { UserDefaults.standard.set(safetyLocked, forKey: "aohi_safety_lock") }
    }
    @Published var voiceAlertsEnabled: Bool {
        didSet { UserDefaults.standard.set(voiceAlertsEnabled, forKey: "aohi_voice_tts") }
    }
    @Published var voiceProfile: String {
        didSet {
            UserDefaults.standard.set(voiceProfile, forKey: "aohi_voice_profile")
            refreshAvailableViVoices()
        }
    }
    @Published var voiceRate: Float {
        didSet { UserDefaults.standard.set(voiceRate, forKey: "aohi_voice_rate") }
    }
    @Published var voiceIdentifier: String {
        didSet {
            UserDefaults.standard.set(voiceIdentifier, forKey: "aohi_voice_id")
            refreshAvailableViVoices()
        }
    }
    @Published var availableViVoices: [(id: String, label: String)] = []
    @Published var activeVoiceLabel: String = "Chị Google HD (Mạng · Tự nhiên)"
    @Published var chartMarkers: [(Date, String)] = []
    @Published var autoRules: [AutoRuleItem] = []
    @Published var chargerScreenAwake: Bool = false
    @Published var portCapWatts: [PortID: Double] = [:]
    @Published var builtInBatteryPct: Int? = nil
    @Published var builtInBatteryTotal: UInt64 = 0
    @Published var builtInBatteryCurrent: UInt64 = 0
    @Published var builtInBatteryMode: Int? = nil
    @Published var otaBusy: Bool = false
    @Published var otaProgress: Double = 0.0
    @Published var otaStatusText: String = "Chưa chọn ảnh chờ"
    @Published var otaLabel: String = ""
    @Published var otaSizeBytes: Int = 0
    @Published var otaPreviewImage: UIImage? = nil
    @Published var otaBrightnessPct: Int = 0
    @Published var otaDelayCs: Int = 7
    @Published var otaPaceMs: Int = 22
    @Published var savedCables: [SavedCableRecord] = []
    @Published var hasSavedCustomPreset: Bool = false
    private var preparedGifData: Data? = nil
    private var otaCancelReq: Bool = false
    private var otaWaitCmd: UInt8 = 0
    private var otaWaitSem: DispatchSemaphore? = nil
    private var otaWaitStatus: UInt8 = 0xFF
    private var otaWaitPayload = Data()
    private let speechSynth = AVSpeechSynthesizer()
    private var voicePlayer: AVAudioPlayer? = nil
    private var ruleLastFire: [UUID: Date] = [:]
    @Published var lastWebhookStatus: String = ""

    var isEn: Bool { appLanguage == "en" }
    func tr(_ vi: String, _ en: String) -> String { isEn ? en : vi }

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

    func formattedCost(wh: Double) -> String {
        let vnd = (wh / 1000.0) * Double(max(0, kwhPriceVND))
        if vnd < 10 { return String(format: "%.1f đ", vnd) }
        return "\(Int(vnd.rounded())) đ"
    }

    func estimatedBatteryPercent(for port: PortID) -> Int {
        let wh = ports[port]?.energyWh ?? 0
        let cap = max(5.0, portBatteryWh[port] ?? 72.0)
        return min(100, Int(((wh * 0.85) / cap * 100.0).rounded()))
    }

    func estimatedEtaText(for port: PortID) -> String {
        let r = ports[port] ?? PortReading(id: port)
        let cap = max(5.0, portBatteryWh[port] ?? 72.0)
        guard r.powerW > 1.5 else { return "chờ tải" }
        let remWh = max(0.0, cap - r.energyWh * 0.85)
        let etaMin = Int(((remWh / (r.powerW * 0.85)) * 60.0).rounded())
        if etaMin <= 0 { return "đã đầy ước tính" }
        if etaMin >= 60 { return "còn ~\(etaMin / 60)g \(etaMin % 60)p" }
        return "còn ~\(etaMin)p"
    }

    func cableRatingInfo(for port: PortID) -> (label: String, isEmarker: Bool) {
        if port.isUSBA { return ("Cáp USB-A", false) }
        let r = ports[port] ?? PortReading(id: port)
        let pV = max(r.peakV, r.voltageV)
        let pA = max(r.peakA, r.currentA)
        let pW = max(r.peakW, r.powerW)
        if pV > 21.0 || pW > 102.0 { return ("E-Marker EPR 240W", true) }
        if pA >= 3.2 || pW > 62.0 { return ("E-Marker 5A (100W+)", true) }
        if pW > 1.0 { return ("Cáp 3A (≤60W)", false) }
        return ("Chờ đo tải…", false)
    }

    func voltageRippleInfo(for port: PortID) -> (text: String, isStable: Bool) {
        let vr = ports[port]?.voltageRing ?? []
        guard vr.count >= 4, let mx = vr.max(), let mn = vr.min() else {
            return ("Đang đo độ ổn định…", true)
        }
        let dv = mx - mn
        let stable = dv < 0.15
        return (String(format: "ΔV %.2fV · %@", dv, stable ? "Ổn định" : "Dao động"), stable)
    }

    func remainingTimerSeconds(for port: PortID) -> Int {
        guard let end = portTimerEnd[port] else { return 0 }
        return max(0, Int(ceil(end.timeIntervalSince(timerTickNow))))
    }

    // MARK: - Private Internals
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
    private var lastThermalStepdownDate = Date.distantPast
    private var lastManualControlDate = Date.distantPast

    private var watchdogTimer: Timer?
    private var countdownTimer: Timer?
    private var demoTimer: Timer?
    private var demoStep: Int = 0
    private var pendingModeWorkItem: DispatchWorkItem?
    private var toastWorkItem: DispatchWorkItem?
    private var lastDailySaveDate = Date.distantPast
    private var benchSamples: [(w: Double, v: Double, a: Double)] = []
    private var benchEndDate: Date? = nil
    private var didAttemptAutoConnect = false
    private var lastInteractionDate = Date()
    private var powerCapOverSince: Date? = nil
    private var lastPowerCapActionDate = Date.distantPast
    private var lastPortProto: [PortID: String] = [:]

    private let timeFormatter: DateFormatter = {
        let f = DateFormatter(); f.dateFormat = "HH:mm:ss.SSS"; return f
    }()
    private let csvTimeFormatter: DateFormatter = {
        let f = DateFormatter(); f.dateFormat = "HH:mm:ss"; return f
    }()
    private let sessionDateFormatter: DateFormatter = {
        let f = DateFormatter(); f.dateFormat = "dd/MM HH:mm"; return f
    }()
    private let dayKeyFormatter: DateFormatter = {
        let f = DateFormatter(); f.dateFormat = "yyyy-MM-dd"; return f
    }()
    private let dayShortFormatter: DateFormatter = {
        let f = DateFormatter(); f.dateFormat = "d/M"; return f
    }()

    override init() {
        let d = UserDefaults.standard
        let savedHot = d.integer(forKey: "aohi_hot_c")
        self.hotThresholdC = savedHot > 0 ? savedHot : 60
        self.thermalAutoProtect = d.object(forKey: "aohi_tguard") == nil ? true : d.bool(forKey: "aohi_tguard")
        let savedCut = d.integer(forKey: "aohi_cut_min")
        self.cutoffDelayMinutes = savedCut > 0 ? savedCut : 5
        let savedPrice = d.integer(forKey: "aohi_kwh_vnd")
        self.kwhPriceVND = savedPrice > 0 ? savedPrice : 3000
        self.notifyNearFull = d.object(forKey: "aohi_notify_full") == nil ? true : d.bool(forKey: "aohi_notify_full")
        self.unplugAlertEnabled = d.object(forKey: "aohi_unplug") == nil ? true : d.bool(forKey: "aohi_unplug")
        self.ecoMode = d.bool(forKey: "aohi_eco")
        self.keepScreenAwake = d.object(forKey: "aohi_awake") == nil ? true : d.bool(forKey: "aohi_awake")
        self.deskTheme = DeskOLEDTheme(rawValue: d.string(forKey: "aohi_desk_theme") ?? "gold") ?? .gold
        self.accentHex = d.string(forKey: "aohi_accent") ?? "#FFB800"
        self.autoConnectEnabled = d.object(forKey: "aohi_auto_connect") == nil ? true : d.bool(forKey: "aohi_auto_connect")
        self.autoStandbySec = d.integer(forKey: "aohi_auto_standby_sec")
        self.savedChargerName = d.string(forKey: "aohi_last_name") ?? ""
        self.powerCapWatts = d.integer(forKey: "aohi_power_cap_w")
        self.quietHoursEnabled = d.bool(forKey: "aohi_quiet_hours")
        self.appLanguage = d.string(forKey: "aohi_lang") ?? "vi"
        self.telegramBotToken = d.string(forKey: "aohi_tg_token") ?? ""
        self.telegramChatId = d.string(forKey: "aohi_tg_chat") ?? ""
        self.webhookUrl = d.string(forKey: "aohi_webhook_url") ?? ""
        self.webhookPushEnabled = d.bool(forKey: "aohi_webhook_en")
        self.safetyLocked = UserDefaults.standard.bool(forKey: "aohi_safety_lock")
        self.voiceAlertsEnabled = UserDefaults.standard.bool(forKey: "aohi_voice_tts")
        self.voiceProfile = d.string(forKey: "aohi_voice_profile") ?? "google_hd"
        let savedRate = d.float(forKey: "aohi_voice_rate")
        self.voiceRate = (savedRate >= 0.35 && savedRate <= 0.65) ? savedRate : 0.47
        self.voiceIdentifier = d.string(forKey: "aohi_voice_id") ?? ""
        if let d = UserDefaults.standard.data(forKey: "aohi_auto_rules_v7"),
           let arr = try? JSONDecoder().decode([AutoRuleItem].self, from: d) {
            self.autoRules = arr
        }

        super.init()

        for p in PortID.allCases {
            portLabels[p] = d.string(forKey: "aohi_port_name_\(p.rawValue)") ?? ""
            portAutoCutoff[p] = d.bool(forKey: "aohi_autocut_\(p.rawValue)")
            portTargetPct[p] = d.integer(forKey: "aohi_tgtpct_\(p.rawValue)")
            let cap = d.double(forKey: "aohi_batwh_\(p.rawValue)")
            if cap >= 5 { portBatteryWh[p] = cap }
        }
        loadSavedSessions()
        loadDailyEnergy()
        loadClockSchedules()
        loadSavedChargers()
        if let cd = d.data(forKey: "aohi_cable_vault_v1"),
           let decoded = try? JSONDecoder().decode([SavedCableRecord].self, from: cd) {
            savedCables = decoded
        }
        hasSavedCustomPreset = (d.data(forKey: "aohi_my_custom_preset_v1") != nil)
        refreshAvailableViVoices()

        parser.onFrame = { [weak self] cmd, payload, _, status in
            self?.handleParsedFrame(cmd: cmd, payload: payload, status: status)
        }
        parser.onChecksumError = { [weak self] in
            self?.errorCount += 1
        }

        central = CBCentralManager(delegate: self, queue: .main)
        startCountdownLoop()
    }

    func markUserActivity() {
        lastInteractionDate = Date()
    }

    // MARK: - Countdown Loop
    private func startCountdownLoop() {
        countdownTimer?.invalidate()
        countdownTimer = Timer.scheduledTimer(withTimeInterval: 1.0, repeats: true) { [weak self] _ in
            guard let self = self else { return }
            let now = Date()
            self.timerTickNow = now
            for p in self.profile.ports {
                if let end = self.portTimerEnd[p], now >= end {
                    self.portTimerEnd[p] = nil
                    self.portTimerMinutes[p] = 0
                    self.saveCurrentSession(reason: "Hết giờ \(p.label)", portFilter: p)
                    self.setPortPower(p, enabled: false, customToast: "Hết giờ hẹn — đã tự ngắt nguồn \(p.label)!")
                    self.sendLocalNotification(title: "Hết giờ sạc \(p.label)", body: "AOHI Monitor đã tự ngắt nguồn cổng \(p.label).")
                }
            }
            if let _ = self.benchRunningSlot, let end = self.benchEndDate {
                let rem = Int(ceil(end.timeIntervalSince(now)))
                if rem <= 0 {
                    self.finishCableBench()
                } else {
                    self.benchRemainingSec = rem
                }
            }
            self.evaluateClockSchedules(now: now)
            if self.autoStandbySec > 0 && !self.isDeskModeActive && (self.connectionState.isConnected || self.connectionState == .demo) {
                if now.timeIntervalSince(self.lastInteractionDate) >= Double(self.autoStandbySec) {
                    self.isDeskModeActive = true
                }
            }
        }
    }

    // MARK: - User Actions
    func setPortLabel(_ port: PortID, text: String) {
        let trimmed = String(text.prefix(28))
        portLabels[port] = trimmed
        UserDefaults.standard.set(trimmed, forKey: "aohi_port_name_\(port.rawValue)")
    }

    func setPortAutoCutoff(_ port: PortID, enabled: Bool) {
        portAutoCutoff[port] = enabled
        UserDefaults.standard.set(enabled, forKey: "aohi_autocut_\(port.rawValue)")
        if enabled { requestNotificationPermission() }
        showToast(enabled ? "Đã bật tự ngắt khi đầy cho \(port.label)" : "Đã tắt tự ngắt cho \(port.label)")
    }

    func setPortTargetPercent(_ port: PortID, percent: Int) {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        portTargetPct[port] = percent
        UserDefaults.standard.set(percent, forKey: "aohi_tgtpct_\(port.rawValue)")
        if percent > 0 {
            requestNotificationPermission()
            showToast("Sẽ tự ngắt \(port.label) khi nạp đủ +\(percent)% pin")
        } else {
            showToast("Đã tắt giới hạn nạp % cho \(port.label)")
        }
    }

    func applyQuickDevice(_ preset: QuickDevicePreset, to port: PortID) {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        setPortLabel(port, text: preset.name)
        setPortBatteryCapacity(port, wh: preset.wh)
        showToast("Gắn \(port.label): \(preset.name) (~\(Int(preset.wh)) Wh)")
    }

    func setPortTimer(_ port: PortID, minutes: Int) {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        if minutes <= 0 {
            portTimerEnd[port] = nil
            portTimerMinutes[port] = 0
            showToast("Đã hủy hẹn giờ \(port.label)")
        } else {
            requestNotificationPermission()
            portTimerEnd[port] = Date().addingTimeInterval(TimeInterval(minutes * 60))
            portTimerMinutes[port] = minutes
            let lbl = minutes >= 60 ? "\(minutes / 60) giờ" : "\(minutes) phút"
            showToast("Hẹn giờ tự tắt \(port.label) sau \(lbl)")
        }
    }

    func setPortBatteryCapacity(_ port: PortID, wh: Double) {
        portBatteryWh[port] = wh
        UserDefaults.standard.set(wh, forKey: "aohi_batwh_\(port.rawValue)")
    }

    // MARK: - 7-Day / 30-Day Daily Energy Dashboard
    var last7DaysBars: [DailyBarPoint] {
        let cal = Calendar.current
        let today = Date()
        var bars: [DailyBarPoint] = []
        for offset in stride(from: 6, through: 0, by: -1) {
            let d = cal.date(byAdding: .day, value: -offset, to: today) ?? today
            let k = dayKeyFormatter.string(from: d)
            var wh = dailyEnergy[k]?.wh ?? 0
            if offset == 0 && connectionState == .demo && wh < totalWh { wh = totalWh }
            let lbl = offset == 0 ? "Nay" : dayShortFormatter.string(from: d)
            bars.append(DailyBarPoint(id: k, label: lbl, wh: wh, isToday: offset == 0))
        }
        return bars
    }

    var todayEnergyWh: Double {
        last7DaysBars.last?.wh ?? 0
    }

    var last7DaysEnergyWh: Double {
        last7DaysBars.reduce(0) { $0 + $1.wh }
    }

    var last30DaysEnergyWh: Double {
        let cal = Calendar.current
        let today = Date()
        var sum: Double = 0
        for offset in 0..<30 {
            let d = cal.date(byAdding: .day, value: -offset, to: today) ?? today
            let k = dayKeyFormatter.string(from: d)
            var wh = dailyEnergy[k]?.wh ?? 0
            if offset == 0 && connectionState == .demo && wh < totalWh { wh = totalWh }
            sum += wh
        }
        return sum
    }

    func clearDailyEnergy() {
        dailyEnergy.removeAll()
        persistDailyEnergy()
        showToast("Đã xóa thống kê điện năng theo ngày.")
    }

    private func recordDailyEnergy(whDelta: Double, totW: Double, dtSec: Double, now: Date) {
        guard connectionState.isConnected, whDelta > 0 else { return }
        let k = dayKeyFormatter.string(from: now)
        var rec = dailyEnergy[k] ?? DailyEnergyRecord(wh: 0, peakW: 0, sec: 0)
        rec.wh += whDelta
        rec.sec += dtSec
        if totW > rec.peakW { rec.peakW = totW }
        dailyEnergy[k] = rec
        if now.timeIntervalSince(lastDailySaveDate) > 10.0 {
            lastDailySaveDate = now
            let keys = dailyEnergy.keys.sorted()
            if keys.count > 35 {
                for oldKey in keys.prefix(keys.count - 35) { dailyEnergy.removeValue(forKey: oldKey) }
            }
            persistDailyEnergy()
        }
    }

    private func persistDailyEnergy() {
        if let data = try? JSONEncoder().encode(dailyEnergy) {
            UserDefaults.standard.set(data, forKey: "aohi_daily_energy_v1")
        }
    }

    private func loadDailyEnergy() {
        if let data = UserDefaults.standard.data(forKey: "aohi_daily_energy_v1"),
           let decoded = try? JSONDecoder().decode([String: DailyEnergyRecord].self, from: data) {
            dailyEnergy = decoded
        }
    }

    // MARK: - Cable Benchmark A vs B (10s)
    func startCableBench(slot: String) {
        guard connectionState.isConnected || connectionState == .demo else {
            showToast("Hãy kết nối củ sạc hoặc bật Xem thử trước khi đo cáp.")
            return
        }
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        benchRunningSlot = slot
        benchSamples.removeAll()
        benchEndDate = Date().addingTimeInterval(10.0)
        benchRemainingSec = 10
        showToast("Đang đo Cáp \(slot) trên \(benchPort.label) trong 10 giây…")
    }

    func clearCableBench() {
        benchRunningSlot = nil
        benchEndDate = nil
        benchRemainingSec = 0
        benchSamples.removeAll()
        benchSlotA = nil
        benchSlotB = nil
    }

    private func finishCableBench() {
        guard let slot = benchRunningSlot else { return }
        benchRunningSlot = nil
        benchEndDate = nil
        benchRemainingSec = 0
        guard !benchSamples.isEmpty else {
            showToast("Cổng \(benchPort.label) không có tải khi đo Cáp \(slot)!")
            return
        }
        let ws = benchSamples.map { $0.w }
        let vs = benchSamples.map { $0.v }
        let aVals = benchSamples.map { $0.a }
        let avgW = ws.reduce(0, +) / Double(ws.count)
        let peakW = ws.max() ?? 0
        let peakV = vs.max() ?? 0
        let peakA = aVals.max() ?? 0
        let rippleV = (vs.max() ?? 0) - (vs.min() ?? 0)
        let grade: String
        if peakV > 21.0 || peakW > 102.0 { grade = "EPR 240W" }
        else if peakA >= 3.2 || peakW > 62.0 { grade = "E-Marker 5A" }
        else { grade = "Cáp 3A" }
        let rawScore = Int((min(75.0, avgW * 0.9) + max(0.0, 25.0 - rippleV * 80.0)).rounded())
        let score = max(10, min(100, rawScore))
        let res = CableBenchResult(avgW: avgW, peakW: peakW, peakV: peakV, peakA: peakA, rippleV: rippleV, grade: grade, score: score, sampleCount: benchSamples.count)
        if slot == "A" { benchSlotA = res } else { benchSlotB = res }
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        showToast(String(format: "Đo xong Cáp %@: TB %.1fW · ΔV %.2fV (%d/100)", slot, avgW, rippleV, score))
    }

    // MARK: - Clock Schedules (HH:mm)
    private func portID(forCode code: String) -> PortID? {
        switch code {
        case "C1": return .c1
        case "C2": return .c2
        case "C3": return .c3
        case "A":  return .a
        default:   return nil
        }
    }

    func addClockSchedule(hour: Int, minute: Int, portCode: String, turnOn: Bool) {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        let h = max(0, min(23, hour))
        let m = max(0, min(59, minute))
        let rule = ClockScheduleRule(id: UUID(), enabled: true, hour: h, minute: m, portCode: portCode, turnOn: turnOn, lastFiredDay: "")
        clockSchedules.append(rule)
        clockSchedules.sort { ($0.hour * 60 + $0.minute) < ($1.hour * 60 + $1.minute) }
        persistClockSchedules()
        requestNotificationPermission()
        showToast("Đã đặt lịch \(rule.timeLabel): \(rule.actionLabel) \(rule.portLabel)")
    }

    func toggleClockSchedule(id: UUID, enabled: Bool) {
        guard let idx = clockSchedules.firstIndex(where: { $0.id == id }) else { return }
        clockSchedules[idx].enabled = enabled
        persistClockSchedules()
    }

    func deleteClockSchedule(id: UUID) {
        clockSchedules.removeAll { $0.id == id }
        persistClockSchedules()
        showToast("Đã xóa lịch hẹn giờ.")
    }

    private func evaluateClockSchedules(now: Date) {
        guard !clockSchedules.isEmpty, (connectionState.isConnected || connectionState == .demo) else { return }
        let cal = Calendar.current
        let h = cal.component(.hour, from: now)
        let m = cal.component(.minute, from: now)
        let todayKey = dayKeyFormatter.string(from: now)
        var dirty = false

        for idx in clockSchedules.indices {
            let rule = clockSchedules[idx]
            guard rule.enabled, rule.hour == h, rule.minute == m, rule.lastFiredDay != todayKey else { continue }
            clockSchedules[idx].lastFiredDay = todayKey
            dirty = true
            if rule.portCode == "ALL" {
                if !rule.turnOn { saveCurrentSession(reason: "Lịch \(rule.timeLabel) tắt hết") }
                setAllPortsPower(enabled: rule.turnOn)
            } else if let pid = portID(forCode: rule.portCode), profile.ports.contains(pid) {
                if !rule.turnOn { saveCurrentSession(reason: "Lịch \(rule.timeLabel) tắt \(rule.portCode)", portFilter: pid) }
                setPortPower(pid, enabled: rule.turnOn, customToast: "Lịch \(rule.timeLabel): Đã \(rule.turnOn ? "bật" : "tắt") \(pid.label)!")
            }
            sendLocalNotification(
                title: "Lịch sạc \(rule.timeLabel)",
                body: "AOHI Monitor đã tự \(rule.turnOn ? "bật nguồn" : "tắt nguồn") \(rule.portLabel)."
            )
        }
        if dirty { persistClockSchedules() }
    }

    private func persistClockSchedules() {
        if let data = try? JSONEncoder().encode(clockSchedules) {
            UserDefaults.standard.set(data, forKey: "aohi_clock_scheds_v1")
        }
    }

    private func loadClockSchedules() {
        if let data = UserDefaults.standard.data(forKey: "aohi_clock_scheds_v1"),
           let decoded = try? JSONDecoder().decode([ClockScheduleRule].self, from: data) {
            clockSchedules = decoded
        }
    }

    // MARK: - Session Curve Analytics & Shareable Report
    func computeSessionReport() -> SessionReportSummary {
        let active = history.filter { $0.totalW > 0.5 }
        guard !active.isEmpty else {
            return SessionReportSummary(
                sampleCount: 0, avgWatts: 0, peakWatts: peakWatts,
                avgTempC: nil, maxTempC: nil,
                fastPct: 0, mediumPct: 0, tricklePct: 0,
                grade: "--", gradeNote: "Cắm thiết bị để phân tích đường cong sạc"
            )
        }
        let avgW = active.reduce(0.0) { $0 + $1.totalW } / Double(active.count)
        let pkW = max(peakWatts, active.map { $0.totalW }.max() ?? 0)
        let temps = active.compactMap { $0.tempC }
        let avgTemp: Double? = temps.isEmpty ? nil : Double(temps.reduce(0, +)) / Double(temps.count)
        let maxTemp: Int? = temps.max()

        let fastCount = active.filter { $0.totalW >= 40.0 }.count
        let medCount = active.filter { $0.totalW >= 15.0 && $0.totalW < 40.0 }.count
        let fastPct = Int((Double(fastCount) * 100.0 / Double(active.count)).rounded())
        let medPct = Int((Double(medCount) * 100.0 / Double(active.count)).rounded())
        let tricklePct = max(0, 100 - fastPct - medPct)

        let grade: String
        let note: String
        if let mt = maxTemp, mt >= hotThresholdC {
            grade = "C"
            note = "Nhiệt cao (\(mt)°C) — nên đặt nơi thoáng khí"
        } else if fastPct >= 50 && (maxTemp ?? 0) < (hotThresholdC - 5) {
            grade = "A+"
            note = "Sạc nhanh mạnh & tản nhiệt rất mát"
        } else if avgW >= 25.0 {
            grade = "A"
            note = "Hiệu suất sạc cao & ổn định"
        } else if avgW >= 10.0 {
            grade = "B"
            note = "Sạc ổn định ở mức trung bình"
        } else {
            grade = "B"
            note = "Sạc duy trì / công suất nhỏ"
        }

        return SessionReportSummary(
            sampleCount: active.count, avgWatts: avgW, peakWatts: pkW,
            avgTempC: avgTemp, maxTempC: maxTemp,
            fastPct: fastPct, mediumPct: medPct, tricklePct: tricklePct,
            grade: grade, gradeNote: note
        )
    }

    func buildShareableReportText() -> String {
        let rep = computeSessionReport()
        let tempStr = rep.maxTempC != nil ? "\(rep.maxTempC!)°C (TB \(String(format: "%.1f", rep.avgTempC ?? 0))°C)" : "–"
        var lines: [String] = [
            "⚡ BÁO CÁO PHIÊN SẠC AOHI MONITOR",
            "────────────────────────",
            "• Thiết bị: \(profile.title)\(deviceInfo.firmware.isEmpty ? "" : " (FW \(deviceInfo.firmware))")",
            "• Thời điểm: \(sessionDateFormatter.string(from: Date()))",
            "• Xếp hạng: \(rep.grade) — \(rep.gradeNote)",
            String(format: "• Công suất: TB %.1f W · Đỉnh %.1f W", rep.avgWatts, rep.peakWatts),
            "• Điện năng: \(String(format: "%.2f Wh", totalWh)) (~\(formattedCost(wh: totalWh))) · \(UITheme.formatDuration(activeSeconds))",
            "• Nhiệt độ tối đa: \(tempStr)",
            "• Phân bổ tải: Nhanh (≥40W) \(rep.fastPct)% | Vừa \(rep.mediumPct)% | Nhỏ giọt \(rep.tricklePct)%"
        ]
        let usedPorts = profile.ports.filter { (ports[$0]?.energyWh ?? 0) > 0.01 || (ports[$0]?.peakW ?? 0) > 0.5 }
        if !usedPorts.isEmpty {
            lines.append("• Chi tiết cổng:")
            for p in usedPorts {
                let r = ports[p] ?? PortReading(id: p)
                let lbl = (portLabels[p]?.isEmpty == false) ? " (\(portLabels[p]!))" : ""
                lines.append(String(format: "  - %@%@: %.2f Wh · Đỉnh %.1fW · %@", p.shortLabel, lbl, r.energyWh, r.peakW, r.protocolBadge))
            }
        }
        return lines.joined(separator: "\n")
    }

    // MARK: - PD Event Timeline & Multi-Charger & JSON Backup
    func addPdEvent(tag: String, message: String, severity: String = "info") {
        let entry = PdEventEntry(timeText: csvTimeFormatter.string(from: Date()), tag: tag, message: message, severity: severity)
        pdEvents.insert(entry, at: 0)
        if pdEvents.count > 60 { pdEvents.removeLast() }
    }

    func clearPdEvents() {
        pdEvents.removeAll()
        showToast("Đã xóa nhật ký sự kiện PD.")
    }

    private func upsertSavedCharger(uuidString: String, defaultName: String) {
        let existingNick = savedChargers.first(where: { $0.uuidString == uuidString })?.nickname ?? ""
        let item = SavedChargerProfile(uuidString: uuidString, defaultName: defaultName, nickname: existingNick, modelCode: profile.rawValue)
        savedChargers.removeAll { $0.uuidString == uuidString }
        savedChargers.insert(item, at: 0)
        if savedChargers.count > 10 { savedChargers.removeLast() }
        persistSavedChargers()
    }

    func connectSavedCharger(uuidString: String) {
        guard central.state == .poweredOn else {
            showToast("Hãy bật Bluetooth trên iPhone trước.")
            return
        }
        guard let uuid = UUID(uuidString: uuidString),
              let p = central.retrievePeripherals(withIdentifiers: [uuid]).first else {
            showToast("Không tìm thấy củ sạc đã lưu — hãy bấm Kết nối để quét lại.")
            return
        }
        let item = savedChargers.first(where: { $0.uuidString == uuidString })
        let displayName = item?.displayName ?? p.name ?? "AOHI Charger"
        stopDemo()
        central.stopScan()
        wantReconnect = true
        activePeripheral = p
        activePeripheral?.delegate = self
        UserDefaults.standard.set(uuidString, forKey: "aohi_last_uuid")
        UserDefaults.standard.set(displayName, forKey: "aohi_last_name")
        savedChargerName = displayName
        connectionState = .connecting
        statusMessage = "Đang kết nối tới \(displayName)…"
        syncModeBadge = "Đang nối"
        addPdEvent(tag: "BLE", message: "Kết nối nhanh \(displayName)", severity: "info")
        central.connect(p, options: nil)
    }

    func renameSavedCharger(uuidString: String, nickname: String) {
        let clean = String(nickname.trimmingCharacters(in: .whitespacesAndNewlines).prefix(24))
        guard let idx = savedChargers.firstIndex(where: { $0.uuidString == uuidString }) else { return }
        savedChargers[idx].nickname = clean
        persistSavedChargers()
        showToast(clean.isEmpty ? "Đã xóa tên riêng củ sạc." : "Đã đặt tên củ sạc: \(clean)")
    }

    func removeSavedCharger(uuidString: String) {
        savedChargers.removeAll { $0.uuidString == uuidString }
        persistSavedChargers()
        if UserDefaults.standard.string(forKey: "aohi_last_uuid") == uuidString {
            UserDefaults.standard.removeObject(forKey: "aohi_last_uuid")
            UserDefaults.standard.removeObject(forKey: "aohi_last_name")
            savedChargerName = ""
        }
        showToast("Đã xóa củ sạc khỏi danh sách.")
    }

    private func persistSavedChargers() {
        if let data = try? JSONEncoder().encode(savedChargers) {
            UserDefaults.standard.set(data, forKey: "aohi_saved_chargers_v1")
        }
    }

    private func loadSavedChargers() {
        if let data = UserDefaults.standard.data(forKey: "aohi_saved_chargers_v1"),
           let decoded = try? JSONDecoder().decode([SavedChargerProfile].self, from: data) {
            savedChargers = decoded
        }
    }

    func exportBackupJSON() -> String {
        var portNames: [String: String] = [:]
        var portBats: [String: Double] = [:]
        for p in PortID.allCases {
            portNames[p.shortLabel] = portLabels[p] ?? ""
            portBats[p.shortLabel] = portBatteryWh[p] ?? 72.0
        }
        let settings: [String: Any] = [
            "hotThresholdC": hotThresholdC,
            "thermalAutoProtect": thermalAutoProtect,
            "cutoffDelayMinutes": cutoffDelayMinutes,
            "kwhPriceVnd": kwhPriceVND,
            "notifyNearFull": notifyNearFull,
            "unplugAlertEnabled": unplugAlertEnabled,
            "ecoMode": ecoMode,
            "keepScreenAwake": keepScreenAwake,
            "autoStandbySec": autoStandbySec,
            "autoConnectEnabled": autoConnectEnabled,
            "powerCapWatts": powerCapWatts,
            "quietHoursEnabled": quietHoursEnabled,
            "deskTheme": deskTheme.rawValue
        ]
        var dailyObj: [String: Any] = [:]
        for (k, v) in dailyEnergy {
            dailyObj[k] = ["wh": v.wh, "pk": v.peakW, "sec": v.sec]
        }
        let schedArr: [[String: Any]] = clockSchedules.map {
            ["id": $0.id.uuidString, "en": $0.enabled, "h": $0.hour, "m": $0.minute, "p": $0.portCode, "on": $0.turnOn, "fired": $0.lastFiredDay]
        }
        let sessArr: [[String: Any]] = savedSessions.map {
            ["id": $0.id.uuidString, "date": $0.dateText, "title": $0.title, "reason": $0.reason, "wh": $0.energyWh, "pk": $0.peakW, "dur": $0.durationSec, "cost": $0.costText]
        }
        let root: [String: Any] = [
            "app": "AOHI Monitor",
            "version": "4.0.0",
            "exportedAt": Int(Date().timeIntervalSince1970 * 1000),
            "settings": settings,
            "portLabels": portNames,
            "portBatteryWh": portBats,
            "dailyEnergy": dailyObj,
            "clockSchedules": schedArr,
            "savedSessions": sessArr
        ]
        if let data = try? JSONSerialization.data(withJSONObject: root, options: [.prettyPrinted, .sortedKeys]),
           let str = String(data: data, encoding: .utf8) {
            return str
        }
        return "{}"
    }

    @discardableResult
    func importBackupJSON(_ raw: String) -> Bool {
        guard let data = raw.data(using: .utf8),
              let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
            showToast("File sao lưu JSON không hợp lệ.")
            return false
        }
        if let s = root["settings"] as? [String: Any] {
            if let v = s["hotThresholdC"] as? Int { hotThresholdC = v }
            if let v = s["thermalAutoProtect"] as? Bool { thermalAutoProtect = v }
            if let v = s["cutoffDelayMinutes"] as? Int { cutoffDelayMinutes = v }
            if let v = s["kwhPriceVnd"] as? Int { kwhPriceVND = v }
            if let v = s["notifyNearFull"] as? Bool { notifyNearFull = v }
            if let v = s["unplugAlertEnabled"] as? Bool { unplugAlertEnabled = v }
            if let v = s["ecoMode"] as? Bool { ecoMode = v }
            if let v = s["keepScreenAwake"] as? Bool { keepScreenAwake = v }
            if let v = s["autoStandbySec"] as? Int { autoStandbySec = v }
            if let v = s["autoConnectEnabled"] as? Bool { autoConnectEnabled = v }
            if let v = s["powerCapWatts"] as? Int { powerCapWatts = v }
            if let v = s["quietHoursEnabled"] as? Bool { quietHoursEnabled = v }
            if let t = s["deskTheme"] as? String, let dt = DeskOLEDTheme(rawValue: t) { deskTheme = dt }
        }
        if let pl = root["portLabels"] as? [String: String] {
            for p in PortID.allCases {
                if let name = pl[p.shortLabel] { setPortLabel(p, text: name) }
            }
        }
        if let pb = root["portBatteryWh"] as? [String: Double] {
            for p in PortID.allCases {
                if let wh = pb[p.shortLabel], wh >= 5 { setPortBatteryCapacity(p, wh: wh) }
            }
        }
        if let de = root["dailyEnergy"] as? [String: [String: Any]] {
            var restored: [String: DailyEnergyRecord] = [:]
            for (k, o) in de {
                restored[k] = DailyEnergyRecord(wh: o["wh"] as? Double ?? 0, peakW: o["pk"] as? Double ?? 0, sec: o["sec"] as? Double ?? 0)
            }
            dailyEnergy = restored
            persistDailyEnergy()
        }
        if let arr = root["clockSchedules"] as? [[String: Any]] {
            clockSchedules = arr.map { o in
                ClockScheduleRule(
                    id: UUID(uuidString: o["id"] as? String ?? "") ?? UUID(),
                    enabled: o["en"] as? Bool ?? true,
                    hour: o["h"] as? Int ?? 0,
                    minute: o["m"] as? Int ?? 0,
                    portCode: o["p"] as? String ?? "ALL",
                    turnOn: o["on"] as? Bool ?? false,
                    lastFiredDay: o["fired"] as? String ?? ""
                )
            }
            persistClockSchedules()
        }
        showToast("Đã khôi phục sao lưu JSON thành công!")
        return true
    }

    // MARK: - Auto-Connect & Saved Charger
    func tryAutoConnectSavedCharger() {
        guard central.state == .poweredOn else { return }
        guard let savedId = UserDefaults.standard.string(forKey: "aohi_last_uuid"),
              let uuid = UUID(uuidString: savedId) else { return }
        guard let p = central.retrievePeripherals(withIdentifiers: [uuid]).first else { return }
        let displayName = savedChargers.first(where: { $0.uuidString == savedId })?.displayName
            ?? p.name ?? (savedChargerName.isEmpty ? "AOHI Charger" : savedChargerName)
        stopDemo()
        central.stopScan()
        wantReconnect = true
        activePeripheral = p
        activePeripheral?.delegate = self
        connectionState = .connecting
        statusMessage = "Đang tự kết nối lại \(displayName)…"
        syncModeBadge = "Tự nối lại"
        central.connect(p, options: nil)
    }

    func forgetSavedCharger() {
        UserDefaults.standard.removeObject(forKey: "aohi_last_uuid")
        UserDefaults.standard.removeObject(forKey: "aohi_last_name")
        savedChargerName = ""
        showToast("Đã quên củ sạc AOHI đã lưu.")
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

        if let savedId = UserDefaults.standard.string(forKey: "aohi_last_uuid"),
           let uuid = UUID(uuidString: savedId) {
            for p in central.retrievePeripherals(withIdentifiers: [uuid]) {
                discovered.append(DiscoveredCharger(id: p.identifier, peripheral: p, name: p.name ?? "AOHI (đã lưu)", rssi: -50))
            }
        }

        central.scanForPeripherals(withServices: [AOHIConstants.serviceUUID], options: [CBCentralManagerScanOptionAllowDuplicatesKey: false])
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.2) { [weak self] in
            guard let self = self, self.connectionState == .scanning, self.discovered.isEmpty else { return }
            self.central.scanForPeripherals(withServices: nil, options: [CBCentralManagerScanOptionAllowDuplicatesKey: false])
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
        UserDefaults.standard.set(item.name, forKey: "aohi_last_name")
        savedChargerName = item.name
        upsertSavedCharger(uuidString: item.id.uuidString, defaultName: item.name)
        connectionState = .connecting
        statusMessage = "Đang kết nối tới \(item.name)…"
        syncModeBadge = "Đang nối"
        addPdEvent(tag: "BLE", message: "Đang kết nối tới \(item.name)", severity: "info")
        central.connect(item.peripheral, options: nil)
    }

    func disconnect() {
        wantReconnect = false
        stopWatchdog()
        stopDemo()
        central.stopScan()
        if let p = activePeripheral { central.cancelPeripheralConnection(p) }
        activePeripheral = nil; rxCharacteristic = nil; txCharacteristic = nil
        parser.reset()
        lastPortProto.removeAll()
        powerCapOverSince = nil
        powerCapExceeded = false
        connectionState = .idle
        syncModeBadge = "Đã ngắt"
        addPdEvent(tag: "BLE", message: "Đã ngắt kết nối củ sạc", severity: "info")
        updateRateHz = 0
        statusMessage = "Đã ngắt kết nối. Có thể mở lại app AOHI."
        updateIdleTimer()
    }

    func switchMode(_ mode: ChargerMode) {
        if safetyLocked { showToast("Đang bật Khóa an toàn — mở ổ khóa trên cùng để đổi chế độ."); return }
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        lastManualControlDate = Date()
        if connectionState == .demo {
            registers[1] = UInt64(mode.rawValue)
            currentMode = mode
            showToast("Xem thử: \(mode.title)")
            return
        }
        guard connectionState.isConnected, txCharacteristic != nil else {
            showToast("Hãy kết nối với củ sạc trước khi đổi chế độ.")
            return
        }
        pendingMode = mode
        pendingModeWorkItem?.cancel()
        let item = DispatchWorkItem { [weak self] in
            if self?.pendingMode == mode { self?.pendingMode = nil }
        }
        pendingModeWorkItem = item
        DispatchQueue.main.asyncAfter(deadline: .now() + 4.0, execute: item)
        sendFrame(cmd: 5, data: [0x01, 0x01, UInt8(mode.rawValue)])
    }

    func setPortPower(_ port: PortID, enabled: Bool, customToast: String? = nil) {
        if safetyLocked && !enabled && !(customToast?.hasPrefix("Auto Cut-off") ?? false) && !(customToast?.hasPrefix("Đã nạp đủ") ?? false) && !(customToast?.hasPrefix("Quy tắc") ?? false) { showToast("Đang bật Khóa an toàn — mở ổ khóa trên cùng để tắt cổng."); return }
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        lastManualControlDate = Date()
        let stTag = port.stTag(for: profile)
        if connectionState == .demo {
            portEnabled[port] = enabled
            if !enabled {
                registers[port.vTag(for: profile)] = 0
                registers[port.iTag(for: profile)] = 0
                registers[port.pTag(for: profile)] = 0
                registers[stTag] = 0
            } else {
                registers[stTag] = 1
            }
            applyTelemetrySnapshot(now: Date())
            showToast(customToast ?? "Xem thử: Đã \(enabled ? "bật" : "tắt") nguồn \(port.label)")
            return
        }
        guard connectionState.isConnected, txCharacteristic != nil else {
            showToast("Hãy kết nối với củ sạc trước khi bật/tắt cổng.")
            return
        }
        portEnabled[port] = enabled
        pendingPortSwitch = port
        DispatchQueue.main.asyncAfter(deadline: .now() + 3.5) { [weak self] in
            if self?.pendingPortSwitch == port { self?.pendingPortSwitch = nil }
        }
        sendFrame(cmd: 5, data: [stTag, 0x01, enabled ? 1 : 0])
        showToast(customToast ?? "Đang \(enabled ? "bật" : "tắt") \(port.label) (CMD 5 · 0x\(String(format: "%02X", stTag))=\(enabled ? 1 : 0))")
    }

    func setAllPortsPower(enabled: Bool) {
        UINotificationFeedbackGenerator().notificationOccurred(enabled ? .success : .warning)
        lastManualControlDate = Date()
        for p in profile.ports {
            setPortPower(p, enabled: enabled, customToast: enabled ? "Đã gửi lệnh bật lại tất cả cổng!" : "Đã gửi lệnh ngắt khẩn cấp tất cả cổng!")
        }
    }

    func applyPreset(_ preset: ChargingPreset) {
        if safetyLocked { showToast("Đang bật Khóa an toàn — mở ổ khóa trên cùng để chạy kịch bản."); return }
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        lastManualControlDate = Date()
        let canSend = (connectionState == .demo) || (connectionState.isConnected && txCharacteristic != nil)
        switch preset {
        case .day:
            ecoMode = false
            if canSend {
                switchMode(.turbo)
                for p in profile.ports {
                    setPortPower(p, enabled: true, customToast: "Kịch bản Ban ngày: Turbo Mode · Bật tất cả cổng!")
                }
            } else {
                showToast("Hãy kết nối với củ sạc hoặc bật Xem thử trước.")
            }
        case .night:
            ecoMode = true
            requestNotificationPermission()
            for p in profile.ports {
                portAutoCutoff[p] = true
                UserDefaults.standard.set(true, forKey: "aohi_autocut_\(p.rawValue)")
            }
            if canSend {
                switchMode(.smart)
            }
            showToast("Kịch bản Qua đêm: Smart Mode · Tự ngắt đầy pin & Eco!")
        case .laptop:
            ecoMode = false
            if canSend {
                switchMode(.turbo)
                for p in profile.ports {
                    setPortPower(p, enabled: p == .c1, customToast: "Kịch bản Ưu tiên C1: Turbo · Bật C1, tắt cổng phụ!")
                }
            } else {
                showToast("Hãy kết nối với củ sạc hoặc bật Xem thử trước.")
            }
        }
    }

    func sendCustomTlv(tag: UInt8, value: UInt8) {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        lastManualControlDate = Date()
        let tHex = String(format: "%02X", tag)
        let vHex = String(format: "%02X", value)
        if connectionState == .demo {
            registers[tag] = UInt64(value)
            appendLog(isTX: true, cmd: 5, payload: Data([tag, 0x01, value]), note: "Demo 0x\(tHex)=\(value)")
            showToast("Xem thử: Đã gửi CMD 5 · 0x\(tHex) = 0x\(vHex)")
            return
        }
        guard connectionState.isConnected, txCharacteristic != nil else {
            showToast("Hãy kết nối với củ sạc trước khi gửi lệnh thử nghiệm.")
            return
        }
        sendFrame(cmd: 5, data: [tag, 0x01, value])
        showToast("Đã gửi CMD 5 · Tag 0x\(tHex) = \(value) — xem phản hồi trong nhật ký!")
    }

    func resetSession() {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        peakWatts = 0; totalWh = 0; activeSeconds = 0; lastTelemetryTick = nil
        history.removeAll(); totalSparkline.removeAll(); tempSparkline.removeAll()
        for p in PortID.allCases {
            var r = ports[p] ?? PortReading(id: p)
            r.peakW = 0; r.peakV = 0; r.peakA = 0; r.prevW = 0
            r.energyWh = 0; r.chargeMah = 0; r.activeSec = 0
            r.sparkline.removeAll(); r.voltageRing.removeAll()
            r.wasCharging = false; r.lowPowerSince = nil
            ports[p] = r
        }
        showToast("Đã đặt lại số đo phiên.")
    }

    func clearLogs() { frameLogs.removeAll() }

    // MARK: - Session History Persistence
    func saveCurrentSession(reason: String = "Lưu thủ công", portFilter: PortID? = nil) {
        let wh = portFilter != nil ? (ports[portFilter!]?.energyWh ?? 0) : totalWh
        let pk = portFilter != nil ? (ports[portFilter!]?.peakW ?? 0) : peakWatts
        let dur = portFilter != nil ? (ports[portFilter!]?.activeSec ?? 0) : activeSeconds
        guard wh >= 0.01 || pk >= 1.0 else {
            showToast("Phiên hiện tại chưa có dữ liệu sạc để lưu.")
            return
        }
        let title: String
        if let pf = portFilter {
            let lbl = portLabels[pf] ?? ""
            title = lbl.isEmpty ? pf.label : "\(pf.shortLabel) · \(lbl)"
        } else {
            let names = profile.ports.filter { (ports[$0]?.energyWh ?? 0) > 0.01 }.map { p -> String in
                let lbl = portLabels[p] ?? ""
                return lbl.isEmpty ? p.shortLabel : lbl
            }
            title = names.isEmpty ? profile.rawValue : names.joined(separator: " + ")
        }
        let item = SavedChargingSession(
            id: UUID(),
            dateText: sessionDateFormatter.string(from: Date()),
            title: title,
            reason: reason,
            energyWh: wh,
            peakW: pk,
            durationSec: Int(dur.rounded()),
            costText: formattedCost(wh: wh)
        )
        savedSessions.insert(item, at: 0)
        if savedSessions.count > 30 { savedSessions.removeLast() }
        persistSavedSessions()
        showToast(String(format: "Đã lưu phiên (%.2f Wh · đỉnh %.1fW)", wh, pk))
    }

    func clearSavedSessions() {
        savedSessions.removeAll()
        persistSavedSessions()
        showToast("Đã xóa lịch sử các phiên sạc.")
    }

    private func persistSavedSessions() {
        if let data = try? JSONEncoder().encode(savedSessions) {
            UserDefaults.standard.set(data, forKey: "aohi_saved_sessions_v1")
        }
    }

    private func loadSavedSessions() {
        if let data = UserDefaults.standard.data(forKey: "aohi_saved_sessions_v1"),
           let decoded = try? JSONDecoder().decode([SavedChargingSession].self, from: data) {
            savedSessions = decoded
        }
    }

    // MARK: - Demo Mode (170W C024 & 240W C025)
    func toggleDemo() {
        if connectionState == .demo {
            stopDemo()
            connectionState = .idle
            syncModeBadge = "Chưa nối"
            updateRateHz = 0
            statusMessage = "Đã dừng chế độ xem thử."
            return
        }
        if wantReconnect || connectionState.isConnected { disconnect() }
        startDemo(with: demoProfile)
    }

    func switchDemoProfile(_ newProfile: ChargerModelProfile) {
        demoProfile = newProfile
        profile = newProfile
        if connectionState == .demo {
            stopDemo()
            startDemo(with: newProfile)
        }
    }

    private func startDemo(with targetProfile: ChargerModelProfile) {
        func encTlv(_ items: [(UInt8, [UInt8])]) -> [UInt8] {
            var out: [UInt8] = []
            for (tag, val) in items { out.append(tag); out.append(UInt8(val.count)); out.append(contentsOf: val) }
            return out
        }
        func sb(_ s: String) -> [UInt8] { Array(s.utf8) }
        func u32(_ n: UInt32) -> [UInt8] { [UInt8((n >> 24) & 0xFF), UInt8((n >> 16) & 0xFF), UInt8((n >> 8) & 0xFF), UInt8(n & 0xFF)] }

        profile = targetProfile
        parser.reset(); registers.removeAll(); lastTelemetryTick = nil; demoStep = 0
        connectionState = .demo
        syncModeBadge = "Mô phỏng \(targetProfile.rawValue)"
        statusMessage = "Xem thử \(targetProfile.title) (\(targetProfile.ports.count) cổng)."

        let is240 = (targetProfile == .c025)
        parser.push(AOHIProtocol.buildFrame(seq: 0, cmd: 1, data: encTlv([
            (1, sb("INJOINIC")), (2, sb(is240 ? "AOC-C025" : "AOC-C024")), (3, sb(is240 ? "0.1.2" : "1.0.12")),
            (4, sb(is240 ? "C70933732292" : "C7090502F833")),
            (5, is240 ? [0xC7, 0x09, 0x33, 0x73, 0x22, 0x92] : [0xC7, 0x09, 0x05, 0x02, 0xF8, 0x33])
        ])))
        parser.push(AOHIProtocol.buildFrame(seq: 0, cmd: 2, data: encTlv([(1, sb("MISSION")), (2, sb("00")), (3, sb("0.2.1"))])))
        let fwEntries: [(UInt8, [UInt8])]
        if is240 {
            fwEntries = [(UInt8(1), sb("0.4.0")), (UInt8(2), sb("0.2.7")), (UInt8(3), sb("0.1.3")), (UInt8(4), sb("0.2.2"))]
        } else {
            fwEntries = [(UInt8(1), sb("0.7.7")), (UInt8(2), sb("0.7.9")), (UInt8(3), sb("0.5.3"))]
        }
        parser.push(AOHIProtocol.buildFrame(seq: 0, cmd: 3, data: encTlv(fwEntries)))

        currentMode = .smart; registers[1] = 2

        let emitTick = { [weak self] in
            guard let self = self else { return }
            let m = self.currentMode ?? .smart
            let x = Double(self.demoStep); self.demoStep += 1
            let prof = self.profile
            var tlvs: [(UInt8, [UInt8])] = [(1, [UInt8(m.rawValue)])]
            var pSum: UInt32 = 0

            for p in prof.ports {
                let on = self.portEnabled[p] ?? true
                var mv: UInt32 = 0; var ma: UInt32 = 0
                if on {
                    switch p {
                    case .c1:
                        mv = (m == .custom) ? 15150 : (m == .turbo ? (prof == .c025 ? 28000 : 20020) : 11190)
                        ma = (m == .custom) ? UInt32(max(0, 3005 + Int(sin(x / 3.0) * 28)))
                                            : (m == .turbo ? UInt32(max(0, 4780 + Int(sin(x / 2.5) * 140))) : UInt32(max(0, 4990 + Int(sin(x / 3.0) * 45))))
                    case .c2:
                        mv = (m == .custom) ? 9020 : 15040
                        ma = UInt32(max(0, 1830 + Int(cos(x / 2.5) * 75)))
                    case .c3:
                        mv = 9010
                        ma = UInt32(max(0, 2150 + Int(sin(x / 2.0) * 80)))
                    case .a:
                        mv = UInt32(5007 + Int(sin(x / 4.0) * 15))
                        ma = (m == .turbo) ? 1500 : 0
                    }
                }
                let p10 = UInt32((UInt64(mv) * UInt64(ma)) / 100_000)
                pSum += p10
                tlvs.append((p.vTag(for: prof), u32(mv)))
                tlvs.append((p.iTag(for: prof), u32(ma)))
                tlvs.append((p.pTag(for: prof), u32(p10)))
                tlvs.append((p.stTag(for: prof), [on ? 1 : 0]))
            }
            let temp = UInt8(min(62, 28 + Int(pSum / 65) + Int(sin(x / 10.0))))
            tlvs.insert((2, [temp]), at: 1)
            self.parser.push(AOHIProtocol.buildFrame(seq: 0, cmd: 4, data: encTlv(tlvs)))
        }
        emitTick()
        demoTimer = Timer.scheduledTimer(withTimeInterval: 0.6, repeats: true) { _ in emitTick() }
    }

    private func stopDemo() { demoTimer?.invalidate(); demoTimer = nil }

    // MARK: - CSV Export
    func generateCSV() -> String {
        let is4 = profile.ports.contains(.c3)
        var lines = [is4
            ? "Thời gian,Chế độ,Nhiệt độ (°C),Tổng (W),C1 (V),C1 (A),C1 (W),C2 (V),C2 (A),C2 (W),C3 (V),C3 (A),C3 (W),A (V),A (A),A (W)"
            : "Thời gian,Chế độ,Nhiệt độ (°C),Tổng (W),C1 (V),C1 (A),C1 (W),C2 (V),C2 (A),C2 (W),A (V),A (A),A (W)"]
        for r in history {
            let t = csvTimeFormatter.string(from: r.timestamp)
            let m = r.mode?.title ?? ""
            let tmp = r.tempC.map(String.init) ?? ""
            if is4 {
                lines.append(String(format: "%@,%@,%@,%.1f,%.2f,%.2f,%.1f,%.2f,%.2f,%.1f,%.2f,%.2f,%.1f,%.2f,%.2f,%.1f",
                                    t, m, tmp, r.totalW, r.v1, r.i1, r.c1W, r.v2, r.i2, r.c2W, r.v3, r.i3, r.c3W, r.va, r.ia, r.aW))
            } else {
                lines.append(String(format: "%@,%@,%@,%.1f,%.2f,%.2f,%.1f,%.2f,%.2f,%.1f,%.2f,%.2f,%.1f",
                                    t, m, tmp, r.totalW, r.v1, r.i1, r.c1W, r.v2, r.i2, r.c2W, r.va, r.ia, r.aW))
            }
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
        if cmd != 4 { appendLog(isTX: true, cmd: cmd, payload: Data(data), note: cmd == 5 ? "CMD 5" : "") }
    }

    private func requestTelemetry(force: Bool = false) {
        guard connectionState.isConnected, txCharacteristic != nil, !otaBusy else { return }
        let now = Date()
        let minGap: TimeInterval = ecoMode ? 2.4 : 0.42
        if !force {
            if pollInFlight && now.timeIntervalSince(lastCmd4TxDate) < 1.5 { return }
            if now.timeIntervalSince(lastCmd4TxDate) < minGap { return }
        }
        pollInFlight = true; lastCmd4TxDate = now
        sendFrame(cmd: 4)
    }

    private func startWatchdog() {
        stopWatchdog()
        watchdogTimer = Timer.scheduledTimer(withTimeInterval: 0.6, repeats: true) { [weak self] _ in
            guard let self = self, self.connectionState.isConnected, !self.otaBusy else { return }
            let now = Date()
            let fb: TimeInterval = self.ecoMode ? 3.0 : 1.8
            if now.timeIntervalSince(self.lastCmd6RxDate) > fb && now.timeIntervalSince(self.lastCmd4TxDate) >= fb {
                self.syncModeBadge = self.ecoMode ? "Eco · Poll" : "Dự phòng · Poll"
                self.requestTelemetry(force: true)
            }
        }
    }
    private func stopWatchdog() { watchdogTimer?.invalidate(); watchdogTimer = nil }

    private func handleParsedFrame(cmd: UInt8, payload: Data, status: UInt8 = 0) {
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
            let mUpper = deviceInfo.model.uppercased()
            if mUpper.contains("C025") { profile = .c025 }
            else if mUpper.contains("310") { profile = .p310 }
            else if mUpper.contains("P017") { profile = .p017 }
            else if mUpper.contains("100") { profile = .p100 }
            else if mUpper.contains("C024") { profile = .c024 }
            appendLog(isTX: false, cmd: cmd, payload: payload, note: "\(deviceInfo.model) FW \(deviceInfo.firmware)")

        case 2:
            let t = AOHIProtocol.parseTlvRaw(payload)
            deviceInfo.platform = AOHIProtocol.toAscii(t[1])
            deviceInfo.hwRev = AOHIProtocol.toAscii(t[2])
            deviceInfo.protoVer = AOHIProtocol.toAscii(t[3])
            appendLog(isTX: false, cmd: cmd, payload: payload, note: "\(deviceInfo.platform) v\(deviceInfo.protoVer)")

        case 3:
            let t = AOHIProtocol.parseTlvRaw(payload)
            deviceInfo.portFws = [:]
            for (k, v) in t { deviceInfo.portFws[k] = AOHIProtocol.toAscii(v) }
            if t[4] != nil && profile.ports.count < 4 { profile = .c025 }
            appendLog(isTX: false, cmd: cmd, payload: payload, note: "MCU \(deviceInfo.portFws.count) cổng")

        case 4:
            pollInFlight = false
            let delta = AOHIProtocol.parseTlvUint(payload)
            if (delta[0x15] != nil || delta[0x19] != nil) && profile.ports.count < 4 { profile = .c025 }
            for (k, v) in delta { registers[k] = v }
            applyTelemetrySnapshot(now: now)
            appendLog(isTX: false, cmd: cmd, payload: payload, note: delta.isEmpty ? "không đổi" : "\(delta.count) trường")

        case 5:
            pendingPortSwitch = nil
            if status == 0 {
                appendLog(isTX: false, cmd: cmd, payload: payload, note: "ACK CMD 5 OK")
            } else if status == 0x01 {
                appendLog(isTX: false, cmd: cmd, payload: payload, note: "ST 0x01 Không đổi / trống")
            } else if status == 0x05 {
                appendLog(isTX: false, cmd: cmd, payload: payload, note: "ERR 0x05 Quá nhiệt")
                showToast("Củ sạc báo quá nhiệt phần cứng (status=0x05)!")
                addPdEvent(tag: "NHIỆT", message: "Phần cứng từ chối lệnh do quá nhiệt (0x05)", severity: "bad")
            } else if status == 0x02 {
                appendLog(isTX: false, cmd: cmd, payload: payload, note: "ERR 0x02 Không hỗ trợ")
                showToast("Lệnh này không được hỗ trợ trên mẫu củ sạc hiện tại (0x02).")
            } else {
                appendLog(isTX: false, cmd: cmd, payload: payload, note: String(format: "ERR st=0x%02X", status))
                showToast(String(format: "Củ sạc phản hồi lỗi phần cứng (0x%02X)", status))
            }
            if connectionState.isConnected && !otaBusy { requestTelemetry(force: true) }

        case 6:
            lastCmd6RxDate = now
            if payload.count >= 3 {
                let delta = AOHIProtocol.parseTlvUint(payload)
                if !delta.isEmpty {
                    if (delta[0x15] != nil || delta[0x19] != nil) && profile.ports.count < 4 { profile = .c025 }
                    for (k, v) in delta { registers[k] = v }
                    syncModeBadge = ecoMode ? "Eco · cmd=6" : "Tức thì · cmd=6"
                    applyTelemetrySnapshot(now: now)
                    appendLog(isTX: false, cmd: cmd, payload: payload, note: "push \(delta.count) trường")
                } else if connectionState.isConnected && !otaBusy {
                    syncModeBadge = ecoMode ? "Eco · cmd=6" : "Tức thì · cmd=6"
                    requestTelemetry(force: false)
                }
            } else if connectionState.isConnected && !otaBusy {
                syncModeBadge = ecoMode ? "Eco · cmd=6" : "Tức thì · cmd=6"
                requestTelemetry(force: false)
            }
        case 7, 8, 9:
            appendLog(isTX: false, cmd: cmd, payload: payload, note: "OTA 0x0\(cmd) st=\(status)")
            if otaWaitCmd == cmd {
                otaWaitStatus = status
                otaWaitPayload = payload
                otaWaitCmd = 0
                otaWaitSem?.signal()
            }
        case 10:
            appendLog(isTX: false, cmd: cmd, payload: payload, note: "Factory Reset st=\(status)")
            if status == 0 {
                showToast("Củ sạc đã khôi phục cài đặt gốc (CMD 0x0A)!")
                addPdEvent(tag: "RESET", message: "Đã khôi phục cài đặt gốc phần cứng (CMD 0x0A)", severity: "warn")
                if connectionState.isConnected {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { self.requestTelemetry(force: true) }
                }
            } else {
                showToast(String(format: "Khôi phục gốc thất bại (status=0x%02X)", status))
            }

        default:
            appendLog(isTX: false, cmd: cmd, payload: payload, note: "khung khác")
        }
    }

    private func applyTelemetrySnapshot(now: Date) {
        let dt = lastTelemetryTick.map { min(5.0, max(0.0, now.timeIntervalSince($0))) } ?? 0
        lastTelemetryTick = now

        var sumW: Double = 0; var sumA: Double = 0; var activeCount = 0
        let cutDelaySec = Double(max(1, cutoffDelayMinutes)) * 60.0

        for p in profile.ports {
            let mV = registers[p.vTag(for: profile)] ?? 0
            let mA = registers[p.iTag(for: profile)] ?? 0
            let pRaw = registers[p.pTag(for: profile)]
            let stFlag = registers[p.stTag(for: profile)]
            if stFlag == 1 { portEnabled[p] = true }
            if let rawCap = registers[p.capTag(for: profile)], rawCap > 0 {
                portCapWatts[p] = Double(rawCap) / 10.0
            }

            let w = Double(pRaw ?? 0) / 10.0
            let v = Double(mV) / 1000.0
            let a = Double(mA) / 1000.0
            sumW += w; sumA += a

            let status: PortStatus
            if w > 0.5 { status = .charging; activeCount += 1 }
            else if stFlag == 1 || mV > 1000 { status = .attached }
            else { status = .empty }

            var reading = ports[p] ?? PortReading(id: p)
            reading.voltageV = v; reading.currentA = a; reading.powerW = w; reading.status = status
            reading.protocolBadge = pRaw == nil ? "–" : AOHIProtocol.detectProtocol(port: p, mV: mV, mA: mA, watts: w)
            if w > reading.peakW { reading.peakW = w }
            if v > reading.peakV { reading.peakV = v }
            if a > reading.peakA { reading.peakA = a }

            if status == .charging && v > 1.0 {
                reading.voltageRing.append(v)
                if reading.voltageRing.count > 25 { reading.voltageRing.removeFirst() }
                if benchRunningSlot != nil && benchPort == p {
                    benchSamples.append((w: w, v: v, a: a))
                }
            }

            // Unplug / Unexpected PD drop watchdog
            if unplugAlertEnabled && (portEnabled[p] ?? true) && reading.prevW >= 10.0 && w < 0.5 && now.timeIntervalSince(lastManualControlDate) > 6.0 {
                let name = (portLabels[p]?.isEmpty == false) ? portLabels[p]! : p.label
                let msg = "Cảnh báo: \(name) rớt đột ngột từ \(String(format: "%.1f", reading.prevW))W xuống 0W — kiểm tra lỏng cáp!"
                showToast(msg)
                sendLocalNotification(title: "Cảnh báo lỏng cáp \(name)!", body: msg)
            }
            reading.prevW = w

            if dt > 0 && status == .charging {
                reading.energyWh += (w * dt) / 3600.0
                reading.chargeMah += (Double(mA) * dt) / 3600.0
                reading.activeSec += dt
            }

            // Target % Battery Auto Cut-off
            if (portEnabled[p] ?? true), let tgt = portTargetPct[p], tgt > 0, reading.energyWh > 0.05 {
                let cap = max(5.0, portBatteryWh[p] ?? 72.0)
                let pctDone = Int(((reading.energyWh * 0.85) / cap * 100.0).rounded())
                if pctDone >= tgt {
                    portTargetPct[p] = 0
                    UserDefaults.standard.set(0, forKey: "aohi_tgtpct_\(p.rawValue)")
                    let name = (portLabels[p]?.isEmpty == false) ? portLabels[p]! : p.label
                    ports[p] = reading
                    saveCurrentSession(reason: "Đạt +\(tgt)% \(p.shortLabel)", portFilter: p)
                    setPortPower(p, enabled: false, customToast: "Đã nạp đủ +\(tgt)% pin — tự ngắt nguồn \(name)!")
                    sendLocalNotification(title: "Đạt mục tiêu +\(tgt)% pin (\(name))", body: "AOHI Monitor đã tự ngắt nguồn cổng \(p.label) để bảo vệ pin.")
                }
            }

            // Near-full alert + Hardware Auto Cut-off
            if w > 5.0 {
                reading.wasCharging = true; reading.lowPowerSince = nil
            } else if reading.wasCharging && w < 2.0 && (portEnabled[p] ?? true) {
                let start = reading.lowPowerSince ?? now
                reading.lowPowerSince = start
                if now.timeIntervalSince(start) >= cutDelaySec {
                    reading.wasCharging = false; reading.lowPowerSince = nil
                    let name = (portLabels[p]?.isEmpty == false) ? portLabels[p]! : p.label
                    if portAutoCutoff[p] == true {
                        saveCurrentSession(reason: "Auto Cut-off \(p.shortLabel)", portFilter: p)
                        setPortPower(p, enabled: false, customToast: "Auto Cut-off: Đã tự ngắt nguồn \(name)!")
                        sendLocalNotification(title: "Đã tự ngắt nguồn \(name)", body: "Công suất duy trì < 2W sau \(cutoffDelayMinutes) phút nên cổng \(p.label) đã được ngắt an toàn.")
                    } else if notifyNearFull {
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

            // Track PD protocol transitions per port
            let proto = reading.protocolBadge
            if let prevProto = lastPortProto[p], prevProto != proto, proto != "–" {
                let pLbl = (portLabels[p]?.isEmpty == false) ? " (\(portLabels[p]!))" : ""
                if status == .charging {
                    addPdEvent(tag: "PD", message: "\(p.shortLabel)\(pLbl): \(prevProto) → \(proto) (\(String(format: "%.1fW", w)))", severity: "ok")
                } else if proto == "Trống" && prevProto != "Trống" {
                    addPdEvent(tag: "RÚT", message: "\(p.shortLabel)\(pLbl) đã ngắt tải (\(prevProto))", severity: "info")
                }
            }
            if proto != "–" { lastPortProto[p] = proto }
        }

        if dt > 0 {
            let whDelta = (sumW * dt) / 3600.0
            totalWh += whDelta
            if sumW > 0.5 {
                activeSeconds += dt
                recordDailyEnergy(whDelta: whDelta, totW: sumW, dtSec: dt, now: now)
            }
        }
        if sumW > peakWatts { peakWatts = sumW }
        totalWatts = sumW; totalAmps = sumA; activePortCount = activeCount

        if let rawTemp = registers[2] {
            let t = Int(Int8(bitPattern: UInt8(rawTemp & 0xFF)))
            temperatureC = t
            tempSparkline.append(Double(t))
            if tempSparkline.count > 40 { tempSparkline.removeFirst() }
            if t >= hotThresholdC {
                if now.timeIntervalSince(lastHeatAlertDate) > 120 {
                    lastHeatAlertDate = now
                    addPdEvent(tag: "NHIỆT", message: "Cảnh báo quá nhiệt: \(t)°C (ngưỡng \(hotThresholdC)°C)", severity: "bad")
                    sendLocalNotification(title: "Cảnh báo nhiệt độ củ sạc", body: "Củ sạc AOHI đang ở \(t) °C (ngưỡng \(hotThresholdC) °C).")
                }
                if thermalAutoProtect && currentMode == .turbo && now.timeIntervalSince(lastThermalStepdownDate) > 60 {
                    lastThermalStepdownDate = now
                    switchMode(.smart)
                    addPdEvent(tag: "BẢO VỆ", message: "Quá nhiệt \(t)°C — tự hạ Turbo → Smart", severity: "warn")
                    showToast("Bảo vệ nhiệt (\(t)°C): Đã tự hạ Turbo → Smart Mode!")
                }
            }
        }

        // Built-in 2-in-1 / PowerBank battery (Tag 0x13 total, 0x14 current, 0x12 mode) & Tag 0x1A screen awake
        if let capTot = registers[0x13], capTot > 0, let capCur = registers[0x14] {
            builtInBatteryTotal = capTot
            builtInBatteryCurrent = capCur
            builtInBatteryPct = max(0, min(100, Int((Double(capCur) / Double(capTot) * 100.0).rounded())))
        } else {
            builtInBatteryPct = nil
        }
        builtInBatteryMode = registers[0x12].map { Int($0) }
        if let scr = registers[0x1A] { chargerScreenAwake = (scr == 1) }

        // Power Cap / Wattage Budget Guard
        if powerCapWatts > 0 && sumW > Double(powerCapWatts) {
            powerCapExceeded = true
            let start = powerCapOverSince ?? now
            powerCapOverSince = start
            if now.timeIntervalSince(start) >= 4.0 && now.timeIntervalSince(lastPowerCapActionDate) > 45.0 {
                lastPowerCapActionDate = now
                addPdEvent(tag: "CAP", message: String(format: "Vượt giới hạn %dW (đang %.1fW)", powerCapWatts, sumW), severity: "warn")
                sendLocalNotification(title: "Vượt giới hạn công suất \(powerCapWatts)W", body: String(format: "Tổng công suất đang là %.1fW.", sumW))
                if currentMode == .turbo {
                    switchMode(.smart)
                    showToast("Power Cap \(powerCapWatts)W: Tự hạ Turbo → Smart Mode!")
                } else {
                    showToast(String(format: "Cảnh báo Power Cap: Đang dùng %.1fW > %dW!", sumW, powerCapWatts))
                }
            }
        } else {
            powerCapOverSince = nil
            powerCapExceeded = false
        }

        let hasAny = profile.ports.contains { registers[$0.vTag(for: profile)] != nil }
        if hasAny {
            totalSparkline.append(sumW)
            if totalSparkline.count > 40 { totalSparkline.removeFirst() }
        }

        if let rawMode = registers[1], let m = ChargerMode(rawValue: Int(rawMode)) {
            if let oldM = currentMode, oldM != m {
                addPdEvent(tag: "MODE", message: "Chuyển sang \(m.title)", severity: "info")
            }
            currentMode = m
            if pendingMode == m { pendingMode = nil; pendingModeWorkItem?.cancel() }
        }

        if hasAny {
            if let last = history.last, now.timeIntervalSince(last.timestamp) < 0.45 {
                // throttle
            } else {
                history.append(TelemetrySample(
                    timestamp: now, totalW: sumW,
                    c1W: ports[.c1]?.powerW ?? 0, c2W: ports[.c2]?.powerW ?? 0, c3W: ports[.c3]?.powerW ?? 0, aW: ports[.a]?.powerW ?? 0,
                    v1: ports[.c1]?.voltageV ?? 0, i1: ports[.c1]?.currentA ?? 0,
                    v2: ports[.c2]?.voltageV ?? 0, i2: ports[.c2]?.currentA ?? 0,
                    v3: ports[.c3]?.voltageV ?? 0, i3: ports[.c3]?.currentA ?? 0,
                    va: ports[.a]?.voltageV ?? 0, ia: ports[.a]?.currentA ?? 0,
                    tempC: temperatureC, mode: currentMode
                ))
                if history.count > 7200 { history.removeFirst() }
            }
        }
    }

    private func appendLog(isTX: Bool, cmd: UInt8, payload: Data, note: String) {
        frameLogs.insert(FrameLogEntry(timeText: timeFormatter.string(from: Date()), isTX: isTX, cmd: cmd, length: payload.count, hexPreview: AOHIProtocol.toHex(payload), note: note), at: 0)
        if frameLogs.count > 30 { frameLogs.removeLast() }
    }

    func showToast(_ message: String) {
        toastMessage = message
        toastWorkItem?.cancel()
        let item = DispatchWorkItem { [weak self] in withAnimation { self?.toastMessage = nil } }
        toastWorkItem = item
        DispatchQueue.main.asyncAfter(deadline: .now() + 4.2, execute: item)
    }

    private func updateIdleTimer() {
        UIApplication.shared.isIdleTimerDisabled = isDeskModeActive || (connectionState.isConnected && keepScreenAwake && !ecoMode)
    }

    private func requestNotificationPermission() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
    }

    func sendTestWebhookAlert() {
        let token = telegramBotToken.trimmingCharacters(in: .whitespacesAndNewlines)
        let wh = webhookUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        if token.isEmpty && wh.isEmpty {
            showToast(tr("Hãy nhập Telegram Bot Token + Chat ID hoặc Webhook URL trước.", "Enter Telegram Bot Token + Chat ID or a Webhook URL first."))
            return
        }
        let tempStr = temperatureC.map { "\($0)°C" } ?? "--°C"
        let body = String(format: "Kết nối thử nghiệm thành công! %.1fW · %.2f Wh · %@", totalWatts, totalWh, tempStr)
        dispatchExternalAlert(title: "AOHI Monitor Test (\(profile.rawValue))", body: body, eventTag: "test", force: true)
    }

    private func dispatchExternalAlert(title: String, body: String, eventTag: String, force: Bool = false) {
        guard force || webhookPushEnabled else { return }
        let token = telegramBotToken.trimmingCharacters(in: .whitespacesAndNewlines)
        let chat = telegramChatId.trimmingCharacters(in: .whitespacesAndNewlines)
        let wh = webhookUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !token.isEmpty || !wh.isEmpty else { return }

        if !token.isEmpty && !chat.isEmpty, let url = URL(string: "https://api.telegram.org/bot\(token)/sendMessage") {
            let payload: [String: Any] = ["chat_id": chat, "text": "⚡ \(title)\n\(body)"]
            postJSON(to: url, body: payload, label: "Telegram", showResultToast: force)
        }
        if (wh.hasPrefix("http://") || wh.hasPrefix("https://")), let url = URL(string: wh) {
            var portsDict: [String: Any] = [:]
            for p in profile.ports {
                let r = ports[p]
                portsDict[p.shortLabel] = ["v": r?.voltageV ?? 0, "a": r?.currentA ?? 0, "w": r?.powerW ?? 0, "wh": r?.energyWh ?? 0]
            }
            let payload: [String: Any] = [
                "app": "AOHI Monitor",
                "version": "7.4.0",
                "event": eventTag,
                "title": title,
                "body": body,
                "model": profile.rawValue,
                "totalWatts": totalWatts,
                "totalWh": totalWh,
                "tempC": temperatureC as Any,
                "ports": portsDict,
                "timestamp": Int(Date().timeIntervalSince1970 * 1000)
            ]
            postJSON(to: url, body: payload, label: "Webhook", showResultToast: force)
        }
    }

    private func postJSON(to url: URL, body: [String: Any], label: String, showResultToast: Bool) {
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 7.0
        req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        URLSession.shared.dataTask(with: req) { [weak self] _, resp, err in
            let status: String
            if let err = err {
                status = "\(label) lỗi: \(err.localizedDescription)"
            } else if let http = resp as? HTTPURLResponse {
                status = (200...299).contains(http.statusCode) ? "\(label) OK (\(http.statusCode))" : "\(label) HTTP \(http.statusCode)"
            } else {
                status = "\(label) hoàn tất"
            }
            DispatchQueue.main.async {
                guard let self = self else { return }
                self.lastWebhookStatus = "\(self.csvTimeFormatter.string(from: Date())) · \(status)"
                if showResultToast { self.showToast(status) }
            }
        }.resume()
    }

    private func sendLocalNotification(title: String, body: String) {
        dispatchExternalAlert(title: title, body: body, eventTag: "alert")
        if quietHoursEnabled {
            let h = Calendar.current.component(.hour, from: Date())
            if h >= 22 || h < 7 { return }
        }
        UINotificationFeedbackGenerator().notificationOccurred(.warning)
        let content = UNMutableNotificationContent()
        content.title = title; content.body = body; content.sound = .default
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: UUID().uuidString, content: content, trigger: nil))
    }
}

extension AOHIBLEManager: CBCentralManagerDelegate {
    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        switch central.state {
        case .poweredOn:
            if case .bluetoothUnavailable = connectionState {
                connectionState = .idle
                statusMessage = "Bluetooth đã sẵn sàng. Bấm Kết nối để tìm củ sạc."
            }
            if autoConnectEnabled && !didAttemptAutoConnect && connectionState == .idle {
                didAttemptAutoConnect = true
                tryAutoConnectSavedCharger()
            }
        case .poweredOff:
            connectionState = .bluetoothUnavailable("Bluetooth đang tắt")
            statusMessage = "Hãy bật Bluetooth trong Trung tâm điều khiển."
        case .unauthorized:
            connectionState = .bluetoothUnavailable("Chưa cấp quyền Bluetooth")
            statusMessage = "Vào Cài đặt → AOHI Monitor để bật quyền Bluetooth."
        case .unsupported:
            connectionState = .bluetoothUnavailable("Không hỗ trợ BLE")
            statusMessage = "Thiết bị này không hỗ trợ Bluetooth Low Energy."
        default: break
        }
    }

    func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral, advertisementData: [String: Any], rssi RSSI: NSNumber) {
        let advName = (advertisementData[CBAdvertisementDataLocalNameKey] as? String) ?? peripheral.name ?? ""
        let services = (advertisementData[CBAdvertisementDataServiceUUIDsKey] as? [CBUUID]) ?? []
        let upper = advName.uppercased()
        guard upper.hasPrefix("AOC-") || upper.hasPrefix("AOHI") || services.contains(AOHIConstants.serviceUUID) else { return }
        let displayName = advName.isEmpty ? "AOHI Charger" : advName
        if let idx = discovered.firstIndex(where: { $0.id == peripheral.identifier }) {
            discovered[idx].name = displayName; discovered[idx].rssi = RSSI.intValue
        } else {
            discovered.append(DiscoveredCharger(id: peripheral.identifier, peripheral: peripheral, name: displayName, rssi: RSSI.intValue))
        }
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        statusMessage = "Đã nối GATT, đang quét dịch vụ BLE…"
        rxCharacteristic = nil
        txCharacteristic = nil
        peripheral.delegate = self
        peripheral.discoverServices(nil)
    }

    func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        statusMessage = "Kết nối thất bại: \(error?.localizedDescription ?? "không rõ")"
        connectionState = .idle; syncModeBadge = "Lỗi"
    }

    func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        stopWatchdog(); rxCharacteristic = nil; txCharacteristic = nil; parser.reset(); updateIdleTimer()
        if wantReconnect {
            connectionState = .reconnecting; syncModeBadge = "Đang nối lại"
            statusMessage = "Mất kết nối — CoreBluetooth đang tự nối lại…"
            central.connect(peripheral, options: nil)
        } else {
            connectionState = .idle; syncModeBadge = "Đã ngắt"; updateRateHz = 0
        }
    }
}

extension AOHIBLEManager: CBPeripheralDelegate {
    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        if let error = error { statusMessage = "Lỗi dịch vụ: \(error.localizedDescription)"; return }
        guard let services = peripheral.services, !services.isEmpty else {
            statusMessage = "Không tìm thấy dịch vụ BLE nào."; disconnect(); return
        }
        // Prioritize standard 0xFFFF service first, then scan all services for RX/TX characteristics
        let ordered = services.sorted { ($0.uuid == AOHIConstants.serviceUUID ? 0 : 1) < ($1.uuid == AOHIConstants.serviceUUID ? 0 : 1) }
        for svc in ordered {
            peripheral.discoverCharacteristics([AOHIConstants.rxCharUUID, AOHIConstants.txCharUUID], for: svc)
        }
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        if let error = error { statusMessage = "Lỗi characteristic: \(error.localizedDescription)"; return }
        let wasReady = (rxCharacteristic != nil && txCharacteristic != nil)
        for c in (service.characteristics ?? []) {
            if c.uuid == AOHIConstants.rxCharUUID { rxCharacteristic = c }
            if c.uuid == AOHIConstants.txCharUUID { txCharacteristic = c }
        }
        guard !wasReady, let rx = rxCharacteristic, txCharacteristic != nil else { return }
        parser.reset(); seq = 0; pollInFlight = false; lastTelemetryTick = nil; lastCmd6RxDate = .distantPast
        peripheral.setNotifyValue(true, for: rx)
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateNotificationStateFor characteristic: CBCharacteristic, error: Error?) {
        if let error = error { statusMessage = "Không bật được Notify: \(error.localizedDescription)"; return }
        guard characteristic.isNotifying else { return }
        let name = peripheral.name ?? "AOHI Charger"
        connectionState = .connected(name)
        statusMessage = "Đã kết nối: \(name)"
        syncModeBadge = "Đang đồng bộ"
        updateIdleTimer()
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        sendFrame(cmd: 1); sendFrame(cmd: 4); sendFrame(cmd: 2); sendFrame(cmd: 3)
        startWatchdog()
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard error == nil, let data = characteristic.value else { return }
        parser.push(data)
    }
}

// MARK: - v7.0.0 Pro Features (Safety Lock, Voice TTS, Stage, Doctor, Resistance, Rules, PNG Card)
extension AOHIBLEManager {
    func toggleSafetyLock() {
        safetyLocked.toggle()
        showToast(safetyLocked ? "Đã bật Khóa an toàn (chống chạm nhầm)." : "Đã mở Khóa an toàn.")
    }

    private func voiceProfileDisplayLabel(_ profile: String) -> String {
        switch profile {
        case "google_hd": return "Chị Google HD (Mạng · Tự nhiên)"
        case "male_warm": return "Nam Trầm (Ấm · Đĩnh đạc)"
        case "female_north": return "Nữ Miền Bắc (Sáng · Rõ)"
        case "female_soft": return "Nữ Dịu Nhẹ (Êm · Chậm rãi)"
        default: return "Giọng hệ thống iOS"
        }
    }

    func selectVoiceProfile(_ profile: String) {
        voiceProfile = profile
        speakAlert("Xin chào, đây là giọng đọc mới của bộ sạc A O H I.", force: true)
    }

    private func rankedViVoices() -> [AVSpeechSynthesisVoice] {
        AVSpeechSynthesisVoice.speechVoices()
            .filter { $0.language.lowercased().hasPrefix("vi") }
            .sorted { a, b in
                if a.quality.rawValue != b.quality.rawValue { return a.quality.rawValue > b.quality.rawValue }
                return a.name < b.name
            }
    }

    func refreshAvailableViVoices() {
        let voices = rankedViVoices()
        availableViVoices = voices.map { v in
            let qLabel: String
            switch v.quality.rawValue {
            case 3: qLabel = "Cao cấp"
            case 2: qLabel = "Nâng cao"
            default: qLabel = "Chuẩn"
            }
            return (id: v.identifier, label: "\(v.name) (\(qLabel))")
        }
        if voiceProfile == "custom" {
            let picked = voices.first(where: { $0.identifier == voiceIdentifier }) ?? voices.first
            if let p = picked {
                let qLabel = p.quality.rawValue >= 3 ? "Cao cấp" : (p.quality.rawValue == 2 ? "Nâng cao" : "Chuẩn")
                activeVoiceLabel = "Đang dùng: \(p.name) (\(qLabel))"
            } else {
                activeVoiceLabel = "Tiếng Việt mặc định iOS"
            }
        } else {
            activeVoiceLabel = "Đang dùng: \(voiceProfileDisplayLabel(voiceProfile))"
        }
    }

    private func normalizeViSpeech(_ text: String) -> String {
        var s = text
        let rules: [(String, String)] = [
            ("AOHI\\s*Monitor", "Bộ sạc A O H I"),
            ("\\bAOHI\\b", "A O H I"),
            ("\\bUSB-C([123])\\b", "cổng C $1"),
            ("\\bUSB-A\\b", "cổng U S B A"),
            ("\\bC([123])\\b", "cổng C $1"),
            ("(\\d+(?:[.,]\\d+)?)\\s*°\\s*C\\b", "$1 độ Xê"),
            ("(\\d+(?:[.,]\\d+)?)\\s*Wh\\b", "$1 oát giờ"),
            ("(\\d+(?:[.,]\\d+)?)\\s*W\\b", "$1 oát"),
            ("(\\d+(?:[.,]\\d+)?)\\s*%", "$1 phần trăm"),
            ("\\bSmart\\s*Mode\\b", "chế độ Thông minh"),
            ("\\bTurbo\\s*Mode\\b", "chế độ Tăng tốc"),
            ("\\bCustom\\s*Mode\\b", "chế độ Tùy chỉnh"),
            ("\\bSmart\\b", "Thông minh"),
            ("\\bTurbo\\b", "Tăng tốc"),
            ("\\bAuto\\s*Cut-?off\\b", "tự ngắt nguồn")
        ]
        for (pat, rep) in rules {
            if let rx = try? NSRegularExpression(pattern: pat, options: [.caseInsensitive]) {
                let range = NSRange(s.startIndex..<s.endIndex, in: s)
                s = rx.stringByReplacingMatches(in: s, options: [], range: range, withTemplate: rep)
            }
        }
        s = s.replacingOccurrences(of: "→", with: " sang ")
             .replacingOccurrences(of: "≥", with: " từ ")
             .replacingOccurrences(of: "≤", with: " tối đa ")
             .replacingOccurrences(of: "<", with: " dưới ")
             .replacingOccurrences(of: ">", with: " trên ")
        return s.components(separatedBy: .whitespacesAndNewlines).filter { !$0.isEmpty }.joined(separator: " ")
    }

    private func configureSpokenAudioSession() {
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .spokenAudio, options: [.duckOthers, .mixWithOthers])
            try session.setActive(true)
        } catch {}
    }

    private func speakWithAppleTts(_ spoken: String) {
        configureSpokenAudioSession()
        voicePlayer?.stop()
        voicePlayer = nil
        let u = AVSpeechUtterance(string: spoken)
        var rate = max(0.35, min(0.62, voiceRate))
        var pitch: Float = 1.0
        if isEn {
            u.voice = AVSpeechSynthesisVoice(language: "en-US")
        } else {
            let voices = rankedViVoices()
            u.voice = voices.first(where: { $0.identifier == voiceIdentifier })
                ?? voices.first
                ?? AVSpeechSynthesisVoice(language: "vi-VN")
            switch voiceProfile {
            case "male_warm":
                pitch = 0.78
                rate = max(0.35, rate - 0.03)
            case "female_north":
                pitch = 1.06
            case "female_soft":
                pitch = 1.14
                rate = max(0.35, rate - 0.05)
            default:
                pitch = 1.0
            }
        }
        u.rate = rate
        u.pitchMultiplier = pitch
        u.volume = 1.0
        if speechSynth.isSpeaking { speechSynth.stopSpeaking(at: .immediate) }
        speechSynth.speak(u)
    }

    func speakAlert(_ text: String, force: Bool = false) {
        guard force || voiceAlertsEnabled else { return }
        if !force && quietHoursEnabled {
            let hr = Calendar.current.component(.hour, from: Date())
            if hr >= 22 || hr < 7 { return }
        }
        let spoken = isEn ? text : normalizeViSpeech(text)

        if !isEn && voiceProfile == "google_hd" {
            let snippet = String(spoken.prefix(180))
            if let encoded = snippet.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed),
               let url = URL(string: "https://translate.google.com/translate_tts?ie=UTF-8&client=tw-ob&tl=vi&q=\(encoded)") {
                var req = URLRequest(url: url)
                req.timeoutInterval = 3.5
                req.setValue("Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15", forHTTPHeaderField: "User-Agent")
                let rateFactor: Float = max(0.82, min(1.25, 0.95 + (voiceRate - 0.47) * 2.5))
                URLSession.shared.dataTask(with: req) { [weak self] data, resp, err in
                    guard let self = self else { return }
                    let httpOk = (resp as? HTTPURLResponse)?.statusCode == 200
                    if err == nil, httpOk, let audioData = data, audioData.count > 512 {
                        DispatchQueue.main.async {
                            do {
                                self.configureSpokenAudioSession()
                                if self.speechSynth.isSpeaking { self.speechSynth.stopSpeaking(at: .immediate) }
                                self.voicePlayer?.stop()
                                let player = try AVAudioPlayer(data: audioData)
                                player.enableRate = true
                                player.rate = rateFactor
                                player.volume = 1.0
                                player.prepareToPlay()
                                self.voicePlayer = player
                                if !player.play() {
                                    self.speakWithAppleTts(spoken)
                                }
                            } catch {
                                self.speakWithAppleTts(spoken)
                            }
                        }
                    } else {
                        DispatchQueue.main.async { self.speakWithAppleTts(spoken) }
                    }
                }.resume()
                return
            }
        }

        speakWithAppleTts(spoken)
    }

    func addChartMarker(_ label: String) {
        let clean = String(label.trimmingCharacters(in: .whitespacesAndNewlines).prefix(22))
        guard !clean.isEmpty else { return }
        let ts = history.last?.timestamp ?? Date()
        chartMarkers.append((ts, clean))
        if chartMarkers.count > 40 { chartMarkers.removeFirst() }
        showToast("Đã gắn mốc \"\(clean)\" lên biểu đồ.")
    }

    func addAutoRule(cond: String, threshold: Int, action: String) {
        autoRules.append(AutoRuleItem(id: UUID(), cond: cond, threshold: threshold, action: action))
        if let d = try? JSONEncoder().encode(autoRules) { UserDefaults.standard.set(d, forKey: "aohi_auto_rules_v7") }
        showToast("Đã thêm quy tắc tự động!")
    }

    func deleteAutoRule(id: UUID) {
        autoRules.removeAll { $0.id == id }
        if let d = try? JSONEncoder().encode(autoRules) { UserDefaults.standard.set(d, forKey: "aohi_auto_rules_v7") }
    }

    func chargingStage(for port: PortID) -> (String, Int)? {
        guard let r = ports[port], r.powerW > 0.5 else { return nil }
        if r.powerW < 5.0 { return ("Trickle · Nhỏ giọt", 2) }
        if r.peakW > 18.0 && r.powerW < r.peakW * 0.72 { return ("CV · Bão hòa pin", 1) }
        if r.sparkline.count >= 12 {
            let h = r.sparkline.suffix(12).prefix(6).reduce(0, +) / 6.0
            let t = r.sparkline.suffix(6).reduce(0, +) / 6.0
            if h > 15.0 && t < h * 0.88 { return ("CV · Giảm dòng", 1) }
        }
        return ("CC · Sạc nhanh", 0)
    }

    func slowChargeAdvice(for port: PortID) -> String? {
        guard let r = ports[port], r.powerW > 0.5, r.activeSec > 8 else { return nil }
        let nm = portLabels[port] ?? ""
        let expected: Double
        if nm.localizedCaseInsensitiveContains("MacBook") { expected = 45 }
        else if nm.localizedCaseInsensitiveContains("Laptop") { expected = 35 }
        else if nm.localizedCaseInsensitiveContains("iPad") { expected = 20 }
        else if nm.localizedCaseInsensitiveContains("Android") { expected = 18 }
        else if nm.localizedCaseInsensitiveContains("iPhone") { expected = 15 }
        else { return nil }
        guard r.powerW < expected * 0.65 else { return nil }
        let reason = r.voltageV < 6.0 ? "điện áp đang ở 5V — kiểm tra lại dây cáp" : "có thể đang chia tải hoặc pin đã >80%"
        return String(format: "Bác sĩ sạc chậm: %@ chỉ kéo %.1fW (< %.0fW) — %@.", nm, r.powerW, expected, reason)
    }

    func cableResistanceSummary(for port: PortID) -> String {
        guard let r = ports[port], r.powerW > 0.5, r.currentA > 0.2 else { return "Nội trở ước tính: chờ có tải" }
        let vr = r.voltageRing
        let ripple = vr.count >= 4 ? ((vr.max() ?? 0) - (vr.min() ?? 0)) : 0
        let mOhm = max(45, min(420, Int(((ripple / max(0.5, r.currentA)) * 1000.0 + 65.0).rounded())))
        let lossW = r.currentA * r.currentA * (Double(mOhm) / 1000.0)
        let grade = mOhm <= 120 ? "Rất tốt" : (mOhm <= 240 ? "Tốt" : "Nội trở cao")
        return String(format: "Ước tính nội trở ~%d mΩ (%@) · Hao phí ~%.2fW", mOhm, grade, lossW)
    }

    func applySmartDeviceProfile(name: String, wh: Double, for port: PortID) {
        setPortLabel(port, text: name)
        setPortBatteryCapacity(port, wh: wh)
        let isLaptop = name.localizedCaseInsensitiveContains("MacBook") || name.localizedCaseInsensitiveContains("Laptop")
        let tgt = (name.localizedCaseInsensitiveContains("iPhone") || name.localizedCaseInsensitiveContains("Android") || name.localizedCaseInsensitiveContains("iPad")) ? 80 : 0
        setPortAutoCutoff(port, enabled: !isLaptop)
        setPortTargetPercent(port, percent: tgt)
        let note = tgt > 0 ? "Tự ngắt +\(tgt)%" : (!isLaptop ? "Tự ngắt đầy" : "Sạc liên tục")
        showToast("Hồ sơ \(port.shortLabel) · \(name): \(Int(wh))Wh · \(note)")
    }

    func renderReportPNG() -> UIImage {
        let rep = computeSessionReport()
        let size = CGSize(width: 900, height: 1200)
        let renderer = UIGraphicsImageRenderer(size: size)
        return renderer.image { ctx in
            let cg = ctx.cgContext
            UIColor(red: 0.035, green: 0.039, blue: 0.051, alpha: 1).setFill()
            cg.fill(CGRect(origin: .zero, size: size))

            let card = UIBezierPath(roundedRect: CGRect(x: 42, y: 42, width: 816, height: 1116), cornerRadius: 36)
            UIColor(red: 0.071, green: 0.078, blue: 0.098, alpha: 1).setFill()
            card.fill()
            UIColor.white.withAlphaComponent(0.1).setStroke()
            card.lineWidth = 2; card.stroke()

            let gold = UIColor(red: 0.910, green: 0.710, blue: 0.298, alpha: 1)
            let muted = UIColor(red: 0.624, green: 0.655, blue: 0.722, alpha: 1)
            let ok = UIColor(red: 0.204, green: 0.827, blue: 0.600, alpha: 1)

            ("AOHI MONITOR PRO" as NSString).draw(at: CGPoint(x: 88, y: 92), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 26), .foregroundColor: gold])
            ("\(profile.title) · v7.0.0" as NSString).draw(at: CGPoint(x: 88, y: 132), withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 20, weight: .medium), .foregroundColor: muted])

            let badge = UIBezierPath(roundedRect: CGRect(x: 700, y: 88, width: 110, height: 72), cornerRadius: 20)
            ok.withAlphaComponent(0.15).setFill(); badge.fill()
            (rep.grade as NSString).draw(at: CGPoint(x: 730, y: 102), withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 36, weight: .bold), .foregroundColor: ok])

            ("CÔNG SUẤT ĐỈNH PHIÊN" as NSString).draw(at: CGPoint(x: 88, y: 214), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 18), .foregroundColor: muted])
            (String(format: "%.1f W", peakWatts) as NSString).draw(at: CGPoint(x: 88, y: 248), withAttributes: [.font: UIFont.systemFont(ofSize: 92, weight: .light), .foregroundColor: UIColor.white])

            let kpis = [("ĐIỆN NĂNG", String(format: "%.2f Wh", totalWh)), ("CHI PHÍ", formattedCost(wh: totalWh)), ("ĐỈNH NHIỆT", rep.maxTempC.map { "\($0) °C" } ?? "--°C")]
            for (i, item) in kpis.enumerated() {
                let x = CGFloat(88 + i * 246)
                let box = UIBezierPath(roundedRect: CGRect(x: x, y: 404, width: 228, height: 114), cornerRadius: 20)
                UIColor(red: 0.094, green: 0.106, blue: 0.133, alpha: 1).setFill(); box.fill()
                (item.0 as NSString).draw(at: CGPoint(x: x + 20, y: 424), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 16), .foregroundColor: muted])
                (item.1 as NSString).draw(at: CGPoint(x: x + 20, y: 462), withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 28, weight: .semibold), .foregroundColor: UIColor.white])
            }

            let chartBox = UIBezierPath(roundedRect: CGRect(x: 88, y: 552, width: 724, height: 290), cornerRadius: 22)
            UIColor(red: 0.051, green: 0.059, blue: 0.078, alpha: 1).setFill(); chartBox.fill()
            ("ĐƯỜNG CONG CÔNG SUẤT" as NSString).draw(at: CGPoint(x: 114, y: 572), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 16), .foregroundColor: muted])
            let pts = history.count >= 2 ? history.map { $0.totalW } : [0.0, peakWatts]
            let hi = max(20.0, pts.max() ?? 20.0) * 1.15
            let line = UIBezierPath()
            for (idx, v) in pts.enumerated() {
                let px = 114 + (CGFloat(idx) / CGFloat(max(1, pts.count - 1))) * 672
                let py = 808 - CGFloat(v / hi) * 190
                if idx == 0 { line.move(to: CGPoint(x: px, y: py)) } else { line.addLine(to: CGPoint(x: px, y: py)) }
            }
            gold.setStroke(); line.lineWidth = 4; line.stroke()

            ("TỔNG KẾT CÁC CỔNG" as NSString).draw(at: CGPoint(x: 88, y: 874), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 18), .foregroundColor: muted])
            for (idx, p) in profile.ports.enumerated() {
                let y = CGFloat(920 + idx * 46)
                let r = ports[p]
                let nm = (portLabels[p]?.isEmpty == false) ? portLabels[p]! : p.label
                (p.shortLabel as NSString).draw(at: CGPoint(x: 88, y: y), withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 20, weight: .bold), .foregroundColor: gold])
                (nm as NSString).draw(at: CGPoint(x: 154, y: y), withAttributes: [.font: UIFont.systemFont(ofSize: 20, weight: .medium), .foregroundColor: UIColor.white])
                let stat = String(format: "Đỉnh %.1fW · %.2f Wh", r?.peakW ?? 0, r?.energyWh ?? 0)
                (stat as NSString).draw(at: CGPoint(x: 520, y: y), withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 19, weight: .medium), .foregroundColor: muted])
            }
        }
    }
}

// MARK: - v7.1.0 Standby Screen Image (190x190 GIF89a OTA) & Tag 0x1A Keep Charger Screen On
extension AOHIBLEManager {
    func setChargerScreenAwake(_ enabled: Bool) {
        let v: UInt8 = enabled ? 1 : 0
        if connectionState == .demo {
            chargerScreenAwake = enabled
            registers[0x1A] = UInt64(v)
            showToast("Demo: Màn hình củ sạc \(enabled ? "luôn sáng" : "tự tắt chờ")")
            return
        }
        guard connectionState.isConnected, txCharacteristic != nil else {
            showToast("Hãy kết nối với củ sạc trước.")
            return
        }
        chargerScreenAwake = enabled
        sendFrame(cmd: 5, data: [0x1A, 0x01, v])
        showToast("Đã gửi lệnh giữ màn hình củ sạc: \(enabled ? "BẬT" : "TẮT") (Tag 0x1A)")
    }

    func setOtaStudioOptions(brightnessPct: Int? = nil, delayCs: Int? = nil, paceMs: Int? = nil) {
        if let b = brightnessPct { otaBrightnessPct = max(-40, min(40, b)) }
        if let d = delayCs { otaDelayCs = max(3, min(30, d)) }
        if let p = paceMs { otaPaceMs = max(15, min(120, p)) }
    }

    func exportPreparedGifFile(ext: String) -> URL? {
        guard let raw = preparedGifData, !raw.isEmpty else {
            showToast("Chưa có ảnh chờ 190×190 để xuất file.")
            return nil
        }
        let cleanExt = (ext == "bin") ? "bin" : "gif"
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("aohi-standby-190x190.\(cleanExt)")
        do {
            try raw.write(to: url, options: .atomic)
            showToast("Đã xuất tệp .\(cleanExt) (190×190 · \(String(format: "%.1f", Double(raw.count) / 1024.0)) KiB)")
            return url
        } catch {
            showToast("Lỗi xuất file: \(error.localizedDescription)")
            return nil
        }
    }

    func preparePresetStandby(kind: String, customText: String) {
        let maxW = Int(profile.maxWatts)
        let bright = otaBrightnessPct
        let delay = otaDelayCs
        DispatchQueue.global(qos: .userInitiated).async {
            let frames = GifStandbyEncoder.generateAnimatedPresetImages(kind: kind, customText: customText, maxWatts: maxW, frameCount: 16)
            let gif = GifStandbyEncoder.encodeImagesToGif89a(frames, delayCs: delay, brightnessPct: bright)
            let dur = max(0.4, Double(frames.count) * Double(delay) / 100.0)
            let preview = UIImage.animatedImage(with: frames, duration: dur) ?? frames.first
            let chunks = (gif.count + 4 + 127) / 128
            DispatchQueue.main.async {
                self.preparedGifData = gif
                self.otaPreviewImage = preview
                self.otaLabel = "Mẫu động \(kind.uppercased()) (16f)"
                self.otaSizeBytes = gif.count
                self.otaProgress = 0
                self.otaStatusText = String(format: "Sẵn sàng · %.1f KiB · %d gói (16f · %dms · sáng %+d%%)", Double(gif.count) / 1024.0, chunks, delay * 10, bright)
                self.showToast(String(format: "Đã tạo ảnh chờ động %@ (16 khung · %.1f KiB)", kind.uppercased(), Double(gif.count) / 1024.0))
            }
        }
    }

    // MARK: - v7.2.0 Hardware Port Wattage Cap (Custom Mode), 2-in-1 Mode & Factory Reset (CMD 0x0A)
    func setPortWattCap(_ port: PortID, watts: Double) {
        lastManualControlDate = Date()
        if safetyLocked {
            showToast("Đang bật Khóa an toàn — mở ổ khóa trên cùng để chỉnh công suất cổng.")
            return
        }
        let maxW = Double(port.maxWatts(for: profile))
        let clampedW = min(maxW, max(5.0, watts))
        let val10 = UInt32((clampedW * 10.0).rounded())
        let capTag = port.capTag(for: profile)
        let tagHex = String(format: "0x%02X", capTag)

        if connectionState == .demo {
            currentMode = .custom
            portCapWatts[port] = clampedW
            registers[1] = 3
            registers[capTag] = UInt64(val10)
            showToast("Demo: Đã giới hạn \(port.label) tối đa \(Int(clampedW))W (\(tagHex))")
            return
        }
        guard connectionState.isConnected, txCharacteristic != nil else {
            showToast("Hãy kết nối với củ sạc trước khi đặt giới hạn công suất.")
            return
        }
        let payload: [UInt8] = [
            0x01, 0x01, 0x03,
            capTag, 0x04,
            UInt8((val10 >> 24) & 0xFF),
            UInt8((val10 >> 16) & 0xFF),
            UInt8((val10 >> 8) & 0xFF),
            UInt8(val10 & 0xFF)
        ]
        sendFrame(cmd: 5, data: payload)
        pendingMode = .custom
        portCapWatts[port] = clampedW
        addPdEvent(tag: "CUSTOM", message: "Đặt giới hạn \(port.label) = \(Int(clampedW))W (\(tagHex))", severity: "info")
        showToast("Đã gửi giới hạn \(port.label) = \(Int(clampedW))W (Custom Mode · \(tagHex))")
    }

    // MARK: - v7.4.0 Multi-Port Custom Mode Presets & Cable Vault
    func applyCustomWattPreset(_ caps: [PortID: Int], label: String) {
        lastManualControlDate = Date()
        if safetyLocked {
            showToast("Đang bật Khóa an toàn — mở ổ khóa trên cùng để áp dụng Preset.")
            return
        }
        var payload: [UInt8] = [0x01, 0x01, 0x03]
        var appliedParts: [String] = []
        var clampedMap: [PortID: Double] = [:]

        for p in profile.ports {
            let maxW = p.maxWatts(for: profile)
            let reqW = caps[p] ?? Int(portCapWatts[p] ?? Double(maxW))
            let cw = max(5, min(maxW, reqW))
            let val10 = UInt32(cw * 10)
            let capTag = p.capTag(for: profile)
            payload.append(contentsOf: [
                capTag, 0x04,
                UInt8((val10 >> 24) & 0xFF),
                UInt8((val10 >> 16) & 0xFF),
                UInt8((val10 >> 8) & 0xFF),
                UInt8(val10 & 0xFF)
            ])
            clampedMap[p] = Double(cw)
            appliedParts.append("\(p.shortLabel) \(cw)W")
        }

        if connectionState == .demo {
            currentMode = .custom
            registers[1] = 3
            for (p, w) in clampedMap {
                portCapWatts[p] = w
                registers[p.capTag(for: profile)] = UInt64((w * 10.0).rounded())
            }
            showToast("Demo Preset \(label): \(appliedParts.joined(separator: " · "))")
            return
        }
        guard connectionState.isConnected, txCharacteristic != nil else {
            showToast("Hãy kết nối với củ sạc (hoặc bật Demo) trước khi áp dụng Preset.")
            return
        }
        sendFrame(cmd: 5, data: payload)
        pendingMode = .custom
        for (p, w) in clampedMap { portCapWatts[p] = w }
        addPdEvent(tag: "CUSTOM", message: "Preset \(label): \(appliedParts.joined(separator: " · "))", severity: "ok")
        showToast("Đã áp dụng Preset \(label) (\(appliedParts.joined(separator: " · ")))")
    }

    func saveCurrentCustomWattPreset() {
        var dict: [String: Int] = [:]
        for p in profile.ports {
            dict[p.rawValue] = Int((portCapWatts[p] ?? Double(p.maxWatts(for: profile))).rounded())
        }
        if let data = try? JSONEncoder().encode(dict) {
            UserDefaults.standard.set(data, forKey: "aohi_my_custom_preset_v1")
            hasSavedCustomPreset = true
            let summary = profile.ports.map { "\($0.shortLabel) \(dict[$0.rawValue] ?? $0.maxWatts(for: profile))W" }.joined(separator: " · ")
            showToast("Đã lưu Preset 'Của tôi': \(summary)")
        }
    }

    func applySavedCustomWattPreset() {
        guard let data = UserDefaults.standard.data(forKey: "aohi_my_custom_preset_v1"),
              let dict = try? JSONDecoder().decode([String: Int].self, from: data) else {
            showToast("Chưa có Preset 'Của tôi' — bấm '+ Lưu' để lưu cấu hình hiện tại.")
            return
        }
        var caps: [PortID: Int] = [:]
        for (k, v) in dict {
            if let pid = PortID(rawValue: k) { caps[pid] = v }
        }
        applyCustomWattPreset(caps, label: "Của tôi")
    }

    func saveBenchCableToVault(slot: String, customName: String) {
        let res = (slot == "A") ? benchSlotA : benchSlotB
        guard let r = res else {
            showToast("Chưa có dữ liệu đo của Cáp \(slot) để lưu.")
            return
        }
        let trimmed = customName.trimmingCharacters(in: .whitespacesAndNewlines)
        let name = trimmed.isEmpty ? "Cáp \(slot) · \(r.grade)" : String(trimmed.prefix(32))
        let rec = SavedCableRecord(
            id: UUID().uuidString,
            name: name,
            avgW: r.avgW,
            peakW: r.peakW,
            rippleV: r.rippleV,
            grade: r.grade,
            score: r.score
        )
        savedCables.removeAll { $0.name.caseInsensitiveCompare(name) == .orderedSame }
        savedCables.append(rec)
        savedCables.sort { $0.score > $1.score }
        if savedCables.count > 20 { savedCables = Array(savedCables.prefix(20)) }
        if let encoded = try? JSONEncoder().encode(savedCables) {
            UserDefaults.standard.set(encoded, forKey: "aohi_cable_vault_v1")
        }
        showToast("Đã lưu \"\(name)\" (\(r.score)/100) vào Sổ xếp hạng cáp!")
    }

    func deleteSavedCable(id: String) {
        savedCables.removeAll { $0.id == id }
        if let encoded = try? JSONEncoder().encode(savedCables) {
            UserDefaults.standard.set(encoded, forKey: "aohi_cable_vault_v1")
        }
        showToast("Đã xóa dây cáp khỏi Sổ xếp hạng.")
    }

    func setPowerBankMode(_ mode: Int) {
        lastManualControlDate = Date()
        if safetyLocked {
            showToast("Đang bật Khóa an toàn — mở ổ khóa để đổi chế độ Pin/Sạc.")
            return
        }
        let m: UInt8 = (mode == 0) ? 0 : 1
        if connectionState == .demo {
            builtInBatteryMode = Int(m)
            registers[0x12] = UInt64(m)
            showToast(m == 0 ? "Demo: Chế độ Pin dự phòng (0x12=0)" : "Demo: Chế độ Củ sạc (0x12=1)")
            return
        }
        guard connectionState.isConnected, txCharacteristic != nil else {
            showToast("Hãy kết nối với củ sạc trước.")
            return
        }
        sendFrame(cmd: 5, data: [0x12, 0x01, m])
        showToast(m == 0 ? "Đã gửi chuyển chế độ Pin dự phòng (Tag 0x12=0)" : "Đã gửi chuyển chế độ Củ sạc (Tag 0x12=1)")
    }

    func factoryResetCharger() {
        lastManualControlDate = Date()
        if safetyLocked {
            showToast("Đang bật Khóa an toàn — mở ổ khóa để khôi phục gốc.")
            return
        }
        if connectionState == .demo {
            currentMode = .smart
            registers[1] = 2
            showToast("Demo: Đã gửi lệnh khôi phục gốc củ sạc (CMD 0x0A)!")
            return
        }
        guard connectionState.isConnected, txCharacteristic != nil else {
            showToast("Hãy kết nối với củ sạc trước khi khôi phục gốc.")
            return
        }
        sendFrame(cmd: 10, data: [])
        showToast("Đã gửi lệnh khôi phục cài đặt gốc phần cứng (CMD 0x0A)…")
    }

    func prepareStandbyFromImage(_ img: UIImage, label: String = "Ảnh thư viện") {
        let bright = otaBrightnessPct
        DispatchQueue.global(qos: .userInitiated).async {
            let cropped = GifStandbyEncoder.cropSquare190(img)
            let gif = GifStandbyEncoder.encodeImageToGif89a(cropped, brightnessPct: bright)
            let chunks = (gif.count + 4 + 127) / 128
            DispatchQueue.main.async {
                self.preparedGifData = gif
                self.otaPreviewImage = cropped
                self.otaLabel = label
                self.otaSizeBytes = gif.count
                self.otaProgress = 0
                self.otaStatusText = String(format: "%@ · %.1f KiB · %d gói (GIF89a · sáng %+d%%)", label, Double(gif.count) / 1024.0, chunks, bright)
                self.showToast(String(format: "Đã cắt & nén ảnh 190×190 (%.1f KiB)!", Double(gif.count) / 1024.0))
            }
        }
    }

    func prepareStandbyFromFileData(_ raw: Data, filename: String) {
        let bright = otaBrightnessPct
        DispatchQueue.global(qos: .userInitiated).async {
            if GifStandbyEncoder.isValid190Gif89a(raw) && bright == 0 {
                let preview = UIImage(data: raw)
                let chunks = (raw.count + 4 + 127) / 128
                DispatchQueue.main.async {
                    self.preparedGifData = raw
                    self.otaPreviewImage = preview
                    self.otaLabel = filename
                    self.otaSizeBytes = raw.count
                    self.otaProgress = 0
                    self.otaStatusText = String(format: "GIF89a chuẩn 190×190 · %.1f KiB · %d gói", Double(raw.count) / 1024.0, chunks)
                    self.showToast("Đã nạp file GIF89a / .bin 190×190 chuẩn phần cứng!")
                }
            } else if let img = UIImage(data: raw) {
                self.prepareStandbyFromImage(img, label: filename)
            } else {
                DispatchQueue.main.async { self.showToast("File không đúng chuẩn GIF89a 190×190 (256 màu GCT, không LCT/interlace).") }
            }
        }
    }

    func cancelStandbyFlash() { otaCancelReq = true }

    func flashStandbyGif(paceMs: Int? = nil) {
        guard let raw = preparedGifData, !raw.isEmpty else {
            showToast("Hãy chọn ảnh hoặc bấm Tạo mẫu ảnh chờ trước.")
            return
        }
        guard !otaBusy else { return }
        guard connectionState == .demo || (connectionState.isConnected && txCharacteristic != nil) else {
            showToast("Hãy kết nối với củ sạc (hoặc bật Demo để thử nghiệm).")
            return
        }

        let isDemo = (connectionState == .demo)
        let effectivePace = max(15, min(120, paceMs ?? otaPaceMs))
        if !isDemo, let p = activePeripheral {
            let maxWrite = p.maximumWriteValueLength(for: .withoutResponse)
            if maxWrite > 0 && maxWrite < 141 {
                showToast("Cảnh báo BLE MTU nhỏ (max write \(maxWrite)B < 141B) — dễ lỗi khi nạp GIF.")
                addPdEvent(tag: "MTU", message: "Max BLE write chỉ đạt \(maxWrite)B (< 141B chuẩn OTA GIF)", severity: "warn")
            }
        }
        let label = otaLabel
        otaCancelReq = false
        otaBusy = true
        otaProgress = 0.02
        otaStatusText = "Đang chuẩn bị nạp ảnh chờ…"

        DispatchQueue.global(qos: .userInitiated).async {
            var sendData = raw
            sendData.append(contentsOf: GifStandbyEncoder.computeGifChecksum32Le(raw))
            let totalChunks = (sendData.count + 127) / 128

            func sendOtaWithRetry(cmd: UInt8, data: [UInt8]) -> Bool {
                for attempt in 1...3 {
                    var ok = false
                    DispatchQueue.main.sync {
                        if self.connectionState.isConnected && self.activePeripheral != nil && self.txCharacteristic != nil {
                            self.sendFrame(cmd: cmd, data: data)
                            ok = true
                        }
                    }
                    if ok { return true }
                    if attempt < 3 { Thread.sleep(forTimeInterval: 0.5) }
                }
                return false
            }

            func finishError(_ msg: String) {
                DispatchQueue.main.async {
                    self.otaBusy = false
                    self.otaProgress = 0
                    self.otaStatusText = "Lỗi nạp ảnh: \(msg)"
                    self.showToast("Lỗi nạp ảnh chờ: \(msg)")
                    self.otaWaitCmd = 0; self.otaWaitSem = nil
                    if self.connectionState.isConnected {
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) {
                            self.sendFrame(cmd: 1); self.sendFrame(cmd: 4)
                        }
                    }
                }
            }

            if isDemo {
                DispatchQueue.main.async { self.otaProgress = 0.08; self.otaStatusText = "Demo: CMD 0x07 xóa Flash…" }
                Thread.sleep(forTimeInterval: 0.6)
                let steps = min(24, totalChunks)
                for i in 1...steps {
                    if self.otaCancelReq { finishError("Đã hủy"); return }
                    let p = 0.08 + (Double(i) / Double(steps)) * 0.88
                    DispatchQueue.main.async { self.otaProgress = p; self.otaStatusText = "Demo: Gửi gói \((i * totalChunks) / steps)/\(totalChunks) (\(effectivePace)ms)…" }
                    Thread.sleep(forTimeInterval: 0.055)
                }
                DispatchQueue.main.async {
                    self.otaBusy = false; self.otaProgress = 1.0
                    self.otaStatusText = "Demo hoàn tất! (\(label))"
                    self.showToast("Mô phỏng nạp ảnh chờ thành công!")
                }
                return
            }

            // Step 1: CMD 0x07 Begin (upgradeType = 0x03, totalSize u32 LE)
            DispatchQueue.main.async { self.otaProgress = 0.04; self.otaStatusText = "Bước 1/3: CMD 0x07 xóa Flash (tối đa 45s)…" }
            let startSem = DispatchSemaphore(value: 0)
            self.otaWaitCmd = 7; self.otaWaitSem = startSem; self.otaWaitStatus = 0xFF
            let startPayload = [UInt8](GifStandbyEncoder.buildStartPayload(sendDataLen: sendData.count))
            guard sendOtaWithRetry(cmd: 7, data: startPayload) else { finishError("Mất kết nối GATT khi gửi CMD 0x07"); return }
            if startSem.wait(timeout: .now() + 45) == .timedOut { finishError("Quá hạn chờ CMD 0x07 (45s)"); return }
            if self.otaWaitStatus != 0 { finishError("Củ sạc từ chối CMD 0x07 (st=\(self.otaWaitStatus))"); return }

            // Step 2: CMD 0x08 Stream 128B chunks with 16B zero padding
            var offset = 0
            var idx = 0
            while offset < sendData.count {
                if self.otaCancelReq { finishError("Đã hủy bởi người dùng"); return }
                let end = min(sendData.count, offset + 128)
                let chunk = sendData.subdata(in: offset..<end)
                let payload = [UInt8](GifStandbyEncoder.buildChunkPayload(offset: offset, chunk: chunk))
                guard sendOtaWithRetry(cmd: 8, data: payload) else { finishError("Mất kết nối GATT ở gói \(idx + 1)/\(totalChunks)"); return }
                if idx % 4 == 0 || end == sendData.count {
                    let p = 0.06 + (Double(idx + 1) / Double(totalChunks)) * 0.88
                    let sentIdx = idx + 1
                    DispatchQueue.main.async { self.otaProgress = p; self.otaStatusText = "Bước 2/3: Đang gửi \(sentIdx)/\(totalChunks) gói (\(effectivePace)ms)…" }
                }
                Thread.sleep(forTimeInterval: Double(effectivePace) / 1000.0)
                offset = end
                idx += 1
            }

            // Step 3: Settle 500ms + CMD 0x09 Finish & Verify checksum
            DispatchQueue.main.async { self.otaProgress = 0.96; self.otaStatusText = "Bước 3/3: CMD 0x09 kiểm tra checksum & lưu ảnh…" }
            Thread.sleep(forTimeInterval: 0.5)
            let endSem = DispatchSemaphore(value: 0)
            self.otaWaitCmd = 9; self.otaWaitSem = endSem; self.otaWaitStatus = 0xFF; self.otaWaitPayload = Data()
            guard sendOtaWithRetry(cmd: 9, data: []) else { finishError("Mất kết nối GATT khi gửi CMD 0x09"); return }
            let endTimeout = max(45.0, Double(totalChunks) * 0.08 + 45.0)
            if endSem.wait(timeout: .now() + endTimeout) == .timedOut { finishError("Quá hạn chờ CMD 0x09"); return }
            let okByte: UInt8 = self.otaWaitPayload.first ?? 0
            if self.otaWaitStatus != 0 || okByte != 1 { finishError("Xác thực ảnh thất bại (st=\(self.otaWaitStatus), code=\(okByte))"); return }

            DispatchQueue.main.async {
                self.otaBusy = false; self.otaProgress = 1.0
                self.otaStatusText = "Đã đổi ảnh chờ thành công! (\(label))"
                self.showToast("Đổi ảnh chờ màn hình củ sạc thành công!")
                self.speakAlert("Đã đổi ảnh chờ màn hình củ sạc thành công.")
                self.addPdEvent(tag: "GIF", message: String(format: "Đã nạp ảnh chờ: %@ (%.1f KiB)", label, Double(raw.count) / 1024.0), severity: "ok")
                self.otaWaitCmd = 0; self.otaWaitSem = nil
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) {
                    self.sendFrame(cmd: 1); self.sendFrame(cmd: 4)
                }
            }
        }
    }
}
