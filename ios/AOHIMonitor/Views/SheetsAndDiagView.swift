import SwiftUI
import UIKit

struct ActivityShareSheet: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }
    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

// MARK: - Session History Card
struct SessionHistoryCardView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @State private var expanded = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button {
                withAnimation(.easeInOut(duration: 0.2)) { expanded.toggle() }
            } label: {
                HStack {
                    Text("Lịch sử các phiên sạc")
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(UITheme.text)
                    Spacer()
                    Text("\(ble.savedSessions.count) phiên")
                        .font(.system(size: 11, design: .monospaced))
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(Capsule().fill(UITheme.surface2))
                        .foregroundColor(UITheme.muted)
                    Image(systemName: expanded ? "chevron.up" : "chevron.down")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(UITheme.muted)
                }
            }
            .buttonStyle(.plain)

            if expanded {
                Divider().overlay(UITheme.line)
                HStack {
                    Text("So sánh tốc độ sạc / Wh giữa các cáp & máy")
                        .font(.system(size: 11))
                        .foregroundColor(UITheme.muted)
                    Spacer()
                    Button("Lưu phiên") { ble.saveCurrentSession() }
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundColor(ble.accentColor)
                    if !ble.savedSessions.isEmpty {
                        Button("Xóa") { ble.clearSavedSessions() }
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundColor(UITheme.bad)
                            .padding(.leading, 8)
                    }
                }

                if ble.savedSessions.isEmpty {
                    Text("Chưa có phiên nào được lưu.")
                        .font(.system(size: 12))
                        .foregroundColor(UITheme.dim)
                        .padding(.vertical, 4)
                } else {
                    VStack(spacing: 7) {
                        ForEach(ble.savedSessions.prefix(10)) { s in
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(s.title)
                                        .font(.system(size: 12.5, weight: .semibold))
                                        .foregroundColor(.white)
                                        .lineLimit(1)
                                    Text("\(s.dateText) · \(UITheme.formatDuration(Double(s.durationSec))) · \(s.reason)")
                                        .font(.system(size: 10.5, design: .monospaced))
                                        .foregroundColor(UITheme.muted)
                                        .lineLimit(1)
                                }
                                Spacer()
                                VStack(alignment: .trailing, spacing: 2) {
                                    Text(String(format: "%.2f Wh", s.energyWh))
                                        .font(.system(size: 12.5, weight: .bold, design: .monospaced))
                                        .foregroundColor(ble.accentColor)
                                    Text(String(format: "Đỉnh %.1fW · %@", s.peakW, s.costText))
                                        .font(.system(size: 10.5, design: .monospaced))
                                        .foregroundColor(UITheme.muted)
                                }
                            }
                            .padding(10)
                            .background(
                                RoundedRectangle(cornerRadius: 12, style: .continuous)
                                    .fill(UITheme.surface2)
                                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1))
                            )
                        }
                    }
                }
            }
        }
        .instrumentCard()
    }
}

