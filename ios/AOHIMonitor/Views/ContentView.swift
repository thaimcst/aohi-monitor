import SwiftUI
import UniformTypeIdentifiers
import UIKit

struct ContentView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @State private var selectedPort: PortID = .c1
    @State private var activeTab: Int = 0
    @State private var showPhotoPicker = false
    @State private var showGifDocPicker = false
    @State private var showGifShareSheet = false
    @State private var gifShareURL: URL? = nil
    @State private var standbySignText = "AOHI PRO"
    @State private var showSettings = false
    @State private var draftPortName = ""
    @State private var showFactoryResetAlert = false
    @State private var capDraftWatts: Double = 65
    @AppStorage("aohi_simple_ui") private var simpleUiMode: Bool = false

    private var activePorts: [PortID] { ble.profile.ports }

    private var hasAnyTelemetry: Bool {
        activePorts.contains { ble.registers[$0.vTag(for: ble.profile)] != nil }
    }

    private let batteryPresets: [(String, Double)] = [
        ("Tai nghe (~5Wh)", 5),
        ("iPhone (~18Wh)", 18),
        ("Android (~20Wh)", 20),
        ("iPad (~32Wh)", 32),
        ("Laptop (~58Wh)", 58),
        ("MacBook (~72Wh)", 72),
        ("Pin dự phòng (~99Wh)", 99)
    ]

    var body: some View {
        ZStack(alignment: .top) {
            UITheme.bg.ignoresSafeArea()

            VStack(spacing: 0) {
                ScrollView {
                    VStack(spacing: 14) {
                        topNavBar
                        if ble.isOverheated { thermalAlertBanner }
                        if ble.powerCapExceeded && ble.powerCapWatts > 0 { powerCapAlertBanner }

                        if simpleUiMode {
                            simpleDashboardView
                        } else if activeTab == 0 {
                            heroChargerStage
                            if ble.builtInBatteryPct != nil { builtInBatteryCard }
                            modeTileGrid
                            presetsRow
                            compactPortStrip
                            connectionStrip
                        } else if activeTab == 1 {
                            folderPortInspector
                        } else if activeTab == 2 {
                            dualMetricCards
                            PowerChartView(history: ble.history, profile: ble.profile)
                            quickMarkerBar
                            PortLabWaveformCardView()
                            DailyEnergyCardView()
                            SessionReportCardView()
                            SessionHistoryCardView()
                            CableBenchmarkCardView()
                        } else {
                            keepScreenOnCard
                            standbyImageCard
                            v7ProSettingsCard
                            ClockScheduleCardView()
                            PdEventTimelineCardView()
                            DeviceInfoCardView(info: ble.deviceInfo, profile: ble.profile)
                            DiagnosticsCardView()
                        }
                    }
                    .padding(.horizontal, 15)
                    .padding(.top, 8)
                    .padding(.bottom, 26)
                }

                // v7.0 Obsidian Studio 4-Tab Bar (hidden in Simple UI Mode)
                if !simpleUiMode {
                    HStack(spacing: 0) {
                        tabBarItem(0, ble.tr("Tổng quan", "Overview"), "gauge")
                        tabBarItem(1, ble.tr("Cổng sạc", "Ports"), "power")
                        tabBarItem(2, ble.tr("Thống kê", "Analytics"), "waveform.path.ecg")
                        tabBarItem(3, ble.tr("Cài đặt", "Settings"), "gearshape")
                    }
                    .padding(.top, 8).padding(.bottom, 6)
                    .background(UITheme.surface.opacity(0.96).overlay(Rectangle().fill(UITheme.line).frame(height: 1), alignment: .top))
                }
            }

            if let toast = ble.toastMessage {
                Text(toast)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 11)
                    .background(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .fill(UITheme.surface2)
                            .overlay(RoundedRectangle(cornerRadius: 14).stroke(ble.accentColor.opacity(0.5), lineWidth: 1))
                    )
                    .shadow(color: .black.opacity(0.65), radius: 14, y: 6)
                    .padding(.horizontal, 16)
                    .padding(.top, 8)
                    .transition(.move(edge: .top).combined(with: .opacity))
            }
        }
        .simultaneousGesture(TapGesture().onEnded { ble.markUserActivity() })
        .animation(.easeInOut(duration: 0.24), value: ble.toastMessage)
        .onAppear {
            draftPortName = ble.portLabels[selectedPort] ?? ""
            capDraftWatts = ble.portCapWatts[selectedPort] ?? Double(selectedPort.maxWatts(for: ble.profile))
            ble.markUserActivity()
        }
        .onChange(of: selectedPort) { newPort in
            draftPortName = ble.portLabels[newPort] ?? ""
            capDraftWatts = ble.portCapWatts[newPort] ?? Double(newPort.maxWatts(for: ble.profile))
        }
        .onChange(of: ble.profile) { newProf in
            if !newProf.ports.contains(selectedPort) { selectedPort = .c1 }
        }
        .sheet(isPresented: $ble.showScannerSheet) { ScannerSheetView().environmentObject(ble) }
        .sheet(isPresented: $showSettings) { SettingsSheetView().environmentObject(ble) }
        .sheet(isPresented: $showPhotoPicker) { PhotoLibraryPicker { img in ble.prepareStandbyFromImage(img) } }
        .sheet(isPresented: $showGifDocPicker) {
            GifDocumentPicker { data, name in ble.prepareStandbyFromFileData(data, filename: name) }
        }
        .sheet(isPresented: $showGifShareSheet) {
            if let url = gifShareURL { ActivityShareSheet(items: [url]) }
        }
        .fullScreenCover(isPresented: $ble.isDeskModeActive) { DeskModeView().environmentObject(ble) }
    }

    // MARK: - Top Nav Bar
    private var topNavBar: some View {
        HStack(spacing: 6) {
            Button { ble.toggleDemo() } label: {
                Image(systemName: ble.connectionState == .demo ? "stop.fill" : "play.fill")
                    .font(.system(size: 13, weight: .bold))
                    .frame(width: 34, height: 34)
                    .background(
                        Circle()
                            .fill(ble.connectionState == .demo ? ble.accentColor.opacity(0.18) : UITheme.surface)
                            .overlay(Circle().stroke(ble.connectionState == .demo ? ble.accentColor.opacity(0.5) : UITheme.line, lineWidth: 1))
                    )
                    .foregroundColor(ble.connectionState == .demo ? ble.accentColor : UITheme.text)
            }
            .buttonStyle(.plain)

            Button {
                simpleUiMode.toggle()
                ble.showToast(simpleUiMode ? "Đã chuyển sang Giao diện Đơn giản" : "Đã chuyển sang Giao diện Đầy đủ (Pro)")
            } label: {
                Text(simpleUiMode ? "Pro" : "Đơn giản")
                    .font(.system(size: 10.5, weight: .bold))
                    .padding(.horizontal, 9).padding(.vertical, 7)
                    .background(
                        Capsule()
                            .fill(simpleUiMode ? ble.accentColor.opacity(0.18) : UITheme.surface)
                            .overlay(Capsule().stroke(simpleUiMode ? ble.accentColor.opacity(0.6) : UITheme.line, lineWidth: 1))
                    )
                    .foregroundColor(simpleUiMode ? UITheme.goldHi : UITheme.text)
            }
            .buttonStyle(.plain)

            Spacer(minLength: 4)

            VStack(spacing: 2) {
                Text(ble.profile.title.uppercased())
                    .font(.system(size: 11.5, weight: .regular))
                    .tracking(1.2)
                    .foregroundColor(UITheme.gold)
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
                HStack(spacing: 5) {
                    Circle().fill(statusDotColor).frame(width: 6.5, height: 6.5)
                    Text(ble.syncModeBadge).font(.system(size: 10.5, weight: .medium)).foregroundColor(UITheme.muted)
                    if ble.updateRateHz > 0 {
                        Text(String(format: "· %.1fHz", ble.updateRateHz))
                            .font(.system(size: 10.5, design: .monospaced)).foregroundColor(UITheme.muted)
                    }
                }
            }

            Spacer(minLength: 4)

            HStack(spacing: 5) {
                Button {
                    ble.markUserActivity()
                    ble.isDeskModeActive = true
                } label: {
                    Image(systemName: "desktopcomputer")
                        .font(.system(size: 13.5, weight: .medium))
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(Color.clear).overlay(Circle().stroke(UITheme.line, lineWidth: 1)))
                        .foregroundColor(UITheme.text)
                }
                .buttonStyle(.plain)

                Button { ble.toggleSafetyLock() } label: {
                    Image(systemName: ble.safetyLocked ? "lock.fill" : "lock.open")
                        .font(.system(size: 13.5, weight: .medium))
                        .frame(width: 34, height: 34)
                        .background(
                            Circle()
                                .fill(ble.safetyLocked ? ble.accentColor.opacity(0.16) : UITheme.surface)
                                .overlay(Circle().stroke(ble.safetyLocked ? ble.accentColor.opacity(0.5) : UITheme.line, lineWidth: 1))
                        )
                        .foregroundColor(ble.safetyLocked ? ble.accentColor : UITheme.muted)
                }
                .buttonStyle(.plain)

                Button { showSettings = true } label: {
                    Image(systemName: "gearshape")
                        .font(.system(size: 14, weight: .medium))
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(Color.clear).overlay(Circle().stroke(UITheme.line, lineWidth: 1)))
                        .foregroundColor(UITheme.text)
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - Simple UI Mode (1-Screen Clean Dashboard v7.3.0)
    private var simpleDashboardView: some View {
        let pct = min(1.0, max(0.0, ble.totalWatts / max(1.0, ble.profile.maxWatts)))
        return VStack(spacing: 12) {
            connectionStrip

            // Clean Hero Watt Card
            VStack(spacing: 8) {
                Text("TỔNG CÔNG SUẤT")
                    .font(.system(size: 10.5, weight: .bold))
                    .tracking(1.1)
                    .foregroundColor(UITheme.muted)
                HStack(alignment: .lastTextBaseline, spacing: 4) {
                    Text(hasAnyTelemetry ? String(format: "%.1f", ble.totalWatts) : "0.0")
                        .font(.system(size: 52, weight: .black, design: .monospaced))
                        .foregroundColor(.white)
                    Text("W")
                        .font(.system(size: 20, weight: .bold, design: .monospaced))
                        .foregroundColor(UITheme.gold)
                }
                ProgressView(value: pct)
                    .tint(UITheme.gold)
                Text("\(Int(pct * 100))% / \(Int(ble.profile.maxWatts))W")
                    .font(.system(size: 11.5, design: .monospaced))
                    .foregroundColor(UITheme.muted)
                if let batPct = ble.builtInBatteryPct {
                    Text("Pin tích hợp: \(batPct)%")
                        .font(.system(size: 12, weight: .bold, design: .monospaced))
                        .foregroundColor(UITheme.ok)
                }
                HStack(spacing: 8) {
                    simpleKpiBox("Nhiệt độ", ble.temperatureC.map { "\($0)°C" } ?? "--°C")
                    simpleKpiBox("Điện năng", String(format: "%.2f Wh", ble.totalWh))
                    simpleKpiBox("Tiền điện", ble.formattedCost(wh: ble.totalWh))
                }
                .padding(.top, 4)
            }
            .instrumentCard()

            // 3 Clean Mode Buttons
            HStack(spacing: 8) {
                ForEach(ChargerMode.allCases) { m in
                    let isSelected = (ble.currentMode == m && ble.pendingMode == nil)
                    Button { ble.switchMode(m) } label: {
                        VStack(spacing: 2) {
                            Text(m.title.replacingOccurrences(of: " Mode", with: ""))
                                .font(.system(size: 13.5, weight: .bold))
                                .foregroundColor(isSelected ? .white : UITheme.muted)
                            Text(m.subtitle)
                                .font(.system(size: 10))
                                .foregroundColor(isSelected ? UITheme.gold : UITheme.dim)
                                .lineLimit(1)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                        .background(
                            RoundedRectangle(cornerRadius: 15, style: .continuous)
                                .fill(isSelected ? UITheme.gold.opacity(0.16) : UITheme.surface)
                                .overlay(RoundedRectangle(cornerRadius: 15, style: .continuous).stroke(isSelected ? UITheme.gold.opacity(0.65) : UITheme.line, lineWidth: 1))
                        )
                    }
                    .buttonStyle(.plain)
                }
            }

            // Ports Section Header
            HStack {
                Text("CÁC CỔNG SẠC")
                    .font(.system(size: 11.5, weight: .bold))
                    .tracking(0.8)
                    .foregroundColor(UITheme.muted)
                Spacer()
                HStack(spacing: 6) {
                    Button("Bật hết") { ble.setAllPortsPower(enabled: true) }
                        .font(.system(size: 11, weight: .semibold))
                        .padding(.horizontal, 9).padding(.vertical, 5)
                        .background(Capsule().fill(UITheme.surface2).overlay(Capsule().stroke(UITheme.line, lineWidth: 1)))
                        .foregroundColor(UITheme.text)
                    Button("Tắt hết") { ble.setAllPortsPower(enabled: false) }
                        .font(.system(size: 11, weight: .semibold))
                        .padding(.horizontal, 9).padding(.vertical, 5)
                        .background(Capsule().fill(UITheme.bad.opacity(0.14)).overlay(Capsule().stroke(UITheme.bad.opacity(0.4), lineWidth: 1)))
                        .foregroundColor(Color(red: 0.99, green: 0.65, blue: 0.65))
                }
            }

            // Direct Port Cards with Hardware Switch
            ForEach(activePorts) { p in
                let r = ble.ports[p] ?? PortReading(id: p)
                let live = (r.status == .charging)
                let portOn = ble.portEnabled[p] ?? true
                let customName = ble.portLabels[p] ?? ""
                HStack(spacing: 10) {
                    Text(p.shortLabel)
                        .font(.system(size: 13, weight: .black, design: .monospaced))
                        .foregroundColor(live ? p.color : UITheme.muted)
                        .frame(width: 40, height: 40)
                        .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(live ? p.color.opacity(0.16) : UITheme.surface2))

                    VStack(alignment: .leading, spacing: 2) {
                        Text(customName.isEmpty ? p.label : "\(p.label) · \(customName)")
                            .font(.system(size: 13.5, weight: .bold))
                            .foregroundColor(.white)
                            .lineLimit(1)
                        Text(hasAnyTelemetry ? String(format: "%.1fV · %.2fA", r.voltageV, r.currentA) : "0.0V · 0.00A")
                            .font(.system(size: 11, design: .monospaced))
                            .foregroundColor(UITheme.muted)
                    }

                    Spacer(minLength: 4)

                    VStack(alignment: .trailing, spacing: 1) {
                        Text(!portOn && !live ? "OFF" : String(format: "%.1fW", r.powerW))
                            .font(.system(size: 18, weight: .black, design: .monospaced))
                            .foregroundColor(!portOn && !live ? UITheme.bad : .white)
                        Text(!portOn && !live ? "Đã tắt" : (hasAnyTelemetry ? r.protocolBadge : "Trống"))
                            .font(.system(size: 9.5, weight: .semibold, design: .monospaced))
                            .foregroundColor(live ? p.color : UITheme.dim)
                    }

                    Toggle("", isOn: Binding(get: { ble.portEnabled[p] ?? true }, set: { ble.setPortPower(p, enabled: $0) }))
                        .labelsHidden()
                        .tint(p.color)
                }
                .padding(.horizontal, 13).padding(.vertical, 11)
                .background(
                    RoundedRectangle(cornerRadius: 17, style: .continuous)
                        .fill(UITheme.surface)
                        .overlay(RoundedRectangle(cornerRadius: 17, style: .continuous).stroke(live ? p.color.opacity(0.5) : UITheme.line, lineWidth: 1))
                )
            }

            // Bottom Quick Row
            HStack(spacing: 8) {
                Button { ble.isDeskModeActive = true } label: {
                    Text("Đồng hồ OLED").font(.system(size: 11.5, weight: .semibold))
                        .frame(maxWidth: .infinity).padding(.vertical, 10)
                        .background(RoundedRectangle(cornerRadius: 12).fill(UITheme.surface).overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1)))
                        .foregroundColor(UITheme.text)
                }.buttonStyle(.plain)

                Button {
                    simpleUiMode = false
                    activeTab = 3
                } label: {
                    Text("Ảnh chờ GIF").font(.system(size: 11.5, weight: .semibold))
                        .frame(maxWidth: .infinity).padding(.vertical, 10)
                        .background(RoundedRectangle(cornerRadius: 12).fill(UITheme.surface).overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1)))
                        .foregroundColor(UITheme.text)
                }.buttonStyle(.plain)

                Button {
                    simpleUiMode = false
                    ble.showToast("Đã chuyển sang Giao diện Đầy đủ (Pro)")
                } label: {
                    Text("Chế độ Pro").font(.system(size: 11.5, weight: .bold))
                        .frame(maxWidth: .infinity).padding(.vertical, 10)
                        .background(RoundedRectangle(cornerRadius: 12).fill(UITheme.gold.opacity(0.16)).overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.gold.opacity(0.55), lineWidth: 1)))
                        .foregroundColor(UITheme.goldHi)
                }.buttonStyle(.plain)
            }
        }
    }

    private func simpleKpiBox(_ label: String, _ value: String) -> some View {
        VStack(spacing: 2) {
            Text(label).font(.system(size: 10)).foregroundColor(UITheme.muted)
            Text(value).font(.system(size: 13.5, weight: .bold, design: .monospaced)).foregroundColor(.white).lineLimit(1).minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 9).padding(.horizontal, 6)
        .background(RoundedRectangle(cornerRadius: 13).fill(Color.black.opacity(0.28)).overlay(RoundedRectangle(cornerRadius: 13).stroke(UITheme.line, lineWidth: 1)))
    }

    // MARK: - Connection Strip
    private var connectionStrip: some View {
        HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                Text(ble.statusMessage).font(.system(size: 12.5, weight: .semibold)).foregroundColor(UITheme.text).lineLimit(1)
                Text(ble.deviceInfo.model.isEmpty
                     ? "Hỗ trợ 170W (AOC-C024) & 240W (AOC-C025)"
                     : "\(ble.deviceInfo.model) · FW \(ble.deviceInfo.firmware) · \(ble.deviceInfo.mac)")
                    .font(.system(size: 10.5, design: .monospaced)).foregroundColor(UITheme.muted).lineLimit(1)
            }
            Spacer(minLength: 6)
            let connected = ble.connectionState.isConnected || ble.connectionState == .reconnecting
            Button {
                if connected { ble.disconnect() } else { ble.startScan() }
            } label: {
                Text(connected ? "Ngắt" : "Kết nối")
                    .font(.system(size: 12.5, weight: .bold))
                    .padding(.horizontal, 14).padding(.vertical, 8)
                    .background(RoundedRectangle(cornerRadius: 10).fill(Color.clear)
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(connected ? UITheme.bad.opacity(0.5) : ble.accentColor, lineWidth: 1)))
                    .foregroundColor(connected ? UITheme.bad : ble.accentColor)
            }
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 13).padding(.vertical, 9)
        .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(UITheme.surface).overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(UITheme.line, lineWidth: 1)))
    }

    private var statusDotColor: Color {
        switch ble.connectionState {
        case .connected: return UITheme.ok
        case .demo: return PortID.c2.color
        case .scanning, .connecting, .reconnecting: return ble.accentColor
        case .bluetoothUnavailable: return UITheme.bad
        case .idle: return UITheme.dim
        }
    }

    // MARK: - Thermal Alert Banner
    private var thermalAlertBanner: some View {
        HStack {
            Image(systemName: "flame.fill").foregroundColor(UITheme.bad)
            Text("Cảnh báo: Củ sạc đạt \(ble.temperatureC ?? 0) °C (ngưỡng \(ble.hotThresholdC) °C)!")
                .font(.system(size: 12.5, weight: .semibold))
                .foregroundColor(Color(red: 0.996, green: 0.792, blue: 0.792))
            Spacer()
        }
        .padding(11)
        .background(RoundedRectangle(cornerRadius: 14).fill(Color(red: 0.6, green: 0.1, blue: 0.1).opacity(0.45)).overlay(RoundedRectangle(cornerRadius: 14).stroke(UITheme.bad.opacity(0.45), lineWidth: 1)))
    }

    private var powerCapAlertBanner: some View {
        HStack {
            Image(systemName: "bolt.trianglebadge.exclamationmark.fill").foregroundColor(ble.accentColor)
            Text(String(format: "Vượt Power Cap %dW: Đang kéo %.1fW!", ble.powerCapWatts, ble.totalWatts))
                .font(.system(size: 12.5, weight: .semibold))
                .foregroundColor(Color(red: 0.996, green: 0.94, blue: 0.65))
            Spacer()
        }
        .padding(11)
        .background(RoundedRectangle(cornerRadius: 14).fill(ble.accentColor.opacity(0.18)).overlay(RoundedRectangle(cornerRadius: 14).stroke(ble.accentColor.opacity(0.55), lineWidth: 1)))
    }

    // MARK: - Hero (v7.0 Obsidian Studio 270° Precision Gauge)
    private var heroChargerStage: some View {
        let maxW = ble.profile.maxWatts
        let pct = min(1.0, max(0.0, ble.totalWatts / maxW))
        let live = ble.totalWatts > 0.5
        let cardShape = RoundedRectangle(cornerRadius: 24, style: .continuous)

        return VStack(spacing: 12) {
            HStack {
                HStack(spacing: 6) {
                    Circle().fill(live ? UITheme.gold : UITheme.dim).frame(width: 7, height: 7)
                    Text(live ? ble.tr("Đang sạc", "Charging") : ble.tr("Đang chờ", "Standby"))
                        .font(.system(size: 11.5, weight: .medium)).foregroundColor(UITheme.muted)
                }
                Spacer()
                Text("\(Int(maxW))W")
                    .font(.system(size: 11, weight: .medium, design: .monospaced))
                    .foregroundColor(UITheme.muted)
                    .padding(.horizontal, 9).padding(.vertical, 3)
                    .background(Capsule().fill(Color.white.opacity(0.04)).overlay(Capsule().stroke(UITheme.line, lineWidth: 1)))
            }

            obsidianDial(pct: pct, maxW: maxW)

            VStack(spacing: 0) {
                Rectangle().fill(UITheme.line).frame(height: 1)
                HStack(spacing: 0) {
                    VStack(spacing: 3) {
                        Text(ble.tr("Điện năng", "Energy")).font(.system(size: 10.5)).foregroundColor(UITheme.muted)
                        Text(String(format: "%.2f Wh", ble.totalWh)).font(.system(size: 13, weight: .semibold, design: .monospaced)).foregroundColor(UITheme.text)
                    }.frame(maxWidth: .infinity)
                    Rectangle().fill(UITheme.line).frame(width: 1, height: 26)
                    VStack(spacing: 3) {
                        Text(ble.tr("Thời gian", "Duration")).font(.system(size: 10.5)).foregroundColor(UITheme.muted)
                        Text(UITheme.formatDuration(ble.activeSeconds)).font(.system(size: 13, weight: .semibold, design: .monospaced)).foregroundColor(UITheme.text)
                    }.frame(maxWidth: .infinity)
                    Rectangle().fill(UITheme.line).frame(width: 1, height: 26)
                    VStack(spacing: 3) {
                        Text(ble.tr("Nhiệt độ", "Temp")).font(.system(size: 10.5)).foregroundColor(UITheme.muted)
                        Text(ble.temperatureC.map { "\($0)°C" } ?? "--°C").font(.system(size: 13, weight: .semibold, design: .monospaced)).foregroundColor(UITheme.goldHi)
                    }.frame(maxWidth: .infinity)
                }
                .padding(.top, 12)
            }
        }
        .padding(.horizontal, 18).padding(.vertical, 18)
        .background(
            cardShape
                .fill(LinearGradient(colors: [UITheme.glassTop, UITheme.glassBottom], startPoint: .top, endPoint: .bottom))
                .overlay(cardShape.stroke(UITheme.line, lineWidth: 1))
        )
    }

    private func obsidianDial(pct: Double, maxW: Double) -> some View {
        let sweep = 0.75 * pct
        return ZStack {
            ChronoTickShape(count: 48, length: 4)
                .stroke(Color.white.opacity(0.14), lineWidth: 1)
                .padding(4)
            Circle()
                .trim(from: 0, to: 0.75)
                .stroke(Color.white.opacity(0.07), style: StrokeStyle(lineWidth: 8, lineCap: .round))
                .rotationEffect(.degrees(135))
                .padding(16)
            Circle()
                .trim(from: 0, to: sweep)
                .stroke(LinearGradient(colors: [UITheme.gold, UITheme.goldHi], startPoint: .bottomLeading, endPoint: .topTrailing),
                        style: StrokeStyle(lineWidth: 8, lineCap: .round))
                .rotationEffect(.degrees(135))
                .padding(16)
                .opacity(pct > 0.002 ? 1 : 0)

            VStack(spacing: 4) {
                Text(ble.tr("CÔNG SUẤT", "POWER"))
                    .font(.system(size: 10, weight: .semibold)).tracking(1.6)
                    .foregroundColor(UITheme.muted)
                HStack(alignment: .firstTextBaseline, spacing: 3) {
                    Text(hasAnyTelemetry ? "\(Int(ble.totalWatts.rounded()))" : "0")
                        .font(.system(size: 58, weight: .light))
                        .tracking(-2).foregroundColor(.white)
                    Text("W").font(.system(size: 19, weight: .medium)).foregroundColor(UITheme.gold)
                }
                Text("\(Int((pct * 100).rounded()))% / \(Int(maxW))W")
                    .font(.system(size: 11, design: .monospaced)).foregroundColor(UITheme.muted)
                    .padding(.horizontal, 10).padding(.vertical, 3)
                    .background(Capsule().fill(Color.white.opacity(0.045)).overlay(Capsule().stroke(UITheme.line, lineWidth: 1)))
                HStack(spacing: 6) {
                    ForEach(activePorts) { p in
                        let on = ble.ports[p]?.status == .charging
                        Text(p.shortLabel)
                            .font(.system(size: 10, weight: .medium, design: .monospaced))
                            .padding(.horizontal, 7).padding(.vertical, 3)
                            .background(RoundedRectangle(cornerRadius: 6).fill(on ? UITheme.gold.opacity(0.14) : Color.white.opacity(0.035)))
                            .foregroundColor(on ? UITheme.goldHi : UITheme.dim)
                    }
                }
                .padding(.top, 4)
            }
            .padding(.top, 8)
        }
        .frame(width: 232, height: 212)
        .animation(.easeOut(duration: 0.55), value: pct)
    }

    private func tabBarItem(_ idx: Int, _ label: String, _ icon: String) -> some View {
        let on = activeTab == idx
        return Button { activeTab = idx } label: {
            VStack(spacing: 3) {
                Image(systemName: icon).font(.system(size: 18, weight: on ? .semibold : .regular))
                Text(label).font(.system(size: 10.5, weight: on ? .semibold : .regular))
            }
            .frame(maxWidth: .infinity)
            .foregroundColor(on ? UITheme.gold : UITheme.muted)
        }
        .buttonStyle(.plain)
    }

    private var quickMarkerBar: some View {
        HStack(spacing: 8) {
            Text("Mốc biểu đồ (\(ble.chartMarkers.count))")
                .font(.system(size: 12, weight: .semibold)).foregroundColor(UITheme.text)
            Spacer()
            Button { ble.addChartMarker("Bật game") } label: {
                Text("+ Game").font(.system(size: 11, weight: .medium))
                    .padding(.horizontal, 9).padding(.vertical, 5)
                    .background(RoundedRectangle(cornerRadius: 8).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 8).stroke(UITheme.line, lineWidth: 1)))
                    .foregroundColor(UITheme.text)
            }.buttonStyle(.plain)
            Button { ble.addChartMarker("Đổi cáp") } label: {
                Text("+ Cáp").font(.system(size: 11, weight: .medium))
                    .padding(.horizontal, 9).padding(.vertical, 5)
                    .background(RoundedRectangle(cornerRadius: 8).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 8).stroke(UITheme.line, lineWidth: 1)))
                    .foregroundColor(UITheme.text)
            }.buttonStyle(.plain)
            Button { ble.addChartMarker("Mốc #\(ble.chartMarkers.count + 1)") } label: {
                Text("+ Mốc").font(.system(size: 11, weight: .semibold))
                    .padding(.horizontal, 9).padding(.vertical, 5)
                    .background(RoundedRectangle(cornerRadius: 8).fill(UITheme.gold.opacity(0.14)).overlay(RoundedRectangle(cornerRadius: 8).stroke(UITheme.gold.opacity(0.4), lineWidth: 1)))
                    .foregroundColor(UITheme.goldHi)
            }.buttonStyle(.plain)
        }
        .instrumentCard(padding: 12)
    }

    private var standbyImageCard: some View {
        VStack(alignment: .leading, spacing: 11) {
            HStack {
                Text("Ảnh chờ màn hình củ sạc (190×190)")
                    .font(.system(size: 13.5, weight: .bold)).foregroundColor(UITheme.text)
                Spacer()
                Text(ble.otaBusy ? "\(Int(ble.otaProgress * 100))%" : (ble.otaSizeBytes > 0 ? "Sẵn sàng" : "GIF89a"))
                    .font(.system(size: 10.5, weight: .semibold, design: .monospaced))
                    .foregroundColor(ble.otaBusy ? UITheme.warn : UITheme.goldHi)
            }

            Toggle(isOn: Binding(get: { ble.chargerScreenAwake }, set: { ble.setChargerScreenAwake($0) })) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Giữ màn hình củ sạc luôn sáng").font(.system(size: 12.5, weight: .semibold)).foregroundColor(UITheme.text)
                    Text("Lệnh phần cứng trực tiếp (Tag 0x1A)").font(.system(size: 11)).foregroundColor(UITheme.muted)
                }
            }
            .tint(UITheme.gold)

            Divider().background(UITheme.line)

            HStack(spacing: 12) {
                ZStack {
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .fill(Color.black)
                        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(UITheme.gold.opacity(0.4), lineWidth: 1.5))
                    if let img = ble.otaPreviewImage {
                        Image(uiImage: img).resizable().scaledToFill()
                            .frame(width: 88, height: 88).clipShape(RoundedRectangle(cornerRadius: 13, style: .continuous))
                    } else {
                        Image(systemName: "photo.on.rectangle.angled").font(.system(size: 24)).foregroundColor(UITheme.dim)
                    }
                }
                .frame(width: 88, height: 88)

                VStack(alignment: .leading, spacing: 7) {
                    HStack(spacing: 6) {
                        Button { showPhotoPicker = true } label: {
                            Text("Ảnh thư viện").font(.system(size: 11, weight: .semibold))
                                .padding(.horizontal, 9).padding(.vertical, 6)
                                .background(RoundedRectangle(cornerRadius: 8).fill(UITheme.gold.opacity(0.16)).overlay(RoundedRectangle(cornerRadius: 8).stroke(UITheme.gold.opacity(0.45), lineWidth: 1)))
                                .foregroundColor(UITheme.goldHi)
                        }.buttonStyle(.plain)
                        Button { showGifDocPicker = true } label: {
                            Text("GIF / .bin").font(.system(size: 11, weight: .semibold))
                                .padding(.horizontal, 9).padding(.vertical, 6)
                                .background(RoundedRectangle(cornerRadius: 8).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 8).stroke(UITheme.line, lineWidth: 1)))
                                .foregroundColor(UITheme.text)
                        }.buttonStyle(.plain)
                    }
                    Text("Chuẩn GIF89a 190×190 (256 màu GCT, .bin gốc), 5 mẫu động 16 khung hình hoặc mọi ảnh.")
                        .font(.system(size: 10.5)).foregroundColor(UITheme.muted)
                }
            }

            // 5 Animated Presets (16 frames)
            VStack(spacing: 6) {
                HStack(spacing: 6) {
                    standbyPresetBtn("AOHI Động", kind: "aohi")
                    standbyPresetBtn("Cyber Động", kind: "cyber")
                    standbyPresetBtn("Pulse Sóng", kind: "pulse")
                }
                HStack(spacing: 6) {
                    standbyPresetBtn("Matrix Gold", kind: "matrix")
                    standbyPresetBtn("Chữ ký", kind: "minimal")
                }
            }

            // Studio options: Brightness, Frame Delay, OTA Pace
            VStack(spacing: 6) {
                HStack(spacing: 5) {
                    Text("Sáng:").font(.system(size: 10.5, weight: .semibold)).foregroundColor(UITheme.muted).frame(width: 44, alignment: .leading)
                    ForEach([-20, 0, 20], id: \.self) { b in
                        let on = (ble.otaBrightnessPct == b)
                        Button(b == 0 ? "0%" : (b > 0 ? "+\(b)%" : "\(b)%")) {
                            ble.setOtaStudioOptions(brightnessPct: b)
                        }
                        .font(.system(size: 10, weight: .semibold, design: .monospaced))
                        .frame(maxWidth: .infinity).padding(.vertical, 5)
                        .background(Capsule().fill(on ? UITheme.gold.opacity(0.2) : UITheme.surface2).overlay(Capsule().stroke(on ? UITheme.gold : UITheme.line, lineWidth: 1)))
                        .foregroundColor(on ? UITheme.goldHi : UITheme.muted)
                        .buttonStyle(.plain)
                    }
                }
                HStack(spacing: 5) {
                    Text("Tốc độ:").font(.system(size: 10.5, weight: .semibold)).foregroundColor(UITheme.muted).frame(width: 44, alignment: .leading)
                    ForEach([5, 7, 10], id: \.self) { cs in
                        let on = (ble.otaDelayCs == cs)
                        Button("\(cs * 10)ms") {
                            ble.setOtaStudioOptions(delayCs: cs)
                        }
                        .font(.system(size: 10, weight: .semibold, design: .monospaced))
                        .frame(maxWidth: .infinity).padding(.vertical, 5)
                        .background(Capsule().fill(on ? UITheme.gold.opacity(0.2) : UITheme.surface2).overlay(Capsule().stroke(on ? UITheme.gold : UITheme.line, lineWidth: 1)))
                        .foregroundColor(on ? UITheme.goldHi : UITheme.muted)
                        .buttonStyle(.plain)
                    }
                }
                HStack(spacing: 5) {
                    Text("Nạp:").font(.system(size: 10.5, weight: .semibold)).foregroundColor(UITheme.muted).frame(width: 44, alignment: .leading)
                    ForEach([(22, "Nhanh 22ms"), (55, "Ổn định 55ms")], id: \.0) { ms, lbl in
                        let on = (ble.otaPaceMs == ms)
                        Button(lbl) {
                            ble.setOtaStudioOptions(paceMs: ms)
                        }
                        .font(.system(size: 10, weight: .semibold, design: .monospaced))
                        .frame(maxWidth: .infinity).padding(.vertical, 5)
                        .background(Capsule().fill(on ? UITheme.gold.opacity(0.2) : UITheme.surface2).overlay(Capsule().stroke(on ? UITheme.gold : UITheme.line, lineWidth: 1)))
                        .foregroundColor(on ? UITheme.goldHi : UITheme.muted)
                        .buttonStyle(.plain)
                    }
                }
            }

            TextField("Chữ hiển thị trên củ sạc (vd: AOHI PRO)", text: $standbySignText)
                .font(.system(size: 12.5)).foregroundColor(UITheme.text)
                .padding(.horizontal, 10).padding(.vertical, 8)
                .background(RoundedRectangle(cornerRadius: 9).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 9).stroke(UITheme.line, lineWidth: 1)))

            ProgressView(value: ble.otaProgress)
                .tint(UITheme.gold)
            Text(ble.otaStatusText)
                .font(.system(size: 11, design: .monospaced)).foregroundColor(UITheme.muted)

            HStack(spacing: 8) {
                Button { ble.flashStandbyGif() } label: {
                    Text(ble.otaBusy ? "Đang nạp ảnh chờ…" : "Nạp ảnh chờ lên củ sạc")
                        .font(.system(size: 12.5, weight: .bold))
                        .frame(maxWidth: .infinity).padding(.vertical, 10)
                        .background(RoundedRectangle(cornerRadius: 11).fill(ble.otaSizeBytes > 0 && !ble.otaBusy ? UITheme.gold : UITheme.surface2))
                        .foregroundColor(ble.otaSizeBytes > 0 && !ble.otaBusy ? UITheme.goldInk : UITheme.muted)
                }
                .buttonStyle(.plain)
                .disabled(ble.otaBusy || ble.otaSizeBytes == 0)

                if ble.otaBusy {
                    Button { ble.cancelStandbyFlash() } label: {
                        Text("Hủy").font(.system(size: 12, weight: .bold))
                            .padding(.horizontal, 14).padding(.vertical, 10)
                            .background(RoundedRectangle(cornerRadius: 11).fill(UITheme.bad.opacity(0.16)).overlay(RoundedRectangle(cornerRadius: 11).stroke(UITheme.bad.opacity(0.45), lineWidth: 1)))
                            .foregroundColor(UITheme.bad)
                    }.buttonStyle(.plain)
                }
            }

            HStack(spacing: 8) {
                Button {
                    if let url = ble.exportPreparedGifFile(ext: "gif") {
                        gifShareURL = url
                        showGifShareSheet = true
                    }
                } label: {
                    Text("Xuất .gif").font(.system(size: 11, weight: .semibold))
                        .frame(maxWidth: .infinity).padding(.vertical, 7)
                        .background(RoundedRectangle(cornerRadius: 9).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 9).stroke(UITheme.line, lineWidth: 1)))
                        .foregroundColor(ble.otaSizeBytes > 0 ? UITheme.text : UITheme.dim)
                }
                .buttonStyle(.plain)
                .disabled(ble.otaSizeBytes == 0)

                Button {
                    if let url = ble.exportPreparedGifFile(ext: "bin") {
                        gifShareURL = url
                        showGifShareSheet = true
                    }
                } label: {
                    Text("Xuất .bin phần cứng").font(.system(size: 11, weight: .semibold))
                        .frame(maxWidth: .infinity).padding(.vertical, 7)
                        .background(RoundedRectangle(cornerRadius: 9).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 9).stroke(UITheme.line, lineWidth: 1)))
                        .foregroundColor(ble.otaSizeBytes > 0 ? UITheme.text : UITheme.dim)
                }
                .buttonStyle(.plain)
                .disabled(ble.otaSizeBytes == 0)
            }
        }
        .instrumentCard()
    }

    private func standbyPresetBtn(_ title: String, kind: String) -> some View {
        Button { ble.preparePresetStandby(kind: kind, customText: standbySignText) } label: {
            Text(title).font(.system(size: 11, weight: .medium)).frame(maxWidth: .infinity).padding(.vertical, 6)
                .background(RoundedRectangle(cornerRadius: 8).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 8).stroke(UITheme.line, lineWidth: 1)))
                .foregroundColor(UITheme.text)
        }.buttonStyle(.plain)
    }

    private var builtInBatteryCard: some View {
        let pct = ble.builtInBatteryPct ?? 0
        return VStack(alignment: .leading, spacing: 9) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Pin tích hợp (2-in-1)")
                        .font(.system(size: 13, weight: .bold)).foregroundColor(UITheme.text)
                    Text("Dung lượng: \(ble.builtInBatteryCurrent) / \(ble.builtInBatteryTotal)")
                        .font(.system(size: 10.5, design: .monospaced)).foregroundColor(UITheme.muted)
                }
                Spacer()
                Text("\(pct)%")
                    .font(.system(size: 20, weight: .black, design: .monospaced))
                    .foregroundColor(pct <= 20 ? UITheme.bad : UITheme.ok)
            }
            ProgressView(value: Double(pct) / 100.0)
                .tint(pct <= 20 ? UITheme.bad : UITheme.ok)
            if let pbMode = ble.builtInBatteryMode {
                HStack(spacing: 8) {
                    Button { ble.setPowerBankMode(0) } label: {
                        Text("Pin dự phòng (0)").font(.system(size: 11.5, weight: .semibold))
                            .frame(maxWidth: .infinity).padding(.vertical, 7)
                            .background(RoundedRectangle(cornerRadius: 9).fill(pbMode == 0 ? UITheme.gold.opacity(0.18) : UITheme.surface2)
                                .overlay(RoundedRectangle(cornerRadius: 9).stroke(pbMode == 0 ? UITheme.gold : UITheme.line, lineWidth: 1)))
                            .foregroundColor(pbMode == 0 ? UITheme.goldHi : UITheme.muted)
                    }.buttonStyle(.plain)
                    Button { ble.setPowerBankMode(1) } label: {
                        Text("Củ sạc (1)").font(.system(size: 11.5, weight: .semibold))
                            .frame(maxWidth: .infinity).padding(.vertical, 7)
                            .background(RoundedRectangle(cornerRadius: 9).fill(pbMode == 1 ? UITheme.gold.opacity(0.18) : UITheme.surface2)
                                .overlay(RoundedRectangle(cornerRadius: 9).stroke(pbMode == 1 ? UITheme.gold : UITheme.line, lineWidth: 1)))
                            .foregroundColor(pbMode == 1 ? UITheme.goldHi : UITheme.muted)
                    }.buttonStyle(.plain)
                }
            }
        }
        .instrumentCard()
    }

    private func iosVoiceProfilePill(_ title: String, profile: String) -> some View {
        let on = (ble.voiceProfile == profile)
        return Button(title) {
            ble.selectVoiceProfile(profile)
        }
        .font(.system(size: 10.5, weight: .semibold))
        .frame(maxWidth: .infinity).padding(.vertical, 6)
        .background(RoundedRectangle(cornerRadius: 8).fill(on ? UITheme.gold.opacity(0.2) : UITheme.surface2)
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(on ? UITheme.gold : UITheme.line, lineWidth: 1)))
        .foregroundColor(on ? UITheme.goldHi : UITheme.text)
        .buttonStyle(.plain)
    }

    private var v7ProSettingsCard: some View {
        VStack(alignment: .leading, spacing: 11) {
            Text("Tính năng thông minh v7.4")
                .font(.system(size: 13.5, weight: .bold)).foregroundColor(UITheme.text)

            Toggle(isOn: $ble.voiceAlertsEnabled) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Đọc thông báo giọng nói (TTS)").font(.system(size: 12.5, weight: .semibold)).foregroundColor(UITheme.text)
                    Text(ble.activeVoiceLabel).font(.system(size: 11)).foregroundColor(UITheme.muted)
                }
            }
            .tint(UITheme.gold)

            VStack(spacing: 5) {
                HStack(spacing: 5) {
                    iosVoiceProfilePill("Chị Google HD", profile: "google_hd")
                    iosVoiceProfilePill("Nam Trầm", profile: "male_warm")
                }
                HStack(spacing: 5) {
                    iosVoiceProfilePill("Nữ Miền Bắc", profile: "female_north")
                    iosVoiceProfilePill("Nữ Dịu Nhẹ", profile: "female_soft")
                }
            }

            HStack(spacing: 5) {
                Text("Tốc độ:").font(.system(size: 10.5, weight: .semibold)).foregroundColor(UITheme.muted).frame(width: 46, alignment: .leading)
                ForEach([(Float(0.42), "Chậm"), (Float(0.47), "Rõ (chuẩn)"), (Float(0.53), "Nhanh")], id: \.1) { r, lbl in
                    let on = abs(ble.voiceRate - r) < 0.025
                    Button(lbl) { ble.voiceRate = r }
                        .font(.system(size: 10, weight: .semibold))
                        .frame(maxWidth: .infinity).padding(.vertical, 5)
                        .background(Capsule().fill(on ? UITheme.gold.opacity(0.2) : UITheme.surface2).overlay(Capsule().stroke(on ? UITheme.gold : UITheme.line, lineWidth: 1)))
                        .foregroundColor(on ? UITheme.goldHi : UITheme.muted)
                        .buttonStyle(.plain)
                }
            }

            if !ble.availableViVoices.isEmpty {
                VStack(spacing: 5) {
                    ForEach(ble.availableViVoices, id: \.id) { item in
                        let isChosen = (ble.voiceProfile == "custom" && ble.voiceIdentifier == item.id)
                        Button {
                            ble.voiceIdentifier = item.id
                            ble.selectVoiceProfile("custom")
                        } label: {
                            HStack {
                                Text(item.label).font(.system(size: 11, weight: .semibold))
                                Spacer()
                                if isChosen {
                                    Image(systemName: "checkmark.circle.fill").font(.system(size: 12)).foregroundColor(UITheme.goldHi)
                                }
                            }
                            .padding(.horizontal, 10).padding(.vertical, 6)
                            .background(RoundedRectangle(cornerRadius: 8).fill(isChosen ? UITheme.gold.opacity(0.16) : UITheme.surface2)
                                .overlay(RoundedRectangle(cornerRadius: 8).stroke(isChosen ? UITheme.gold : UITheme.line, lineWidth: 1)))
                            .foregroundColor(isChosen ? UITheme.goldHi : UITheme.text)
                        }.buttonStyle(.plain)
                    }
                }
            }

            Button {
                ble.refreshAvailableViVoices()
                ble.speakAlert("Bộ sạc A O H I đã sẵn sàng thông báo bằng giọng nói tiếng Việt rõ ràng.", force: true)
            } label: {
                Text("Nghe thử giọng tiếng Việt").font(.system(size: 11.5, weight: .bold))
                    .frame(maxWidth: .infinity).padding(.vertical, 7)
                    .background(RoundedRectangle(cornerRadius: 9).fill(UITheme.gold.opacity(0.18)).overlay(RoundedRectangle(cornerRadius: 9).stroke(UITheme.gold.opacity(0.5), lineWidth: 1)))
                    .foregroundColor(UITheme.goldHi)
            }.buttonStyle(.plain)

            Text("Chị Google HD dùng mạng để phát giọng tự nhiên thay cho giọng mặc định; khi mất mạng tự chuyển về giọng offline.")
                .font(.system(size: 10)).foregroundColor(UITheme.dim)

            Divider().background(UITheme.line)

            Text("Biểu giá điện EVN (\(ble.kwhPriceVND) đ/kWh)")
                .font(.system(size: 12, weight: .semibold)).foregroundColor(UITheme.text)
            HStack(spacing: 6) {
                ForEach([("B1", 1806), ("B3", 2167), ("B4", 2729), ("B5", 3050), ("B6", 3151)], id: \.0) { lbl, pr in
                    Button { ble.kwhPriceVND = pr } label: {
                        Text(lbl).font(.system(size: 11, weight: .semibold, design: .monospaced))
                            .frame(maxWidth: .infinity).padding(.vertical, 6)
                            .background(RoundedRectangle(cornerRadius: 8).fill(ble.kwhPriceVND == pr ? UITheme.gold.opacity(0.16) : UITheme.surface2)
                                .overlay(RoundedRectangle(cornerRadius: 8).stroke(ble.kwhPriceVND == pr ? UITheme.gold : UITheme.line, lineWidth: 1)))
                            .foregroundColor(ble.kwhPriceVND == pr ? UITheme.goldHi : UITheme.muted)
                    }.buttonStyle(.plain)
                }
            }

            Divider().background(UITheme.line)

            Text("Quy tắc tự động (IF–THEN · \(ble.autoRules.count) luật)")
                .font(.system(size: 12, weight: .semibold)).foregroundColor(UITheme.text)
            HStack(spacing: 6) {
                Button { ble.addAutoRule(cond: "temp_gte", threshold: 58, action: "smart") } label: {
                    Text("≥58°C→Smart").font(.system(size: 10.5, weight: .medium)).frame(maxWidth: .infinity).padding(.vertical, 6)
                        .background(RoundedRectangle(cornerRadius: 8).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 8).stroke(UITheme.line, lineWidth: 1)))
                        .foregroundColor(UITheme.text)
                }.buttonStyle(.plain)
                Button { ble.addAutoRule(cond: "tot_lt", threshold: 3, action: "alloff") } label: {
                    Text("<3W→Tắt hết").font(.system(size: 10.5, weight: .medium)).frame(maxWidth: .infinity).padding(.vertical, 6)
                        .background(RoundedRectangle(cornerRadius: 8).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 8).stroke(UITheme.line, lineWidth: 1)))
                        .foregroundColor(UITheme.text)
                }.buttonStyle(.plain)
                Button { ble.addAutoRule(cond: "c1_gte", threshold: 90, action: "turbo") } label: {
                    Text("C1≥90W→Turbo").font(.system(size: 10.5, weight: .medium)).frame(maxWidth: .infinity).padding(.vertical, 6)
                        .background(RoundedRectangle(cornerRadius: 8).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 8).stroke(UITheme.line, lineWidth: 1)))
                        .foregroundColor(UITheme.text)
                }.buttonStyle(.plain)
            }
            ForEach(ble.autoRules) { r in
                HStack {
                    Text(r.summary).font(.system(size: 11.5)).foregroundColor(UITheme.text)
                    Spacer()
                    Button { ble.deleteAutoRule(id: r.id) } label: {
                        Text("Xóa").font(.system(size: 11, weight: .bold)).foregroundColor(UITheme.bad)
                    }.buttonStyle(.plain)
                }
            }

            Divider().background(UITheme.line)

            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Khôi phục gốc củ sạc (CMD 0x0A)")
                        .font(.system(size: 12.5, weight: .semibold)).foregroundColor(UITheme.text)
                    Text("Đưa cài đặt Custom Mode & phần cứng về mặc định")
                        .font(.system(size: 10.5)).foregroundColor(UITheme.muted)
                }
                Spacer()
                Button {
                    if ble.safetyLocked {
                        ble.showToast("Đang bật Khóa an toàn — mở ổ khóa trên cùng để khôi phục gốc.")
                    } else {
                        showFactoryResetAlert = true
                    }
                } label: {
                    Text("Khôi phục")
                        .font(.system(size: 11.5, weight: .bold))
                        .padding(.horizontal, 12).padding(.vertical, 7)
                        .background(Capsule().fill(UITheme.bad.opacity(0.16)).overlay(Capsule().stroke(UITheme.bad.opacity(0.45), lineWidth: 1)))
                        .foregroundColor(Color(red: 0.99, green: 0.65, blue: 0.65))
                }.buttonStyle(.plain)
            }
            .alert("Khôi phục gốc củ sạc (CMD 0x0A)?", isPresented: $showFactoryResetAlert) {
                Button("Hủy", role: .cancel) {}
                Button("Xác nhận khôi phục", role: .destructive) { ble.factoryResetCharger() }
            } message: {
                Text("Mọi cài đặt Custom Mode và tùy chỉnh phần cứng trên củ sạc AOHI sẽ trở về mặc định xuất xưởng.")
            }
        }
        .instrumentCard()
    }

    private func portSlotView(label: String, isUSBA: Bool, active: Bool) -> some View {
        VStack(spacing: 2) {
            ZStack {
                RoundedRectangle(cornerRadius: isUSBA ? 3 : 5)
                    .fill(Color(red: 0.03, green: 0.035, blue: 0.047))
                    .frame(width: isUSBA ? 11 : 8, height: 19)
                    .overlay(RoundedRectangle(cornerRadius: isUSBA ? 3 : 5).stroke(active ? UITheme.goldHi : Color(red: 0.28, green: 0.3, blue: 0.35), lineWidth: 1.5))
                    .shadow(color: active ? UITheme.gold.opacity(0.9) : .clear, radius: 6)
                RoundedRectangle(cornerRadius: 1).fill(UITheme.gold).frame(width: isUSBA ? 3 : 2.5, height: 11).offset(x: isUSBA ? -2 : 0)
            }
            Text(label).font(.system(size: 7.5, weight: .heavy, design: .monospaced))
                .foregroundColor(active ? UITheme.goldHi : Color(red: 0.6, green: 0.63, blue: 0.7))
        }
    }

    private func miniPortChip(_ txt: String, on: Bool) -> some View {
        Text(txt)
            .font(.system(size: 10, design: .monospaced)).tracking(1)
            .foregroundColor(on ? UITheme.gold : UITheme.dim)
    }

    // MARK: - 3 Mode Tiles
    private var modeTileGrid: some View {
        HStack(spacing: 10) {
            ForEach(ChargerMode.allCases) { m in
                let isSelected = (ble.currentMode == m && ble.pendingMode == nil)
                let isPending = (ble.pendingMode == m)
                Button { ble.switchMode(m) } label: {
                    VStack(spacing: 7) {
                        Image(systemName: m.symbolName).font(.system(size: 22, weight: .light))
                            .foregroundColor(isSelected || isPending ? ble.accentColor : UITheme.muted).frame(height: 30)
                        Text(m.title.uppercased()).font(.system(size: 11, weight: .medium)).tracking(1)
                            .foregroundColor(isSelected ? ble.accentColor : UITheme.muted).lineLimit(1).minimumScaleFactor(0.7)
                        Text(m.subtitle).font(.system(size: 10.5))
                            .foregroundColor(isSelected ? ble.accentColor : UITheme.dim).lineLimit(1)
                    }
                    .frame(maxWidth: .infinity).padding(.vertical, 13).padding(.horizontal, 6)
                    .background(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .fill(isSelected ? ble.accentColor.opacity(0.08) : UITheme.surface)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(isSelected || isPending ? ble.accentColor : UITheme.line,
                                     style: isPending ? StrokeStyle(lineWidth: 1.2, dash: [5]) : StrokeStyle(lineWidth: 1)))
                    )
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - 1-Tap Charging Presets
    private var presetsRow: some View {
        HStack(spacing: 8) {
            ForEach(ChargingPreset.allCases) { preset in
                Button { ble.applyPreset(preset) } label: {
                    VStack(spacing: 3) {
                        HStack(spacing: 4) {
                            Image(systemName: preset.symbolName)
                                .font(.system(size: 11, weight: .bold))
                                .foregroundColor(ble.accentColor)
                            Text(preset.title)
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(.white)
                                .lineLimit(1)
                                .minimumScaleFactor(0.8)
                        }
                        Text(preset.subtitle)
                            .font(.system(size: 9.5))
                            .foregroundColor(UITheme.muted)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 9)
                    .padding(.horizontal, 6)
                    .background(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .fill(UITheme.surface)
                            .overlay(RoundedRectangle(cornerRadius: 14).stroke(UITheme.line, lineWidth: 1))
                    )
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - Dynamic 3-col / 4-col Port Strip
    private var compactPortStrip: some View {
        HStack(spacing: activePorts.count == 4 ? 5 : 8) {
            ForEach(activePorts) { p in
                let r = ble.ports[p] ?? PortReading(id: p)
                let live = r.status == .charging
                let attached = r.status == .attached
                let isSel = (selectedPort == p)
                let isPortOn = ble.portEnabled[p] ?? true
                let remSec = ble.remainingTimerSeconds(for: p)

                Button {
                    withAnimation(.easeInOut(duration: 0.16)) { selectedPort = p }
                } label: {
                    VStack(spacing: 4) {
                        HStack(spacing: 2) {
                            Text(p.shortLabel)
                            Image(systemName: "bolt.fill").font(.system(size: 9))
                        }
                        .font(.system(size: 12, weight: .bold))
                        .padding(.horizontal, activePorts.count == 4 ? 8 : 12).padding(.vertical, 4)
                        .background(Capsule().fill(live ? p.color.opacity(0.18) : UITheme.surface2)
                            .overlay(Capsule().stroke(live ? p.color.opacity(0.5) : (attached ? UITheme.lineHi : UITheme.line), lineWidth: 1)))
                        .foregroundColor(live ? p.color : (attached ? UITheme.text : UITheme.muted))

                        Text(hasAnyTelemetry ? (!isPortOn && !live ? "OFF" : String(format: "%.1fW", r.powerW)) : "--W")
                            .font(.system(size: activePorts.count == 4 ? 17 : 20, weight: .bold, design: .monospaced))
                            .monospacedDigit()
                            .foregroundColor(!isPortOn && !live ? UITheme.bad : .white)
                            .padding(.top, 2)

                        Text(hasAnyTelemetry ? String(format: "%.1fV/%.1fA", r.voltageV, r.currentA) : "-V/-A")
                            .font(.system(size: 9.5, weight: .medium, design: .monospaced))
                            .foregroundColor(UITheme.muted).lineLimit(1).minimumScaleFactor(0.75)

                        Text(!isPortOn && !live ? "Đã tắt" : (hasAnyTelemetry ? r.protocolBadge : "Trống"))
                            .font(.system(size: 9.5, weight: .semibold, design: .monospaced))
                            .padding(.horizontal, 5).padding(.vertical, 2)
                            .background(RoundedRectangle(cornerRadius: 6).fill(live ? p.color.opacity(0.15) : UITheme.surface2))
                            .foregroundColor(live ? p.color : UITheme.dim).lineLimit(1).minimumScaleFactor(0.8)

                        if remSec > 0 {
                            Text("⏱ \(UITheme.formatDuration(Double(remSec)))")
                                .font(.system(size: 9.5, weight: .bold, design: .monospaced))
                                .foregroundColor(ble.accentColor)
                        }
                    }
                    .frame(maxWidth: .infinity).padding(.vertical, 9).padding(.horizontal, 3)
                    .background(RoundedRectangle(cornerRadius: 15).fill(isSel ? UITheme.surface : Color.clear)
                        .overlay(RoundedRectangle(cornerRadius: 15).stroke(isSel ? UITheme.lineHi : Color.clear, lineWidth: 1)))
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - Folder-Tabbed Port Control Card
    private var folderPortInspector: some View {
        let p = selectedPort
        let r = ble.ports[p] ?? PortReading(id: p)
        let portOn = ble.portEnabled[p] ?? true
        let tagHex = String(format: "0x%02X", p.stTag(for: ble.profile))
        let fw = ble.deviceInfo.portFws[p.fwTag(for: ble.profile)] ?? ""
        let remSec = ble.remainingTimerSeconds(for: p)
        let activeMins = remSec > 0 ? (ble.portTimerMinutes[p] ?? 0) : 0
        let batPct = ble.estimatedBatteryPercent(for: p)

        return VStack(spacing: 0) {
            HStack {
                Text("Port Control · \(fw.isEmpty ? "FW –" : "MCU \(fw)")")
                    .font(.system(size: 11.5, design: .monospaced)).foregroundColor(UITheme.muted)
                Spacer()
                HStack(spacing: 6) {
                    Button("Bật hết") { ble.setAllPortsPower(enabled: true) }
                        .font(.system(size: 11, weight: .semibold))
                        .padding(.horizontal, 9).padding(.vertical, 4)
                        .background(Capsule().fill(UITheme.surface2).overlay(Capsule().stroke(UITheme.line, lineWidth: 1)))
                        .foregroundColor(UITheme.text)
                    Button("Tắt hết") { ble.setAllPortsPower(enabled: false) }
                        .font(.system(size: 11, weight: .semibold))
                        .padding(.horizontal, 9).padding(.vertical, 4)
                        .background(Capsule().fill(UITheme.bad.opacity(0.14)).overlay(Capsule().stroke(UITheme.bad.opacity(0.38), lineWidth: 1)))
                        .foregroundColor(Color(red: 0.99, green: 0.65, blue: 0.65))
                }
            }
            .padding(.horizontal, 14).padding(.top, 11).padding(.bottom, 8)

            HStack(spacing: 0) {
                ForEach(activePorts) { tab in
                    let on = (tab == selectedPort)
                    Button { withAnimation(.easeInOut(duration: 0.16)) { selectedPort = tab } } label: {
                        VStack(spacing: 0) {
                            Text(tab.shortLabel).font(.system(size: 14.5, weight: .bold))
                                .foregroundColor(on ? .white : UITheme.muted).frame(maxWidth: .infinity, minHeight: 38)
                            Capsule().fill(on ? tab.color : Color.clear).frame(width: 40, height: 2.5)
                        }
                        .background(TopRoundedShape(radius: 14).fill(on ? UITheme.surface2 : Color.clear))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 6)

            VStack(spacing: 11) {
                HStack(spacing: 6) {
                    HStack(spacing: 7) {
                        Circle().fill(!portOn ? UITheme.bad : (r.status == .charging ? UITheme.ok : (r.status == .attached ? UITheme.warn : UITheme.dim))).frame(width: 7, height: 7)
                        Text(!portOn ? "\(p.label) · Đã tắt nguồn"
                             : (r.status == .charging ? "\(p.label) · Đang sạc \(String(format: "%.1f W", r.powerW))" : "\(p.label) · \(r.status.label)"))
                            .font(.system(size: 12.5, weight: .semibold)).foregroundColor(UITheme.text)
                            .lineLimit(1).minimumScaleFactor(0.8)
                    }
                    Spacer(minLength: 4)
                    let devHint = portOn ? AOHIProtocol.detectDeviceType(voltageV: r.voltageV, currentA: r.currentA, watts: r.powerW, proto: r.protocolBadge) : ""
                    if !devHint.isEmpty {
                        Text(devHint)
                            .font(.system(size: 10, weight: .bold))
                            .foregroundColor(ble.accentColor)
                            .padding(.horizontal, 7).padding(.vertical, 3)
                            .background(Capsule().fill(ble.accentColor.opacity(0.14)))
                            .lineLimit(1)
                    }
                    Text(!portOn ? "OFF" : r.protocolBadge)
                        .font(.system(size: 10.5, weight: .semibold, design: .monospaced))
                        .foregroundColor(!portOn ? UITheme.bad : p.color)
                        .padding(.horizontal, 7).padding(.vertical, 3)
                        .background(Capsule().fill((!portOn ? UITheme.bad : p.color).opacity(0.15)))
                        .lineLimit(1)
                }

                // Controls box: Port ON/OFF + Auto Cut-off + Timer + Target %
                VStack(spacing: 10) {
                    Toggle(isOn: Binding(get: { ble.portEnabled[p] ?? true }, set: { ble.setPortPower(p, enabled: $0) })) {
                        VStack(alignment: .leading, spacing: 1) {
                            Text("Port Settings · \(p.label)").font(.system(size: 13, weight: .semibold)).foregroundColor(.white)
                            Text(ble.pendingPortSwitch == p ? "Đang gửi lệnh CMD 5 (\(tagHex))…"
                                 : (ble.registers[p.stTag(for: ble.profile)] == 1 ? "Đang bật nguồn (\(tagHex)=1)"
                                    : (portOn ? "Sẵn sàng (\(tagHex) · trống đọc 0)" : "Đã ngắt nguồn (\(tagHex)=0)")))
                                .font(.system(size: 10.5)).foregroundColor(UITheme.muted)
                        }
                    }
                    .tint(p.color)

                    Divider().overlay(UITheme.line)

                    // Hardware Per-Port Wattage Cap (Real Custom Mode: Tag 0x06 / 0x0B / 0x10 / 0x18)
                    let maxPortW = p.maxWatts(for: ble.profile)
                    let capTagHex = String(format: "0x%02X", p.capTag(for: ble.profile))
                    let quickCaps = Array(Set([20, 45, 65, 100, maxPortW].filter { $0 <= maxPortW })).sorted()
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            VStack(alignment: .leading, spacing: 1) {
                                Text("Giới hạn công suất phần cứng (Custom)").font(.system(size: 12, weight: .semibold)).foregroundColor(.white)
                                Text("Ghi trực tiếp \(capTagHex) (tự chuyển Custom Mode)").font(.system(size: 10)).foregroundColor(UITheme.muted)
                            }
                            Spacer()
                            Text("\(Int(min(Double(maxPortW), max(5.0, capDraftWatts))))W / \(maxPortW)W")
                                .font(.system(size: 12, weight: .bold, design: .monospaced))
                                .foregroundColor(UITheme.goldHi)
                        }
                        Slider(
                            value: Binding(
                                get: { min(Double(maxPortW), max(5.0, capDraftWatts)) },
                                set: { capDraftWatts = ($0 / 5.0).rounded() * 5.0 }
                            ),
                            in: 5.0...Double(maxPortW),
                            step: 5.0
                        )
                        .tint(UITheme.gold)
                        HStack(spacing: 5) {
                            ForEach(quickCaps, id: \.self) { w in
                                let lbl = (w == maxPortW) ? "Max" : "\(w)W"
                                let active = Int(capDraftWatts) == w
                                Button(lbl) {
                                    capDraftWatts = Double(w)
                                    ble.setPortWattCap(p, watts: Double(w))
                                }
                                .font(.system(size: 10.5, weight: .semibold, design: .monospaced))
                                .frame(maxWidth: .infinity).padding(.vertical, 5)
                                .background(Capsule().fill(active ? UITheme.gold.opacity(0.2) : UITheme.surface2)
                                    .overlay(Capsule().stroke(active ? UITheme.gold : UITheme.line, lineWidth: 1)))
                                .foregroundColor(active ? UITheme.goldHi : UITheme.muted)
                                .buttonStyle(.plain)
                            }
                            Button("Áp dụng") {
                                ble.setPortWattCap(p, watts: min(Double(maxPortW), max(5.0, capDraftWatts)))
                            }
                            .font(.system(size: 10.5, weight: .bold))
                            .padding(.horizontal, 10).padding(.vertical, 5)
                            .background(Capsule().fill(UITheme.gold))
                            .foregroundColor(UITheme.goldInk)
                            .buttonStyle(.plain)
                        }

                        // 1-Tap Multi-Port Custom Mode Presets
                        VStack(alignment: .leading, spacing: 5) {
                            Text("Preset nhanh nhiều cổng (1 khung CMD 5)")
                                .font(.system(size: 10.5, weight: .semibold)).foregroundColor(UITheme.muted)
                            HStack(spacing: 5) {
                                Button("Làm việc") {
                                    ble.applyCustomWattPreset([.c1: 100, .c2: 45, .c3: 45, .a: 18], label: "Làm việc")
                                    capDraftWatts = ble.portCapWatts[p] ?? capDraftWatts
                                }
                                .font(.system(size: 10, weight: .semibold))
                                .frame(maxWidth: .infinity).padding(.vertical, 5)
                                .background(Capsule().fill(UITheme.surface2).overlay(Capsule().stroke(UITheme.line, lineWidth: 1)))
                                .foregroundColor(UITheme.text)
                                .buttonStyle(.plain)

                                Button("Tối đa C1") {
                                    ble.applyCustomWattPreset([.c1: 140, .c2: 20, .c3: 20, .a: 10], label: "Tối đa C1")
                                    capDraftWatts = ble.portCapWatts[p] ?? capDraftWatts
                                }
                                .font(.system(size: 10, weight: .semibold))
                                .frame(maxWidth: .infinity).padding(.vertical, 5)
                                .background(Capsule().fill(UITheme.surface2).overlay(Capsule().stroke(UITheme.line, lineWidth: 1)))
                                .foregroundColor(UITheme.text)
                                .buttonStyle(.plain)

                                Button("Mát đêm") {
                                    ble.applyCustomWattPreset([.c1: 30, .c2: 20, .c3: 20, .a: 10], label: "Mát đêm")
                                    capDraftWatts = ble.portCapWatts[p] ?? capDraftWatts
                                }
                                .font(.system(size: 10, weight: .semibold))
                                .frame(maxWidth: .infinity).padding(.vertical, 5)
                                .background(Capsule().fill(UITheme.surface2).overlay(Capsule().stroke(UITheme.line, lineWidth: 1)))
                                .foregroundColor(UITheme.text)
                                .buttonStyle(.plain)
                            }
                            HStack(spacing: 5) {
                                Button(ble.hasSavedCustomPreset ? "Áp dụng 'Của tôi'" : "Của tôi (chưa lưu)") {
                                    ble.applySavedCustomWattPreset()
                                    capDraftWatts = ble.portCapWatts[p] ?? capDraftWatts
                                }
                                .font(.system(size: 10, weight: .semibold))
                                .frame(maxWidth: .infinity).padding(.vertical, 5)
                                .background(Capsule().fill(ble.hasSavedCustomPreset ? UITheme.gold.opacity(0.16) : UITheme.surface2)
                                    .overlay(Capsule().stroke(ble.hasSavedCustomPreset ? UITheme.gold.opacity(0.5) : UITheme.line, lineWidth: 1)))
                                .foregroundColor(ble.hasSavedCustomPreset ? UITheme.goldHi : UITheme.muted)
                                .buttonStyle(.plain)

                                Button("+ Lưu hiện tại") {
                                    ble.saveCurrentCustomWattPreset()
                                }
                                .font(.system(size: 10, weight: .bold))
                                .padding(.horizontal, 10).padding(.vertical, 5)
                                .background(Capsule().fill(UITheme.surface2).overlay(Capsule().stroke(UITheme.gold.opacity(0.45), lineWidth: 1)))
                                .foregroundColor(UITheme.goldHi)
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.top, 4)
                    }

                    Divider().overlay(UITheme.line)

                    Toggle(isOn: Binding(get: { ble.portAutoCutoff[p] ?? false }, set: { ble.setPortAutoCutoff(p, enabled: $0) })) {
                        VStack(alignment: .leading, spacing: 1) {
                            Text("Tự ngắt khi sạc đầy (Auto Cut-off)").font(.system(size: 13, weight: .semibold)).foregroundColor(.white)
                            Text("Tự gửi CMD 5 ngắt cổng khi < 2W liên tục \(ble.cutoffDelayMinutes) phút")
                                .font(.system(size: 10.5)).foregroundColor(UITheme.muted)
                        }
                    }
                    .tint(ble.accentColor)

                    Divider().overlay(UITheme.line)

                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("Hẹn giờ tự tắt cổng").font(.system(size: 12, weight: .semibold)).foregroundColor(.white)
                            Spacer()
                            Text(remSec > 0 ? "Còn \(UITheme.formatDuration(Double(remSec)))" : "Không hẹn")
                                .font(.system(size: 11.5, design: .monospaced)).foregroundColor(ble.accentColor)
                        }
                        HStack(spacing: 5) {
                            ForEach([0, 15, 30, 60, 120, 180], id: \.self) { m in
                                let label = m == 0 ? "Tắt" : (m >= 60 ? "\(m/60)h" : "\(m)p")
                                let isOn = (activeMins == m)
                                Button(label) { ble.setPortTimer(p, minutes: m) }
                                    .font(.system(size: 11, weight: .semibold, design: .monospaced))
                                    .frame(maxWidth: .infinity).padding(.vertical, 5)
                                    .background(Capsule().fill(isOn ? ble.accentColor : UITheme.surface2)
                                        .overlay(Capsule().stroke(isOn ? ble.accentColor : UITheme.line, lineWidth: 1)))
                                    .foregroundColor(isOn ? UITheme.goldInk : UITheme.muted)
                                    .buttonStyle(.plain)
                            }
                        }
                    }

                    Divider().overlay(UITheme.line)

                    targetPercentPickerRow(for: p, currentPct: batPct)
                }
                .padding(11)
                .background(RoundedRectangle(cornerRadius: 14).fill(Color.black.opacity(0.34)).overlay(RoundedRectangle(cornerRadius: 14).stroke(UITheme.line, lineWidth: 1)))

                HStack(spacing: 6) {
                    portMiniStat("Năng lượng", String(format: "%.2f Wh", r.energyWh))
                    portMiniStat("Dung lượng", "\(Int(r.chargeMah.rounded())) mAh")
                    portMiniStat("Đỉnh cổng", String(format: "%.1f W", r.peakW))
                    portMiniStat("Thời gian", r.activeSec >= 60 ? "\(Int(r.activeSec / 60))p" : "\(Int(r.activeSec))s")
                }

                // Battery % added + ETA estimator
                HStack {
                    Menu {
                        ForEach(batteryPresets, id: \.1) { title, wh in
                            Button(title) { ble.setPortBatteryCapacity(p, wh: wh) }
                        }
                    } label: {
                        HStack(spacing: 4) {
                            Text("Pin: \(Int(ble.portBatteryWh[p] ?? 72)) Wh")
                            Image(systemName: "chevron.up.chevron.down").font(.system(size: 9))
                        }
                        .font(.system(size: 11.5, weight: .medium))
                        .foregroundColor(UITheme.text)
                        .padding(.horizontal, 9).padding(.vertical, 5)
                        .background(RoundedRectangle(cornerRadius: 8).fill(Color.black.opacity(0.36)).overlay(RoundedRectangle(cornerRadius: 8).stroke(UITheme.line, lineWidth: 1)))
                    }
                    Spacer()
                    Text("+\(batPct)% · \(ble.estimatedEtaText(for: p))")
                        .font(.system(size: 11.5, weight: .bold, design: .monospaced))
                        .foregroundColor(UITheme.ok)
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                }

                cableAnalyzerRow(for: p)

                RuledMiniChartCanvas(values: r.sparkline, color: p.color, minScale: 10, showGrid: false)
                    .frame(height: 44)
                    .background(RoundedRectangle(cornerRadius: 12).fill(Color.black.opacity(0.36)).overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1)))

                quickDevicePickerRow(for: p)

                TextField("Đặt tên thiết bị ở cổng này (vd: MacBook Pro)…", text: $draftPortName)
                    .font(.system(size: 13)).foregroundColor(UITheme.text)
                    .padding(.horizontal, 12).padding(.vertical, 8)
                    .background(RoundedRectangle(cornerRadius: 11).fill(Color.black.opacity(0.38)).overlay(RoundedRectangle(cornerRadius: 11).stroke(UITheme.line, lineWidth: 1)))
                    .onChange(of: draftPortName) { val in ble.setPortLabel(selectedPort, text: val) }
            }
            .padding(14)
            .background(UITheme.surface2)
        }
        .background(UITheme.surface)
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 20).stroke(UITheme.line, lineWidth: 1))
    }

    private func portMiniStat(_ title: String, _ val: String) -> some View {
        VStack(spacing: 2) {
            Text(title).font(.system(size: 9.5)).foregroundColor(UITheme.muted)
            Text(val).font(.system(size: 12, weight: .bold, design: .monospaced)).foregroundColor(UITheme.text).lineLimit(1).minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity).padding(.vertical, 7).padding(.horizontal, 4)
        .background(RoundedRectangle(cornerRadius: 11).fill(Color.black.opacity(0.32)).overlay(RoundedRectangle(cornerRadius: 11).stroke(UITheme.line, lineWidth: 1)))
    }

    // MARK: - Dual Metric Cards
    private var dualMetricCards: some View {
        let temp = ble.temperatureC
        let isHot = (temp ?? 0) >= ble.hotThresholdC
        let isWarm = !isHot && (temp ?? 0) >= (ble.hotThresholdC - 10)
        let tempLabel = temp == nil ? "–" : (isHot ? "Nóng" : (isWarm ? "Ấm" : "Mát"))
        let tempColor: Color = temp == nil ? UITheme.muted : (isHot ? UITheme.bad : (isWarm ? UITheme.warn : UITheme.ok))

        return HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 5) {
                HStack {
                    Text("Total Output Power").font(.system(size: 11.5)).foregroundColor(UITheme.muted).lineLimit(1)
                    Spacer()
                    Text(String(format: "Đỉnh %.0fW", ble.peakWatts))
                        .font(.system(size: 10, weight: .semibold, design: .monospaced)).foregroundColor(UITheme.muted)
                        .padding(.horizontal, 6).padding(.vertical, 2).background(Capsule().fill(UITheme.surface2))
                }
                HStack(alignment: .firstTextBaseline, spacing: 2) {
                    Text(hasAnyTelemetry ? String(format: "%.1f", ble.totalWatts) : "--")
                        .font(.system(size: 25, weight: .bold, design: .monospaced)).monospacedDigit().foregroundColor(.white)
                    Text("W").font(.system(size: 13, weight: .semibold, design: .monospaced)).foregroundColor(UITheme.muted)
                }
                Text("\(String(format: "%.2f", ble.totalAmps))A · \(ble.formattedCost(wh: ble.totalWh))")
                    .font(.system(size: 10.5, design: .monospaced)).foregroundColor(UITheme.muted).lineLimit(1)
                RuledMiniChartCanvas(values: ble.totalSparkline, color: ble.accentColor, minScale: 30, showGrid: true).frame(height: 52)
            }
            .padding(13).frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 18).fill(UITheme.surface).overlay(RoundedRectangle(cornerRadius: 18).stroke(UITheme.line, lineWidth: 1)))

            VStack(alignment: .leading, spacing: 5) {
                HStack {
                    Text("Temperature").font(.system(size: 11.5)).foregroundColor(UITheme.muted).lineLimit(1)
                    Spacer()
                    Text(tempLabel).font(.system(size: 10, weight: .bold)).foregroundColor(tempColor)
                        .padding(.horizontal, 7).padding(.vertical, 2).background(Capsule().fill(tempColor.opacity(0.15)))
                }
                HStack(alignment: .firstTextBaseline, spacing: 2) {
                    Text(temp == nil ? "--" : "\(temp!)")
                        .font(.system(size: 25, weight: .bold, design: .monospaced)).monospacedDigit().foregroundColor(.white)
                    Text("°C").font(.system(size: 13, weight: .semibold, design: .monospaced)).foregroundColor(UITheme.muted)
                }
                Text("Bảo vệ: \(ble.hotThresholdC)°C").font(.system(size: 10.5, design: .monospaced)).foregroundColor(UITheme.muted)
                RuledMiniChartCanvas(values: ble.tempSparkline, color: PortID.c2.color, minScale: 45, showGrid: true, autoFloor: true).frame(height: 52)
            }
            .padding(13).frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 18).fill(UITheme.surface).overlay(RoundedRectangle(cornerRadius: 18).stroke(UITheme.line, lineWidth: 1)))
        }
    }

    // MARK: - Keep Screen On
    private var keepScreenOnCard: some View {
        Toggle(isOn: $ble.keepScreenAwake) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Keep Screen On").font(.system(size: 14, weight: .semibold)).foregroundColor(.white)
                Text("Giữ màn hình điện thoại sáng khi đang nối sạc").font(.system(size: 11.5)).foregroundColor(UITheme.muted)
            }
        }
        .tint(ble.accentColor)
        .padding(.horizontal, 16).padding(.vertical, 13)
        .background(RoundedRectangle(cornerRadius: 18).fill(UITheme.surface).overlay(RoundedRectangle(cornerRadius: 18).stroke(UITheme.line, lineWidth: 1)))
    }

    // MARK: - Cable Quality & Voltage Ripple Analyzer
    private func cableAnalyzerRow(for port: PortID) -> some View {
        let cable = ble.cableRatingInfo(for: port)
        let ripple = ble.voltageRippleInfo(for: port)
        let stage = ble.chargingStage(for: port)
        let doctor = ble.slowChargeAdvice(for: port)
        return VStack(alignment: .leading, spacing: 7) {
            HStack {
                Text("Cáp: \(cable.label)").font(.system(size: 11.5, weight: .semibold, design: .monospaced)).foregroundColor(cable.isEmarker ? UITheme.goldHi : UITheme.text)
                Spacer()
                Text(ripple.text).font(.system(size: 11, weight: .medium, design: .monospaced)).foregroundColor(ripple.isStable ? UITheme.ok : UITheme.warn)
            }
            HStack {
                Text(ble.cableResistanceSummary(for: port)).font(.system(size: 10.5, design: .monospaced)).foregroundColor(UITheme.muted)
                Spacer()
                if let st = stage {
                    let col: Color = st.1 == 2 ? UITheme.ok : (st.1 == 1 ? UITheme.warn : UITheme.goldHi)
                    Text(st.0).font(.system(size: 10, weight: .semibold))
                        .padding(.horizontal, 7).padding(.vertical, 2)
                        .background(RoundedRectangle(cornerRadius: 6).fill(col.opacity(0.14)))
                        .foregroundColor(col)
                }
            }
            if let doc = doctor {
                Text(doc).font(.system(size: 11)).foregroundColor(UITheme.goldHi)
                    .padding(8).frame(maxWidth: .infinity, alignment: .leading)
                    .background(RoundedRectangle(cornerRadius: 9).fill(UITheme.warn.opacity(0.12)).overlay(RoundedRectangle(cornerRadius: 9).stroke(UITheme.warn.opacity(0.35), lineWidth: 1)))
            }
        }
        .padding(10)
        .background(RoundedRectangle(cornerRadius: 12).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1)))
    }

    private func targetPercentPickerRow(for port: PortID, currentPct: Int) -> some View {
        let tgt = ble.portTargetPct[port] ?? 0
        return VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text("Tự ngắt khi nạp đủ % pin").font(.system(size: 12, weight: .semibold)).foregroundColor(.white)
                Spacer()
                Text(tgt > 0 ? "Hiện +\(currentPct)% / +\(tgt)%" : "Không đặt")
                    .font(.system(size: 11.5, design: .monospaced)).foregroundColor(UITheme.ok)
            }
            HStack(spacing: 5) {
                ForEach([0, 20, 40, 60, 80], id: \.self) { pct in
                    let isOn = (tgt == pct)
                    Button(pct == 0 ? "Tắt" : "+\(pct)%") { ble.setPortTargetPercent(port, percent: pct) }
                        .font(.system(size: 11, weight: .semibold, design: .monospaced))
                        .frame(maxWidth: .infinity).padding(.vertical, 5)
                        .background(Capsule().fill(isOn ? UITheme.ok : UITheme.surface2)
                            .overlay(Capsule().stroke(isOn ? UITheme.ok : UITheme.line, lineWidth: 1)))
                        .foregroundColor(isOn ? UITheme.goldInk : UITheme.muted)
                        .buttonStyle(.plain)
                }
            }
        }
    }

    // MARK: - 1-Tap Quick Device Picker
    private func quickDevicePickerRow(for port: PortID) -> some View {
        let curName = ble.portLabels[port] ?? ""
        return ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                ForEach(QuickDevicePreset.all) { preset in
                    let isOn = (curName == preset.name)
                    Button {
                        ble.applyQuickDevice(preset, to: port)
                        draftPortName = preset.name
                    } label: {
                        Text("\(preset.shortTitle) · \(Int(preset.wh))Wh")
                            .font(.system(size: 10.5, weight: .semibold))
                            .padding(.horizontal, 9).padding(.vertical, 5)
                            .background(
                                Capsule()
                                    .fill(isOn ? ble.accentColor.opacity(0.16) : Color.black.opacity(0.36))
                                    .overlay(Capsule().stroke(isOn ? ble.accentColor.opacity(0.6) : UITheme.line, lineWidth: 1))
                            )
                            .foregroundColor(isOn ? ble.accentColor : UITheme.muted)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}

// MARK: - Desk OLED Power Meter & Auto StandBy Mode (Full-Screen Always-On · 3 Watch Faces + Burn-in Shift)
struct DeskModeView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @Environment(\.dismiss) private var dismiss
    @State private var forceStandbyClock = false

    private static let clockFormatter: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss"
        return f
    }()

    private static let bigClockFormatter: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "HH:mm"
        return f
    }()

    private static let dateFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "vi_VN")
        f.dateFormat = "EEEE, dd/MM"
        return f
    }()

    private static let burnInOffsets: [(CGFloat, CGFloat)] = [
        (0, 0), (4, -3), (-4, 3), (3, 4), (-3, -4), (5, 0)
    ]

    var body: some View {
        let maxW = ble.profile.maxWatts
        let pct = min(1.0, max(0.0, ble.totalWatts / maxW))
        let activePorts = ble.profile.ports
        let isRed = (ble.deskTheme == .red)
        let primaryTint: Color = isRed ? Color(red: 1.0, green: 0.27, blue: 0.23) : ble.accentColor
        let mainText: Color = isRed ? Color(red: 1.0, green: 0.27, blue: 0.23) : .white
        let subText: Color = isRed ? Color(red: 0.60, green: 0.12, blue: 0.12) : UITheme.muted

        let hasLiveConn = ble.connectionState.isConnected || ble.connectionState == .demo
        let isStandbyClock = forceStandbyClock || (ble.totalWatts < 0.5 && hasLiveConn)
        let minuteSlot = Int(ble.timerTickNow.timeIntervalSince1970 / 60.0) % Self.burnInOffsets.count
        let shift = Self.burnInOffsets[minuteSlot]

        ZStack {
            Color.black.ignoresSafeArea()

            VStack(spacing: 16) {
                // Top bar: clock + temp + exit
                HStack(spacing: 10) {
                    Text(Self.clockFormatter.string(from: ble.timerTickNow))
                        .font(.system(size: 18, weight: .bold, design: .monospaced))
                        .monospacedDigit()
                        .foregroundColor(subText)

                    Spacer()

                    if let temp = ble.temperatureC {
                        HStack(spacing: 4) {
                            Circle()
                                .fill(isRed ? primaryTint : (temp >= ble.hotThresholdC ? UITheme.bad : UITheme.ok))
                                .frame(width: 7, height: 7)
                            Text("\(temp) °C")
                                .font(.system(size: 13, weight: .bold, design: .monospaced))
                                .foregroundColor(isRed ? primaryTint : (temp >= ble.hotThresholdC ? UITheme.bad : UITheme.text))
                        }
                        .padding(.horizontal, 11)
                        .padding(.vertical, 5)
                        .background(Capsule().fill(Color(white: 0.06)).overlay(Capsule().stroke(isRed ? Color(red: 0.35, green: 0.08, blue: 0.08) : UITheme.line, lineWidth: 1)))
                    }

                    Button {
                        ble.isDeskModeActive = false
                        dismiss()
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "xmark")
                                .font(.system(size: 11, weight: .bold))
                            Text("Thoát")
                                .font(.system(size: 12.5, weight: .bold))
                        }
                        .foregroundColor(mainText)
                        .padding(.horizontal, 13)
                        .padding(.vertical, 6)
                        .background(Capsule().fill(Color(white: 0.10)).overlay(Capsule().stroke(isRed ? Color(red: 0.45, green: 0.1, blue: 0.1) : UITheme.lineHi, lineWidth: 1)))
                    }
                    .buttonStyle(.plain)
                }

                // 3-Theme Watch Face Picker + StandBy Clock Toggle
                HStack(spacing: 6) {
                    ForEach(DeskOLEDTheme.allCases) { theme in
                        let on = (ble.deskTheme == theme && !forceStandbyClock)
                        Button(theme.title) {
                            withAnimation(.easeInOut(duration: 0.2)) {
                                forceStandbyClock = false
                                ble.deskTheme = theme
                            }
                        }
                        .font(.system(size: 11, weight: .bold))
                        .padding(.horizontal, 10).padding(.vertical, 5)
                        .background(
                            Capsule()
                                .fill(on ? primaryTint.opacity(0.18) : Color(white: 0.07))
                                .overlay(Capsule().stroke(on ? primaryTint.opacity(0.6) : (isRed ? Color(red: 0.28, green: 0.06, blue: 0.06) : UITheme.line), lineWidth: 1))
                        )
                        .foregroundColor(on ? primaryTint : subText)
                        .buttonStyle(.plain)
                    }

                    Button(isStandbyClock ? "Công suất" : "Màn chờ") {
                        withAnimation(.easeInOut(duration: 0.25)) {
                            forceStandbyClock.toggle()
                        }
                    }
                    .font(.system(size: 11, weight: .bold))
                    .padding(.horizontal, 10).padding(.vertical, 5)
                    .background(
                        Capsule()
                            .fill(isStandbyClock ? primaryTint.opacity(0.22) : Color(white: 0.07))
                            .overlay(Capsule().stroke(isStandbyClock ? primaryTint.opacity(0.65) : UITheme.line, lineWidth: 1))
                    )
                    .foregroundColor(isStandbyClock ? primaryTint : subText)
                    .buttonStyle(.plain)
                }

                Spacer(minLength: 4)

                // Center Display: Auto StandBy Idle Clock OR Speed Gauge OR Giant Digital Wattage
                if isStandbyClock {
                    VStack(spacing: 10) {
                        Text("STANDBY OLED · 0W")
                            .font(.system(size: 11, weight: .bold, design: .monospaced))
                            .tracking(2.2)
                            .foregroundColor(primaryTint.opacity(0.75))

                        Text(Self.bigClockFormatter.string(from: ble.timerTickNow))
                            .font(.system(size: 86, weight: .black, design: .monospaced))
                            .monospacedDigit()
                            .foregroundColor(mainText.opacity(0.82))
                            .minimumScaleFactor(0.55)
                            .lineLimit(1)

                        Text(Self.dateFormatter.string(from: ble.timerTickNow).capitalized)
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundColor(subText)

                        Text("Chống burn-in OLED · Cắm thiết bị (≥0.5W) để tự bừng sáng")
                            .font(.system(size: 11))
                            .foregroundColor(subText.opacity(0.7))
                            .multilineTextAlignment(.center)
                            .padding(.top, 4)
                    }
                    .padding(.horizontal, 12)
                } else if ble.deskTheme == .gauge {
                    VStack(spacing: 10) {
                        ZStack {
                            Circle()
                                .trim(from: 0, to: 0.75)
                                .stroke(Color(white: 0.12), style: StrokeStyle(lineWidth: 14, lineCap: .round))
                                .rotationEffect(.degrees(135))
                            Circle()
                                .trim(from: 0, to: CGFloat(0.75 * pct))
                                .stroke(
                                    LinearGradient(colors: [primaryTint.opacity(0.75), primaryTint], startPoint: .leading, endPoint: .trailing),
                                    style: StrokeStyle(lineWidth: 14, lineCap: .round)
                                )
                                .rotationEffect(.degrees(135))
                                .animation(.easeOut(duration: 0.35), value: pct)

                            VStack(spacing: 4) {
                                Text(ble.currentMode?.title.uppercased() ?? "POWER")
                                    .font(.system(size: 10.5, weight: .bold, design: .monospaced))
                                    .tracking(1.8)
                                    .foregroundColor(primaryTint)
                                HStack(alignment: .firstTextBaseline, spacing: 3) {
                                    Text(String(format: "%.1f", ble.totalWatts))
                                        .font(.system(size: 52, weight: .black, design: .monospaced))
                                        .monospacedDigit()
                                        .foregroundColor(.white)
                                        .minimumScaleFactor(0.5)
                                        .lineLimit(1)
                                    Text("W")
                                        .font(.system(size: 20, weight: .bold, design: .monospaced))
                                        .foregroundColor(primaryTint)
                                }
                                Text("\(Int((pct * 100).rounded()))% / \(Int(maxW))W")
                                    .font(.system(size: 12, weight: .bold, design: .monospaced))
                                    .foregroundColor(UITheme.muted)
                            }
                        }
                        .frame(width: 232, height: 232)

                        Text("\(String(format: "%.2f", ble.totalWh)) Wh · \(ble.formattedCost(wh: ble.totalWh))")
                            .font(.system(size: 12, design: .monospaced))
                            .foregroundColor(UITheme.muted)
                    }
                } else {
                    VStack(spacing: 8) {
                        Text(ble.currentMode?.title.uppercased() ?? ble.profile.title.uppercased())
                            .font(.system(size: 11.5, weight: .bold, design: .monospaced))
                            .tracking(2)
                            .foregroundColor(primaryTint)

                        HStack(alignment: .firstTextBaseline, spacing: 6) {
                            Text(String(format: "%.1f", ble.totalWatts))
                                .font(.system(size: 76, weight: .black, design: .monospaced))
                                .monospacedDigit()
                                .foregroundColor(mainText)
                                .minimumScaleFactor(0.5)
                                .lineLimit(1)
                            Text("W")
                                .font(.system(size: 28, weight: .bold, design: .monospaced))
                                .foregroundColor(primaryTint)
                        }

                        GeometryReader { geo in
                            ZStack(alignment: .leading) {
                                Capsule().fill(isRed ? Color(red: 0.14, green: 0.03, blue: 0.03) : Color(white: 0.12))
                                Capsule()
                                    .fill(LinearGradient(colors: [primaryTint.opacity(0.7), primaryTint], startPoint: .leading, endPoint: .trailing))
                                    .frame(width: max(8, geo.size.width * CGFloat(pct)))
                                    .animation(.easeOut(duration: 0.35), value: pct)
                            }
                        }
                        .frame(height: 8)
                        .frame(maxWidth: 360)

                        Text("\(Int((pct * 100).rounded()))% / \(Int(maxW))W · \(String(format: "%.2f", ble.totalWh)) Wh · \(ble.formattedCost(wh: ble.totalWh))")
                            .font(.system(size: 12, design: .monospaced))
                            .foregroundColor(subText)
                            .padding(.top, 2)
                    }
                }

                Spacer(minLength: 4)

                // Live Port Columns
                HStack(spacing: 8) {
                    ForEach(activePorts) { p in
                        let r = ble.ports[p] ?? PortReading(id: p)
                        let live = r.status == .charging
                        let isPortOn = ble.portEnabled[p] ?? true
                        let pTint: Color = isRed ? primaryTint : p.color
                        VStack(spacing: 4) {
                            Text(p.shortLabel)
                                .font(.system(size: 11.5, weight: .heavy, design: .monospaced))
                                .foregroundColor(live ? pTint : subText)
                            Text(!isPortOn && !live ? "OFF" : String(format: "%.1fW", r.powerW))
                                .font(.system(size: activePorts.count == 4 ? 17 : 21, weight: .bold, design: .monospaced))
                                .monospacedDigit()
                                .foregroundColor(!isPortOn && !live ? UITheme.bad : (live ? mainText : subText.opacity(0.6)))
                                .lineLimit(1)
                                .minimumScaleFactor(0.7)
                            Text(String(format: "%.1fV · %.1fA", r.voltageV, r.currentA))
                                .font(.system(size: 9.5, design: .monospaced))
                                .foregroundColor(subText)
                                .lineLimit(1)
                                .minimumScaleFactor(0.75)
                            Text(r.protocolBadge)
                                .font(.system(size: 9.5, weight: .semibold, design: .monospaced))
                                .foregroundColor(live ? pTint : subText.opacity(0.6))
                                .lineLimit(1)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                        .padding(.horizontal, 4)
                        .background(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .fill(isRed ? Color(red: 0.05, green: 0.01, blue: 0.01) : Color(white: 0.05))
                                .overlay(RoundedRectangle(cornerRadius: 16).stroke(live ? pTint.opacity(0.48) : (isRed ? Color(red: 0.22, green: 0.05, blue: 0.05) : Color(white: 0.14)), lineWidth: 1))
                        )
                    }
                }
                .opacity(isStandbyClock ? 0.45 : 1.0)
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 16)
            .offset(x: shift.0, y: shift.1)
            .animation(.easeInOut(duration: 0.8), value: minuteSlot)
        }
        .statusBar(hidden: true)
        .onAppear { ble.isDeskModeActive = true }
        .onDisappear {
            ble.isDeskModeActive = false
            ble.markUserActivity()
        }
    }
}

