import SwiftUI
import UIKit

// MARK: - Native UIActivityViewController Wrapper (iOS 15+)
struct ActivityShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

// MARK: - Hardware Info Card (CMD 1, 2, 3)
struct DeviceInfoCardView: View {
    let info: DeviceHardwareInfo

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
                infoCell("FW cổng C1 · C2 · A", (info.portFwC1.isEmpty && info.portFwC2.isEmpty) ? "–" : "\(info.portFwC1) · \(info.portFwC2) · \(info.portFwA)")
            }
        }
        .instrumentCard()
    }

    private func infoCell(_ label: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(label)
                .font(.system(size: 11))
                .foregroundColor(UITheme.muted)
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
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .stroke(UITheme.line, lineWidth: 1)
                )
        )
    }
}

// MARK: - Protocol Diagnostics Card
struct DiagnosticsCardView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @State private var expanded = false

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
                    .font(.system(size: 11.5))
                    .foregroundColor(UITheme.muted)

                let sortedKeys = ble.registers.keys.sorted()
                if sortedKeys.isEmpty {
                    Text("Chưa có dữ liệu")
                        .font(.system(size: 12, design: .monospaced))
                        .foregroundColor(UITheme.dim)
                } else {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 95), spacing: 6)], spacing: 6) {
                        ForEach(sortedKeys, id: \.self) { k in
                            HStack(spacing: 4) {
                                Text("t\(k):")
                                    .foregroundColor(UITheme.muted)
                                Text("\(ble.registers[k] ?? 0)")
                                    .foregroundColor(UITheme.text)
                                    .fontWeight(.semibold)
                            }
                            .font(.system(size: 11, design: .monospaced))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(RoundedRectangle(cornerRadius: 8).fill(UITheme.bg))
                        }
                    }
                }

                HStack {
                    Text("Nhật ký khung gần nhất (30 khung)")
                        .font(.system(size: 11.5))
                        .foregroundColor(UITheme.muted)
                    Spacer()
                    Button("Xóa nhật ký") { ble.clearLogs() }
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundColor(ble.accentColor)
                }

                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 4) {
                        if ble.frameLogs.isEmpty {
                            Text("Chưa có khung nào.")
                                .font(.system(size: 11.5, design: .monospaced))
                                .foregroundColor(UITheme.dim)
                        } else {
                            ForEach(ble.frameLogs) { item in
                                HStack(spacing: 5) {
                                    Text(item.timeText).foregroundColor(UITheme.dim)
                                    Text(item.isTX ? "TX" : "RX")
                                        .fontWeight(.bold)
                                        .foregroundColor(item.isTX ? UITheme.warn : ble.accentColor)
                                    Text("c\(item.cmd) (\(item.length)B)")
                                        .foregroundColor(UITheme.text)
                                    Text(item.note.isEmpty ? item.hexPreview : item.note)
                                        .foregroundColor(UITheme.muted)
                                        .lineLimit(1)
                                }
                                .font(.system(size: 11, design: .monospaced))
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .frame(height: 150)
                .padding(10)
                .background(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .fill(UITheme.bg)
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(UITheme.line, lineWidth: 1))
                )
            }
        }
        .instrumentCard()
    }
}

// MARK: - BLE Scanner Sheet (iOS 15+)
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
                            .font(.system(size: 13.5))
                            .foregroundColor(UITheme.muted)
                        Spacer()
                    }
                    .padding(12)
                    .background(RoundedRectangle(cornerRadius: 14).fill(UITheme.surface))

                    if ble.discovered.isEmpty {
                        Spacer()
                        VStack(spacing: 10) {
                            Image(systemName: "bolt.horizontal.circle")
                                .font(.system(size: 42))
                                .foregroundColor(UITheme.dim)
                            Text("Chưa thấy củ sạc AOHI nào")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundColor(UITheme.text)
                            Text("Đảm bảo củ sạc đang cắm điện và app AOHI chính hãng đã tắt hẳn.")
                                .font(.system(size: 13))
                                .foregroundColor(UITheme.muted)
                                .multilineTextAlignment(.center)
                                .padding(.horizontal, 24)
                        }
                        Spacer()
                    } else {
                        ScrollView {
                            VStack(spacing: 8) {
                                ForEach(ble.discovered) { item in
                                    Button {
                                        ble.connect(to: item)
                                    } label: {
                                        HStack {
                                            VStack(alignment: .leading, spacing: 3) {
                                                Text(item.name)
                                                    .font(.system(size: 15, weight: .semibold))
                                                    .foregroundColor(UITheme.text)
                                                Text("\(item.id.uuidString.prefix(18))…")
                                                    .font(.system(size: 11.5, design: .monospaced))
                                                    .foregroundColor(UITheme.muted)
                                            }
                                            Spacer()
                                            Text("\(item.rssi) dBm")
                                                .font(.system(size: 12, design: .monospaced))
                                                .foregroundColor(ble.accentColor)
                                            Image(systemName: "chevron.right")
                                                .font(.system(size: 12))
                                                .foregroundColor(UITheme.dim)
                                        }
                                        .padding(14)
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
                    }
                }
                .padding(16)
            }
            .navigationTitle("Chọn củ sạc AOHI")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Đóng") {
                        ble.stopScan()
                        dismiss()
                    }
                }
            }
        }
        .navigationViewStyle(.stack)
        .onDisappear { ble.stopScan() }
    }
}

