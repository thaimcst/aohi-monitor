import SwiftUI
import Charts

struct PowerChartView: View {
    let history: [TelemetrySample]
    @State private var windowSeconds: Int = 60

    private var visibleData: [TelemetrySample] {
        guard !history.isEmpty else { return [] }
        if windowSeconds == 0 { return history }
        guard let last = history.last else { return history }
        let cutoff = last.timestamp.addingTimeInterval(-Double(windowSeconds))
        return history.filter { $0.timestamp >= cutoff }
    }

    private var windowPeak: Double {
        visibleData.map(\.totalW).max() ?? 0
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("BIỂU ĐỒ CÔNG SUẤT")
                    .font(.system(size: 11, weight: .bold))
                    .tracking(0.6)
                    .foregroundColor(UITheme.muted)
                Spacer()
                HStack(spacing: 6) {
                    windowPill("1p", sec: 60)
                    windowPill("5p", sec: 300)
                    windowPill("Tất cả", sec: 0)
                }
            }

            ZStack {
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .fill(Color.black.opacity(0.28))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .stroke(UITheme.line, lineWidth: 1)
                    )

                if visibleData.count < 2 {
                    Text("Đang chờ dữ liệu công suất…")
                        .font(.system(size: 12, weight: .medium))
                        .foregroundColor(UITheme.dim)
                } else {
                    Chart {
                        ForEach(visibleData) { pt in
                            AreaMark(
                                x: .value("Thời gian", pt.timestamp),
                                y: .value("Tổng", pt.totalW)
                            )
                            .foregroundStyle(
                                LinearGradient(
                                    colors: [UITheme.text.opacity(0.16), UITheme.text.opacity(0.0)],
                                    startPoint: .top,
                                    endPoint: .bottom
                                )
                            )
                            .interpolationMethod(.catmullRom)

                            LineMark(
                                x: .value("Thời gian", pt.timestamp),
                                y: .value("Tổng", pt.totalW),
                                series: .value("Kênh", "Tổng")
                            )
                            .foregroundStyle(UITheme.text)
                            .lineStyle(StrokeStyle(lineWidth: 2))

                            LineMark(
                                x: .value("Thời gian", pt.timestamp),
                                y: .value("C1", pt.c1W),
                                series: .value("Kênh", "C1")
                            )
                            .foregroundStyle(PortID.c1.color)
                            .lineStyle(StrokeStyle(lineWidth: 1.5))

                            LineMark(
                                x: .value("Thời gian", pt.timestamp),
                                y: .value("C2", pt.c2W),
                                series: .value("Kênh", "C2")
                            )
                            .foregroundStyle(PortID.c2.color)
                            .lineStyle(StrokeStyle(lineWidth: 1.5))

                            LineMark(
                                x: .value("Thời gian", pt.timestamp),
                                y: .value("A", pt.aW),
                                series: .value("Kênh", "A")
                            )
                            .foregroundStyle(PortID.a.color)
                            .lineStyle(StrokeStyle(lineWidth: 1.5))
                        }
                    }
                    .chartYScale(domain: 0...max(20.0, ceil(windowPeak / 10.0) * 10.0))
                    .chartXAxis {
                        AxisMarks(values: .automatic(desiredCount: 4)) {
                            AxisValueLabel(format: .dateTime.minute().second())
                                .font(.system(size: 10, design: .monospaced))
                                .foregroundStyle(UITheme.dim)
                        }
                    }
                    .chartYAxis {
                        AxisMarks(position: .leading, values: .automatic(desiredCount: 4)) { value in
                            AxisGridLine().foregroundStyle(UITheme.line)
                            AxisValueLabel {
                                if let w = value.as(Double.self) {
                                    Text("\(Int(w))W")
                                        .font(.system(size: 10, design: .monospaced))
                                        .foregroundStyle(UITheme.dim)
                                }
                            }
                        }
                    }
                    .padding(10)
                }
            }
            .frame(height: 185)

            HStack(spacing: 12) {
                legendDot("Tổng", color: UITheme.text)
                legendDot("C1", color: PortID.c1.color)
                legendDot("C2", color: PortID.c2.color)
                legendDot("A", color: PortID.a.color)
                Spacer()
                Text(String(format: "Đỉnh: %.1f W", windowPeak))
                    .font(.system(size: 11, weight: .medium, design: .monospaced))
                    .foregroundColor(UITheme.muted)
            }
        }
        .instrumentCard()
    }

    private func windowPill(_ title: String, sec: Int) -> some View {
        Button {
            windowSeconds = sec
        } label: {
            Text(title)
                .font(.system(size: 11.5, weight: .semibold))
                .padding(.horizontal, 10)
                .padding(.vertical, 4)
                .background(
                    Capsule()
                        .fill(windowSeconds == sec ? UITheme.text : UITheme.surface2)
                )
                .foregroundColor(windowSeconds == sec ? UITheme.bg : UITheme.muted)
        }
        .buttonStyle(.plain)
    }

    private func legendDot(_ title: String, color: Color) -> some View {
        HStack(spacing: 5) {
            Capsule().fill(color).frame(width: 10, height: 3)
            Text(title).font(.system(size: 11.5)).foregroundColor(UITheme.muted)
        }
    }
}
