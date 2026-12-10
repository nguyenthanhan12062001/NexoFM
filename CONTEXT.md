# Nexo File — Compressed Project Context (Handoff)

> Dùng tệp này để bắt đầu phiên chat mới mà không cần đọc lại toàn bộ lịch sử hội thoại.

## 1. Thông tin chung & Phiên bản
- **Tên ứng dụng:** Nexo File (`applicationId = "com.nexo.filemanager.an"`, `namespace = "com.example"`)
- **Tác giả:** Nguyen Thanh An (`thanhann224@gmail.com`) · Repo: `nguyenthanhan12062001/NexoFM`
- **Phiên bản hiện tại (`version.json`):**
  - `stable`: **2.6.3** (`versionCode = 20605`)
  - `beta`: **2.7.0-beta.4** (`versionCode = 20704`)
  - *Lưu ý:* `app/build.gradle.kts` đọc `versionName`/`versionCode` trực tiếp từ `version.json`. Khi nâng phiên bản cần cập nhật `version.json` (và `CHANGELOG.md` / `CHANGELOG_BETA.md`).

## 2. Kiến trúc Module & Công nghệ
- **UI:** Kotlin + Jetpack Compose (Material 3, `enableEdgeToEdge()`, Navigation Compose `@Serializable` routes).
- **Ngôn ngữ & Lõi hiệu năng:**
  - **Kotlin:** UI, ViewModel (`NexoMainViewModel`), Database/FTS5 (`index`), FileAccess/SAF/Shizuku/Archive/LAN/Wi-Fi (`fileaccess`), Task Orchestrator (`orchestrator`), Security/Prefs (`app`).
  - **Native C++ (`native/src/main/cpp/` -> `libnexo_native.so`):**
    - `dir_scanner.cpp`: duyệt thư mục đa luồng (`fstatat`), đếm/tính dung lượng đệ quy nhanh.
    - `hasher.cpp`: tính CRC32/SHA-256/MD5/hashing cấp native.
    - `nexo_native.cpp` + `NativeCore.kt`: JNI bridge, có cơ chế fallback Kotlin an toàn nếu `.so` không nạp được và hiển thị chấm trạng thái C++ Core (xanh/xám) trong màn hình Giới thiệu (`SettingsSubPages.kt`).
    - *Lưu ý NDK:* Đã từng build sẵn `.so` vào `native/src/main/jniLibs/{arm64-v8a,armeabi-v7a}/libnexo_native.so`; khi thêm/sửa hàm JNI C++, cần đảm bảo chữ ký `Java_com_nexo_filemanager_nativecore_NativeCore_*` khớp và biên dịch lại `.so` tương ứng.

### Danh sách module
- `app/`: `MainActivity.kt`, `NexoMainViewModel.kt`, `WifiTransferService.kt`, `onboarding/`, `security/` (`SecurityLockUi.kt`), `apps/` (`AppManagerModal.kt`), `prefs/` (`NexoPreferences.kt`, `NexoSecurityManager.kt`).
- `core/`: Models (`PowerFeatureModels.kt`, `FileEntry`, `StorageAnalysisSnapshot`...), `FileFormatters.kt`, `versioning`.
- `designsystem/`: Theme (`NexoTheme.kt`), Icons (`NexoFileIcons.kt`), `NexoStates.kt` (`FeatureDiscoveryCoachmark`), chuỗi đa ngôn ngữ (`values/`, `values-vi/`, ... — 10 locales).
- `feature-home/`, `feature-browse/`, `feature-search/`, `feature-tasks/`, `feature-settings/`: UI các màn hình chính, modals (`StorageAnalyzerModal`, `WifiTransferDialog`, `LanClientsModal`), `RichFileViewerSheet` (`.md`, `.jks`, `.p12`, Hex, PDF, code/text).
- `fileaccess/`: `FileAccessGateway`, `FileOperationsExecutor`, `ShizukuManager`, `ArchiveManager` (ZIP/7z/TAR/RAR4, AES-256), `KeyStoreInspector`, `LanNetworkManager`, `WifiTransferServer`, `AppInventoryManager`, `PowerFileTools`, `GitHubAutoUpdater`.
- `index/`: `NexoIndexDatabase` (SQLite FTS5 + WAL + tự phục hồi corruption), `IndexingEngine`, `StorageAnalyzerEngine`, `CacheEngine`.
- `native/`: C++ NDK core + `NativeCore.kt`.
- `orchestrator/`: `CentralTaskOrchestrator` (hàng đợi ưu tiên tác vụ nền).

