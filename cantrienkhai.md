# DANH SÁCH CÁC TÍNH NĂNG CẦN TRIỂN KHAI THỰC TẾ (NEXO FILE)

> **Tình trạng tổng quan:**  
> Hệ thống Cài đặt (Settings) hiện đã hoàn thiện giao diện phân nhóm cao cấp, lưu trữ bền vững qua Jetpack DataStore và hỗ trợ song ngữ (Việt - Anh). Dưới đây là danh sách chi tiết các tính năng hiện **mới chỉ lưu trạng thái cấu hình** và **cần được kết nối, triển khai vào logic xử lý thực tế** của ứng dụng.

---

## 1. Hệ thống Nén & Giải nén C++ (Compression & Archive Engine)

*Mức độ ưu tiên: Cao nhất*

### 1.1. Hiện trạng
- Các giá trị cài đặt đã được lưu trong DataStore (`sevenZipCompressionLevel`, `zipCompressionLevel`, `compressionParallelism`, `sevenZipMethod`, `solidCompression`, `combinePipelineOperations`, `openFilesDirectlyFromArchive`, v.v.).
- Chưa có engine C++ (JNI) hoặc pipeline xử lý nén/giải nén tích hợp vào Task Orchestrator.

### 1.2. Hạng mục cần triển khai thực tế
- [ ] **Engine C++ Native Core (JNI)**:
  - Tích hợp thư viện xử lý nén (7-Zip LZMA SDK / libarchive) vào `native/src/main/cpp/`.
  - Cung cấp JNI binding trong `NativeCore.kt` cho các hàm:
    - `compressFiles(sources, destArchive, format, level, threads, method, solid)`
    - `extractArchive(archivePath, destDir, password, onProgress)`
    - `listArchiveEntries(archivePath): List<ArchiveEntry>`
    - `extractSingleEntry(archivePath, entryName, destPath)`
- [ ] **Tác vụ Nén (Compress Task)**:
  - Bổ sung hành động **"Nén (Compress)"** vào thanh chọn nhiều mục (`ContextualSelectionBar`) và menu ngữ cảnh (`EntryContextMenuSheet`).
  - Hộp thoại tạo tệp nén: Chọn định dạng (ZIP, 7z), đặt tên file, chọn thư mục đích.
  - Áp dụng các cấu hình từ Settings:
    - Mức nén (`0 - 9`) tương ứng với ZIP hoặc 7z.
    - Số luồng CPU (`compressionParallelism`) truyền vào worker C++.
    - Phương pháp nén (`LZMA` hoặc `LZMA2`) và chế độ `Solid Compression`.
    - Tự động xóa tệp nguồn nếu bật `deleteAfterCompression`.
- [ ] **Tác vụ Giải nén (Extract Task)**:
  - Khi người dùng bấm vào tệp nén (`.zip`, `.7z`, `.tar`, `.gz`, `.tar.gz`):
    - Cho phép chọn: "Giải nén tại đây", "Giải nén vào thư mục...", hoặc "Mở xem nội dung".
    - Tiến trình giải nén chạy ngầm qua `CentralTaskOrchestrator` với thông báo tiến độ, tốc độ và khả năng hủy (Cancel).
- [ ] **Duyệt / Mở tệp trực tiếp từ Archive (`openFilesDirectlyFromArchive`)**:
  - Khi bật: Bấm vào tệp con bên trong archive sẽ giải nén tạm thời (temporary cache) tệp đó để mở xem trực tiếp mà không cần giải nén cả gói.

---

## 2. Thao tác & Hành vi quản lý tệp (Operation Behavior - General)

*Mức độ ưu tiên: Cao*

### 2.1. Hiện trạng
- Đã có cấu hình trong DataStore, nhưng `FileOperationsExecutor` và `NexoMainViewModel` đang áp dụng hành vi mặc định (tự sinh tên `(1)` khi trùng, chưa có hộp thoại xác nhận).

### 2.2. Hạng mục cần triển khai thực tế
- [ ] **Xác nhận ghi đè (`confirmBeforeOverwrite`)**:
  - Khi sao chép hoặc di chuyển tệp gặp tệp đã tồn tại ở thư mục đích:
    - Nếu `true`: Hiển thị Dialog xử lý xung đột (Ghi đè / Bỏ qua / Giữ cả hai / Áp dụng cho tất cả).
    - Nếu `false`: Tự động áp dụng hành vi mặc định (đổi tên hoặc ghi đè).
- [ ] **Xác nhận trước khi hủy tác vụ (`confirmBeforeCancel`)**:
  - Khi người dùng bấm nút Hủy (Cancel) một tác vụ sao chép/di chuyển/nén lớn trong tab Tác vụ (Tasks):
    - Hiển thị dialog xác nhận trước khi dừng tiến trình để tránh vô tình mất trạng thái.
- [ ] **Chế độ dán tương tác (`interactivePaste`)**:
  - Khi bấm Dán (Paste): Hiển thị bảng chọn xác nhận danh sách tệp sắp dán, dung lượng dự kiến và kiểm tra bộ nhớ trống trước khi thực hiện.
- [ ] **Thư mục lưu trữ tệp nén tùy chỉnh (`useCustomArchiveDir` & `archiveDirectory`)**:
  - Khi tạo tệp nén mới: Tự động điều hướng đường dẫn lưu mặc định về `archiveDirectory` thay vì lưu tại thư mục nguồn.