// MARK: - Cable Benchmark A vs B Card (10s Head-to-Head)
struct CableBenchmarkCardView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @State private var expanded = false

    private var badgeText: String {
        if let slot = ble.benchRunningSlot {
            return "Đang đo \(slot) (\(ble.benchRemainingSec)s)"
        }
        if ble.benchSlotA != nil && ble.benchSlotB != nil { return "Đã so sánh" }
        if ble.benchSlotA != nil || ble.benchSlotB != nil { return "Đã đo 1/2" }
        return "Chưa đo"
    }

    private var winnerSummary: String? {
        guard let a = ble.benchSlotA, let b = ble.benchSlotB else { return nil }
        let dw = a.avgW - b.avgW
        if abs(a.score - b.score) <= 1 {
            return String(format: "Hai dây cáp tương đương nhau (%.1fW vs %.1fW)", a.avgW, b.avgW)
        } else if a.score > b.score {
            return String(format: "🏆 Cáp A tốt hơn (%d vs %d điểm · %+.1fW)", a.score, b.score, dw)
        } else {
            return String(format: "🏆 Cáp B tốt hơn (%d vs %d điểm · %+.1fW)", b.score, a.score, -dw)
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button {
                withAnimation(.easeInOut(duration: 0.2)) { expanded.toggle() }
            } label: {
                HStack {
                    Text("So sánh 2 dây cáp (A vs B)")
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(UITheme.text)
                    Spacer()
                    Text(badgeText)
                        .font(.system(size: 11, design: .monospaced))
                        .padding(.horizontal, 8).padding(.vertical, 3)
                        .background(Capsule().fill(ble.benchRunningSlot != nil ? ble.accentColor.opacity(0.2) : UITheme.surface2))
                        .foregroundColor(ble.benchRunningSlot != nil ? ble.accentColor : UITheme.muted)
                    Image(systemName: expanded ? "chevron.up" : "chevron.down")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(UITheme.muted)
                }
            }
            .buttonStyle(.plain)

            if expanded {
                Divider().overlay(UITheme.line)
                HStack {
                    Menu {
                        ForEach(ble.profile.ports) { p in
                            Button(p.label) { ble.benchPort = p }
                        }
                    } label: {
                        HStack(spacing: 4) {
                            Text("Cổng đo: \(ble.benchPort.label)")
                            Image(systemName: "chevron.up.chevron.down").font(.system(size: 9))
                        }
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundColor(UITheme.text)
                        .padding(.horizontal, 9).padding(.vertical, 5)
                        .background(RoundedRectangle(cornerRadius: 8).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 8).stroke(UITheme.line, lineWidth: 1)))
                    }
                    Spacer()
                    Button("Xóa") { ble.clearCableBench() }
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundColor(UITheme.bad)
                }

                HStack(spacing: 8) {
                    benchSlotCard(
                        title: "Cáp A",
                        slot: "A",
                        result: ble.benchSlotA,
                        isWinner: (ble.benchSlotA?.score ?? 0) > (ble.benchSlotB?.score ?? 0) && ble.benchSlotB != nil
                    )
                    benchSlotCard(
                        title: "Cáp B",
                        slot: "B",
                        result: ble.benchSlotB,
                        isWinner: (ble.benchSlotB?.score ?? 0) > (ble.benchSlotA?.score ?? 0) && ble.benchSlotA != nil
                    )
                }

                if let summary = winnerSummary {
                    Text(summary)
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(ble.accentColor)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8).padding(.horizontal, 10)
                        .background(
                            RoundedRectangle(cornerRadius: 11)
                                .fill(ble.accentColor.opacity(0.14))
                                .overlay(RoundedRectangle(cornerRadius: 11).stroke(ble.accentColor.opacity(0.4), lineWidth: 1))
                        )
                }
            }
        }
        .instrumentCard()
    }

    private func benchSlotCard(title: String, slot: String, result: CableBenchResult?, isWinner: Bool) -> some View {
        let isRunning = (ble.benchRunningSlot == slot)
        return VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(title).font(.system(size: 12, weight: .bold)).foregroundColor(.white)
                Spacer()
                Button(isRunning ? "\(ble.benchRemainingSec)s" : "Đo 10s") {
                    ble.startCableBench(slot: slot)
                }
                .font(.system(size: 10.5, weight: .bold, design: .monospaced))
                .padding(.horizontal, 8).padding(.vertical, 4)
                .background(Capsule().fill(isRunning ? ble.accentColor : UITheme.surface2).overlay(Capsule().stroke(ble.accentColor.opacity(0.5), lineWidth: 1)))
                .foregroundColor(isRunning ? UITheme.goldInk : ble.accentColor)
                .buttonStyle(.plain)
            }

            if let r = result {
                Text(String(format: "TB %.1fW · Đỉnh %.1fW", r.avgW, r.peakW))
                    .font(.system(size: 11, weight: .semibold, design: .monospaced)).foregroundColor(.white)
                Text(String(format: "%.1fV · %.2fA · Δ%.2fV", r.peakV, r.peakA, r.rippleV))
                    .font(.system(size: 10, design: .monospaced)).foregroundColor(UITheme.muted)
                Text("\(r.grade) · \(r.score)/100")
                    .font(.system(size: 10.5, weight: .bold, design: .monospaced))
                    .foregroundColor(isWinner ? UITheme.ok : ble.accentColor)
            } else {
                Text(isRunning ? "Đang lấy mẫu…" : "Chưa đo dữ liệu")
                    .font(.system(size: 11)).foregroundColor(UITheme.dim)
                    .padding(.vertical, 8)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(10)
        .background(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .fill(isWinner ? UITheme.ok.opacity(0.08) : UITheme.surface2)
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(isWinner ? UITheme.ok.opacity(0.55) : UITheme.line, lineWidth: 1))
        )
    }
}