## 3. Các thay đổi đã triển khai gần nhất
1. **Bộ tính năng Power User (v2.6.0):**
   - Storage Analyzer (quét cây thư mục C++/fallback, tìm file trùng/thư mục rỗng), Rich File Viewers (`.md`, `.jks`, `.p12`, Hex, PDF, trình sửa text + chọn charset), Multi-format Archives, Multi-Tab & Dual-Pane Browse, Batch Rename, Deep Properties & `chmod`/checksum, Wi-Fi Share (HTTP server + ForegroundService), LAN/Cloud clients, App Manager, Safe Vault, OS `VIEW`/`SEND` Intents.
2. **Bảo mật PIN & Khôi phục (v2.6.0):**
   - Khóa ứng dụng bằng PIN + Sinh trắc học (`BiometricPrompt`), nút hiện/ẩn mã PIN + hiển thị nhanh ký tự vừa nhập (quick-peek) trên ô PIN, và khôi phục mã PIN qua câu hỏi bảo mật (`SetupPinWizardDialog`, `RecoverPinDialog`, `SecurityLockOverlay`).
3. **Ổn định JNI & Chỉ báo C++ Core (v2.6.1 – v2.6.2):**
   - Sửa lỗi `UnsatisfiedLinkError` ở `nativeComputeRecursiveStats` bằng cách đồng bộ `.so` trong `jniLibs` + cơ chế fallback an toàn trong `StorageAnalyzerEngine`/`NativeCore`.
   - Thêm chấm trạng thái hoạt động của C++ Core (xanh = hoạt động, xám = fallback) tại màn hình Giới thiệu.
4. **Tài liệu dự án (`README.md`):**
   - Đã tạo `README.md` hoàn chỉnh kèm ảnh chụp màn hình tại `docs/screenshots/{home,detail,settings}.png`.
5. **Sửa lỗi chớp nháy Onboarding + Feature Discovery khi khởi động (vừa hoàn tất, chưa nâng version):**
   - **Nguyên nhân:** `appPrefs` dùng giá trị mặc định `NexoAppPreferences()` (`onboardingCompleted = false`, `discoveredFeatures = emptySet()`) trước khi `DataStore` đọc xong từ ổ đĩa, gây dựng nhầm `OnboardingScreen` (và giải mã ảnh hero 746KB) rồi chớp sang `MainAppShell`.
   - **Đã sửa:**
     - `NexoPreferencesRepository` (`NexoPreferences.kt`): Thêm cache đồng bộ `SharedPreferences` (`nexo_startup_sync`) qua `readStartupSnapshot()` và đồng bộ hai chiều tại `preferences` + các setter (`completeOnboarding`, `resetOnboardingAndDiscovery`, `markFeatureDiscovered`, `themeMode`, `dynamicColor`, `appLockEnabled`, ...).
     - `NexoMainViewModel.kt`: Khởi tạo `_appPrefs` từ `readStartupSnapshot()`, thêm `isPrefsReady: StateFlow<Boolean>`, thu thập `DataStore` trong `init` trước khi bật `isPrefsReady = true`, và cập nhật lạc quan khi hoàn tất onboarding / discovery.
     - `MainActivity.kt`: Chỉ dựng `OnboardingScreen` / `MainAppShell` / `SecurityLockOverlay` khi `isPrefsReady == true`; gắn `OnPreDrawListener` (timeout an toàn 250ms) khi cache chưa sẵn sàng; đồng thời khóa `FeatureDiscoveryCoachmark` trên Browse/Search/Tasks theo `onboardingCompleted`.
     - `ExampleRobolectricTest.kt`: Đã thêm unit test cho `readStartupSnapshot()` và xác nhận `./gradlew :app:testDebugUnitTest` + `compile_applet` pass.

## 4. Quy ước làm việc khi tiếp tục phiên mới
- Không dùng mock data; mọi tính năng phải có xử lý thật và giữ nguyên `signingConfigs` trong `app/build.gradle.kts`.
- Khi bắt đầu phiên mới, chỉ cần yêu cầu: *"Đọc `CONTEXT.md` để nắm ngữ cảnh dự án Nexo File"* là tiết kiệm tối đa token.