- [ ] **Hành vi nút Quay lại (`backButtonBehavior`)**:
  - Tùy biến điều hướng nút Back của thiết bị:
    - Quay lại thư mục cha (`Parent Folder`).
    - Quay lại thư mục gốc bộ nhớ (`Storage Root`).
- [ ] **Thư mục nguồn mặc định (`sourceDirectory`)**:
  - Khi ứng dụng khởi động lần đầu hoặc mở tab Duyệt (Browse): Mở thẳng thư mục được cấu hình trong `sourceDirectory`.

---

## 3. Tùy biến Giao diện (Interface & UI Appearance)

*Mức độ ưu tiên: Trung bình*

### 3.1. Hiện trạng
- `BrowseScreen.kt` đang dùng bố cục cố định; các cờ tùy chọn chưa được quan sát để thay đổi giao diện.

### 3.2. Hạng mục cần triển khai thực tế
- [ ] **Bật/Tắt nút hành động nổi (`showFab`)**:
  - Liên kết cờ `showFab`: Ẩn hoàn toàn FAB tạo thư mục trên màn hình duyệt tệp nếu người dùng tắt tùy chọn này.
- [ ] **Nút trong suốt (`transparentAddButtons`)**:
  - Áp dụng nền mờ trong suốt (translucent / alpha styling) cho các nút thao tác nhanh.
- [ ] **Kích thước mục danh sách (`listItemSize`)**:
  - Áp dụng các mức kích thước cho `NexoFileRow` và `NexoGridTile`:
    - `Compact`: Chiều cao 48dp, padding hẹp, mật độ hiển thị nhiều file hơn.
    - `Medium`: Chiều cao 64dp (mặc định hiện tại).
    - `Expanded`: Chiều cao 80dp, khoảng cách thoáng, hiển thị thêm metadata chi tiết.
- [ ] **Cỡ chữ (`fontSize`)**:
  - Điều chỉnh scale typography (Small / Normal / Large) cho tên file, dung lượng và ngày sửa đổi trong danh sách.
- [ ] **Cuộn nhanh một ngón (`enableFastScroll`)**:
  - Cho phép người dùng kéo trực tiếp thanh cuộn `NexoVerticalScrollbar` để lướt nhanh danh sách hàng nghìn tệp tin kèm bong bóng chữ cái (Alphabet index bubble).
- [ ] **Bảng yêu thích chế độ ngang (`showFavoritesPanel`)**:
  - Khi xoay màn hình ngang (Landscape) hoặc trên Tablet: Hiển thị bảng điều hướng nhanh thư mục Ghim / Yêu thích ở cạnh bên trái (Side Panel).

---

## 4. Hiển thị danh sách & Bộ nạp ảnh thu nhỏ (Thumbnails & File Icons)

*Mức độ ưu tiên: Trung bình*

### 4.1. Hiện trạng
- Hiện ứng dụng đang dùng Coil nạp thumbnail cho tệp hình ảnh, chưa có thumbnail cho Video, PDF, Audio và APK.

### 4.2. Hạng mục cần triển khai thực tế
- [ ] **Ảnh thu nhỏ PDF (`pdfThumbnails`)**:
  - Tích hợp `android.graphics.pdf.PdfRenderer` để render trang đầu tiên làm thumbnail cho file `.pdf`.
- [ ] **Ảnh thu nhỏ Video (`videoThumbnails`)**:
  - Sử dụng `MediaMetadataRetriever` hoặc Coil `VideoFrameDecoder` để hiển thị frame đại diện của video thay cho icon chung.
- [ ] **Ảnh bìa nhạc (`musicArtwork`)**:
  - Trích xuất ảnh bìa album từ ID3 tag (MediaMetadataRetriever) cho các tệp `.mp3`, `.flac`, `.m4a`.
- [ ] **Biểu tượng ứng dụng APK (`apkIcons`)**:
  - Trích xuất app icon thực tế từ tệp cài đặt `.apk` chưa cài đặt thông qua `PackageManager.getPackageArchiveInfo()`.
- [ ] **Bộ lọc cấu hình (`showThumbnails`)**:
  - Tôn trọng cờ bật/tắt tổng và các cờ riêng lẻ (chỉ tốn tài nguyên render khi tùy chọn tương ứng được bật).
- [ ] **Hiển thị thông tin tệp linh hoạt**:
  - Điều khiển hiển thị dung lượng (`showFileSize`), ngày tháng (`showFileDate`) và giờ phút (`showFileTime`) trên từng dòng tệp.

---

## 5. Lộ trình thực hiện khuyến nghị (Execution Roadmap)

1. **Giai đoạn 1 (Cốt lõi - Nén & Thao tác)**:
   - Triển khai C++ Archive Engine (ZIP & 7z) trong module `:native`.
   - Bổ sung chức năng Nén / Giải nén vào menu `BrowseScreen` và kết nối với `CentralTaskOrchestrator`.
   - Kết nối `confirmBeforeOverwrite` và `deleteAfterCompression`.

2. **Giai đoạn 2 (Giao diện hiển thị)**:
   - Kết nối `showFab`, `listItemSize`, `fontSize` vào `BrowseScreen`.
   - Kích hoạt kéo cuộn nhanh `enableFastScroll`.

3. **Giai đoạn 3 (Đa phương tiện & Metadata)**:
   - Tích hợp thumbnail nạp APK icon, Video frame, PDF cover và Audio artwork.