// MARK: - 7-Day / 30-Day Energy & Cost Dashboard Card
struct DailyEnergyCardView: View {
    @EnvironmentObject var ble: AOHIBLEManager

    var body: some View {
        let bars = ble.last7DaysBars
        let maxWh = max(5.0, bars.map { $0.wh }.max() ?? 5.0)

        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Thống kê điện năng (7 & 30 ngày)")
                    .font(.system(size: 13.5, weight: .bold))
                    .foregroundColor(UITheme.text)
                Spacer()
                Button("Xóa") { ble.clearDailyEnergy() }
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundColor(UITheme.bad)
            }

            HStack(spacing: 8) {
                dailyKpiCell("Hôm nay", wh: ble.todayEnergyWh)
                dailyKpiCell("7 ngày", wh: ble.last7DaysEnergyWh)
                dailyKpiCell("30 ngày", wh: ble.last30DaysEnergyWh)
            }

            HStack(alignment: .bottom, spacing: 6) {
                ForEach(bars) { bar in
                    let ratio = min(1.0, max(0.05, bar.wh / maxWh))
                    VStack(spacing: 4) {
                        Text(bar.wh >= 10 ? "\(Int(bar.wh.rounded()))" : String(format: "%.1f", bar.wh))
                            .font(.system(size: 9, weight: .semibold, design: .monospaced))
                            .foregroundColor(bar.isToday ? ble.accentColor : UITheme.muted)
                        ZStack(alignment: .bottom) {
                            RoundedRectangle(cornerRadius: 5)
                                .fill(Color.white.opacity(0.05))
                                .frame(height: 58)
                            RoundedRectangle(cornerRadius: 5)
                                .fill(bar.isToday ? ble.accentColor : ble.accentColor.opacity(0.58))
                                .frame(height: max(4, 58 * CGFloat(ratio)))
                        }
                        .frame(maxWidth: 24)
                        Text(bar.label)
                            .font(.system(size: 9.5, weight: bar.isToday ? .bold : .medium, design: .monospaced))
                            .foregroundColor(bar.isToday ? ble.accentColor : UITheme.dim)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .padding(.horizontal, 6).padding(.vertical, 10)
            .background(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(Color.black.opacity(0.36))
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1))
            )
        }
        .instrumentCard()
    }

    private func dailyKpiCell(_ title: String, wh: Double) -> some View {
        VStack(spacing: 2) {
            Text(title).font(.system(size: 10)).foregroundColor(UITheme.muted)
            Text(String(format: "%.1f Wh", wh))
                .font(.system(size: 13, weight: .bold, design: .monospaced))
                .foregroundColor(.white)
                .lineLimit(1).minimumScaleFactor(0.8)
            Text(ble.formattedCost(wh: wh))
                .font(.system(size: 10, weight: .semibold, design: .monospaced))
                .foregroundColor(ble.accentColor)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 8).padding(.horizontal, 5)
        .background(
            RoundedRectangle(cornerRadius: 11, style: .continuous)
                .fill(UITheme.surface2)
                .overlay(RoundedRectangle(cornerRadius: 11).stroke(UITheme.line, lineWidth: 1))
        )
    }
}

// MARK: - Hardware Info Card (CMD 1, 2, 3)
struct DeviceInfoCardView: View {
    let info: DeviceHardwareInfo
    let profile: ChargerModelProfile

