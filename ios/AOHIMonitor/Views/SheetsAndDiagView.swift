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
    @State private var cableNameInput = ""

    private var badgeText: String {
        if let slot = ble.benchRunningSlot {
            return "Đang đo \(slot) (\(ble.benchRemainingSec)s)"
        }
        if ble.benchSlotA != nil && ble.benchSlotB != nil { return "Đã so sánh" }
        if ble.benchSlotA != nil || ble.benchSlotB != nil { return "Đã đo 1/2" }
        return ble.savedCables.isEmpty ? "Chưa đo" : "\(ble.savedCables.count) cáp đã lưu"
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
                    Text("So sánh & Sổ xếp hạng dây cáp")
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

                Divider().overlay(UITheme.line)

                VStack(alignment: .leading, spacing: 7) {
                    Text("Sổ đo & xếp hạng dây cáp (\(ble.savedCables.count))")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(UITheme.text)
                    HStack(spacing: 6) {
                        TextField("Tên dây cáp (vd: AOHI 240W 2m)", text: $cableNameInput)
                            .font(.system(size: 11.5))
                            .foregroundColor(UITheme.text)
                            .padding(.horizontal, 9).padding(.vertical, 7)
                            .background(RoundedRectangle(cornerRadius: 8).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 8).stroke(UITheme.line, lineWidth: 1)))
                        Button("Lưu A") {
                            ble.saveBenchCableToVault(slot: "A", customName: cableNameInput)
                            cableNameInput = ""
                        }
                        .font(.system(size: 10.5, weight: .bold))
                        .padding(.horizontal, 8).padding(.vertical, 7)
                        .background(RoundedRectangle(cornerRadius: 8).fill(ble.benchSlotA != nil ? UITheme.gold.opacity(0.2) : UITheme.surface2)
                            .overlay(RoundedRectangle(cornerRadius: 8).stroke(ble.benchSlotA != nil ? UITheme.gold.opacity(0.55) : UITheme.line, lineWidth: 1)))
                        .foregroundColor(ble.benchSlotA != nil ? UITheme.goldHi : UITheme.dim)
                        .disabled(ble.benchSlotA == nil)
                        .buttonStyle(.plain)

                        Button("Lưu B") {
                            ble.saveBenchCableToVault(slot: "B", customName: cableNameInput)
                            cableNameInput = ""
                        }
                        .font(.system(size: 10.5, weight: .bold))
                        .padding(.horizontal, 8).padding(.vertical, 7)
                        .background(RoundedRectangle(cornerRadius: 8).fill(ble.benchSlotB != nil ? UITheme.gold.opacity(0.2) : UITheme.surface2)
                            .overlay(RoundedRectangle(cornerRadius: 8).stroke(ble.benchSlotB != nil ? UITheme.gold.opacity(0.55) : UITheme.line, lineWidth: 1)))
                        .foregroundColor(ble.benchSlotB != nil ? UITheme.goldHi : UITheme.dim)
                        .disabled(ble.benchSlotB == nil)
                        .buttonStyle(.plain)
                    }

                    if ble.savedCables.isEmpty {
                        Text("Đo Cáp A hoặc B rồi bấm Lưu để xếp hạng chất lượng các dây cáp của bạn.")
                            .font(.system(size: 10.5))
                            .foregroundColor(UITheme.dim)
                    } else {
                        ForEach(Array(ble.savedCables.enumerated()), id: \.element.id) { idx, item in
                            HStack(spacing: 8) {
                                Text("#\(idx + 1)")
                                    .font(.system(size: 11, weight: .bold, design: .monospaced))
                                    .foregroundColor(idx == 0 ? UITheme.goldHi : UITheme.muted)
                                    .frame(width: 24, alignment: .leading)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.name)
                                        .font(.system(size: 11.5, weight: .semibold))
                                        .foregroundColor(UITheme.text)
                                        .lineLimit(1)
                                    Text(String(format: "%@ · TB %.1fW · Đỉnh %.1fW · Δ%.2fV", item.grade, item.avgW, item.peakW, item.rippleV))
                                        .font(.system(size: 10, design: .monospaced))
                                        .foregroundColor(UITheme.muted)
                                        .lineLimit(1)
                                }
                                Spacer()
                                Text("\(item.score)")
                                    .font(.system(size: 11.5, weight: .bold, design: .monospaced))
                                    .foregroundColor(UITheme.ok)
                                Button {
                                    ble.deleteSavedCable(id: item.id)
                                } label: {
                                    Image(systemName: "trash")
                                        .font(.system(size: 11))
                                        .foregroundColor(UITheme.bad.opacity(0.8))
                                }
                                .buttonStyle(.plain)
                            }
                            .padding(.horizontal, 9).padding(.vertical, 6)
                            .background(RoundedRectangle(cornerRadius: 9).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 9).stroke(UITheme.line, lineWidth: 1)))
                        }
                    }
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

