# AOHI Monitor (170W · AOC-C024)

Bộ công cụ giám sát và điều khiển củ sạc **AOHI 170W (`AOC-C024`)** qua Bluetooth, gồm cả **bản Web** và **ứng dụng iOS gốc (`.ipa` cài tay)**.

## 1. Cài tay ứng dụng iOS (`.ipa` — không cần Bluefy)

Ứng dụng iOS (`ios/`) được viết bằng **SwiftUI + CoreBluetooth + Apple Charts** (iOS 16+), tự động build thành tệp `AOHI-Monitor-iOS.ipa` qua GitHub Actions (`macos-latest`):

- **Tải trực tiếp tệp `.ipa`:** mở mục [Releases](https://github.com/thaimcst/aohi-monitor/releases/tag/ios-latest) hoặc tab **Actions → Build iOS IPA**.
- **Cách cài lên iPhone:**
  - **SideStore / AltStore / ESign / Feather:** Tải `AOHI-Monitor-iOS.ipa` về iPhone rồi mở bằng app cài đặt tương ứng.
  - **Sideloadly (Windows / macOS):** Cắm iPhone vào máy tính, kéo thả `AOHI-Monitor-iOS.ipa` vào Sideloadly và bấm **Start**.
  - **TrollStore:** Mở thẳng tệp `.ipa` bằng TrollStore để cài vĩnh viễn.
- **Lưu ý lần đầu mở app:** Vào *Cài đặt → Cài đặt chung → Quản lý VPN & Thiết bị* để tin cậy chứng chỉ (nếu ký bằng Apple ID cá nhân), và tắt hẳn app AOHI chính hãng trước khi bấm **Kết nối**.

## 2. Bản Web (Bluefy / Chrome)

- Mở trực tiếp qua HTTPS: `https://thaimcst.github.io/aohi-monitor/`

## Tính năng chính

- **Đồng bộ theo sự kiện `cmd=6 → cmd=4` (~0,5 giây):** Bám sát cơ chế thực tế của củ sạc AOHI, kèm watchdog dự phòng và chế độ tiết kiệm pin (Eco).
- **Giải mã đầy đủ phần cứng (`CMD 1 / 2 / 3`):** Model, hãng chip (`INJOINIC`), firmware chính, nền tảng, MAC, số sê-ri và firmware MCU từng cổng (`C1`, `C2`, `A`).
- **Giám sát 3 cổng (`USB-C1`, `USB-C2`, `USB-A`):** Trạng thái 3 mức (`Đang sạc` / `Đã cắm · Chờ` / `Trống`), nhận diện giao thức (`PPS 5A`, `PD 28V/20V/15V/12V/9V`, `QC`, `USB 5V`), tính `Wh`, `mAh`, thời gian sạc, đặt tên thiết bị.
- **Thông báo iOS gốc & Biểu đồ đa kênh:** Cảnh báo nhiệt độ cao / thiết bị gần đầy ngay cả khi chạy nền (`bluetooth-central`), biểu đồ Apple Charts và chia sẻ tệp `.csv`.
