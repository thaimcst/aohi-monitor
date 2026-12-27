# AOHI Monitor (170W · AOC-C024)

Ứng dụng web một tệp (single-file HTML, không cần thư viện ngoài) kết nối trực tiếp với củ sạc **AOHI 170W (`AOC-C024`)** qua **Web Bluetooth**.

## Truy cập nhanh

- Mở trực tiếp trên **Chrome (Android / macOS / Windows)** hoặc **Bluefy (iOS)**:
  `https://thaimcst.github.io/aohi-monitor/`
- Lưu ý: Tắt hẳn ứng dụng AOHI chính hãng trước khi bấm **Kết nối** để củ sạc mở lại kết nối BLE.

## Tính năng nổi bật

- **Đồng bộ theo sự kiện `cmd=6 → cmd=4` (~0,5 giây):** Bám sát cơ chế thực tế của củ sạc AOHI thay vì hỏi định kỳ mù, kèm watchdog dự phòng và chế độ tiết kiệm pin (Eco).
- **Giải mã đầy đủ thông tin phần cứng (`CMD 1 / 2 / 3`):** Hiển thị model, hãng chip (`INJOINIC`), firmware chính, nền tảng, MAC, số sê-ri và firmware MCU từng cổng (`C1`, `C2`, `A`).
- **Giám sát chi tiết 3 cổng (`USB-C1`, `USB-C2`, `USB-A`):**
  - Phân biệt 3 trạng thái: **Đang sạc**, **Đã cắm · Chờ**, **Trống** (dựa trên cờ `tag 7 / 12 / 17` và công suất).
  - Nhận diện giao thức sạc nhanh (`PPS 5A`, `PPS`, `PD 28V EPR`, `PD 20V`, `PD 15V`, `PD 12V`, `PD 9V`, `QC`, `USB 5V`).
  - Tính năng lượng `Wh`, `mAh`, thời gian sạc, đỉnh tải từng cổng, đặt tên thiết bị và cảnh báo gần đầy.
- **Biểu đồ Canvas đa kênh tương tác:** Theo dõi cùng lúc Tổng + C1 + C2 + A, hỗ trợ chọn khung thời gian (`1p`, `5p`, `Tất cả`) và chạm/di chuột xem số liệu chi tiết.
- **Xuất CSV đầy đủ & Chẩn đoán / Phát lại `.pklg`:** Hỗ trợ tải tệp `.csv` hoặc sao chép nhanh, kèm bộ giải mã và phát lại trực tiếp bản ghi Apple PacketLogger (`.pklg`).
