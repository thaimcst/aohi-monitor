import SwiftUI
import UIKit

struct ContentView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @State private var selectedPort: PortID = .c1
    @State private var showSettings = false
    @State private var draftPortName = ""

    private var hasAnyTelemetry: Bool {
        ble.registers[3] != nil || ble.registers[8] != nil || ble.registers[13] != nil
    }

    var body: some View {
        ZStack(alignment: .top) {
            UITheme.bg.ignoresSafeArea()

            ScrollView {
                VStack(spacing: 13) {
                    topNavBar
                    connectionStrip
                    if ble.isOverheated { thermalAlertBanner }
                    heroChargerStage
                    modeTileGrid
                    compactPortStrip
                    folderPortInspector
                    dualMetricCards
                    keepScreenOnCard
                    PowerChartView(history: ble.history)
                    DeviceInfoCardView(info: ble.deviceInfo)
                    DiagnosticsCardView()
                }
                .padding(.horizontal, 14)
                .padding(.top, 6)
                .padding(.bottom, 34)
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
                            .overlay(
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .stroke(ble.accentColor.opacity(0.5), lineWidth: 1)
                            )
                    )
                    .shadow(color: .black.opacity(0.65), radius: 14, y: 6)
                    .padding(.horizontal, 16)
                    .padding(.top, 8)
                    .transition(.move(edge: .top).combined(with: .opacity))
            }
        }
        .animation(.easeInOut(duration: 0.24), value: ble.toastMessage)
        .onAppear { draftPortName = ble.portLabels[selectedPort] ?? "" }
        .onChange(of: selectedPort) { newPort in
            draftPortName = ble.portLabels[newPort] ?? ""
        }
        .sheet(isPresented: $ble.showScannerSheet) {
            ScannerSheetView().environmentObject(ble)
        }
        .sheet(isPresented: $showSettings) {
            SettingsSheetView().environmentObject(ble)
        }
    }

    // MARK: - Top Navigation Bar (Official AOHI inspired)
    private var topNavBar: some View {
        HStack(spacing: 10) {
            Button {
                ble.toggleDemo()
            } label: {
                Image(systemName: ble.connectionState == .demo ? "stop.fill" : "play.fill")
                    .font(.system(size: 14, weight: .bold))
                    .frame(width: 38, height: 38)
                    .background(
                        Circle()
                            .fill(ble.connectionState == .demo ? ble.accentColor.opacity(0.18) : UITheme.surface)
                            .overlay(Circle().stroke(ble.connectionState == .demo ? ble.accentColor.opacity(0.5) : UITheme.line, lineWidth: 1))
                    )
                    .foregroundColor(ble.connectionState == .demo ? ble.accentColor : UITheme.text)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Xem thử")

            Spacer()

            VStack(spacing: 2) {
                Text("170W Smart Charger")
                    .font(.system(size: 17, weight: .bold))
                    .foregroundColor(.white)
                HStack(spacing: 5) {
                    Circle().fill(statusDotColor).frame(width: 6.5, height: 6.5)
                    Text(ble.syncModeBadge)
                        .font(.system(size: 11, weight: .medium))
                        .foregroundColor(UITheme.muted)
                    if ble.updateRateHz > 0 {
                        Text(String(format: "· %.1fHz", ble.updateRateHz))
                            .font(.system(size: 11, design: .monospaced))
                            .foregroundColor(UITheme.muted)
                    }
                }
            }

            Spacer()

            HStack(spacing: 6) {
                Button {
                    ble.notifyNearFull.toggle()
                    ble.showToast(ble.notifyNearFull ? "Đã bật báo gần đầy" : "Đã tắt báo gần đầy")
                } label: {
                    Image(systemName: ble.notifyNearFull ? "bell.fill" : "bell.slash")
                        .font(.system(size: 15, weight: .medium))
                        .frame(width: 38, height: 38)
                        .background(
                            Circle()
                                .fill(ble.notifyNearFull ? ble.accentColor.opacity(0.15) : UITheme.surface)
                                .overlay(Circle().stroke(ble.notifyNearFull ? ble.accentColor.opacity(0.45) : UITheme.line, lineWidth: 1))
                        )
                        .foregroundColor(ble.notifyNearFull ? ble.accentColor : UITheme.muted)
                }
                .buttonStyle(.plain)

                Button {
                    showSettings = true
                } label: {
                    Image(systemName: "gearshape")
                        .font(.system(size: 16, weight: .medium))
                        .frame(width: 38, height: 38)
                        .background(Circle().fill(UITheme.surface).overlay(Circle().stroke(UITheme.line, lineWidth: 1)))
                        .foregroundColor(UITheme.text)
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - Compact Connection Strip
    private var connectionStrip: some View {
        HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                Text(ble.statusMessage)
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundColor(UITheme.text)
                    .lineLimit(1)
                Text(ble.deviceInfo.model.isEmpty
                     ? "AOC-C024 · Event sync cmd=6 → cmd=4"
                     : "\(ble.deviceInfo.model) · FW \(ble.deviceInfo.firmware) · \(ble.deviceInfo.mac)")
                    .font(.system(size: 10.5, design: .monospaced))
                    .foregroundColor(UITheme.muted)
                    .lineLimit(1)
            }
            Spacer(minLength: 6)

            let connected = ble.connectionState.isConnected || ble.connectionState == .reconnecting
            Button {
                if connected { ble.disconnect() } else { ble.startScan() }
            } label: {
                Text(connected ? "Ngắt" : "Kết nối")
                    .font(.system(size: 12.5, weight: .bold))
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(
                        Capsule()
                            .fill(connected ? UITheme.bad.opacity(0.16) : ble.accentColor)
                            .overlay(Capsule().stroke(connected ? UITheme.bad.opacity(0.4) : Color.clear, lineWidth: 1))
                    )
                    .foregroundColor(connected ? Color(red: 0.99, green: 0.65, blue: 0.65) : UITheme.goldInk)
            }
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 13)
        .padding(.vertical, 9)
        .background(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(UITheme.surface)
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(UITheme.line, lineWidth: 1))
        )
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
        .background(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .fill(Color(red: 0.6, green: 0.1, blue: 0.1).opacity(0.45))
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(UITheme.bad.opacity(0.45), lineWidth: 1))
        )
    }

    // MARK: - Hero 170W Charger Stage with Live Mini OLED
    private var heroChargerStage: some View {
        let pct = min(1.0, ble.totalWatts / AOHIConstants.maxWatts)
        let c1On = (ble.ports[.c1]?.status == .charging)
        let c2On = (ble.ports[.c2]?.status == .charging)
        let aOn  = (ble.ports[.a]?.status == .charging)

        return ZStack {
            RoundedRectangle(cornerRadius: 22, style: .continuous)
                .fill(
                    RadialGradient(
                        colors: [Color(red: 0.15, green: 0.15, blue: 0.17), Color(red: 0.05, green: 0.05, blue: 0.06)],
                        center: .top,
                        startRadius: 10,
                        endRadius: 230
                    )
                )
                .overlay(RoundedRectangle(cornerRadius: 22).stroke(UITheme.line, lineWidth: 1))

            Text("170W")
                .font(.system(size: 96, weight: .black))
                .tracking(-3)
                .foregroundColor(Color.white.opacity(0.045))
                .offset(y: -12)

            VStack(spacing: 10) {
                HStack(spacing: 14) {
                    // Horizontal brushed titanium port face with signature AOHI yellow bezel
                    ZStack {
                        RoundedRectangle(cornerRadius: 15, style: .continuous)
                            .fill(LinearGradient(colors: [Color(white: 0.42), Color(white: 0.17)], startPoint: .top, endPoint: .bottom))
                            .frame(width: 152, height: 64)
                            .shadow(color: .black.opacity(0.7), radius: 12, y: 8)
                        RoundedRectangle(cornerRadius: 11, style: .continuous)
                            .fill(LinearGradient(colors: [Color(red: 1.0, green: 0.79, blue: 0.16), Color(red: 0.88, green: 0.61, blue: 0.0)], startPoint: .top, endPoint: .bottom))
                            .frame(width: 140, height: 52)
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .fill(LinearGradient(colors: [Color(white: 0.84), Color(white: 0.67)], startPoint: .top, endPoint: .bottom))
                            .frame(width: 132, height: 44)
                            .overlay(
                                HStack(spacing: 20) {
                                    portSlotView(label: "C1", isUSBA: false, active: c1On)
                                    portSlotView(label: "C2", isUSBA: false, active: c2On)
                                    portSlotView(label: "A",  isUSBA: true,  active: aOn)
                                }
                            )
                    }

                    // Vertical body with LIVE mini OLED screen
                    ZStack {
                        RoundedRectangle(cornerRadius: 18, style: .continuous)
                            .fill(LinearGradient(colors: [Color(white: 0.40), Color(white: 0.12)], startPoint: .topLeading, endPoint: .bottomTrailing))
                            .frame(width: 114, height: 120)
                            .shadow(color: .black.opacity(0.75), radius: 14, y: 8)

                        VStack(spacing: 3) {
                            ZStack {
                                // Semi-circular live gauge arc
                                MiniArcShape(progress: 1.0)
                                    .stroke(Color(white: 0.15), style: StrokeStyle(lineWidth: 4.5, lineCap: .round))
                                    .frame(width: 68, height: 36)
                                MiniArcShape(progress: pct)
                                    .stroke(ble.accentColor, style: StrokeStyle(lineWidth: 4.5, lineCap: .round))
                                    .frame(width: 68, height: 36)
                                    .animation(.easeOut(duration: 0.35), value: pct)

                                HStack(alignment: .firstTextBaseline, spacing: 1) {
                                    Text(hasAnyTelemetry ? "\(Int(ble.totalWatts.rounded()))" : "0")
                                        .font(.system(size: 17, weight: .heavy, design: .monospaced))
                                        .foregroundColor(.white)
                                    Text("W")
                                        .font(.system(size: 9.5, weight: .bold, design: .monospaced))
                                        .foregroundColor(ble.accentColor)
                                }
                                .offset(y: 8)
                            }
                            .frame(height: 44)

                            HStack(spacing: 3) {
                                miniPortChip("C1", on: c1On)
                                miniPortChip("C2", on: c2On)
                                miniPortChip("A",  on: aOn)
                            }

                            Circle()
                                .stroke(ble.totalWatts > 0.5 ? ble.accentColor : Color.white.opacity(0.22), lineWidth: 1.5)
                                .frame(width: 14, height: 14)
                                .padding(.top, 4)
                        }
                        .padding(7)
                        .frame(width: 100, height: 106)
                        .background(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .fill(Color(white: 0.03))
                                .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.white.opacity(0.12), lineWidth: 1))
                        )
                    }
                }

                HStack {
                    Text("\(String(format: "%.2f", ble.totalWh)) Wh · \(UITheme.formatDuration(ble.activeSeconds))")
                        .font(.system(size: 11.5, design: .monospaced))
                        .foregroundColor(UITheme.muted)
                    Spacer()
                    Text("\(Int((pct * 100).rounded()))% / 170W")
                        .font(.system(size: 11, weight: .semibold, design: .monospaced))
                        .foregroundColor(UITheme.text)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(Capsule().fill(Color.white.opacity(0.08)).overlay(Capsule().stroke(UITheme.line, lineWidth: 1)))
                }
            }
            .padding(14)
        }
    }

    private func portSlotView(label: String, isUSBA: Bool, active: Bool) -> some View {
        VStack(spacing: 2) {
            ZStack {
                RoundedRectangle(cornerRadius: isUSBA ? 3 : 6)
                    .fill(Color(white: 0.08))
                    .frame(width: isUSBA ? 13 : 10, height: isUSBA ? 24 : 22)
                    .overlay(
                        RoundedRectangle(cornerRadius: isUSBA ? 3 : 6)
                            .stroke(active ? UITheme.gold : Color(white: 0.28), lineWidth: 1.5)
                    )
                    .shadow(color: active ? UITheme.gold.opacity(0.85) : .clear, radius: 5)
                RoundedRectangle(cornerRadius: 1)
                    .fill(UITheme.gold)
                    .frame(width: isUSBA ? 4 : 3, height: 14)
                    .offset(x: isUSBA ? -2 : 0)
            }
            Text(label)
                .font(.system(size: 8, weight: .heavy, design: .monospaced))
                .foregroundColor(Color(white: 0.16))
        }
    }

    private func miniPortChip(_ txt: String, on: Bool) -> some View {
        Text(txt)
            .font(.system(size: 8.5, weight: .bold, design: .monospaced))
            .frame(maxWidth: .infinity)
            .padding(.vertical, 2)
            .background(RoundedRectangle(cornerRadius: 4).fill(on ? ble.accentColor.opacity(0.2) : Color(white: 0.10)))
            .foregroundColor(on ? ble.accentColor : Color(white: 0.45))
    }

    // MARK: - 3 Iconic Square Mode Tiles
    private var modeTileGrid: some View {
        HStack(spacing: 10) {
            ForEach(ChargerMode.allCases) { m in
                let isSelected = (ble.currentMode == m && ble.pendingMode == nil)
                let isPending = (ble.pendingMode == m)
                Button {
                    ble.switchMode(m)
                } label: {
                    VStack(spacing: 7) {
                        Image(systemName: m.symbolName)
                            .font(.system(size: 26, weight: .semibold))
                            .foregroundColor(isSelected || isPending ? ble.accentColor : UITheme.muted)
                            .frame(height: 32)
                        Text(m.title)
                            .font(.system(size: 12.5, weight: .semibold))
                            .foregroundColor(isSelected ? .white : UITheme.muted)
                            .lineLimit(1)
                            .minimumScaleFactor(0.85)
                        Text(m.subtitle)
                            .font(.system(size: 10.5))
                            .foregroundColor(isSelected ? ble.accentColor : UITheme.dim)
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 14)
                    .padding(.horizontal, 6)
                    .background(
                        RoundedRectangle(cornerRadius: 18, style: .continuous)
                            .fill(
                                isSelected
                                ? LinearGradient(colors: [ble.accentColor.opacity(0.16), UITheme.surface], startPoint: .top, endPoint: .bottom)
                                : LinearGradient(colors: [UITheme.surface, UITheme.surface], startPoint: .top, endPoint: .bottom)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 18, style: .continuous)
                                    .stroke(
                                        isSelected || isPending ? ble.accentColor.opacity(0.6) : UITheme.line,
                                        style: isPending ? StrokeStyle(lineWidth: 1.2, dash: [5]) : StrokeStyle(lineWidth: 1)
                                    )
                            )
                    )
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - 3-Column Compact Live Port Strip
    private var compactPortStrip: some View {
        HStack(spacing: 8) {
            ForEach(PortID.allCases) { p in
                let r = ble.ports[p] ?? PortReading(id: p)
                let live = r.status == .charging
                let attached = r.status == .attached
                let isSel = (selectedPort == p)

                let isPortOn = ble.portEnabled[p] ?? true
                Button {
                    withAnimation(.easeInOut(duration: 0.16)) { selectedPort = p }
                } label: {
                    VStack(spacing: 5) {
                        HStack(spacing: 3) {
                            Text(p.shortLabel)
                            Image(systemName: "bolt.fill").font(.system(size: 10))
                        }
                        .font(.system(size: 12.5, weight: .bold))
                        .padding(.horizontal, 12)
                        .padding(.vertical, 5)
                        .background(
                            Capsule()
                                .fill(live ? p.color.opacity(0.18) : UITheme.surface2)
                                .overlay(Capsule().stroke(live ? p.color.opacity(0.5) : (attached ? UITheme.lineHi : UITheme.line), lineWidth: 1))
                        )
                        .foregroundColor(live ? p.color : (attached ? UITheme.text : UITheme.muted))

                        Text(hasAnyTelemetry ? (!isPortOn && !live ? "OFF" : String(format: "%.1fW", r.powerW)) : "--W")
                            .font(.system(size: 21, weight: .bold, design: .monospaced))
                            .monospacedDigit()
                            .foregroundColor(!isPortOn && !live ? UITheme.bad : .white)
                            .padding(.top, 2)

                        Text(hasAnyTelemetry ? String(format: "%.1fV / %.2fA", r.voltageV, r.currentA) : "-V / -A")
                            .font(.system(size: 10.5, weight: .medium, design: .monospaced))
                            .foregroundColor(UITheme.muted)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)

                        Text(!isPortOn && !live ? "Đã tắt" : (hasAnyTelemetry ? r.protocolBadge : "Trống"))
                            .font(.system(size: 10, weight: .semibold, design: .monospaced))
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(RoundedRectangle(cornerRadius: 6).fill(live ? p.color.opacity(0.15) : UITheme.surface2))
                            .foregroundColor(live ? p.color : UITheme.dim)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .padding(.horizontal, 4)
                    .background(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .fill(isSel ? UITheme.surface : Color.clear)
                            .overlay(RoundedRectangle(cornerRadius: 16).stroke(isSel ? UITheme.lineHi : Color.clear, lineWidth: 1))
                    )
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - Folder-Tabbed Port Inspector (Official AOHI Silhouette, Upgraded)
    private var folderPortInspector: some View {
        let p = selectedPort
        let r = ble.ports[p] ?? PortReading(id: p)
        let fw: String = {
            switch p {
            case .c1: return ble.deviceInfo.portFwC1
            case .c2: return ble.deviceInfo.portFwC2
            case .a:  return ble.deviceInfo.portFwA
            }
        }()

        return VStack(spacing: 0) {
            HStack {
                Text("Chi tiết & Theo dõi cổng")
                    .font(.system(size: 12))
                    .foregroundColor(UITheme.muted)
                Spacer()
                Text(fw.isEmpty ? "MCU FW: –" : "MCU FW \(fw)")
                    .font(.system(size: 11, design: .monospaced))
                    .foregroundColor(UITheme.muted)
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, 8)

            // Folder tabs
            HStack(spacing: 0) {
                ForEach(PortID.allCases) { tab in
                    let on = (tab == selectedPort)
                    Button {
                        withAnimation(.easeInOut(duration: 0.16)) { selectedPort = tab }
                    } label: {
                        VStack(spacing: 0) {
                            Text(tab.shortLabel)
                                .font(.system(size: 15, weight: .bold))
                                .foregroundColor(on ? .white : UITheme.muted)
                                .frame(maxWidth: .infinity, minHeight: 38)
                            Capsule()
                                .fill(on ? tab.color : Color.clear)
                                .frame(width: 44, height: 2.5)
                        }
                        .background(
                            TopRoundedShape(radius: 14)
                                .fill(on ? UITheme.surface2 : Color.clear)
                        )
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 6)

            // Folder body
            VStack(spacing: 12) {
                let portOn = ble.portEnabled[p] ?? true
                let tagHex = String(format: "0x%02X", p.stTag)
                HStack {
                    HStack(spacing: 7) {
                        Circle()
                            .fill(!portOn ? UITheme.bad : (r.status == .charging ? UITheme.ok : (r.status == .attached ? UITheme.warn : UITheme.dim)))
                            .frame(width: 7, height: 7)
                        Text(!portOn
                             ? "\(p.label) · Đã tắt nguồn"
                             : (r.status == .charging
                                ? "\(p.label) · Đang sạc \(String(format: "%.1f W", r.powerW))"
                                : "\(p.label) · \(r.status.label)"))
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(UITheme.text)
                    }
                    Spacer()
                    Text(!portOn ? "OFF" : r.protocolBadge)
                        .font(.system(size: 11, weight: .semibold, design: .monospaced))
                        .foregroundColor(!portOn ? UITheme.bad : p.color)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(Capsule().fill((!portOn ? UITheme.bad : p.color).opacity(0.15)))
                }

                Toggle(isOn: Binding(
                    get: { ble.portEnabled[p] ?? true },
                    set: { newVal in ble.setPortPower(p, enabled: newVal) }
                )) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Port Settings · \(p.label)")
                            .font(.system(size: 13.5, weight: .semibold))
                            .foregroundColor(.white)
                        Text(ble.pendingPortSwitch == p
                             ? "Đang gửi lệnh CMD 5 (\(tagHex))…"
                             : (ble.registers[p.stTag] == 1
                                ? "Đang bật nguồn (\(tagHex)=1)"
                                : (portOn ? "Sẵn sàng cấp nguồn (\(tagHex) · cổng trống đọc 0)" : "Đã ngắt nguồn cổng (\(tagHex)=0)")))
                            .font(.system(size: 11))
                            .foregroundColor(UITheme.muted)
                    }
                }
                .tint(p.color)
                .padding(.horizontal, 12)
                .padding(.vertical, 9)
                .background(
                    RoundedRectangle(cornerRadius: 13, style: .continuous)
                        .fill(Color.black.opacity(0.34))
                        .overlay(RoundedRectangle(cornerRadius: 13).stroke(UITheme.line, lineWidth: 1))
                )

                HStack(spacing: 7) {
                    portMiniStat("Năng lượng", String(format: "%.2f Wh", r.energyWh))
                    portMiniStat("Dung lượng", "\(Int(r.chargeMah.rounded())) mAh")
                    portMiniStat("Đỉnh cổng", String(format: "%.1f W", r.peakW))
                    portMiniStat("Thời gian", r.activeSec >= 60 ? "\(Int(r.activeSec / 60))p" : "\(Int(r.activeSec))s")
                }

                // Live Port Sparkline
                RuledMiniChartCanvas(values: r.sparkline, color: p.color, minScale: 10, showGrid: false)
                    .frame(height: 46)
                    .background(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .fill(Color.black.opacity(0.36))
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1))
                    )

                TextField("Đặt tên thiết bị ở cổng này (vd: MacBook Pro)…", text: $draftPortName)
                    .font(.system(size: 13))
                    .foregroundColor(UITheme.text)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 9)
                    .background(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .fill(Color.black.opacity(0.38))
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1))
                    )
                    .onChange(of: draftPortName) { val in
                        ble.setPortLabel(selectedPort, text: val)
                    }
            }
            .padding(15)
            .background(UITheme.surface2)
        }
        .background(UITheme.surface)
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(UITheme.line, lineWidth: 1))
    }

    private func portMiniStat(_ title: String, _ val: String) -> some View {
        VStack(spacing: 2) {
            Text(title)
                .font(.system(size: 10))
                .foregroundColor(UITheme.muted)
            Text(val)
                .font(.system(size: 12, weight: .bold, design: .monospaced))
                .foregroundColor(UITheme.text)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 8)
        .padding(.horizontal, 4)
        .background(
            RoundedRectangle(cornerRadius: 11, style: .continuous)
                .fill(Color.black.opacity(0.32))
                .overlay(RoundedRectangle(cornerRadius: 11).stroke(UITheme.line, lineWidth: 1))
        )
    }

    // MARK: - Dual Official-Style Bottom Metric Cards (Total Output Power + Temperature)
    private var dualMetricCards: some View {
        let temp = ble.temperatureC
        let isHot = (temp ?? 0) >= ble.hotThresholdC
        let isWarm = !isHot && (temp ?? 0) >= (ble.hotThresholdC - 10)
        let tempLabel = temp == nil ? "–" : (isHot ? "Nóng" : (isWarm ? "Ấm" : "Mát"))
        let tempColor: Color = temp == nil ? UITheme.muted : (isHot ? UITheme.bad : (isWarm ? UITheme.warn : UITheme.ok))

        return HStack(spacing: 10) {
            // Left: Total Output Power
            VStack(alignment: .leading, spacing: 5) {
                HStack {
                    Text("Total Output Power")
                        .font(.system(size: 11.5))
                        .foregroundColor(UITheme.muted)
                        .lineLimit(1)
                    Spacer()
                    Text(String(format: "Đỉnh %.0fW", ble.peakWatts))
                        .font(.system(size: 10, weight: .semibold, design: .monospaced))
                        .foregroundColor(UITheme.muted)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(Capsule().fill(UITheme.surface2))
                }
                HStack(alignment: .firstTextBaseline, spacing: 2) {
                    Text(hasAnyTelemetry ? String(format: "%.1f", ble.totalWatts) : "--")
                        .font(.system(size: 25, weight: .bold, design: .monospaced))
                        .monospacedDigit()
                        .foregroundColor(.white)
                    Text("W")
                        .font(.system(size: 13, weight: .semibold, design: .monospaced))
                        .foregroundColor(UITheme.muted)
                }
                Text(String(format: "%.2f A · %d cổng", ble.totalAmps, ble.activePortCount))
                    .font(.system(size: 10.5, design: .monospaced))
                    .foregroundColor(UITheme.muted)

                RuledMiniChartCanvas(values: ble.totalSparkline, color: ble.accentColor, minScale: 30, showGrid: true)
                    .frame(height: 54)
            }
            .padding(13)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .fill(UITheme.surface)
                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(UITheme.line, lineWidth: 1))
            )

            // Right: Temperature
            VStack(alignment: .leading, spacing: 5) {
                HStack {
                    Text("Temperature")
                        .font(.system(size: 11.5))
                        .foregroundColor(UITheme.muted)
                        .lineLimit(1)
                    Spacer()
                    Text(tempLabel)
                        .font(.system(size: 10, weight: .bold))
                        .foregroundColor(tempColor)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 2)
                        .background(Capsule().fill(tempColor.opacity(0.15)))
                }
                HStack(alignment: .firstTextBaseline, spacing: 2) {
                    Text(temp == nil ? "--" : "\(temp!)")
                        .font(.system(size: 25, weight: .bold, design: .monospaced))
                        .monospacedDigit()
                        .foregroundColor(.white)
                    Text("°C")
                        .font(.system(size: 13, weight: .semibold, design: .monospaced))
                        .foregroundColor(UITheme.muted)
                }
                Text("Cảnh báo \(ble.hotThresholdC)°C")
                    .font(.system(size: 10.5, design: .monospaced))
                    .foregroundColor(UITheme.muted)

                RuledMiniChartCanvas(values: ble.tempSparkline, color: PortID.c2.color, minScale: 45, showGrid: true, autoFloor: true)
                    .frame(height: 54)
            }
            .padding(13)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .fill(UITheme.surface)
                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(UITheme.line, lineWidth: 1))
            )
        }
    }

    // MARK: - Keep Screen On Switch Card
    private var keepScreenOnCard: some View {
        Toggle(isOn: $ble.keepScreenAwake) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Keep Screen On")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundColor(.white)
                Text("Giữ màn hình điện thoại sáng khi đang nối sạc")
                    .font(.system(size: 11.5))
                    .foregroundColor(UITheme.muted)
            }
        }
        .tint(ble.accentColor)
        .padding(.horizontal, 16)
        .padding(.vertical, 13)
        .background(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .fill(UITheme.surface)
                .overlay(RoundedRectangle(cornerRadius: 18).stroke(UITheme.line, lineWidth: 1))
        )
    }
}

