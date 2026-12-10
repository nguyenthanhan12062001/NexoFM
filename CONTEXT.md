# Nexo File — Compressed Project Context (Handoff)

> Dùng tệp này để bắt đầu phiên chat mới mà không cần đọc lại toàn bộ lịch sử hội thoại.

## 1. Thông tin chung & Phiên bản
- **Tên ứng dụng:** Nexo File (`applicationId = "com.nexo.filemanager.an"`, `namespace = "com.example"`)
- **Tác giả:** Nguyen Thanh An (`thanhann224@gmail.com`) · Repo: `nguyenthanhan12062001/NexoFM`
- **Phiên bản hiện tại (`version.json`):**
  - `stable`: **2.11.0** (`versionCode = 21102`)
  - `beta`: **2.12.0-beta.1** (`versionCode = 21201`)
  - *Lưu ý:* `app/build.gradle.kts` đọc `versionName`/`versionCode` từ `version.json`. Khi nâng version chạy `./gradlew validateVersionHistory generateChangelog` để đồng bộ `CHANGELOG.md` và `CHANGELOG_BETA.md`.

## 2. Kiến trúc Module & Công nghệ
- **UI:** Kotlin + Jetpack Compose (Material 3, `enableEdgeToEdge()`, Navigation Compose `@Serializable` routes).
- **Ngôn ngữ & Lõi hiệu năng:**
  - **Kotlin:** UI, ViewModel (`NexoMainViewModel`), Database/FTS5 (`index`), FileAccess/SAF/Shizuku/Archive/LAN/Wi-Fi (`fileaccess`), Task Orchestrator (`orchestrator`), Prefs/Security/Services (`app`).
  - **Native C++ (`native/src/main/cpp/` -> `libnexo_native.so`):**
    - `dir_scanner.cpp`: duyệt thư mục đa luồng (`fstatat`), tính thống kê đệ quy nhanh (`nativeComputeRecursiveStats`).
    - `hasher.cpp`: `nativeHeadTailHash64`, `nativeFastHash64`, CRC32/SHA-256/MD5.
    - `nexo_native.cpp` + `NativeCore.kt`: JNI bridge, tự động fallback JVM/Kotlin an toàn nếu `.so` không nạp được; hiển thị chỉ báo trạng thái trong Giới thiệu (`SettingsSubPages.kt`).
    - *Lưu ý NDK:* `.so` dựng sẵn nằm trong `native/src/main/jniLibs/{arm64-v8a,armeabi-v7a}/libnexo_native.so`.

### Danh sách module chính
- `app/`: `MainActivity.kt`, `NexoMainViewModel.kt`, `WifiTransferService.kt`, `TaskForegroundService.kt`, `onboarding/`, `security/`, `apps/`, `prefs/` (`NexoPreferences.kt` kèm cache khởi động đồng bộ `SharedPreferences`).
- `core/`: Models (`FileModels.kt`, `PowerFeatureModels.kt` — `FolderDiffSnapshot`, `DuplicateKeepRule`, `tagColor`), `SearchQueryParser.kt` (hỗ trợ `tag:red|amber|green|blue|purple|any`), `FileFormatters.kt`, `versioning`.
- `designsystem/`: `NexoTheme.kt`, `ThumbnailLoader.kt` (SHA-1 disk cache + `Semaphore(3)` + downscaling), `NexoFileItems.kt` (chấm nhãn màu + dung lượng thư mục inline), `values/` + `values-vi/`.
- `feature-home/`, `feature-browse/`, `feature-search/`, `feature-tasks/`, `feature-settings/`: UI hoàn chỉnh; nổi bật có `ArchiveBrowserSheet.kt`, `FolderDiffDialog.kt`, `RichFileViewerSheet.kt`, `StorageAnalyzerModal.kt`.
- `fileaccess/`: `ArchiveManager.kt` (hỗ trợ duyệt thư mục con ZIP, trích/di chuyển ra ngoài, xóa entry, thêm từ clipboard, sao chép/di chuyển nội bộ trong ZIP qua Zip4j + staging), `FileAccessGateway`, `FileOperationsExecutor`, `ShizukuManager`, `KeyStoreInspector`, `LanNetworkManager`, `WifiTransferServer`, `AppInventoryManager`, `PowerFileTools`, `GitHubAutoUpdater`.
- `index/`: `NexoIndexDatabase.kt` (lazy `ensureInitialized()`, bảng `entries` phi chuẩn hóa `open_count`/`last_opened_at`/`tag_color`, `file_tags`, `deleteExpiredTrash`, `queryStorageAnalysisFromIndex`), `IndexingEngine.kt`, `StorageAnalyzerEngine.kt` (`analyze` + `analyzeDuplicatesOnly`), `CacheEngine.kt` (`directoryCache` 96, `folderStatsCache` 256, `invalidateDirectory(invalidateSearch)`).
- `native/`, `orchestrator/`: `CentralTaskOrchestrator`.

