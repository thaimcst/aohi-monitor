import SwiftUI

struct ContentView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @State private var showSettings = false

    var body: some View {
        ZStack(alignment: .top) {
            UITheme.bg.ignoresSafeArea()

            // Subtle ambient radial glow matching selected accent
            RadialGradient(
                colors: [ble.accentColor.opacity(0.14), Color.clear],
                center: .topLeading,
                startRadius: 10,
                endRadius: 360
            )
            .ignoresSafeArea()

            ScrollView {
                VStack(spacing: 14) {
                    topHeader
                    statusStrip
                    if ble.isOverheated { thermalAlertBanner }
                    heroPowerCard
                    PowerChartView(history: ble.history)

                    // 3 Ports
                    VStack(spacing: 12) {
                        ForEach(PortID.allCases) { p in
                            PortCardView(
                                port: p,
                                reading: ble.ports[p] ?? PortReading(id: p),
                                deviceLabel: ble.portLabels[p] ?? "",
                                onLabelChange: { ble.setPortLabel(p, text: $0) }
                            )
                        }
                    }

                    DeviceInfoCardView(info: ble.deviceInfo)
                    DiagnosticsCardView()
                }
                .padding(.horizontal, 16)
                .padding(.top, 10)
                .padding(.bottom, 32)
            }

            // Toast overlay
            if let toast = ble.toastMessage {
                Text(toast)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(Color(red: 0.82, green: 0.98, blue: 0.90))
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
                    .background(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .fill(Color(red: 0.067, green: 0.161, blue: 0.133))
                            .overlay(
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .stroke(UITheme.ok.opacity(0.45), lineWidth: 1)
                            )
                    )
                    .shadow(color: .black.opacity(0.45), radius: 14, y: 6)
                    .padding(.horizontal, 16)
                    .padding(.top, 8)
                    .transition(.move(edge: .top).combined(with: .opacity))
            }
        }
        .animation(.easeInOut(duration: 0.25), value: ble.toastMessage)
        .sheet(isPresented: $ble.showScannerSheet) {
            ScannerSheetView()
                .environmentObject(ble)
        }
        .sheet(isPresented: $showSettings) {
            SettingsSheetView()
                .environmentObject(ble)
        }
    }

    // MARK: - Top Header
    private var topHeader: some View {
        HStack(spacing: 10) {
            ZStack {
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(
                        LinearGradient(
                            colors: [ble.accentColor.opacity(0.24), UITheme.surface],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .stroke(UITheme.lineHi, lineWidth: 1)
                    )
                Image(systemName: "bolt.fill")
                    .font(.system(size: 17, weight: .bold))
                    .foregroundColor(ble.accentColor)
            }
            .frame(width: 38, height: 38)

            VStack(alignment: .leading, spacing: 1) {
                Text("AOHI Monitor")
                    .font(.system(size: 18, weight: .bold))
                    .foregroundColor(UITheme.text)
                Text(ble.deviceInfo.model.isEmpty
                     ? "Củ sạc thông minh · 170W Max"
                     : "\(ble.deviceInfo.model) · FW \(ble.deviceInfo.firmware)")
                    .font(.system(size: 11.5))
                    .foregroundColor(UITheme.muted)
                    .lineLimit(1)
            }

            Spacer()

            Button {
                ble.toggleDemo()
            } label: {
                Text(ble.connectionState == .demo ? "Dừng" : "Thử")
                    .font(.system(size: 12.5, weight: .semibold))
                    .padding(.horizontal, 11)
                    .padding(.vertical, 9)
                    .background(Capsule().fill(UITheme.surface2).overlay(Capsule().stroke(UITheme.line, lineWidth: 1)))
                    .foregroundColor(UITheme.text)
            }
            .buttonStyle(.plain)

            Button {
                if ble.connectionState.isConnected || ble.connectionState == .reconnecting {
                    ble.disconnect()
                } else {
                    ble.startScan()
                }
            } label: {
                let connected = ble.connectionState.isConnected || ble.connectionState == .reconnecting
                Text(connected ? "Ngắt" : "Kết nối")
                    .font(.system(size: 13, weight: .bold))
                    .padding(.horizontal, 15)
                    .padding(.vertical, 9)
                    .background(
                        Capsule().fill(connected ? Color(red: 0.141, green: 0.082, blue: 0.098) : ble.accentColor)
                            .overlay(
                                Capsule().stroke(connected ? UITheme.bad.opacity(0.35) : Color.clear, lineWidth: 1)
                            )
                    )
                    .foregroundColor(connected ? UITheme.bad : Color(red: 0.016, green: 0.082, blue: 0.071))
            }
            .buttonStyle(.plain)

            Button {
                showSettings = true
            } label: {
                Image(systemName: "slider.horizontal.3")
                    .font(.system(size: 15, weight: .semibold))
                    .frame(width: 36, height: 36)
                    .background(Circle().fill(UITheme.surface2).overlay(Circle().stroke(UITheme.line, lineWidth: 1)))
                    .foregroundColor(UITheme.text)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Tùy chọn")
        }
    }

    // MARK: - Status Strip
    private var statusStrip: some View {
        HStack(spacing: 8) {
            Circle()
                .fill(statusDotColor)
                .frame(width: 8, height: 8)
            Text(ble.statusMessage)
                .font(.system(size: 12))
                .foregroundColor(UITheme.text)
                .lineLimit(1)
            Spacer(minLength: 6)
            Text(ble.syncModeBadge)
                .font(.system(size: 10.5, weight: .medium, design: .monospaced))
                .padding(.horizontal, 7)
                .padding(.vertical, 2)
                .background(Capsule().fill(UITheme.surface2))
                .foregroundColor(UITheme.muted)
            if ble.updateRateHz > 0 {
                Text(String(format: "%.1fHz", ble.updateRateHz))
                    .font(.system(size: 10.5, design: .monospaced))
                    .foregroundColor(UITheme.muted)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .background(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .fill(UITheme.surface)
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(UITheme.line, lineWidth: 1))
        )
    }

    private var statusDotColor: Color {
        switch ble.connectionState {
        case .connected: return UITheme.ok
        case .demo: return PortID.a.color
        case .scanning, .connecting, .reconnecting: return UITheme.warn
        case .bluetoothUnavailable: return UITheme.bad
        case .idle: return UITheme.dim
        }
    }

    // MARK: - Overheat Alert
    private var thermalAlertBanner: some View {
        HStack {
            Image(systemName: "flame.fill").foregroundColor(UITheme.bad)
            Text("Cảnh báo: Nhiệt độ củ sạc đạt \(ble.temperatureC ?? 0) °C (ngưỡng \(ble.hotThresholdC) °C).")
                .font(.system(size: 12.5, weight: .semibold))
                .foregroundColor(Color(red: 0.996, green: 0.792, blue: 0.792))
            Spacer()
        }
        .padding(12)
        .background(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .fill(Color(red: 0.498, green: 0.114, blue: 0.114).opacity(0.55))
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(UITheme.bad.opacity(0.4), lineWidth: 1))
        )
    }

    // MARK: - Hero Total Output & Mode Control
    private var heroPowerCard: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("TỔNG CÔNG SUẤT ĐẦU RA")
                    .font(.system(size: 11, weight: .bold))
                    .tracking(0.6)
                    .foregroundColor(UITheme.muted)
                Spacer()
                thermalPill
            }

            HStack(alignment: .bottom) {
                HStack(alignment: .firstTextBaseline, spacing: 5) {
                    Text(String(format: "%.1f", ble.totalWatts))
                        .font(.system(size: 44, weight: .bold, design: .monospaced))
                        .monospacedDigit()
                        .foregroundColor(UITheme.text)
                    Text("W")
                        .font(.system(size: 18, weight: .semibold, design: .monospaced))
                        .foregroundColor(UITheme.muted)
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 2) {
                    let pct = Int(min(100, (ble.totalWatts / AOHIConstants.maxWatts) * 100).rounded())
                    Text("\(pct)% / 170 W")
                        .font(.system(size: 13, weight: .semibold, design: .monospaced))
                        .foregroundColor(UITheme.text)
                    Text("\(ble.activePortCount) cổng đang cấp điện")
                        .font(.system(size: 11.5))
                        .foregroundColor(UITheme.muted)
                }
            }

            // Segmented proportional bar
            VStack(spacing: 6) {
                GeometryReader { geo in
                    let w = geo.size.width
                    let c1Frac = min(1.0, (ble.ports[.c1]?.powerW ?? 0) / AOHIConstants.maxWatts)
                    let c2Frac = min(1.0, (ble.ports[.c2]?.powerW ?? 0) / AOHIConstants.maxWatts)
                    let aFrac  = min(1.0, (ble.ports[.a]?.powerW ?? 0)  / AOHIConstants.maxWatts)
                    ZStack(alignment: .leading) {
                        Capsule().fill(UITheme.surface3)
                        HStack(spacing: 2) {
                            if c1Frac > 0.002 { Capsule().fill(PortID.c1.color).frame(width: max(4, w * c1Frac)) }
                            if c2Frac > 0.002 { Capsule().fill(PortID.c2.color).frame(width: max(4, w * c2Frac)) }
                            if aFrac  > 0.002 { Capsule().fill(PortID.a.color).frame(width: max(4, w * aFrac)) }
                        }
                    }
                }
                .frame(height: 8)

                HStack {
                    Text("Tỷ trọng: C1 · C2 · A")
                    Spacer()
                    Text(String(format: "%.2f A tổng", ble.totalAmps))
                        .font(.system(size: 11.5, design: .monospaced))
                }
                .font(.system(size: 11.5))
                .foregroundColor(UITheme.muted)
            }

            Divider().overlay(UITheme.line)

            // KPI row
            HStack {
                kpiItem("Đỉnh tải phiên", String(format: "%.1f W", ble.peakWatts))
                Spacer()
                kpiItem("Năng lượng", String(format: "%.2f Wh", ble.totalWh))
                Spacer()
                kpiItem("Thời gian tải", UITheme.formatDuration(ble.activeSeconds))
            }

            Divider().overlay(UITheme.line)

            // Mode selector
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text("Chế độ phân bổ công suất")
                        .font(.system(size: 12))
                        .foregroundColor(UITheme.muted)
                    Spacer()
                    Text(ble.pendingMode != nil
                         ? "Đang chuyển → \(ble.pendingMode!.title)…"
                         : (ble.currentMode?.title ?? "Chưa rõ"))
                        .font(.system(size: 12, design: .monospaced))
                        .foregroundColor(UITheme.muted)
                }

                HStack(spacing: 5) {
                    ForEach(ChargerMode.allCases) { m in
                        let isSelected = (ble.currentMode == m && ble.pendingMode == nil)
                        let isPending = (ble.pendingMode == m)
                        Button {
                            ble.switchMode(m)
                        } label: {
                            VStack(spacing: 2) {
                                Text(m.title)
                                    .font(.system(size: 13, weight: .bold))
                                Text(m.subtitle)
                                    .font(.system(size: 10))
                                    .opacity(0.8)
                                    .lineLimit(1)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 9)
                            .background(
                                RoundedRectangle(cornerRadius: 11, style: .continuous)
                                    .fill(isSelected ? ble.accentColor : (isPending ? UITheme.surface3 : Color.clear))
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 11, style: .continuous)
                                            .stroke(isPending ? ble.accentColor : Color.clear, style: StrokeStyle(lineWidth: 1, dash: [4]))
                                    )
                            )
                            .foregroundColor(isSelected ? Color(red: 0.016, green: 0.082, blue: 0.071) : UITheme.muted)
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(4)
                .background(
                    RoundedRectangle(cornerRadius: 15, style: .continuous)
                        .fill(UITheme.bg)
                        .overlay(RoundedRectangle(cornerRadius: 15).stroke(UITheme.line, lineWidth: 1))
                )
            }
        }
        .instrumentCard()
    }

    private var thermalPill: some View {
        let temp = ble.temperatureC
        let isHot = (temp ?? 0) >= ble.hotThresholdC
        let isWarm = !isHot && (temp ?? 0) >= (ble.hotThresholdC - 10)
        let color: Color = isHot ? UITheme.bad : (isWarm ? UITheme.warn : UITheme.text)
        let stateText = temp == nil ? "" : (isHot ? "Nóng" : (isWarm ? "Ấm" : "Mát"))

        return HStack(spacing: 5) {
            Text(temp == nil ? "– °C" : "\(temp!) °C")
                .font(.system(size: 12.5, weight: .semibold, design: .monospaced))
            if !stateText.isEmpty {
                Text(stateText)
                    .font(.system(size: 11, weight: .medium))
                    .opacity(0.85)
            }
        }
        .foregroundColor(color)
        .padding(.horizontal, 10)
        .padding(.vertical, 5)
        .background(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .fill(isHot ? UITheme.bad.opacity(0.14) : (isWarm ? UITheme.warn.opacity(0.10) : UITheme.surface2))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .stroke(isHot ? UITheme.bad.opacity(0.4) : (isWarm ? UITheme.warn.opacity(0.35) : UITheme.line), lineWidth: 1)
                )
        )
    }

    private func kpiItem(_ label: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label)
                .font(.system(size: 11))
                .foregroundColor(UITheme.muted)
            Text(value)
                .font(.system(size: 16, weight: .bold, design: .monospaced))
                .monospacedDigit()
                .foregroundColor(UITheme.text)
        }
    }
}
