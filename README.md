# Nexo File (NexoFM)

Trình quản lý tệp Android hiệu năng cao tích hợp lõi Native C++17, chỉ mục SQLite FTS5 và máy chủ Web/PHP cục bộ.

[![License](https://img.shields.io/badge/License-Non--Commercial-red.svg)](LICENSE)
![Platform](https://img.shields.io/badge/Platform-Android-green.svg)
![Language](https://img.shields.io/badge/Language-Kotlin%20%7C%20C%2B%2B17-orange.svg)

## Overview

**Nexo File (NexoFM)** được xây dựng nhằm mang lại trải nghiệm quản lý tệp nhanh, ổn định và riêng tư trên Android — không quảng cáo, không theo dõi người dùng. Ứng dụng giải quyết bài toán duyệt thư mục có rất nhiều tệp, tìm kiếm tức thì trên toàn bộ bộ nhớ và thao tác đa nguồn (bộ nhớ máy, thẻ SD, SAF, Shizuku, mạng LAN, tệp nén) trong một giao diện thống nhất.

## Features

- Quản lý tệp đa nguồn trên một giao diện: bộ nhớ trong, thẻ SD, SAF (`content://`), Shizuku (`/Android/data`, `/Android/obb`), mạng LAN (`SMB`, `FTP`, `SFTP`, `WebDAV`) và tab ảo tệp nén (`archive://`).
- Duyệt 2 cửa sổ song song (Dual-Pane) hỗ trợ kéo-thả, lọc nhanh (Quick Filter), xem trước nhanh (Quick Look), Audio Mini Player và thùng rác cục bộ kèm hoàn tác (Undo).
- Lõi Native C++17 (`libnexo_native.so`): quét thư mục lớn theo từng chunk, quét cây đa luồng POSIX, băm XXH64 song song, chấm điểm fuzzy UTF-8 và sắp xếp tự nhiên.
- Tìm kiếm toàn cục dựa trên SQLite v3 + FTS5 hỗ trợ bộ lọc nâng cao (`ext:`, `size:`, `tag:`) và truy vấn ngôn ngữ tự nhiên tiếng Việt / Anh.
- Nén / giải nén ZIP (AES-256), 7Z, TAR, RAR4 trong tiến trình cô lập (`:archive`), cùng trình xem PDF, ảnh, video, âm thanh, văn bản/code và Hex.
- Công cụ tích hợp: Storage Analyzer, Safe Vault (`.nxvault` mã hóa AES-256-GCM + sinh trắc học), Wi-Fi Transfer (HTTP & FTP có PIN), App Manager và Web Server cục bộ (Static + PHP 8.3 CGI).

## Tech Stack

- Language: Kotlin, C++17, PHP 8.3 (CGI)
- Platform: Android (Jetpack Compose Material 3)
- Build System: Gradle (Kotlin DSL), CMake
- Database: SQLite Schema v3 + FTS5 (`androidx.sqlite-bundled`)

## Requirements

- Android 8.0 trở lên (`minSdk = 26`, `targetSdk = 36`)
- Android Studio mới nhất và JDK 17+
- Android NDK & CMake `3.22.1` (để biên dịch module `:native`)
- Shizuku (tuỳ chọn, chỉ cần khi truy cập thư mục hệ thống như `/Android/data`)

## Installation

1. Clone the repository:
   ```bash
   git clone https://github.com/nguyenthanhan12062001/NexoFM.git
   cd NexoFM
   ```
2. Open the project in Android Studio.
3. Build and run the application:
   ```bash
   ./gradlew :app:assembleDebug
   ```

## Project Structure

```text
NexoFM/
├── app/                # Shell chính, Navigation, DI, Services
│   └── src/
├── core/               # Domain models, parsers, Search & Archive logic (Pure JVM)
├── orchestrator/       # Hàng đợi tác vụ nền theo volume
├── designsystem/       # Material 3, theme, font cục bộ và component dùng chung
├── native/             # Bridge JNI (NativeCore) & mã nguồn C++17
├── fileaccess/         # Unified FS, FileOps, Archive, Shizuku, LAN, Wi-Fi & Web Server
├── index/              # SQLite v3 + FTS5, IndexingEngine, CacheEngine
├── feature-home/       # Màn hình chính & công cụ nhanh
├── feature-browse/     # Trình duyệt file, Dual-Pane, Rich Viewers
├── feature-search/     # Tìm kiếm toàn cục
├── feature-tasks/      # Theo dõi tác vụ nền & thùng rác
├── feature-settings/   # Cài đặt giao diện, lưu trữ & bảo mật
├── benchmark/          # Microbenchmark lõi & chỉ mục
├── baselineprofile/    # Baseline Profile khởi động & cuộn danh sách
├── docs/               # Tài liệu kỹ thuật
├── version.json        # Nguồn quản lý phiên bản (Stable & Beta)
├── LICENSE             # Giấy phép phi thương mại
└── README.md
```

## Usage

- **Duyệt & thao tác tệp:** Mở tab **Duyệt** để xem bộ nhớ, vuốt hoặc giữ chọn nhiều mục để sao chép/di chuyển/nén; bật chế độ 2 cửa sổ khi cần chuyển tệp nhanh giữa hai thư mục.
- **Tìm kiếm nhanh:** Sử dụng thanh tìm kiếm với cú pháp lọc như `ext:pdf`, `size:>50mb`, `tag:red` hoặc từ khoá tự nhiên.
- **Truyền tệp & Web Server:** Bật **Wi-Fi Transfer** để chia sẻ/tải lên tệp qua trình duyệt hoặc FTP bằng mã PIN trong cùng mạng LAN; bật **Web Server** để chạy website tĩnh hoặc PHP cục bộ.
- **Kiểm tra kiến trúc & unit test:**
  ```bash
  ./gradlew verifyModuleArchitecture validateVersionHistory
  ./gradlew :core:test :orchestrator:test :native:testDebugUnitTest :index:testDebugUnitTest :fileaccess:testDebugUnitTest :app:testDebugUnitTest
  ```

## Roadmap

- [x] Khởi tạo kiến trúc đa module & giao diện Jetpack Compose Material 3
- [x] Tích hợp lõi Native C++17, SQLite v3 + FTS5 và quét thư mục lớn theo chunk
- [x] Tái cấu trúc mã nguồn theo hướng module nhỏ gọn (`ViewModel`, `UI`, `Engine`, `DAO`, `NativeCore`)
- [ ] Tiếp tục tối ưu hiệu năng bộ nhớ & trải nghiệm cuộn danh sách lớn
- [ ] Mở rộng thêm tính năng quản lý tệp và công cụ mạng cục bộ

## License

Phi thương mại — xem toàn văn tại tệp [`LICENSE`](LICENSE).

- **Được phép:** Tải về, biên dịch, sử dụng, nghiên cứu và chỉnh sửa cho mục đích cá nhân, học tập hoặc nghiên cứu phi thương mại (giữ nguyên thông tin tác giả và bản quyền).
- **Không được phép:** Bán, cho thuê, gắn quảng cáo, thu phí hoặc sử dụng trong sản phẩm/dịch vụ thương mại khi chưa có sự đồng ý bằng văn bản của tác giả (`thanhann224@gmail.com`).
