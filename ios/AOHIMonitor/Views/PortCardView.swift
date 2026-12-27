import SwiftUI

struct PortCardView: View {
    let port: PortID
    let reading: PortReading
    let deviceLabel: String
    let onLabelChange: (String) -> Void

    @State private var draftLabel: String = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 9) {
            // Top accent strip
            Capsule()
                .fill(port.color.opacity(reading.status == .charging ? 1.0 : (reading.status == .attached ? 0.45 : 0.18)))
                .frame(height: 3)

            // Header
            HStack {
                HStack(spacing: 7) {
                    RoundedRectangle(cornerRadius: 3, style: .continuous)
                        .fill(port.color.opacity(reading.status == .charging ? 1.0 : 0.4))
                        .frame(width: 9, height: 9)
                    Text(port.label)
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(UITheme.text)
                }
                Spacer()
                Text(reading.status.label)
                    .font(.system(size: 11, weight: .semibold))
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(
                        Capsule().fill(
                            reading.status == .charging
                            ? port.color.opacity(0.16)
                            : (reading.status == .attached ? Color.white.opacity(0.08) : UITheme.surface2)
                        )
                    )
                    .foregroundColor(
                        reading.status == .charging
                        ? port.color
                        : (reading.status == .attached ? UITheme.text : UITheme.muted)
                    )
            }

            // Power + Protocol badge
            HStack(alignment: .firstTextBaseline) {
                HStack(alignment: .firstTextBaseline, spacing: 3) {
                    Text(String(format: "%.1f", reading.powerW))
                        .font(.system(size: 30, weight: .bold, design: .monospaced))
                        .monospacedDigit()
                        .foregroundColor(reading.status == .charging ? port.color : UITheme.text)
                    Text("W")
                        .font(.system(size: 14, weight: .semibold, design: .monospaced))
                        .foregroundColor(UITheme.muted)
                }
                Spacer()
                Text(reading.protocolBadge)
                    .font(.system(size: 11, weight: .semibold, design: .monospaced))
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(
                        RoundedRectangle(cornerRadius: 7, style: .continuous)
                            .fill(UITheme.surface2)
                            .overlay(
                                RoundedRectangle(cornerRadius: 7, style: .continuous)
                                    .stroke(reading.status == .charging ? UITheme.lineHi : UITheme.line, lineWidth: 1)
                            )
                    )
                    .foregroundColor(reading.status == .charging ? UITheme.text : UITheme.muted)
            }

            // Voltage / Current / Peak
            HStack {
                Text(String(format: "%.2f V", reading.voltageV))
                Spacer()
                Text(String(format: "%.2f A", reading.currentA))
                Spacer()
                Text(String(format: "Đỉnh %.0fW", reading.peakW))
            }
            .font(.system(size: 12.5, weight: .medium, design: .monospaced))
            .monospacedDigit()
            .foregroundColor(UITheme.muted)

            // Mini sparkline
            SparklineCanvas(values: reading.sparkline, color: port.color)
                .frame(height: 38)
                .background(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(Color.black.opacity(0.28))
                )

            // Proportional bar
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Capsule().fill(UITheme.surface3)
                    let frac = reading.status == .charging ? min(1.0, max(0.08, reading.powerW / 140.0)) : 0
                    Capsule().fill(port.color).frame(width: geo.size.width * frac)
                }
            }
            .frame(height: 3)

            // Device label field
            TextField("Tên thiết bị đang sạc…", text: $draftLabel)
                .font(.system(size: 13))
                .foregroundColor(UITheme.text)
                .padding(.horizontal, 10)
                .padding(.vertical, 7)
                .background(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(Color.black.opacity(0.22))
                        .overlay(
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .stroke(UITheme.line, lineWidth: 1)
                        )
                )
                .onAppear { draftLabel = deviceLabel }
                .onChange(of: draftLabel) { newVal in
                    onLabelChange(newVal)
                }

            // Session Wh, mAh, Duration
            HStack {
                Text(String(format: "%.2f Wh · %d mAh", reading.energyWh, Int(reading.chargeMah.rounded())))
                Spacer()
                Text(reading.activeSec >= 60 ? "\(Int(reading.activeSec / 60)) phút" : "\(Int(reading.activeSec)) giây")
            }
            .font(.system(size: 11.5, weight: .medium, design: .monospaced))
            .foregroundColor(UITheme.muted)
        }
        .instrumentCard(padding: 14)
    }
}

private struct SparklineCanvas: View {
    let values: [Double]
    let color: Color

    var body: some View {
        Canvas { ctx, size in
            guard values.count >= 2 else { return }
            let maxVal = max(10.0, values.max() ?? 10.0)
            var linePath = Path()
            for (idx, val) in values.enumerated() {
                let x = size.width * CGFloat(idx) / CGFloat(values.count - 1)
                let y = size.height - 4 - (CGFloat(val / maxVal) * (size.height - 8))
                if idx == 0 {
                    linePath.move(to: CGPoint(x: x, y: y))
                } else {
                    linePath.addLine(to: CGPoint(x: x, y: y))
                }
            }

            var fillPath = linePath
            fillPath.addLine(to: CGPoint(x: size.width, y: size.height))
            fillPath.addLine(to: CGPoint(x: 0, y: size.height))
            fillPath.closeSubpath()

            ctx.fill(fillPath, with: .color(color.opacity(0.16)))
            ctx.stroke(linePath, with: .color(color), style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
        }
    }
}