    private var portFwSummary: String {
        guard !info.portFws.isEmpty else { return "–" }
        return profile.ports.map { info.portFws[$0.fwTag(for: profile)] ?? "–" }.joined(separator: " · ")
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("THÔNG TIN PHẦN CỨNG (CMD 1–3)")
                    .font(.system(size: 11, weight: .bold))
                    .tracking(0.6)
                    .foregroundColor(UITheme.muted)
                Spacer()
                Text(info.isLoaded ? "Đã đọc" : "Chờ kết nối")
                    .font(.system(size: 11, weight: .medium))
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(Capsule().fill(UITheme.surface2))
                    .foregroundColor(UITheme.muted)
            }

            LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                infoCell("Model / Hãng chip", info.model.isEmpty ? "–" : "\(info.model)\(info.chip.isEmpty ? "" : " · \(info.chip)")")
                infoCell("Firmware chính", info.firmware.isEmpty ? "–" : info.firmware)
                infoCell("Nền tảng / Giao thức", info.platform.isEmpty ? "–" : "\(info.platform) · HW \(info.hwRev) · v\(info.protoVer)")
                infoCell("Địa chỉ MAC", info.mac.isEmpty ? "–" : info.mac)
                infoCell("Số sê-ri", info.serial.isEmpty ? "–" : info.serial)
                infoCell("FW MCU từng cổng", portFwSummary)
            }
        }
        .instrumentCard()
    }

    private func infoCell(_ label: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(label).font(.system(size: 11)).foregroundColor(UITheme.muted)
            Text(value)
                .font(.system(size: 12.5, weight: .semibold, design: .monospaced))
                .foregroundColor(UITheme.text)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(10)
        .background(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .fill(UITheme.surface2)
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1))
        )
    }
}