## 3. Các nâng cấp & tối ưu vừa hoàn thành (v2.7.0)
1. **Tối ưu tốc độ khởi động ngang ZArchiver:**
   - Gỡ bỏ `BundledSQLiteDriver.open(":memory:")` đồng bộ trên Main Thread; `NexoIndexDatabase` khởi tạo lười (`ensureInitialized()`) trên IO và bỏ `PRAGMA integrity_check` lúc khởi động.
   - Bỏ chặn vẽ khung hình đầu (`OnPreDrawListener`) trong `MainActivity`, chạy `loadDirectory()` song song với việc đọc thống kê DB/dọn thùng rác, trì hoãn auto-index và auto-update check 1.5s, debounce `onAppResumed()` (3s), bỏ qua quét lại đĩa thừa khi chuyển tab Browse, và cắt danh sách lớn theo đợt 500 mục (`renderedLimit`).
2. **Mở xem ảnh & video tức thì:**
   - `openEntry()` cập nhật state preview ngay trên luồng gọi cho ảnh/video/âm thanh/PDF trước khi ghi `recordOpenStat` bất đồng bộ.
   - `RichFileViewerSheet.kt` dùng Coil `ImageRequest` giới hạn kích thước khung hình + `crossfade(false)` và `SurfaceView` + `MediaPlayer.prepareAsync()` cho video/audio.
3. **Thao tác trực tiếp bên trong tệp ZIP (`ArchiveBrowserSheet.kt` & `ArchiveManager.kt`):**
   - Duyệt theo thư mục con với breadcrumb trong ZIP, chọn nhiều mục, Sao chép ra, Di chuyển ra (xóa khỏi ZIP sau khi giải nén), Sao chép/Di chuyển sang thư mục khác ngay bên trong ZIP, Xóa entry khỏi ZIP và Dán tệp từ clipboard Browse vào thư mục hiện tại trong ZIP.
4. **Storage Analyzer siêu nhẹ & thông minh (`NexoIndexDatabase`, `StorageAnalyzerEngine`, `StorageAnalyzerModal`):**
   - Mở tức thì từ chỉ mục SQLite (`queryStorageAnalysisFromIndex`) không ngốn CPU; tách nút **Quét trùng lặp** (`analyzeDuplicatesOnly`) và **Quét toàn bộ**; thêm biểu đồ `Canvas` phân bố dung lượng và chọn luật giữ bản sao (`DuplicateKeepRule`) + checkbox từng tệp.
5. **Tối ưu nền & Bộ công cụ Power User mới:**
   - Cache thumbnail ra đĩa (`ThumbnailLoader`), vô hiệu hóa `CacheEngine` có chọn lọc theo thư mục khi `FileObserver` báo đổi, cache Dual-Pane, so sánh 2 cửa sổ (`FolderDiffDialog` + copy file thiếu/khác), hiển thị dung lượng thư mục trực tiếp (`showFolderSizes`), gắn nhãn màu tệp (5 màu + lọc `tag:` trên Search), lịch tự xóa Thùng rác hết hạn (7/14/30 ngày/Không) và `TaskForegroundService` hiển thị thông báo tiến trình kèm nút Hủy cho thao tác tệp/ZIP/LAN/tải cập nhật.