// MARK: - Custom Shapes & Ruled Mini Chart
private struct MiniArcShape: Shape {
    var progress: Double
    var animatableData: Double {
        get { progress }
        set { progress = newValue }
    }
    func path(in rect: CGRect) -> Path {
        var p = Path()
        let center = CGPoint(x: rect.midX, y: rect.maxY)
        let radius = min(rect.width / 2, rect.height)
        p.addArc(
            center: center,
            radius: radius,
            startAngle: .degrees(180),
            endAngle: .degrees(180 + 180 * max(0, min(1, progress))),
            clockwise: false
        )
        return p
    }
}

private struct TopRoundedShape: Shape {
    var radius: CGFloat
    func path(in rect: CGRect) -> Path {
        let p = UIBezierPath(
            roundedRect: rect,
            byRoundingCorners: [.topLeft, .topRight],
            cornerRadii: CGSize(width: radius, height: radius)
        )
        return Path(p.cgPath)
    }
}

private struct RuledMiniChartCanvas: View {
    let values: [Double]
    let color: Color
    let minScale: Double
    let showGrid: Bool
    var autoFloor: Bool = false

    var body: some View {
        Canvas { ctx, size in
            if showGrid {
                for i in 0..<6 {
                    let y = 6 + (size.height - 12) * CGFloat(i) / 5.0
                    var g = Path()
                    g.move(to: CGPoint(x: 0, y: y))
                    g.addLine(to: CGPoint(x: size.width, y: y))
                    ctx.stroke(g, with: .color(Color.white.opacity(0.08)), lineWidth: 1)
                }
            }
            guard values.count >= 2 else { return }
            let hi = max(minScale, values.max() ?? minScale)
            let lo = autoFloor ? max(0, (values.min() ?? 0) - 5) : 0
            let span = max(5.0, hi - lo)

            var line = Path()
            for (idx, v) in values.enumerated() {
                let x = size.width * CGFloat(idx) / CGFloat(values.count - 1)
                let y = size.height - 4 - CGFloat((v - lo) / span) * (size.height - 10)
                if idx == 0 { line.move(to: CGPoint(x: x, y: y)) } else { line.addLine(to: CGPoint(x: x, y: y)) }
            }
            var area = line
            area.addLine(to: CGPoint(x: size.width, y: size.height))
            area.addLine(to: CGPoint(x: 0, y: size.height))
            area.closeSubpath()
            ctx.fill(area, with: .color(color.opacity(0.18)))
            ctx.stroke(line, with: .color(color), style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
        }
    }
}