// MARK: - Protocol Diagnostics Card
struct DiagnosticsCardView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @State private var expanded = false
    @State private var customTagHex = "1A"
    @State private var customValHex = "01"

    private func sendParsedCustom() {
        let tClean = customTagHex.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "0x", with: "").replacingOccurrences(of: "0X", with: "")
        let vClean = customValHex.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "0x", with: "").replacingOccurrences(of: "0X", with: "")
        guard let t = UInt8(tClean, radix: 16), let v = UInt8(vClean, radix: 16) else {
            ble.showToast("Nhập mã hex hợp lệ (00–FF), ví dụ Tag: 1A, Giá trị: 01")
            return
        }
        ble.sendCustomTlv(tag: t, value: v)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button {
                withAnimation(.easeInOut(duration: 0.2)) { expanded.toggle() }
            } label: {
                HStack {
                    Text("Chẩn đoán giao thức BLE")
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(UITheme.text)
                    Spacer()
                    Text("RX \(ble.rxCount) · TX \(ble.txCount) · Lỗi \(ble.errorCount)")
                        .font(.system(size: 11, design: .monospaced))
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(Capsule().fill(UITheme.surface2))
                        .foregroundColor(UITheme.muted)
                    Image(systemName: expanded ? "chevron.up" : "chevron.down")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(UITheme.muted)
                }
            }
            .buttonStyle(.plain)

            if expanded {
                Divider().overlay(UITheme.line)
                Text("Thanh ghi TLV hiện tại (CMD 4)")
                    .font(.system(size: 11.5)).foregroundColor(UITheme.muted)

                let sortedKeys = ble.registers.keys.sorted()
                if sortedKeys.isEmpty {
                    Text("Chưa có dữ liệu").font(.system(size: 12, design: .monospaced)).foregroundColor(UITheme.dim)
                } else {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 95), spacing: 6)], spacing: 6) {
                        ForEach(sortedKeys, id: \.self) { k in
                            HStack(spacing: 4) {
                                Text(String(format: "0x%02X:", k)).foregroundColor(UITheme.muted)
                                Text("\(ble.registers[k] ?? 0)").foregroundColor(UITheme.text).fontWeight(.semibold)
                            }
                            .font(.system(size: 11, design: .monospaced))
                            .padding(.horizontal, 8).padding(.vertical, 4)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(RoundedRectangle(cornerRadius: 8).fill(UITheme.bg))
                        }
                    }
                }

                // Tag 0x1A Probe & Custom CMD 5 Sender
                VStack(alignment: .leading, spacing: 8) {
                    Text("Thử nghiệm Tag 0x1A & Gửi CMD 5 tùy chỉnh")
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundColor(UITheme.text)
                    Text("Dùng để kiểm tra tag 0x1A (nghi là màn hình OLED củ sạc) hoặc gửi 1-byte TLV CMD 5 bất kỳ.")
                        .font(.system(size: 10.5))
                        .foregroundColor(UITheme.muted)

                    HStack(spacing: 8) {
                        Button("Thử 0x1A = 1") { ble.sendCustomTlv(tag: 0x1A, value: 0x01) }
                            .font(.system(size: 11.5, weight: .bold, design: .monospaced))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 7)
                            .background(RoundedRectangle(cornerRadius: 10).fill(ble.accentColor.opacity(0.16)).overlay(RoundedRectangle(cornerRadius: 10).stroke(ble.accentColor.opacity(0.5), lineWidth: 1)))
                            .foregroundColor(ble.accentColor)
                            .buttonStyle(.plain)

                        Button("Thử 0x1A = 0") { ble.sendCustomTlv(tag: 0x1A, value: 0x00) }
                            .font(.system(size: 11.5, weight: .bold, design: .monospaced))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 7)
                            .background(RoundedRectangle(cornerRadius: 10).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 10).stroke(UITheme.line, lineWidth: 1)))
                            .foregroundColor(UITheme.text)
                            .buttonStyle(.plain)
                    }

                    HStack(spacing: 6) {
                        HStack(spacing: 3) {
                            Text("0x").font(.system(size: 11.5, design: .monospaced)).foregroundColor(UITheme.muted)
                            TextField("1A", text: $customTagHex)
                                .font(.system(size: 12, weight: .bold, design: .monospaced))
                                .foregroundColor(.white)
                                .textInputAutocapitalization(.characters)
                                .disableAutocorrection(true)
                        }
                        .padding(.horizontal, 8).padding(.vertical, 6)
                        .frame(width: 74)
                        .background(RoundedRectangle(cornerRadius: 9).fill(UITheme.bg).overlay(RoundedRectangle(cornerRadius: 9).stroke(UITheme.line, lineWidth: 1)))

                        Text("=").font(.system(size: 12, design: .monospaced)).foregroundColor(UITheme.muted)

                        HStack(spacing: 3) {
                            Text("0x").font(.system(size: 11.5, design: .monospaced)).foregroundColor(UITheme.muted)
                            TextField("01", text: $customValHex)
                                .font(.system(size: 12, weight: .bold, design: .monospaced))
                                .foregroundColor(.white)
                                .textInputAutocapitalization(.characters)
                                .disableAutocorrection(true)
                        }
                        .padding(.horizontal, 8).padding(.vertical, 6)
                        .frame(width: 74)
                        .background(RoundedRectangle(cornerRadius: 9).fill(UITheme.bg).overlay(RoundedRectangle(cornerRadius: 9).stroke(UITheme.line, lineWidth: 1)))

                        Button("Gửi CMD 5") { sendParsedCustom() }
                            .font(.system(size: 11.5, weight: .bold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 7)
                            .background(RoundedRectangle(cornerRadius: 9).fill(ble.accentColor))
                            .foregroundColor(UITheme.goldInk)
                            .buttonStyle(.plain)
                    }
                }
                .padding(10)
                .background(RoundedRectangle(cornerRadius: 12).fill(Color.black.opacity(0.32)).overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1)))

                HStack {
                    Text("30 khung BLE gần nhất").font(.system(size: 11.5)).foregroundColor(UITheme.muted)
                    Spacer()
                    Button("Xóa nhật ký") { ble.clearLogs() }
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundColor(ble.accentColor)
                }

                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 4) {
                        if ble.frameLogs.isEmpty {
                            Text("Chưa có khung nào.").font(.system(size: 11.5, design: .monospaced)).foregroundColor(UITheme.dim)
                        } else {
                            ForEach(ble.frameLogs) { item in
                                HStack(spacing: 5) {
                                    Text(item.timeText).foregroundColor(UITheme.dim)
                                    Text(item.isTX ? "TX" : "RX").fontWeight(.bold).foregroundColor(item.isTX ? UITheme.warn : ble.accentColor)
                                    Text("c\(item.cmd)(\(item.length)B)").foregroundColor(UITheme.text)
                                    Text(item.note.isEmpty ? item.hexPreview : item.note).foregroundColor(UITheme.muted).lineLimit(1)
                                }
                                .font(.system(size: 11, design: .monospaced))
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .frame(height: 145)
                .padding(10)
                .background(RoundedRectangle(cornerRadius: 12).fill(UITheme.bg).overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1)))
            }
        }
        .instrumentCard()
    }
}