private struct MiniArcShape: Shape {
    var progress: Double
    var animatableData: Double { get { progress } set { progress = newValue } }
    func path(in rect: CGRect) -> Path {
        var p = Path()
        p.addArc(center: CGPoint(x: rect.midX, y: rect.maxY), radius: min(rect.width / 2, rect.height),
                 startAngle: .degrees(180), endAngle: .degrees(180 + 180 * max(0, min(1, progress))), clockwise: false)
        return p
    }
}

private struct TopRoundedShape: Shape {
    var radius: CGFloat
    func path(in rect: CGRect) -> Path {
        Path(UIBezierPath(roundedRect: rect, byRoundingCorners: [.topLeft, .topRight], cornerRadii: CGSize(width: radius, height: radius)).cgPath)
    }
}

private struct RuledMiniChartCanvas: View {
    let values: [Double]; let color: Color; let minScale: Double; let showGrid: Bool; var autoFloor: Bool = false
    var body: some View {
        Canvas { ctx, size in
            if showGrid {
                for i in 0..<6 {
                    let y = 6 + (size.height - 12) * CGFloat(i) / 5.0
                    var g = Path(); g.move(to: CGPoint(x: 0, y: y)); g.addLine(to: CGPoint(x: size.width, y: y))
                    ctx.stroke(g, with: .color(Color.white.opacity(0.08)), lineWidth: 1)
                }
            }
            guard values.count >= 2 else { return }
            let hi = max(minScale, values.max() ?? minScale), lo = autoFloor ? max(0, (values.min() ?? 0) - 5) : 0, span = max(5.0, hi - lo)
            var line = Path()
            for (idx, v) in values.enumerated() {
                let x = size.width * CGFloat(idx) / CGFloat(values.count - 1)
                let y = size.height - 4 - CGFloat((v - lo) / span) * (size.height - 10)
                if idx == 0 { line.move(to: CGPoint(x: x, y: y)) } else { line.addLine(to: CGPoint(x: x, y: y)) }
            }
            var area = line; area.addLine(to: CGPoint(x: size.width, y: size.height)); area.addLine(to: CGPoint(x: 0, y: size.height)); area.closeSubpath()
            ctx.fill(area, with: .color(color.opacity(0.18)))
            ctx.stroke(line, with: .color(color), style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
        }
    }
}

/// v5.0 chrono dial tick marks (Apple Watch Ultra style).
private struct ChronoTickShape: Shape {
    var count: Int
    var length: CGFloat
    var skipEvery: Int = 0
    func path(in rect: CGRect) -> Path {
        var p = Path()
        let c = CGPoint(x: rect.midX, y: rect.midY)
        let r = min(rect.width, rect.height) / 2
        for i in 0..<count {
            if skipEvery > 0 && i % skipEvery == 0 { continue }
            let a = Double(i) / Double(count) * 2 * Double.pi - Double.pi / 2
            let ca = CGFloat(cos(a)), sa = CGFloat(sin(a))
            p.move(to: CGPoint(x: c.x + ca * r, y: c.y + sa * r))
            p.addLine(to: CGPoint(x: c.x + ca * (r - length), y: c.y + sa * (r - length)))
        }
        return p
    }
}

/// iOS 15 compatible Photo Library Picker
private struct PhotoLibraryPicker: UIViewControllerRepresentable {
    var onPick: (UIImage) -> Void
    @Environment(\.presentationMode) private var presentationMode
    func makeCoordinator() -> Coordinator { Coordinator(self) }
    func makeUIViewController(context: Context) -> UIImagePickerController {
        let vc = UIImagePickerController()
        vc.sourceType = .photoLibrary
        vc.delegate = context.coordinator
        return vc
    }
    func updateUIViewController(_ uiViewController: UIImagePickerController, context: Context) {}
    final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        let parent: PhotoLibraryPicker
        init(_ p: PhotoLibraryPicker) { parent = p }
        func imagePickerController(_ picker: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
            if let img = info[.originalImage] as? UIImage { parent.onPick(img) }
            parent.presentationMode.wrappedValue.dismiss()
        }
        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) {
            parent.presentationMode.wrappedValue.dismiss()
        }
    }
}

/// iOS 15 compatible GIF / Image Document Picker (preserves animated GIF89a bytes untouched)
private struct GifDocumentPicker: UIViewControllerRepresentable {
    var onPick: (Data, String) -> Void
    @Environment(\.presentationMode) private var presentationMode
    func makeCoordinator() -> Coordinator { Coordinator(self) }
    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        let types: [UTType] = [.gif, .png, .jpeg, .data]
        let vc = UIDocumentPickerViewController(forOpeningContentTypes: types, asCopy: true)
        vc.delegate = context.coordinator
        return vc
    }
    func updateUIViewController(_ uiViewController: UIDocumentPickerViewController, context: Context) {}
    final class Coordinator: NSObject, UIDocumentPickerDelegate {
        let parent: GifDocumentPicker
        init(_ p: GifDocumentPicker) { parent = p }
        func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
            if let url = urls.first, let data = try? Data(contentsOf: url) {
                parent.onPick(data, url.lastPathComponent)
            }
            parent.presentationMode.wrappedValue.dismiss()
        }
        func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) {
            parent.presentationMode.wrappedValue.dismiss()
        }
    }
}