## 4. Các tính năng & Sửa lỗi vừa hoàn thành theo yêu cầu (11 mục)
1. **Loại trừ Thumbnail khỏi Tìm kiếm ảnh:** Lọc bỏ thư mục `/.thumbnails` và tệp `.thumb*` trong MediaStore prewarm, quét nền và các truy vấn `queryByCategory`, `queryRecentFiles`, `searchEntries`.
2. **Xem trực tiếp tệp từ Tìm kiếm:** Đưa `RichFileViewerDialog` và các dialog xem/giải nén ZIP/APK lên `MainAppShell` (`MainActivity.kt`) giúp mở ảnh, video, audio, PDF, text, code và tệp nén ngay lập tức từ kết quả tìm kiếm mà không cần chuyển thư mục.
3. **Cải tiến giao diện Tìm kiếm:** Thêm `WindowInsets.statusBars` tránh tràn lên thanh trạng thái, đặt `autoFocusOnEnter = false` để bàn phím không tự động bật lên khi vào tab Tìm kiếm.
4. **Nhấn lại tab Tệp để về thư mục gốc:** Thêm xử lý khi đang ở tab Browse mà bấm lại biểu tượng tab Browse sẽ gọi `navigateToSourceRoot()` để quay về thư mục chính (`/storage/emulated/0`).
5. **Gộp Truy cập nhanh vào Tìm kiếm:** Xóa bỏ lưới truy cập nhanh trên `HomeScreen`, tích hợp chip lọc `Downloads` và các bộ lọc loại tệp trực tiếp trong `SearchScreen`.
6. **Thu gọn Trang chủ (Home):** Loại bỏ thẻ nguồn lưu trữ trùng lặp khỏi `HomeScreen`, giữ lại huy hiệu Shizuku gọn gàng ở TopAppBar/hero.
7. **Biểu đồ phân bố dung lượng Bộ nhớ:** Khi nhấn vào Tổng quan bộ nhớ trên `HomeScreen`, hiển thị biểu đồ phần trăm `Canvas` và bảng thống kê chi tiết theo từng loại tệp.
8. **Mở tệp `.apk` / `.apks` / `.xapk` như tệp ZIP (ZArchiver-style):** Cho phép cài đặt, xem nội dung như ZIP hoặc giải nén tệp APK trực tiếp qua menu ngữ cảnh và hộp thoại.
9. **Sửa lỗi dung lượng trùng lặp trong Thuộc tính thư mục (`DeepPropertiesDialog`):** Hiển thị đúng dung lượng thực tính toán ở dòng trên (`prop_size`) và rút gọn dòng dưới (`prop_recursive_stats`) chỉ còn số lượng tệp và thư mục.
10. **Khôi phục tất cả & Xóa tất cả trong Thùng rác:** Thêm nút **Khôi phục tất cả** (`restoreAllTrash`) và **Xóa tất cả** (`clearAllTrash` có hộp thoại xác nhận) trong `TrashDetailPage`.
11. **Tùy chỉnh màu chủ đạo (Accent) & màu thư mục (ZArchiver-style):** Thêm bộ chọn swatches cho màu nút/toolbar (`toolbarColor`) và màu icon thư mục (`folderColor`) trong `SettingsSubPages.kt`, lưu qua `NexoPreferences` và áp dụng trực tiếp trong `NexoTheme.kt`.

## 5. Khắc phục bổ sung (v2.8.0 – v2.10.0)
- **Tự động lập chỉ mục khi khởi động lại app (v2.8.0):** Đã sửa race condition trong `NexoMainViewModel.refreshEnvironmentAndIndex()` bằng cách chờ `dbInitJob.join()` trước khi kiểm tra `countTotalIndexedEntries() == 0L && last_completed_at == 0L` kèm cờ `hasEvaluatedInitialAutoIndex` để không quét lại trên các lần mở app sau.
- **Trình phát video & xem ảnh (v2.9.0):** Sửa lỗi kéo giãn tỷ lệ video bằng `TextureView` + `MediaMetadataRetriever` theo góc xoay, chế độ Fit/Crop, chạm đúp tua ±10s, tốc độ 0.5x–2x, phóng to chụm ngón; tối ưu `HorizontalPager` xem ảnh mượt & nạp trước ảnh kế tiếp.
- **Chống phình dung lượng app & dữ liệu người dùng (v2.10.0 — chi tiết xem `kinhnghiem.md`):** Bật R8 shrink (`isMinifyEnabled`/`isShrinkResources`) + lọc ABI `arm64-v8a`/`armeabi-v7a` giảm DEX từ ~72.7 MB xuống ~10.5 MB; tự dọn APK/.part OTA cũ; giới hạn disk cache (Coil 48 MB, Thumbnail 36 MB, Archive preview 24 MB); bật SQLite `auto_vacuum = INCREMENTAL` + cắt WAL; chuyển Thùng rác sang `.NexoTrash` trên bộ nhớ dùng chung và nâng cấp nút Xóa bộ nhớ đệm dọn thật trên đĩa.

## 6. Quy ước & Kiểm thử
- Không dùng mock data; giữ nguyên `signingConfigs` trong `app/build.gradle.kts` và `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` trong `metadata.json`.
- Đã kiểm thử qua Robolectric/JUnit trên `:core`, `:index`, `:native`, `:fileaccess`, `:app` (`ArchiveInteractiveOpsTest`, `IndexingOptimizationTest`, `CoreSearchAndFormatTest`, `ExampleRobolectricTest`).
- Bắt đầu phiên mới chỉ cần nhắc: *"Đọc `CONTEXT.md` để nắm ngữ cảnh dự án Nexo File"*.