// MARK: - BLE Scanner Sheet
struct ScannerSheetView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationView {
            ZStack {
                UITheme.bg.ignoresSafeArea()
                VStack(spacing: 14) {
                    HStack(spacing: 10) {
                        ProgressView().tint(ble.accentColor)
                        Text("Đang tìm củ sạc AOHI (AOC-*) gần đây…")
                            .font(.system(size: 13.5)).foregroundColor(UITheme.muted)
                        Spacer()
                    }
                    .padding(12)
                    .background(RoundedRectangle(cornerRadius: 14).fill(UITheme.surface))

                    if ble.discovered.isEmpty {
                        Spacer()
                        VStack(spacing: 10) {
                            Image(systemName: "bolt.horizontal.circle").font(.system(size: 42)).foregroundColor(UITheme.dim)
                            Text("Chưa thấy củ sạc AOHI nào").font(.system(size: 15, weight: .semibold)).foregroundColor(UITheme.text)
                            Text("Đảm bảo củ sạc đang cắm điện và app AOHI chính hãng đã tắt hẳn.")
                                .font(.system(size: 13)).foregroundColor(UITheme.muted)
                                .multilineTextAlignment(.center).padding(.horizontal, 24)
                        }
                        Spacer()
                    } else {
                        ScrollView {
                            VStack(spacing: 8) {
                                ForEach(ble.discovered) { item in
                                    Button { ble.connect(to: item) } label: {
                                        HStack {
                                            VStack(alignment: .leading, spacing: 3) {
                                                Text(item.name).font(.system(size: 15, weight: .semibold)).foregroundColor(UITheme.text)
                                                Text("\(item.id.uuidString.prefix(18))…").font(.system(size: 11.5, design: .monospaced)).foregroundColor(UITheme.muted)
                                            }
                                            Spacer()
                                            Text("\(item.rssi) dBm").font(.system(size: 12, design: .monospaced)).foregroundColor(ble.accentColor)
                                            Image(systemName: "chevron.right").font(.system(size: 12)).foregroundColor(UITheme.dim)
                                        }
                                        .padding(14)
                                        .background(RoundedRectangle(cornerRadius: 14).fill(UITheme.surface).overlay(RoundedRectangle(cornerRadius: 14).stroke(UITheme.line, lineWidth: 1)))
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }
                }
                .padding(16)
            }
            .navigationTitle("Chọn củ sạc AOHI")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Đóng") { ble.stopScan(); dismiss() }
                }
            }
        }
        .navigationViewStyle(.stack)
        .onDisappear { ble.stopScan() }
    }
}