// MARK: - Session Curve Analytics & Shareable Report Card
struct SessionReportCardView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @State private var showShareSheet = false
    @State private var shareItems: [Any] = []

    private func gradeColor(_ g: String) -> Color {
        switch g {
        case "A+", "A": return UITheme.ok
        case "B": return ble.accentColor
        case "C": return UITheme.bad
        default: return UITheme.muted
        }
    }

    var body: some View {
        let rep = ble.computeSessionReport()
        let gCol = gradeColor(rep.grade)

        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Phân tích & Báo cáo phiên")
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(UITheme.text)
                    Text(rep.gradeNote)
                        .font(.system(size: 11))
                        .foregroundColor(UITheme.muted)
                        .lineLimit(1)
                }
                Spacer()
                Text(rep.grade)
                    .font(.system(size: 18, weight: .black, design: .monospaced))
                    .foregroundColor(gCol)
                    .frame(width: 44, height: 34)
                    .background(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .fill(gCol.opacity(0.14))
                            .overlay(RoundedRectangle(cornerRadius: 10).stroke(gCol.opacity(0.5), lineWidth: 1))
                    )
            }

            HStack(spacing: 8) {
                reportKpi("TB Công suất", String(format: "%.1f W", rep.avgWatts), ble.accentColor)
                reportKpi("Đỉnh phiên", String(format: "%.1f W", rep.peakWatts), .white)
                reportKpi("Nhiệt tối đa", rep.maxTempC.map { "\($0) °C" } ?? "–", (rep.maxTempC ?? 0) >= ble.hotThresholdC ? UITheme.bad : UITheme.ok)
            }

            VStack(alignment: .leading, spacing: 6) {
                GeometryReader { geo in
                    let w = geo.size.width
                    let fW = rep.sampleCount > 0 ? w * CGFloat(rep.fastPct) / 100.0 : 0
                    let mW = rep.sampleCount > 0 ? w * CGFloat(rep.mediumPct) / 100.0 : 0
                    let tW = rep.sampleCount > 0 ? max(0, w - fW - mW) : 0
                    ZStack(alignment: .leading) {
                        Capsule().fill(Color.white.opacity(0.07))
                        HStack(spacing: 0) {
                            if fW > 0 { Rectangle().fill(ble.accentColor).frame(width: fW) }
                            if mW > 0 { Rectangle().fill(PortID.c2.color).frame(width: mW) }
                            if tW > 0 { Rectangle().fill(UITheme.ok).frame(width: tW) }
                        }
                        .clipShape(Capsule())
                    }
                }
                .frame(height: 9)

                HStack {
                    phaseLegend("Nhanh ≥40W", "\(rep.fastPct)%", ble.accentColor)
                    Spacer()
                    phaseLegend("Vừa 15–40W", "\(rep.mediumPct)%", PortID.c2.color)
                    Spacer()
                    phaseLegend("Nhỏ giọt", "\(rep.tricklePct)%", UITheme.ok)
                }
            }

            HStack(spacing: 8) {
                Button {
                    let txt = ble.buildShareableReportText()
                    UIPasteboard.general.string = txt
                    UINotificationFeedbackGenerator().notificationOccurred(.success)
                    ble.showToast("Đã sao chép báo cáo phiên sạc!")
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "doc.on.doc").font(.system(size: 11, weight: .bold))
                        Text("Sao chép").font(.system(size: 12, weight: .bold))
                    }
                    .frame(maxWidth: .infinity).padding(.vertical, 8)
                    .background(RoundedRectangle(cornerRadius: 11).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 11).stroke(UITheme.line, lineWidth: 1)))
                    .foregroundColor(UITheme.text)
                }
                .buttonStyle(.plain)

                Button {
                    shareItems = [ble.renderReportPNG()]
                    showShareSheet = true
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "photo").font(.system(size: 11, weight: .bold))
                        Text("Chia sẻ ảnh PNG").font(.system(size: 12, weight: .bold))
                    }
                    .frame(maxWidth: .infinity).padding(.vertical, 8)
                    .background(RoundedRectangle(cornerRadius: 11).fill(ble.accentColor))
                    .foregroundColor(UITheme.goldInk)
                }
                .buttonStyle(.plain)
            }
        }
        .instrumentCard()
        .sheet(isPresented: $showShareSheet) {
            ActivityShareSheet(items: shareItems)
        }
    }

    private func reportKpi(_ title: String, _ val: String, _ color: Color) -> some View {
        VStack(spacing: 2) {
            Text(title).font(.system(size: 9.5)).foregroundColor(UITheme.muted)
            Text(val).font(.system(size: 12.5, weight: .bold, design: .monospaced)).foregroundColor(color).lineLimit(1).minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity).padding(.vertical, 7).padding(.horizontal, 5)
        .background(RoundedRectangle(cornerRadius: 10).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 10).stroke(UITheme.line, lineWidth: 1)))
    }

    private func phaseLegend(_ label: String, _ pct: String, _ color: Color) -> some View {
        HStack(spacing: 4) {
            Circle().fill(color).frame(width: 6, height: 6)
            Text("\(label) \(pct)").font(.system(size: 10, design: .monospaced)).foregroundColor(UITheme.muted)
        }
    }
}

