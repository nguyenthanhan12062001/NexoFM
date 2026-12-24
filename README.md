# Nexo File (NexoFM)

<h3 align="center">Trình quản lý tệp Android hiệu năng cao tích hợp lõi Native C++17, SQLite FTS5, máy chủ PHP 8.3 cục bộ và bộ công cụ Developer Console.</h3>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026%2B)-green?logo=android" alt="Platform"/>
  <img src="https://img.shields.io/badge/Language-Kotlin%202.4%20%7C%20C%2B%2B17%20%7C%20PHP%208.3-blue?logo=kotlin" alt="Language"/>
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20(M3)-purple?logo=jetpackcompose" alt="Jetpack Compose"/>
  <img src="https://img.shields.io/badge/Stable-v3.1.6-success?logo=github" alt="Stable Version"/>
  <img src="https://img.shields.io/badge/Beta-v3.2.6--beta.1-orange?logo=github" alt="Beta Version"/>
  <img src="https://img.shields.io/badge/License-Non--Commercial-red" alt="Non-Commercial License"/>
</p>

<p align="center">
  <a href="#-giới-thiệu">Giới thiệu</a> •
  <a href="#-tính-năng-nổi-bật">Tính năng nổi bật</a> •
  <a href="#-developer-console--app-logcat">Developer Console</a> •
  <a href="#-kiến-trúc-module">Kiến trúc</a> •
  <a href="#-công-nghệ-sử-dụng">Công nghệ</a> •
  <a href="#-build--kiểm-thử">Build & Kiểm thử</a> •
  <a href="#-giấy-phép-phi-thương-mại">Giấy phép</a>
</p>

---

## 📖 Giới thiệu

**Nexo File (NexoFM)** là trình quản lý tệp và nền tảng công cụ cục bộ trên Android được thiết kế cho tốc độ cao, vận hành không quảng cáo, không theo dõi người dùng. Ứng dụng kết hợp giữa giao diện **Jetpack Compose Material 3**, công cụ tìm kiếm **SQLite v3 + FTS5**, lõi xử lý đa luồng **C++17 (`libnexo_native.so`)**, **Shizuku** để truy cập thư mục hệ thống không cần root, cùng hệ thống **Plugin** độc lập (bao gồm máy chủ Web + **PHP 8.3.17 CGI** chạy thẳng trên điện thoại).

> ⚠️ **Lưu ý bản dựng hiện tại:** Dự án đang có các tinh chỉnh phục vụ sử dụng & gỡ lỗi cá nhân trên thiết bị thực tế (ví dụ quyền `QUERY_ALL_PACKAGES` cho App Logcat). Nếu có kế hoạch phát hành công khai lên Google Play, vui lòng xem danh sách cần gỡ/điều chỉnh tại [chuyphathanh.md](chuyphathanh.md).

---

## ✨ Tính năng nổi bật

### 📂 Quản lý tệp đa nguồn & Thao tác chuyên sâu
- **Unified FS Router (`FileSystemRouter`):** Duyệt và thao tác đồng nhất trên **Bộ nhớ máy / Thẻ SD**, **SAF (`content://`)**, **Shizuku (`/Android/data`, `/Android/obb`, `/data`)**, **Mạng LAN (`SMB`, `FTP`, `SFTP`, `WebDAV`)** và mở tệp nén trực tiếp như một **tab ảo (`archive://`)**.
- **Trải nghiệm duyệt file hiện đại:** Chế độ **2 cửa sổ song song (Dual-Pane)** kéo-thả giữa hai thư mục, lọc nhanh tức thì (`Quick Filter`), xem trước nhanh (`Quick Look`), **Audio Mini Player** nổi toàn app và nút cuộn nhanh lên đầu kèm thanh cuộn hiển thị chữ cái.
- **Thùng rác cục bộ & Hoàn tác (Undo):** Cơ chế `.NexoTrash` ngay trên từng phân vùng (tự dọn sau 7/14/30 ngày) và nhật ký thao tác `ops_journal` (SQLite) cho phép hoàn tác an toàn các lệnh Đổi tên / Di chuyển / Đổi tên hàng loạt.
- **Tối ưu truyền tải:** `FileOperationsExecutor` dùng buffer 512 KB, xử lý song song các tệp nhỏ (`< 4 MB`), báo cáo tiến độ theo byte/tốc độ, hỗ trợ tạm dừng/hủy giữa chừng và tự dọn tệp dở dang.

### ⚡ Lõi Native C++17 & Chỉ mục SQLite v3 + FTS5
- **Lõi C++17 (`libnexo_native.so`):**
  - Quét cây thư mục đa luồng qua POSIX `fstatat` (`NativeTreeScanSession`), tự loại trừ các cây nhiễu (`.git`, `node_modules`, `.cache`).
  - Tính dung lượng selection bất đồng bộ (`NativeBatchStatsSession`), băm nhanh **XXH64** đa luồng (tối đa 4 worker thread), chấm điểm fuzzy UTF-8 và sắp xếp tự nhiên `naturalSortIndices` cho thư mục lớn (`> 10.000` mục).