// MARK: - Settings & Export Sheet
struct SettingsSheetView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @Environment(\.dismiss) private var dismiss
    @State private var csvShareURL: URL? = nil
    @State private var showShareSheet = false

    private let accents: [(String, Color, String)] = [
        ("#FFB800", UITheme.gold, "Vàng AOHI"),
        ("#22D3EE", Color(red: 0.133, green: 0.827, blue: 0.933), "Xanh lam"),
        ("#34D399", Color(red: 0.204, green: 0.827, blue: 0.600), "Ngọc"),
        ("#FB7185", Color(red: 0.984, green: 0.443, blue: 0.522), "San hô")
    ]

    var body: some View {
        NavigationView {
            Form {
                Section("Bảo vệ thông minh") {
                    Toggle(isOn: $ble.thermalAutoProtect) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Bảo vệ quá nhiệt chủ động")
                            Text("Vượt ngưỡng nhiệt tự hạ từ Turbo → Smart Mode")
                                .font(.caption).foregroundColor(.secondary)
                        }
                    }

                    Picker("Ngưỡng nhiệt độ cảnh báo", selection: $ble.hotThresholdC) {
                        ForEach([50, 55, 60, 65, 70], id: \.self) { t in Text("\(t) °C").tag(t) }
                    }

                    Picker("Thời gian chờ Auto Cut-off (< 2W)", selection: $ble.cutoffDelayMinutes) {
                        Text("1 phút").tag(1)
                        Text("3 phút").tag(3)
                        Text("5 phút").tag(5)
                        Text("10 phút").tag(10)
                    }

                    Toggle(isOn: $ble.notifyNearFull) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Báo khi thiết bị gần đầy")
                            Text("Gửi thông báo iOS khi công suất < 2 W")
                                .font(.caption).foregroundColor(.secondary)
                        }
                    }

                    Toggle(isOn: $ble.unplugAlertEnabled) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Cảnh báo lỏng cáp / rớt sạc đột ngột")
                            Text("Báo ngay khi đang sạc ≥ 10 W tụt đột ngột về 0 W")
                                .font(.caption).foregroundColor(.secondary)
                        }
                    }
                }

                Section("Giá điện & Mẫu củ sạc Xem thử") {
                    Stepper("Đơn giá điện: \(ble.kwhPriceVND) đ/kWh", value: $ble.kwhPriceVND, in: 1000...10000, step: 500)

                    Picker("Mẫu củ sạc Xem thử", selection: Binding(
                        get: { ble.demoProfile },
                        set: { ble.switchDemoProfile($0) }
                    )) {
                        Text("170W · AOC-C024 (3 cổng)").tag(ChargerModelProfile.c024)
                        Text("240W · AOC-C025 (4 cổng)").tag(ChargerModelProfile.c025)
                    }
                }

                Section("Pin & Giao diện") {
                    Toggle(isOn: $ble.ecoMode) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Tiết kiệm pin (Eco)")
                            Text("Giảm nhịp đồng bộ xuống ~2,5 giây").font(.caption).foregroundColor(.secondary)
                        }
                    }
                    Toggle("Keep Screen On (giữ sáng màn hình)", isOn: $ble.keepScreenAwake)

                    HStack(spacing: 14) {
                        ForEach(accents, id: \.0) { hex, color, label in
                            Button { ble.accentHex = hex } label: {
                                Circle().fill(color).frame(width: 28, height: 28)
                                    .overlay(Circle().stroke(Color.white, lineWidth: ble.accentHex == hex ? 2.5 : 0).padding(-3))
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel(label)
                        }
                        Spacer()
                    }
                    .padding(.vertical, 4)
                }

                Section("Dữ liệu phiên (\(ble.history.count) mẫu)") {
                    Button { ble.saveCurrentSession() } label: {
                        Label("Lưu phiên sạc hiện tại", systemImage: "bookmark")
                    }

                    if !ble.history.isEmpty {
                        Button { exportCSVFile() } label: {
                            Label("Chia sẻ / Lưu tệp CSV", systemImage: "square.and.arrow.up")
                        }
                    }

                    Button(role: .destructive) { ble.resetSession() } label: {
                        Label("Đặt lại số đo phiên", systemImage: "arrow.counterclockwise")
                    }
                }
            }
            .navigationTitle("Tùy chọn & Bảo vệ")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Xong") { dismiss() }
                }
            }
            .sheet(isPresented: $showShareSheet) {
                if let url = csvShareURL { ActivityShareSheet(items: [url]) }
            }
        }
        .navigationViewStyle(.stack)
    }

    private func exportCSVFile() {
        let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("aohi-\(ble.profile.rawValue)-log.csv")
        do {
            try ble.generateCSV().write(to: tmp, atomically: true, encoding: .utf8)
            csvShareURL = tmp
            showShareSheet = true
        } catch {
            ble.showToast("Không tạo được tệp CSV: \(error.localizedDescription)")
        }
    }
}