// MARK: - Real-Time Clock Schedule Card (HH:mm)
struct ClockScheduleCardView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @State private var expanded = false
    @State private var selectedTime: Date = {
        var comps = Calendar.current.dateComponents([.year, .month, .day], from: Date())
        comps.hour = 1; comps.minute = 0
        return Calendar.current.date(from: comps) ?? Date()
    }()
    @State private var selectedPortCode: String = "ALL"
    @State private var turnOn: Bool = false

    private var activeCount: Int { ble.clockSchedules.filter { $0.enabled }.count }

    private var portOptions: [(String, String)] {
        var opts: [(String, String)] = [("ALL", "Tất cả cổng")]
        for p in ble.profile.ports { opts.append((p.shortLabel, p.label)) }
        return opts
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button {
                withAnimation(.easeInOut(duration: 0.2)) { expanded.toggle() }
            } label: {
                HStack {
                    Text("Lịch hẹn giờ thực (HH:mm)")
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(UITheme.text)
                    Spacer()
                    Text("\(activeCount) lịch bật")
                        .font(.system(size: 11, design: .monospaced))
                        .padding(.horizontal, 8).padding(.vertical, 3)
                        .background(Capsule().fill(activeCount > 0 ? ble.accentColor.opacity(0.2) : UITheme.surface2))
                        .foregroundColor(activeCount > 0 ? ble.accentColor : UITheme.muted)
                    Image(systemName: expanded ? "chevron.up" : "chevron.down")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(UITheme.muted)
                }
            }
            .buttonStyle(.plain)

            if expanded {
                Divider().overlay(UITheme.line)

                // Quick 1-tap schedule templates
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        quickSchedulePill("01:00 Tắt hết") { ble.addClockSchedule(hour: 1, minute: 0, portCode: "ALL", turnOn: false) }
                        quickSchedulePill("05:30 Bật hết") { ble.addClockSchedule(hour: 5, minute: 30, portCode: "ALL", turnOn: true) }
                        quickSchedulePill("23:30 Tắt C1") { ble.addClockSchedule(hour: 23, minute: 30, portCode: "C1", turnOn: false) }
                    }
                }

                // Custom Schedule Builder
                VStack(spacing: 8) {
                    HStack(spacing: 8) {
                        DatePicker("", selection: $selectedTime, displayedComponents: .hourAndMinute)
                            .labelsHidden()
                            .colorScheme(.dark)

                        Menu {
                            ForEach(portOptions, id: \.0) { code, title in
                                Button(title) { selectedPortCode = code }
                            }
                        } label: {
                            HStack(spacing: 4) {
                                Text(selectedPortCode == "ALL" ? "Tất cả" : selectedPortCode)
                                Image(systemName: "chevron.up.chevron.down").font(.system(size: 9))
                            }
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 10).padding(.vertical, 7)
                            .background(RoundedRectangle(cornerRadius: 9).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 9).stroke(UITheme.line, lineWidth: 1)))
                        }

                        Button(turnOn ? "Bật" : "Tắt") { turnOn.toggle() }
                            .font(.system(size: 12, weight: .bold))
                            .padding(.horizontal, 11).padding(.vertical, 7)
                            .background(RoundedRectangle(cornerRadius: 9).fill(turnOn ? UITheme.ok.opacity(0.18) : UITheme.bad.opacity(0.18))
                                .overlay(RoundedRectangle(cornerRadius: 9).stroke(turnOn ? UITheme.ok.opacity(0.5) : UITheme.bad.opacity(0.5), lineWidth: 1)))
                            .foregroundColor(turnOn ? UITheme.ok : Color(red: 0.99, green: 0.65, blue: 0.65))
                            .buttonStyle(.plain)

                        Spacer()

                        Button("+ Thêm") {
                            let comps = Calendar.current.dateComponents([.hour, .minute], from: selectedTime)
                            ble.addClockSchedule(hour: comps.hour ?? 1, minute: comps.minute ?? 0, portCode: selectedPortCode, turnOn: turnOn)
                        }
                        .font(.system(size: 12, weight: .bold))
                        .padding(.horizontal, 12).padding(.vertical, 7)
                        .background(RoundedRectangle(cornerRadius: 9).fill(ble.accentColor))
                        .foregroundColor(UITheme.goldInk)
                        .buttonStyle(.plain)
                    }
                }
                .padding(9)
                .background(RoundedRectangle(cornerRadius: 12).fill(Color.black.opacity(0.32)).overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1)))

                if ble.clockSchedules.isEmpty {
                    Text("Chưa có lịch hẹn nào. Lịch chạy khi app đang kết nối củ sạc.")
                        .font(.system(size: 11.5)).foregroundColor(UITheme.dim).padding(.vertical, 2)
                } else {
                    VStack(spacing: 7) {
                        ForEach(ble.clockSchedules) { rule in
                            HStack(spacing: 10) {
                                Text(rule.timeLabel)
                                    .font(.system(size: 17, weight: .black, design: .monospaced))
                                    .foregroundColor(rule.enabled ? ble.accentColor : UITheme.dim)

                                VStack(alignment: .leading, spacing: 1) {
                                    Text(rule.actionLabel)
                                        .font(.system(size: 12.5, weight: .bold))
                                        .foregroundColor(rule.enabled ? (rule.turnOn ? UITheme.ok : Color(red: 0.99, green: 0.65, blue: 0.65)) : UITheme.muted)
                                    Text(rule.portLabel)
                                        .font(.system(size: 11)).foregroundColor(UITheme.muted)
                                }

                                Spacer()

                                Toggle("", isOn: Binding(
                                    get: { rule.enabled },
                                    set: { ble.toggleClockSchedule(id: rule.id, enabled: $0) }
                                ))
                                .labelsHidden()
                                .tint(ble.accentColor)

                                Button { ble.deleteClockSchedule(id: rule.id) } label: {
                                    Image(systemName: "trash")
                                        .font(.system(size: 12.5))
                                        .foregroundColor(UITheme.bad.opacity(0.85))
                                        .padding(6)
                                }
                                .buttonStyle(.plain)
                            }
                            .padding(.horizontal, 11).padding(.vertical, 8)
                            .background(RoundedRectangle(cornerRadius: 12).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1)))
                        }
                    }
                }
            }
        }
        .instrumentCard()
    }

    private func quickSchedulePill(_ title: String, action: @escaping () -> Void) -> some View {
        Button(title, action: action)
            .font(.system(size: 11, weight: .semibold, design: .monospaced))
            .padding(.horizontal, 10).padding(.vertical, 5)
            .background(Capsule().fill(UITheme.surface2).overlay(Capsule().stroke(ble.accentColor.opacity(0.4), lineWidth: 1)))
            .foregroundColor(ble.accentColor)
            .buttonStyle(.plain)
    }
}