- **SQLite v3 + FTS5:** Tách biệt kết nối đọc ưu tiên UI (`readConnection`) và kết nối chạy nền (`bgReadConnection`) với cơ chế keyset pagination, hỗ trợ truy vấn tự nhiên tiếng Việt / Anh (`"pdf tuần này"`, `ext:apk`, `size:>50mb`, `tag:red`).

### 🗜️ Nén / Giải nén cô lập & Trình xem phong phú
- **Tiến trình cô lập (`:archive`) & Tree Index O(1):** Phân giải ZIP (hỗ trợ AES-256), 7Z, TAR, RAR4 trong service tách biệt (`ArchiveIsolationService`) kết hợp `ArchiveTreeIndexer`; hỗ trợ duyệt APK/APKS/XAPK và chỉnh sửa mục bên trong ZIP không cần giải nén toàn bộ.
- **Trình xem tích hợp:** Soạn thảo văn bản/code, Markdown (`.md`), Hex Viewer, kiểm tra Java KeyStore (`.jks`, `.p12`), PDF, thư viện ảnh mượt và trình phát âm thanh/video.
- **Kiểm soát dung lượng app:** `CacheBudgetManager` giới hạn tổng bộ nhớ đệm ở mức **64 MB** LRU và trang **Nexo Storage** thống kê chi tiết từng phân vùng dữ liệu nội bộ.

### 🧩 Hệ thống Plugin & Máy chủ cục bộ
- **Web Server (Static + PHP 8.3.17 CGI):** Biên dịch chéo cho `arm64-v8a` & `armeabi-v7a` (`libphp_cgi.so` tích hợp sẵn OpenSSL 3.3.2, SQLite 3.47.2, `pdo_sqlite`, `mbstring`, `zlib`...), chạy nền qua Foreground Service không cần Termux hay root.
- **Safe Vault (`.nxvault`):** Khóa kho bằng vân tay / khuôn mặt (`BiometricPrompt`) + PIN và mã hóa container PBKDF2-HMAC-SHA256 + AES-256-GCM.
- **Bộ công cụ kèm theo:** **Storage Analyzer** (biểu đồ phân bổ, tìm tệp trùng, dọn rác có xác nhận), **Wi-Fi Transfer**, **LAN Clients**, và **App Manager** (trích xuất APK, xem chữ ký).

---

## 🖥️ Developer Console & App Logcat

Chạm **7 lần vào dòng Phiên bản** trong **Cài đặt → Giới thiệu** để mở khóa màn hình ẩn **Developer Console** (kèm lối tắt động `Terminal` trên launcher):

1. **Terminal kiểu `aShell`:** Thực thi lệnh shell qua **Shizuku `ParcelFileDescriptor` pipe streaming** (fallback về sandbox `sh` nếu chưa bật Shizuku); tích hợp lệnh mẫu phân nhóm, gợi ý gõ lệnh, Bookmark, History, **Macro đa lệnh**, tìm kiếm & highlight kết quả, cảnh báo lệnh nguy hiểm (`rm -rf`, `pm clear`...), copy và xuất `.txt`.
2. **Logcat riêng từng ứng dụng (App Logcat):**
   - Quét và tìm kiếm ứng dụng cài đặt theo tên, package hoặc **UID** (tự động ghim app vừa chọn gần nhất và NexoFM).
   - Chọn **Lấy toàn bộ** (`-d`) hoặc **Bắt liên tục** (`logcat --uid=<UID>` trên Android 10+ và fallback vòng lặp `pidof` trên Android 8–9), tùy chọn xóa buffer cũ (`logcat -c`) và lọc mức log (`All / V / D / I / W / E`).
   - Xuất trực tiếp ra màn hình Terminal hoặc **ghi stream thẳng xuống file `.txt`** (không giữ trong RAM tránh OOM) kèm bộ đếm dòng/dung lượng và nút **Mở** / **Chia sẻ** ngay trên thanh thông báo.
3. **Inspector & Tùy biến ẩn:** Xem thông số Native/Shizuku/RAM, chạy `VACUUM` + xây lại FTS5, benchmark tổng hợp, đặt lại Feature Flags, **Nhập font `.ttf`/`.otf` tùy chỉnh** (giữ riêng Cỡ chữ ở Cài đặt Giao diện) và mở khóa phần thưởng **Theme Hacker CRT** (`Phosphor Green`, `Amber CRT`, `Cyber Cyan` + con trỏ nhấp nháy).

---

## 🏗️ Kiến trúc module

Dự án tách bạch 14 Gradle module với kiểm tra ranh giới tự động qua `./gradlew verifyModuleArchitecture`:

```text
├── app/                  # Shell chính, Navigation, DI thủ công, Preferences, Services
├── core/                 # Thuần Kotlin JVM: Domain models, Formatter, Parsers, Search/Archive logic
├── orchestrator/         # Hàng đợi tác vụ nền theo volume (CentralTaskOrchestrator)
├── designsystem/         # Material 3, Theme (Light/Dark/AMOLED/Hacker), Font cục bộ, Coil loaders
├── native/               # Bridge JNI (NativeCore) & mã nguồn C++17 (libnexo_native.so)
├── fileaccess/           # Router đa FS, FileOps 512KB, Shizuku AIDL/Shell, Archive, WebServer, LAN, Vault
├── index/                # SQLite v3 + FTS5, IndexingEngine, CacheEngine, FileOpJournalStore
├── feature-home/         # Màn hình chính, tóm tắt danh mục, hộp thoại plugin
├── feature-browse/       # Trình duyệt file, Dual-Pane, Quick Filter/Look, Rich Viewers
├── feature-search/       # Tìm kiếm toàn cục, bộ lọc tag/loại/ngôn ngữ tự nhiên
├── feature-tasks/        # Theo dõi tác vụ nền & thùng rác
├── feature-settings/     # Cài đặt, Nexo Storage & Developer Console (Terminal / App Logcat / Inspector)
├── benchmark/            # Microbenchmark lõi & chỉ mục (100k stress test)
└── baselineprofile/      # Sinh Baseline Profile AOT cho khởi động & cuộn danh sách
```

---

## 🛠️ Công nghệ sử dụng

| Thành phần | Công nghệ / Phiên bản |
| --- | --- |
| **Ngôn ngữ** | Kotlin `2.4.21`, C++17 (NDK), PHP `8.3.17` |
| **Giao diện** | Jetpack Compose (BOM `2025.11.01`), Material Design 3 |
| **Hệ thống build** | Gradle Kotlin DSL, AGP `9.1.1`, KSP `2.3.14`, CMake `3.22.1` |
| **CSDL & Tìm kiếm** | SQLite Schema v3 + FTS5 (`androidx.sqlite-bundled` `2.5.0`) |
| **Bất đồng bộ & Dữ liệu** | Kotlin Coroutines `1.10.2`, StateFlow, DataStore `1.1.7`, Serialization `1.8.0` |
| **Giải nén & Mạng** | Zip4j, Apache Commons Compress, XZ, Junrar, JSch (SFTP), SMBJ (SMB), Commons Net (FTP), OkHttp |
| **Hệ thống & Ảnh** | Shizuku API `13.1.5`, Coil `2.7.0`, AndroidX Biometric |
| **Kiểm thử** | JUnit `4.13.2`, Robolectric `4.16.1`, Macrobenchmark / ProfileInstaller |

---

## 🚀 Build & Kiểm thử

```bash
# Clone mã nguồn
git clone https://github.com/nguyenthanhan12062001/NexoFM.git
cd NexoFM

# Kiểm tra kiến trúc module, lịch sử phiên bản & GitHub workflows
./gradlew verifyModuleArchitecture validateVersionHistory validateWorkflows

# Chạy toàn bộ unit test & Robolectric test trên JVM
./gradlew :core:test :orchestrator:test :native:testDebugUnitTest :index:testDebugUnitTest :fileaccess:testDebugUnitTest :feature-home:testDebugUnitTest :feature-browse:testDebugUnitTest :feature-search:testDebugUnitTest :feature-tasks:testDebugUnitTest :feature-settings:testDebugUnitTest :app:testDebugUnitTest

# Build APK (yêu cầu môi trường có Android NDK cho module :native)
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

> Phiên bản & lịch sử phát hành được quản lý tập trung tại [`version.json`](version.json) (hỗ trợ hai kênh độc lập `stable` và `beta`). Thư viện PHP CGI cho CI được biên dịch qua `scripts/ci/build_php_android.sh`.

---

## 📄 Giấy phép phi thương mại

Dự án này được phát hành theo **Giấy phép Phần mềm Phi thương mại (Non-Commercial Software License)** — xem toàn văn tại tệp [`LICENSE`](LICENSE).

- **Được phép:** Tải về, biên dịch, sử dụng, nghiên cứu và chỉnh sửa mã nguồn cho **mục đích cá nhân, học tập hoặc nghiên cứu phi thương mại**, với điều kiện giữ nguyên thông tin bản quyền và tác giả gốc.
- **Nghiêm cấm:** Bán, cho thuê, phân phối lại có thu phí, gắn quảng cáo / thu phí người dùng, phát hành lại lên kho ứng dụng vì mục đích lợi nhuận hoặc tích hợp vào sản phẩm/dịch vụ thương mại dưới mọi hình thức nếu **chưa có sự đồng ý bằng văn bản của tác giả**.

---

## 👨‍💻 Tác giả & Liên hệ

**Nguyễn Thành An**
- GitHub: [@nguyenthanhan12062001](https://github.com/nguyenthanhan12062001) / [@thanhann224](https://github.com/thanhann224)
- Kho lưu trữ: [nguyenthanhan12062001/NexoFM](https://github.com/nguyenthanhan12062001/NexoFM)
- Email (liên hệ cấp phép thương mại / hợp tác): `thanhann224@gmail.com`
