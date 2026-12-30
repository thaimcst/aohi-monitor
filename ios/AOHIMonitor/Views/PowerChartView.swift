import SwiftUI

struct PowerChartView: View {
    let history: [TelemetrySample]
    let profile: ChargerModelProfile
    @State private var windowSeconds: Int = 60
    @State private var selectedIndex: Int? = nil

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

    private static let timeFmt: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "mm:ss"
        return f
    }()

    private static let fullTimeFmt: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss"
        return f
    }()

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

            ZStack(alignment: .topLeading) {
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
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    GeometryReader { geo in
                        let data = visibleData
                        let yTop = max(20.0, ceil(windowPeak / 10.0) * 10.0)
                        let padL: CGFloat = 34
                        let padR: CGFloat = 10
                        let padT: CGFloat = 14
                        let padB: CGFloat = 20

                        Canvas { ctx, size in
                            let pw = max(1, size.width - padL - padR)
                            let ph = max(1, size.height - padT - padB)

                            // Horizontal grid + Y labels
                            for k in 0...3 {
                                let y = padT + ph * CGFloat(k) / 3.0
                                var grid = Path()
                                grid.move(to: CGPoint(x: padL, y: y))
                                grid.addLine(to: CGPoint(x: size.width - padR, y: y))
                                ctx.stroke(grid, with: .color(Color.white.opacity(0.06)), lineWidth: 1)

                                let val = Int((yTop * (1.0 - Double(k) / 3.0)).rounded())
                                ctx.draw(
                                    Text("\(val)W").font(.system(size: 9.5, design: .monospaced)).foregroundColor(UITheme.dim),
                                    at: CGPoint(x: padL - 5, y: y),
                                    anchor: .trailing
                                )
                            }

                            let tMin = data.first!.timestamp.timeIntervalSince1970
                            let tSpan = max(1.0, data.last!.timestamp.timeIntervalSince1970 - tMin)
                            let xAt: (Date) -> CGFloat = { d in
                                padL + CGFloat((d.timeIntervalSince1970 - tMin) / tSpan) * pw
                            }
                            let yAt: (Double) -> CGFloat = { v in
                                padT + ph - CGFloat(min(yTop, max(0, v)) / yTop) * ph
                            }

                            // Time labels
                            ctx.draw(
                                Text(Self.timeFmt.string(from: data.first!.timestamp))
                                    .font(.system(size: 9.5, design: .monospaced))
                                    .foregroundColor(UITheme.dim),
                                at: CGPoint(x: padL, y: size.height - 8),
                                anchor: .leading
                            )
                            ctx.draw(
                                Text(Self.timeFmt.string(from: data.last!.timestamp))
                                    .font(.system(size: 9.5, design: .monospaced))
                                    .foregroundColor(UITheme.dim),
                                at: CGPoint(x: size.width - padR, y: size.height - 8),
                                anchor: .trailing
                            )

                            func drawSeries(_ keyPath: KeyPath<TelemetrySample, Double>, color: Color, width: CGFloat, fill: Bool) {
                                var path = Path()
                                for (i, pt) in data.enumerated() {
                                    let p = CGPoint(x: xAt(pt.timestamp), y: yAt(pt[keyPath: keyPath]))
                                    if i == 0 { path.move(to: p) } else { path.addLine(to: p) }
                                }
                                if fill {
                                    var area = path
                                    area.addLine(to: CGPoint(x: xAt(data.last!.timestamp), y: padT + ph))
                                    area.addLine(to: CGPoint(x: xAt(data.first!.timestamp), y: padT + ph))
                                    area.closeSubpath()
                                    ctx.fill(
                                        area,
                                        with: .linearGradient(
                                            Gradient(colors: [color.opacity(0.16), color.opacity(0.0)]),
                                            startPoint: CGPoint(x: 0, y: padT),
                                            endPoint: CGPoint(x: 0, y: padT + ph)
                                        )
                                    )
                                }
                                ctx.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: width, lineCap: .round, lineJoin: .round))
                            }

                            drawSeries(\.c1W, color: PortID.c1.color, width: 1.5, fill: false)
                            drawSeries(\.c2W, color: PortID.c2.color, width: 1.5, fill: false)
                            if profile.ports.contains(.c3) {
                                drawSeries(\.c3W, color: PortID.c3.color, width: 1.5, fill: false)
                            }
                            drawSeries(\.aW,  color: PortID.a.color,  width: 1.5, fill: false)
                            drawSeries(\.totalW, color: UITheme.text, width: 2.1, fill: true)

                            if let idx = selectedIndex, idx >= 0, idx < data.count {
                                let pt = data[idx]
                                let cx = xAt(pt.timestamp)
                                var guide = Path()
                                guide.move(to: CGPoint(x: cx, y: padT))
                                guide.addLine(to: CGPoint(x: cx, y: padT + ph))
                                ctx.stroke(guide, with: .color(Color.white.opacity(0.32)), style: StrokeStyle(lineWidth: 1, dash: [3, 3]))

                                let dotRect = CGRect(x: cx - 3.5, y: yAt(pt.totalW) - 3.5, width: 7, height: 7)
                                ctx.fill(Path(ellipseIn: dotRect), with: .color(UITheme.text))
                            }
                        }
                        .contentShape(Rectangle())
                        .gesture(
                            DragGesture(minimumDistance: 0)
                                .onChanged { value in
                                    let pw = max(1, geo.size.width - padL - padR)
                                    let frac = max(0, min(1, (value.location.x - padL) / pw))
                                    let tMin = data.first!.timestamp.timeIntervalSince1970
                                    let target = tMin + Double(frac) * max(1.0, data.last!.timestamp.timeIntervalSince1970 - tMin)
                                    var best = 0
                                    var bestDiff = Double.greatestFiniteMagnitude
                                    for (i, pt) in data.enumerated() {
                                        let diff = abs(pt.timestamp.timeIntervalSince1970 - target)
                                        if diff < bestDiff { bestDiff = diff; best = i }
                                    }
                                    selectedIndex = best
                                }
                                .onEnded { _ in
                                    selectedIndex = nil
                                }
                        )
                    }

                    if let idx = selectedIndex, idx >= 0, idx < visibleData.count {
                        let pt = visibleData[idx]
                        Text("\(Self.fullTimeFmt.string(from: pt.timestamp)) · \(String(format: "%.1fW", pt.totalW)) (C1 \(String(format: "%.1f", pt.c1W)) · C2 \(String(format: "%.1f", pt.c2W)) · A \(String(format: "%.1f", pt.aW)))")
                            .font(.system(size: 10.5, weight: .medium, design: .monospaced))
                            .foregroundColor(UITheme.text)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(RoundedRectangle(cornerRadius: 8).fill(UITheme.bg.opacity(0.92)).overlay(RoundedRectangle(cornerRadius: 8).stroke(UITheme.lineHi, lineWidth: 1)))
                            .padding(8)
                    }
                }
            }
            .frame(height: 185)

            HStack(spacing: 10) {
                legendDot("Tổng", color: UITheme.text)
                legendDot("C1", color: PortID.c1.color)
                legendDot("C2", color: PortID.c2.color)
                if profile.ports.contains(.c3) { legendDot("C3", color: PortID.c3.color) }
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
            selectedIndex = nil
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