// MARK: - PD Protocol & Charging Event Timeline Card
struct PdEventTimelineCardView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @State private var expanded = false

    private func badgeColor(_ sev: String) -> Color {
        switch sev {
        case "ok": return UITheme.ok
        case "warn": return UITheme.warn
        case "bad": return UITheme.bad
        default: return ble.accentColor
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button {
                withAnimation(.easeInOut(duration: 0.2)) { expanded.toggle() }
            } label: {
                HStack {
                    Text("Nhật ký sự kiện PD & Sạc")
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(UITheme.text)
                    Spacer()
                    Text("\(ble.pdEvents.count) sự kiện")
                        .font(.system(size: 11, design: .monospaced))
                        .padding(.horizontal, 8).padding(.vertical, 3)
                        .background(Capsule().fill(ble.pdEvents.isEmpty ? UITheme.surface2 : ble.accentColor.opacity(0.18)))
                        .foregroundColor(ble.pdEvents.isEmpty ? UITheme.muted : ble.accentColor)
                    Image(systemName: expanded ? "chevron.up" : "chevron.down")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(UITheme.muted)
                }
            }
            .buttonStyle(.plain)

            if expanded {
                Divider().overlay(UITheme.line)
                HStack {
                    Text("Đổi PD/PPS, cắm/rút máy, Power Cap, nhiệt & lịch")
                        .font(.system(size: 10.5)).foregroundColor(UITheme.muted)
                    Spacer()
                    if !ble.pdEvents.isEmpty {
                        Button("Xóa") { ble.clearPdEvents() }
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundColor(UITheme.bad)
                    }
                }

                if ble.pdEvents.isEmpty {
                    Text("Chưa có sự kiện nào.")
                        .font(.system(size: 12)).foregroundColor(UITheme.dim).padding(.vertical, 4)
                } else {
                    VStack(spacing: 6) {
                        ForEach(ble.pdEvents.prefix(16)) { ev in
                            let col = badgeColor(ev.severity)
                            HStack(spacing: 7) {
                                Text(ev.timeText)
                                    .font(.system(size: 10, design: .monospaced))
                                    .foregroundColor(UITheme.dim)
                                Text(ev.tag)
                                    .font(.system(size: 9.5, weight: .black, design: .monospaced))
                                    .foregroundColor(col)
                                    .padding(.horizontal, 5).padding(.vertical, 2)
                                    .background(RoundedRectangle(cornerRadius: 5).fill(col.opacity(0.16)))
                                Text(ev.message)
                                    .font(.system(size: 11.5))
                                    .foregroundColor(.white)
                                    .lineLimit(2)
                                Spacer(minLength: 0)
                            }
                            .padding(.horizontal, 9).padding(.vertical, 6)
                            .background(RoundedRectangle(cornerRadius: 10).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 10).stroke(UITheme.line, lineWidth: 1)))
                        }
                    }
                }
            }
        }
        .instrumentCard()
    }
}