// MARK: - Settings & Export Sheet (iOS 15+)
struct SettingsSheetView: View {
    @EnvironmentObject var ble: AOHIBLEManager
    @Environment(\.dismiss) private var dismiss
    @State private var csvShareURL: URL? = nil
    @State private var showShareSheet = false

    private let accents: [(String, Color, String)] = [
        ("#2DD4BF", Color(red: 0.176, green: 0.831, blue: 0.749), "Ngọc"),
        ("#38BDF8", Color(red: 0.220, green: 0.741, blue: 0.973), "Xanh dương"),
        ("#F59E0B", Color(red: 0.961, green: 0.620, blue: 0.043), "Hổ phách"),
        ("#FB7185", Color(red: 0.984, green: 0.443, blue: 0.522), "San hô")
    ]

    var body: some View {
        NavigationView {
            Form {
                Section("Cảnh báo & Pin") {
                    Picker("Cảnh báo nhiệt độ cao", selection: $ble.hotThresholdC) {
                        ForEach([50, 55, 60, 65, 70], id: \.self) { t in
                            Text("\(t) °C").tag(t)
                        }
                    }

                    Toggle(isOn: $ble.notifyNearFull) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Báo khi thiết bị gần đầy")
                            Text("Thông báo khi công suất < 2 W liên tục 5 phút")
                                .font(.caption)
                                .foregroundColor(.secondary)
                        }
                    }

                    Toggle(isOn: $ble.ecoMode) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Tiết kiệm pin (Eco)")
                            Text("Giảm nhịp đồng bộ xuống ~2,5 giây")
                                .font(.caption)
                                .foregroundColor(.secondary)
                        }
                    }

                    Toggle("Giữ màn hình luôn sáng khi đang nối", isOn: $ble.keepScreenAwake)
                }

                Section("Màu chủ đạo") {
                    HStack(spacing: 14) {
                        ForEach(accents, id: \.0) { hex, color, label in
                            Button {
                                ble.accentHex = hex
                            } label: {
                                Circle()
                                    .fill(color)
                                    .frame(width: 28, height: 28)
                                    .overlay(
                                        Circle()
                                            .stroke(Color.white, lineWidth: ble.accentHex == hex ? 2.5 : 0)
                                            .padding(-3)
                                    )
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel(label)
                        }
                        Spacer()
                    }
                    .padding(.vertical, 4)
                }

                Section("Dữ liệu phiên (\(ble.history.count) mẫu)") {
                    if ble.history.isEmpty {
                        Text("Chưa có dữ liệu lịch sử để xuất CSV.")
                            .foregroundColor(.secondary)
                    } else {
                        Button {
                            exportCSVFile()
                        } label: {
                            Label("Chia sẻ / Lưu tệp CSV", systemImage: "square.and.arrow.up")
                        }
                    }

                    Button(role: .destructive) {
                        ble.resetSession()
                    } label: {
                        Label("Đặt lại số đo phiên", systemImage: "arrow.counterclockwise")
                    }
                }
            }
            .navigationTitle("Tùy chọn")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Xong") { dismiss() }
                }
            }
            .sheet(isPresented: $showShareSheet) {
                if let url = csvShareURL {
                    ActivityShareSheet(items: [url])
                }
            }
        }
        .navigationViewStyle(.stack)
    }

    private func exportCSVFile() {
        let tmp = FileManager.default.temporaryDirectory
            .appendingPathComponent("aohi-charging-log.csv")
        do {
            try ble.generateCSV().write(to: tmp, atomically: true, encoding: .utf8)
            csvShareURL = tmp
            showShareSheet = true
        } catch {
            ble.showToast("Không tạo được tệp CSV: \(error.localizedDescription)")
        }
    }
}