// MARK: - Per-Port 3-Layer Lab Oscilloscope Waveform Card (V / A / W)
struct PortLabWaveformCardView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @State private var labPort: PortID = .c1

    private var activePort: PortID {
        ble.profile.ports.contains(labPort) ? labPort : .c1
    }

    private func extractSeries(_ samples: [TelemetrySample], port: PortID) -> (v: [Double], a: [Double], w: [Double]) {
        var vs: [Double] = []; var aVals: [Double] = []; var ws: [Double] = []
        vs.reserveCapacity(samples.count); aVals.reserveCapacity(samples.count); ws.reserveCapacity(samples.count)
        for s in samples {
            switch port {
            case .c1: vs.append(s.v1); aVals.append(s.i1); ws.append(s.c1W)
            case .c2: vs.append(s.v2); aVals.append(s.i2); ws.append(s.c2W)
            case .c3: vs.append(s.v3); aVals.append(s.i3); ws.append(s.c3W)
            case .a:  vs.append(s.va); aVals.append(s.ia); ws.append(s.aW)
            }
        }
        return (vs, aVals, ws)
    }

    var body: some View {
        let tail = Array(ble.history.suffix(120))
        let series = extractSeries(tail, port: activePort)
        let vActive = series.v.filter { $0 > 0.5 }
        let vMin = vActive.min() ?? 0
        let vMax = vActive.max() ?? 0
        let aPeak = series.a.max() ?? 0
        let wPeak = series.w.max() ?? 0

        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(ble.tr("Phòng Lab V / A / W từng cổng", "Per-Port V / A / W Lab Scope"))
                    .font(.system(size: 13.5, weight: .bold))
                    .foregroundColor(UITheme.text)
                Spacer()
                HStack(spacing: 4) {
                    ForEach(ble.profile.ports) { p in
                        let on = (activePort == p)
                        Button(p.shortLabel) { labPort = p }
                            .font(.system(size: 10.5, weight: .bold, design: .monospaced))
                            .padding(.horizontal, 8).padding(.vertical, 4)
                            .background(Capsule().fill(on ? p.color.opacity(0.22) : UITheme.surface2)
                                .overlay(Capsule().stroke(on ? p.color : UITheme.line, lineWidth: 1)))
                            .foregroundColor(on ? p.color : UITheme.muted)
                            .buttonStyle(.plain)
                    }
                }
            }

            Canvas { ctx, size in
                let pad: CGFloat = 8
                let w = size.width - pad * 2
                let h = size.height - pad * 2
                for i in 0...4 {
                    let y = pad + h * CGFloat(i) / 4.0
                    var g = Path(); g.move(to: CGPoint(x: pad, y: y)); g.addLine(to: CGPoint(x: pad + w, y: y))
                    ctx.stroke(g, with: .color(Color.white.opacity(0.07)), lineWidth: 1)
                }
                guard tail.count >= 2 else { return }
                func drawLine(_ vals: [Double], scaleMax: Double, color: Color, lw: CGFloat) {
                    let den = max(1.0, scaleMax)
                    var path = Path()
                    for (idx, val) in vals.enumerated() {
                        let x = pad + w * CGFloat(idx) / CGFloat(vals.count - 1)
                        let y = pad + h - CGFloat(min(1.0, max(0.0, val / den))) * h
                        if idx == 0 { path.move(to: CGPoint(x: x, y: y)) } else { path.addLine(to: CGPoint(x: x, y: y)) }
                    }
                    ctx.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: lw, lineCap: .round, lineJoin: .round))
                }
                drawLine(series.w, scaleMax: max(20.0, wPeak * 1.15), color: ble.accentColor, lw: 2.4)
                drawLine(series.v, scaleMax: max(10.0, vMax * 1.15), color: PortID.c2.color, lw: 1.8)
                drawLine(series.a, scaleMax: max(2.0, aPeak * 1.2), color: UITheme.ok, lw: 1.8)
            }
            .frame(height: 132)
            .background(RoundedRectangle(cornerRadius: 12).fill(Color.black.opacity(0.42)).overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1)))

            HStack {
                labLegend(String(format: "W %.1fW", series.w.last ?? 0), ble.accentColor)
                Spacer()
                labLegend(String(format: "V %.2fV", series.v.last ?? 0), PortID.c2.color)
                Spacer()
                labLegend(String(format: "A %.2fA", series.a.last ?? 0), UITheme.ok)
            }

            HStack(spacing: 8) {
                labStat("ΔV / Max V", String(format: "%.2fV / %.1fV", max(0, vMax - vMin), vMax))
                labStat(ble.tr("Đỉnh Dòng", "Peak Amp"), String(format: "%.2f A", aPeak))
                labStat(ble.tr("Đỉnh Công suất", "Peak Watt"), String(format: "%.1f W", wPeak))
            }
        }
        .instrumentCard()
    }

    private func labLegend(_ text: String, _ color: Color) -> some View {
        HStack(spacing: 4) {
            Circle().fill(color).frame(width: 6.5, height: 6.5)
            Text(text).font(.system(size: 10.5, weight: .semibold, design: .monospaced)).foregroundColor(UITheme.muted)
        }
    }

    private func labStat(_ title: String, _ val: String) -> some View {
        VStack(spacing: 2) {
            Text(title).font(.system(size: 9.5)).foregroundColor(UITheme.muted)
            Text(val).font(.system(size: 11.5, weight: .bold, design: .monospaced)).foregroundColor(.white).lineLimit(1).minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity).padding(.vertical, 6).padding(.horizontal, 4)
        .background(RoundedRectangle(cornerRadius: 10).fill(UITheme.surface2).overlay(RoundedRectangle(cornerRadius: 10).stroke(UITheme.line, lineWidth: 1)))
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
                Section(ble.tr("Ngôn ngữ (Language)", "Language (Ngôn ngữ)")) {
                    Picker(ble.tr("Ngôn ngữ giao diện", "App Language"), selection: $ble.appLanguage) {
                        Text("Tiếng Việt").tag("vi")
                        Text("English").tag("en")
                    }
                    .pickerStyle(.segmented)
                }

                Section("Telegram Bot & Home Assistant Webhook") {
                    Toggle(isOn: $ble.webhookPushEnabled) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(ble.tr("Bật đẩy cảnh báo ra ngoài", "Enable External Push Alerts"))
                            Text(ble.tr("Tự gửi quá nhiệt, lỏng cáp, Auto Cut-off, Power Cap", "Push overheat, unplug, cut-off & cap alerts"))
                                .font(.caption).foregroundColor(.secondary)
                        }
                    }

                    TextField("Telegram Bot Token (123456:ABC...)", text: $ble.telegramBotToken)
                        .font(.system(size: 13, design: .monospaced))
                        .disableAutocorrection(true)
                        .textInputAutocapitalization(.never)

                    TextField("Telegram Chat ID", text: $ble.telegramChatId)
                        .font(.system(size: 13, design: .monospaced))
                        .disableAutocorrection(true)
                        .textInputAutocapitalization(.never)

                    TextField("Webhook / Home Assistant URL (http://...)", text: $ble.webhookUrl)
                        .font(.system(size: 13, design: .monospaced))
                        .disableAutocorrection(true)
                        .textInputAutocapitalization(.never)

                    Button { ble.sendTestWebhookAlert() } label: {
                        Label(ble.tr("Gửi cảnh báo thử nghiệm (Test)", "Send Test Alert"), systemImage: "paperplane.fill")
                    }

                    if !ble.lastWebhookStatus.isEmpty {
                        Text(ble.lastWebhookStatus)
                            .font(.system(size: 11, design: .monospaced))
                            .foregroundColor(ble.accentColor)
                    }
                }

                Section(ble.tr("Bảo vệ thông minh", "Smart Protection")) {
                    Toggle(isOn: $ble.thermalAutoProtect) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Bảo vệ quá nhiệt chủ động")
                            Text("Vượt ngưỡng nhiệt tự hạ từ Turbo → Smart Mode")
                                .font(.caption).foregroundColor(.secondary)
                        }
                    }

                    Picker("Giới hạn công suất tổng (Power Cap)", selection: $ble.powerCapWatts) {
                        Text("Tắt").tag(0)
                        Text("65 W").tag(65)
                        Text("100 W").tag(100)
                        Text("140 W").tag(140)
                        Text("170 W").tag(170)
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

                    Toggle(isOn: $ble.quietHoursEnabled) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Giờ yên lặng ban đêm (22:00 – 07:00)")
                            Text("Tắt thông báo đêm nhưng Auto Cut-off & Lịch vẫn chạy")
                                .font(.caption).foregroundColor(.secondary)
                        }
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

                if !ble.savedChargers.isEmpty {
                    Section("Quản lý nhiều củ sạc AOHI (\(ble.savedChargers.count))") {
                        ForEach(ble.savedChargers) { ch in
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(ch.displayName).font(.system(size: 14, weight: .semibold))
                                    Text("\(ch.defaultName) · \(ch.modelCode)")
                                        .font(.caption).foregroundColor(.secondary)
                                }
                                Spacer()
                                Button("Kết nối") {
                                    ble.connectSavedCharger(uuidString: ch.uuidString)
                                    dismiss()
                                }
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(ble.accentColor)
                            }
                        }
                        .onDelete { offsets in
                            for idx in offsets {
                                ble.removeSavedCharger(uuidString: ble.savedChargers[idx].uuidString)
                            }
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

                Section("Kết nối & Màn chờ StandBy") {
                    Toggle(isOn: $ble.autoConnectEnabled) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Tự động kết nối củ sạc đã lưu")
                            Text(ble.savedChargerName.isEmpty ? "Tự nối lại củ sạc gần nhất khi mở app" : "Đã nhớ: \(ble.savedChargerName)")
                                .font(.caption).foregroundColor(.secondary)
                        }
                    }

                    if !ble.savedChargerName.isEmpty {
                        Button(role: .destructive) { ble.forgetSavedCharger() } label: {
                            Label("Quên củ sạc đã lưu (\(ble.savedChargerName))", systemImage: "trash")
                        }
                    }

                    Picker("Tự vào màn chờ OLED khi rảnh", selection: $ble.autoStandbySec) {
                        Text("Tắt").tag(0)
                        Text("Sau 30 giây").tag(30)
                        Text("Sau 60 giây").tag(60)
                        Text("Sau 2 phút").tag(120)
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

                Section("Dữ liệu phiên (\(ble.history.count) mẫu) & Sao lưu JSON") {
                    Button { ble.saveCurrentSession() } label: {
                        Label("Lưu phiên sạc hiện tại", systemImage: "bookmark")
                    }

                    if !ble.history.isEmpty {
                        Button { exportCSVFile() } label: {
                            Label("Chia sẻ / Lưu tệp CSV", systemImage: "square.and.arrow.up")
                        }
                    }

                    Button { exportBackupFile() } label: {
                        Label("Xuất sao lưu toàn bộ (.json)", systemImage: "externaldrive.badge.plus")
                    }

                    Button {
                        if let clip = UIPasteboard.general.string, !clip.isEmpty {
                            ble.importBackupJSON(clip)
                        } else {
                            ble.showToast("Hãy sao chép nội dung file JSON vào Clipboard rồi bấm lại.")
                        }
                    } label: {
                        Label("Khôi phục JSON từ Clipboard", systemImage: "arrow.down.doc")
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

    private func exportBackupFile() {
        let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("aohi-monitor-backup.json")
        do {
            try ble.exportBackupJSON().write(to: tmp, atomically: true, encoding: .utf8)
            csvShareURL = tmp
            showShareSheet = true
        } catch {
            ble.showToast("Không tạo được file sao lưu JSON: \(error.localizedDescription)")
        }
    }
}
