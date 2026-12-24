# NEXO FILE (NexoFM) — CODEBASE MAP

> Bản đồ kiến trúc & mã nguồn được đối chiếu trực tiếp từ workspace.
> **Cập nhật:** 2026-12-23 · **Stable:** `3.1.7` (`31700`) · **Beta:** `3.2.7-beta.1` (`32701`)

---

## 1. Tổng quan dự án & toolchain

| Thuộc tính | Giá trị (nguồn xác minh) |
| --- | --- |
| App Name | `Nexo File` (`settings.gradle.kts`) |
| `applicationId` | `com.nexo.filemanager.an` (`app/build.gradle.kts`) |
| `namespace` (`:app`) | `com.nexo.filemanager.app` (`app/build.gradle.kts`) |
| SDK | `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36.1` |
| AGP / Kotlin | AGP `9.1.1` · Kotlin `2.4.21` (`gradle/libs.versions.toml`) |
| Compose BOM | `2025.11.01` |
| Coroutines / Serialization | `1.10.2` / `kotlinx-serialization-json 1.8.0` |
| Test | JUnit `4.13.2` · Robolectric `4.16.1` |
| Native C++ | C++17 (`libnexo_native.so`), CMake `3.22.1`, ABI `arm64-v8a` & `armeabi-v7a` |
| PHP CGI (CI) | Build qua `scripts/ci/build_php_android.sh` (không commit `.so` trong repo) |
| Single Source of Version | `version.json` + `gradle/versioning.gradle.kts` |

### Quy tắc kiến trúc, làm việc & build của dự án
- **Ưu tiên đọc `CODEBASE_MAP.md`**: Luôn đọc `CODEBASE_MAP.md` trước để định vị module/file/API và hạn chế quét toàn bộ source code; chỉ quét rộng toàn bộ source khi thiếu thông tin hoặc phát hiện thông tin trong bản đồ bị sai lệch (và cập nhật lại bản đồ nếu có thay đổi).
- **Xác minh thông tin/code không chắc chắn**: Ưu tiên tìm kiếm trong kho mã nguồn mở GitHub hoặc internet thay vì suy đoán; nếu tài liệu/link bị chặn truy cập thì nhờ người dùng lấy hộ.
- **Modularization (`verifyModuleArchitecture` trong `build.gradle.kts`)**:
  - `:core` phải thuần **Kotlin JVM** (không plugin Android, không `import android.*`).
  - Mọi module `feature-*` không được phụ thuộc `:app`, `:benchmark`, hoặc `:baselineprofile`.
- **Native C++ strictness (`:native`)**:
  - Bản **release** (`BuildConfig.DEBUG == false`) **không fallback** sang Kotlin/JVM; nếu thiếu `libnexo_native.so` hoặc lỗi JNI sẽ ném `UnsatisfiedLinkError` / exception trực tiếp.
  - Fallback Kotlin/JVM chỉ hoạt động ở bản **debug/unit test** (`BuildConfig.DEBUG == true`).
- **Môi trường local vs CI**:
  - Local chỉ chạy unit test / Robolectric test và kiểm tra kiến trúc.
  - Build APK và biên dịch `.so` (CMake NDK / PHP CGI) thực hiện trên **GitHub Actions**.

---

## 2. Sơ đồ phụ thuộc giữa 14 Gradle modules

```text
:core  (Pure JVM — Domain, Models, Contracts, Parsers, Indexers)
 ├── :orchestrator      -> :core
 ├── :designsystem      -> :core
 ├── :native            -> :core
 ├── :fileaccess        -> :core, :native, :orchestrator
 ├── :index             -> :core, :orchestrator, :fileaccess, :native
 ├── :feature-home      -> :core, :designsystem
 ├── :feature-search    -> :core, :designsystem
 ├── :feature-browse    -> :core, :orchestrator, :designsystem
 ├── :feature-tasks     -> :core, :orchestrator, :designsystem
 ├── :feature-settings  -> :core, :designsystem, :native
 ├── :benchmark         -> :core, :index, :native
 ├── :baselineprofile   (Macrobenchmark / Startup Profile generator)
 └── :app               -> :core, :orchestrator, :fileaccess, :index, :native,
                           :designsystem, :feature-home, :feature-browse,
                           :feature-search, :feature-tasks, :feature-settings
                           (+ baselineProfile(:baselineprofile))
```

| Module | Loại | Main | Test | C++ | AIDL |
| --- | --- | ---: | ---: | ---: | ---: |
| `:core` | Kotlin JVM | 22 | 6 | 0 | 0 |
| `:orchestrator` | Kotlin JVM / Lib | 2 | 2 | 0 | 0 |
| `:designsystem` | Android Library | 14 | 0 | 0 | 0 |
| `:native` | Android Library + C++17 | 2 | 2 | 8 | 0 |
| `:fileaccess` | Android Library | 33 | 5 | 0 | 2 |
| `:index` | Android Library | 11 | 4 | 0 | 0 |
| `:feature-home` | Android Library | 16 | 1 | 0 | 0 |
| `:feature-browse` | Android Library | 28 | 1 | 0 | 0 |
| `:feature-search` | Android Library | 3 | 1 | 0 | 0 |
| `:feature-tasks` | Android Library | 3 | 1 | 0 | 0 |
| `:feature-settings` | Android Library | 16 | 1 | 0 | 0 |
| `:app` | Android Application | 35 | 8\* | 0 | 0 |
| `:benchmark` | Android Library | 1 | 2 | 0 | 0 |
| `:baselineprofile` | Android Test | 2 | 0 | 0 | 0 |

*\*Gồm 6 test trong `src/test/` và 1 file `ExampleInstrumentedTest.kt` trong `src/androidTest/`.*

---

## 3. Bản đồ file theo từng module

### 3.1 `:core` (`core/src/main/kotlin/com/nexo/filemanager/core/`) — Pure JVM
- **Model & Kết quả**:
  - `model/FileModels.kt` — `FileEntry`, `FileCategory`, `SortSpec`, `ViewMode`, `ArchiveEntry`, `TrashEntry`, ...
  - `model/NexoStorageModels.kt` — `NexoStorageCategory`, thống kê phân vùng/cache nội bộ app.
  - `model/PowerFeatureModels.kt` — `BatchRenamePreviewItem`, `BrowseTabUi` (`archivePath`), `HomeCategorySummary`, `AudioMiniPlayerState`, `LanConnectionConfig`, `LanProtocol`, model tính năng nâng cao.
  - `model/ShizukuModels.kt` — Model trạng thái & quyền Shizuku.
  - `model/DeveloperTerminalModels.kt` — `HackerAccentVariant`, `ShellExecutionMode`, `ShellLogcatLevel`, `ShellCommandPreset`, `ShellMacro`, `DeveloperInspectorSnapshot`, `DeveloperShellCatalog` (preset kiểu aShell, phát hiện lệnh nguy hiểm, gợi ý lệnh, logcat builder).
  - `result/NexoError.kt` — `NexoOutcome` / `NexoError` chuẩn hóa lỗi xuyên module.
- **Contracts & Repository**:
  - `fs/NexoFileSystem.kt` — `FileRef` và interface hợp nhất cho mọi hệ thống file.
  - `repository/NexoRepositories.kt` — `JournalRepository`, `SearchRepository`, `TrashSummaryRepository`.
  - `journal/FileOpJournalModels.kt` — `FileOpJournalRecord` cho Undo/Redo.
- **Thuật toán & Parser**:
  - `archive/ArchiveTreeIndexer.kt` — Pre-index cây archive O(1) lookup cho file nén lớn.
  - `cleanup/CleanupRuleEngine.kt` — Quy tắc quét/dọn rác có xác nhận.
  - `format/FileFormatters.kt` — `FileClassifier` và formatter hiển thị dung lượng/thời gian.
  - `format/NaturalOrderComparator.kt` — Sắp xếp tự nhiên tên file.
  - `search/SearchQueryParser.kt` — Parser filter (`ext:`, `type:`, `tag:`, `size:`, `dm:`, `file:`, `folder:`, `content:`) & `fuzzySubsequenceScoreLowered`.
  - `search/NaturalLanguageSearchParser.kt` — Parser truy vấn tự nhiên tiếng Việt / Anh.
- **Hạ tầng chung & Cấu hình**:
  - `coroutines/DispatcherProvider.kt`, `flow/FlowUtils.kt`
  - `diagnostics/DiagnosticsModels.kt` (`BenchmarkPreset`), `features/NexoFeatureFlags.kt` (`NexoFeatureFlagCatalog`)
  - `plugin/PluginModels.kt` (`PluginRegistry`), `versioning/UpdateModels.kt` (`UpdateChannel`, `UpdateStatus`), `webserver/WebServerModels.kt`
- **Tests** (`core/src/test/kotlin/...`): `ArchiveTreeIndexerTest.kt`, `CoreFeaturesAndNlSearchTest.kt`, `CoreFoundationsTest.kt`, `CoreSearchAndFormatTest.kt`, `DeveloperShellCatalogTest.kt`, `PluginRegistryTest.kt`.

### 3.2 `:orchestrator` (`orchestrator/src/main/kotlin/com/nexo/filemanager/orchestrator/`)
- `CentralTaskOrchestrator.kt` — Hàng đợi tác vụ nền theo từng volume (tuần tự cùng volume, song song khác volume), tiến độ, hủy, `FileErrorResolution`; `runUiCritical` trả `Result.failure(TimeoutCancellationException)` an toàn khi quá hạn (vẫn tôn trọng hủy từ coroutine cha).
- `RuntimeRegistry.kt` — Quản lý trạng thái runtime dùng chung.
- **Tests**: `CentralTaskOrchestratorTest.kt`, `RuntimeRegistryTest.kt`.

### 3.3 `:designsystem` (`designsystem/src/main/`)
- `res/font/` — **6 file TTF tĩnh đầy đủ glyph tiếng Việt**:
  - `plus_jakarta_sans.ttf` (400), `plus_jakarta_sans_medium.ttf` (500), `plus_jakarta_sans_semibold.ttf` (600), `plus_jakarta_sans_bold.ttf` (700)
  - `jetbrains_mono.ttf` (400), `jetbrains_mono_medium.ttf` (500)
- `kotlin/.../designsystem/theme/NexoTheme.kt` — Material 3 color schemes (tăng tương phản light/dark), `ThemeMode` (thêm `HACKER` có thể mở khóa với biến thể `Green`/`Amber`/`Cyan`, `LocalNexoIsHackerTheme`, `LocalHackerCursorEnabled`, `NexoHackerShapes`), `AccentChoice`, `LocalNexoIconStyle` (`"Modern"` / `"Classic"` / `"Minimal"`), `buildNexoTypography(...)`, typography đa độ đậm & shapes.
- `kotlin/.../designsystem/theme/CustomFontConfig.kt` — `CustomFontConfig`, `CustomFontSlot`, `inspectFontFile` (kiểm tra SFNT & phát hiện bảng `fvar` variable font) và `buildCustomFontFamily` (nạp font tùy chỉnh an toàn từ file nội bộ).
- `kotlin/.../designsystem/text/UiText.kt` — Wrapper text đa ngôn ngữ.
- `res/values/` & `res/values-vi/` — String dùng chung (bao gồm `browse_scroll_to_top`, `settings_icon_style*`, `browse_quick_filter_*`, `browse_pinch_columns_hint`, `audio_mini*`, `home_search_*`, `action_undo`).
- `kotlin/.../designsystem/components/`:
  - `NexoFileIcons.kt` — `NexoSolidFolderIcon` (two-tone solid `Canvas` + smart folder badges cho `Download`, `DCIM`, `Music`, `Movies`, `Documents`, `Android`/`APK`), nhãn extension sắc nét (`PDF`, `ZIP`, `APK`, `MP4`...), theo `LocalNexoIconStyle`.
  - `NexoFileItems.kt` — `FileRowUiModel` (`@Immutable`), `NexoFileRow` (chạm icon/checkbox chọn nhanh, vuốt ngang Share / Copy / Move / Delete).
  - `NexoFileMetadataFormatter.kt` — `NexoFileMetadataFormatter`, `nexoTagColor`.
  - `NexoGridTile.kt` — `NexoGridTile` (chế độ `isMediaGrid` 1:1).
  - `NexoBreadcrumbBar.kt` — `NexoBreadcrumbBar` (hỗ trợ dropdown `onListSubfolders`).
  - `AudioMiniPlayerBar.kt` — Thanh điều khiển phát nhạc thu gọn nổi toàn app (Play/Pause, mở rộng, đóng, progress bar).
  - `NexoScrollbar.kt` — `NexoVerticalScrollbar` zero-recomposition (`drawBehind` + `graphicsLayer` + `pointerInput(Unit)` + `rememberUpdatedState`), sửa dấu offset âm, hỗ trợ `sectionLabelProvider` (pill bubble + haptic `TextHandleMove`).
  - `ThumbnailLoader.kt` & `AppIconFetcher.kt` — Zero-recomposition (`rememberAsyncImagePainter` + `Image` + `graphicsLayer` alpha fade theo `AsyncImagePainter.State.Success`, hỗ trợ `fillContainer` & `cornerRadius`).
  - `NexoBrandMark.kt`, `NexoStates.kt`.

### 3.4 `:native` (`native/src/main/`)
- **Kotlin JNI Bridge**: `java/com/nexo/filemanager/nativecore/NativeCore.kt` (giữ nguyên `object NativeCore` và 20 hàm `external`) + `NativeCoreFallbacks.kt` (`internal` pure Kotlin debug/test fallbacks & `Xxh64Stream`)
  - Bật `buildFeatures { buildConfig = true }` trong `native/build.gradle.kts`.
  - `isNativeLoaded` + `nativeLoadError` + `isFallbackAllowed()` (`BuildConfig.DEBUG && (allowFallbackInDebugOverride ?: true)`).
- **C++17 Core** (`cpp/`):
  - `CMakeLists.txt` — biên dịch `nexo_native` (`SHARED`) với `cxx_std_17` và link `log`.
  - `utf8_unicode.h` — Helper giải mã UTF-8 & lower/case folding dùng chung (`fuzzy_scorer.cpp`, `natural_sort.cpp`).
  - `nexo_native.cpp` — Export đủ **20 hàm JNI** (`#include "tree_scanner.cpp"`).
  - `dir_scanner.h` & `dir_scanner.cpp` — `NativeDirScanSession` (quét thư mục 1 cấp theo chunk 512 KB không giới hạn số lượng file), `scanDirectoryChunked` (fallback tương thích `.so` cũ, trần 64 MB), `computeRecursiveStats`, `getPosixMode`, session `NativeBatchStatsSession` đếm dung lượng selection bất đồng bộ có progress & hủy.
  - `tree_scanner.cpp` — `NativeTreeScanSession` (đa luồng POSIX `fstatat`, lọc thư mục mặc định & bỏ qua thư mục không đổi `mtime`).
  - `hasher.cpp` — `Xxh64Stream` (XXH64 khớp bit-for-bit với `NativeCoreFallbacks.Xxh64Stream`), `computeFastXxh64`, `computeHeadTailHash64`, `computeHashBatch` (tối đa 4 worker thread), `isLikelyBinaryFile`.
  - `fuzzy_scorer.cpp` — Chấm điểm fuzzy UTF-8 `fuzzyScoreBatch` khớp `SearchQueryParser.fuzzySubsequenceScoreLowered`.
  - `natural_sort.cpp` — `naturalSortIndices` sắp xếp tự nhiên + thư mục trước C++ O(n log n) cho thư mục lớn (> 10.000 mục).
- **Tests**: `NativeCoreTreeScanTest.kt`, `NativeCoreContractTest.kt` (XXH64 vectors, `hashBatch`, `fuzzyScoreBatch`, `naturalSortIndices`, `computeSelectionStats`, multi-chunk `decodeBufferInto`, fail-fast `UnsatisfiedLinkError` khi tắt fallback).

#### Bảng đối chiếu 20 hàm JNI (`NativeCore.kt` ↔ `nexo_native.cpp`)
| Kotlin `external` | C++ triển khai | Chức năng |
| --- | --- | --- |
| `nativeScanDirectoryToBuffer` | `dir_scanner.cpp` | Quét thư mục 1 cấp vào DirectByteBuffer (legacy fallback) |
| `nativeStartDirScan` | `dir_scanner.cpp` | Mở `NativeDirScanSession` quét thư mục 1 cấp theo chunk |
| `nativePollDirScanChunk` | `dir_scanner.cpp` | Đọc từng chunk 512 KB từ `NativeDirScanSession` (`0` = EOF) |
| `nativeCloseDirScan` | `dir_scanner.cpp` | Đóng `DIR*` và giải phóng `NativeDirScanSession` |
| `nativeStartTreeScan` | `tree_scanner.cpp` | Mở session quét cây đa luồng |
| `nativePollTreeChunk` | `tree_scanner.cpp` | Lấy batch block thư mục từ worker |
| `nativeCancelTreeScan` | `tree_scanner.cpp` | Hủy session quét cây |
| `nativeCloseTreeScan` | `tree_scanner.cpp` | Join worker và giải phóng session |
| `nativeFastHash64` | `hasher.cpp` | XXH64 file (full hoặc `maxBytes`) |
| `nativeHeadTailHash64` | `hasher.cpp` | XXH64 size LE 8B + head + tail (`clamp 1024..131072`) |
| `nativeHashBatch` | `hasher.cpp` | Hash hàng loạt đa luồng (full / head-tail) |
| `nativeFuzzyScoreBatch` | `fuzzy_scorer.cpp` | Chấm điểm fuzzy UTF-8 hàng loạt |
| `nativeIsLikelyBinary` | `hasher.cpp` | Probe byte NUL / control char phát hiện file nhị phân |
| `nativeComputeRecursiveStats` | `dir_scanner.cpp` | Đếm đệ quy bytes / files / dirs |
| `nativeGetPosixMode` | `dir_scanner.cpp` | Đọc POSIX permission bits qua `lstat` |
| `nativeStartBatchStats` | `dir_scanner.cpp` | Mở session tính dung lượng nhiều path |
| `nativePollBatchStats` | `dir_scanner.cpp` | Đọc tiến độ `bytes/files/dirs/done` |
| `nativeCancelBatchStats` | `dir_scanner.cpp` | Hủy session `BatchStats` |
| `nativeCloseBatchStats` | `dir_scanner.cpp` | Giải phóng session `BatchStats` |
| `nativeNaturalSortIndices` | `natural_sort.cpp` | Sắp xếp tự nhiên trả mảng chỉ số |

### 3.5 `:fileaccess` (`fileaccess/src/main/`)
- **AIDL** (`aidl/com/nexo/filemanager/fileaccess/`):
  - `IArchiveIsolationService.aidl` — IPC tới process tách biệt `:archive`.
  - `IShizukuFileService.aidl` — IPC thao tác quyền cao qua Shizuku.
- **Unified FS Router** (`kotlin/.../fileaccess/fs/`):
  - `FileSystemRouter.kt` — Điều phối `FileRef` theo scheme.
  - `LocalNativeFs.kt`, `SafFs.kt`, `ShizukuFs.kt`, `ArchiveFs.kt`, `LanRemoteFs.kt` (`smb`, `ftp`, `sftp`, `webdav`).
- **Gateway, Storage, Archive & Tools** (`kotlin/.../fileaccess/`):
  - `FileAccessGateway.kt`, `FileOperationsExecutor.kt` (buffer 512 KB, song song tệp nhỏ `< 4 MB`, ghi tạm nguyên tử khi OVERWRITE, chặn lồng/trùng thư mục nguồn, tiến độ theo byte/tốc độ, kiểm tra tạm dừng/hủy giữa tệp & dọn file dở), `StorageSourceRegistry.kt`, `CacheBudgetManager.kt` (giới hạn cache 64 MB).
  - `ArchiveManager.kt` (facade nén/chuyển entry ZIP qua file tạm trước khi commit) + `ZipArchiveOps.kt`, `SevenZipArchiveOps.kt`, `TarRarArchiveOps.kt`, `ArchiveIsolationService.kt`, `ArchiveIsolationClient.kt`.
  - `ShizukuManager.kt`, `ShizukuFileService.kt`.
  - `LanNetworkManager.kt`, `WebServerEngine.kt` (đọc body theo chunk giới hạn kèm `413`) + `WebServerHttpParser.kt`, `WebServerDirectoryRenderer.kt`, `PhpCgiExecutor.kt` (đọc stream có trần byte + watchdog `destroyForcibly`), `WifiTransferServer.kt` (PIN ngẫu nhiên 6 số mặc định, auth guard & path confinement) + `WifiHttpHandler.kt` (`POST /unlock` + rate limit, multipart upload streaming không ghi đè), `WifiFtpHandler.kt`.
  - `VaultCryptoEngine.kt` (`.nxvault` giải mã không ghi đè âm thầm), `KeyStoreInspector.kt`, `AppInventoryManager.kt`, `CleanupScanner.kt`, `PowerFileTools.kt`, `GitHubAutoUpdater.kt`.
- **Tests**: `BugFixesRegressionTest.kt`, `CacheBudgetAndTrashTest.kt`, `FileSystemContractTest.kt`, `SecurityAndCleanupTests.kt`, `ShizukuPolicyTest.kt`.

### 3.6 `:index` (`index/src/main/kotlin/com/nexo/filemanager/index/`)
- **SQLite v3 + FTS5** (`NexoIndexSchemaManager.SCHEMA_VERSION = 3L`):
  - `NexoIndexDatabase.kt` — Facade điều phối SQLite driver (`BundledSQLiteDriver` fallback `AndroidSQLiteDriver`), tách riêng `readConnection`/`readMutex` (Browse/Search ưu tiên UI) với `bgReadConnection`/`bgReadMutex` (truy vấn nền Home/Analyzer/Journal).
  - `NexoIndexSchemaManager.kt` — Bảng `dirs`, `mime_types`, `entries`, `folder_prefs`, `ops_journal`, `trash`, `excluded_paths`, `pinned_folders`, `search_history`, bảng ảo FTS5 `entries_fts`.
  - `NexoIndexQueryDao.kt` — Keyset pagination, filter/sort, tìm kiếm FTS5 & ứng viên fuzzy.
  - `NexoIndexStatsDao.kt` — Batch upsert entries/dir mtimes, prune, xóa theo path, `open_stats` & tags.
  - `NexoIndexCleanupDao.kt` — Xóa bảng index, dọn `dirs` mồ côi, đếm FTS, kiểm tra phình WAL/freelist, checkpoint & vacuum.
  - `NexoIndexMaintenanceDao.kt` — Migration, batch insert, rebuild FTS5, bảo trì DB.
- **Engine & Store**:
  - `IndexingEngine.kt`, `NexoIndexingService.kt`, `CacheEngine.kt`, `FileOpJournalStore.kt`, `StorageAnalyzerEngine.kt`.
- **Tests**: `ArchiveInteractiveOpsTest.kt`, `FileOpJournalStoreTest.kt`, `IndexingOptimizationTest.kt`, `IndexMigrationTest.kt`.

### 3.7 Các module `feature-*` (Presentation + ViewModel + State/Action)
- **`:feature-home`** (`feature-home/src/main/kotlin/com/nexo/filemanager/feature/home/`):
  - `HomeViewModel.kt`, `HomeUiModels.kt`, `HomeScreen.kt`, `StorageOverviewHero.kt`, `StorageDistributionSheet.kt`, `HomePowerToolsGrid.kt`, `HomeCategoryAndMediaSections.kt` (Search pill toàn cục, lưới danh mục nhanh 2×4 kèm dung lượng `HomeCategorySummary`, dải media gần đây)
  - Modals/Dialogs: `LanClientsModal.kt`, `PluginCenterModal.kt`, `StorageAnalyzerModal.kt`, `WebServerModal.kt` (`WebServerOverviewTab.kt`, `WebServerWebsitesTab.kt`, `WebServerPhpAndDbTabs.kt`, `WebServerLogsTab.kt`), `WifiTransferDialog.kt`
  - Test: `HomeViewModelTest.kt`
- **`:feature-browse`** (`feature-browse/src/main/kotlin/com/nexo/filemanager/feature/browse/`):
  - Core explorer: `BrowseViewModel.kt` (`SavedStateHandle`), `BrowseStateModels.kt`, `BrowseUiModels.kt`, `BrowseScreen.kt`, `BrowseScreenOverloads.kt`, `BrowseCollapsibleToolbar.kt`, `BrowseListBody.kt`, `BrowseBarsHost.kt`, `BrowseFabAndShelfBar.kt`, `BrowseItemSlots.kt`, `BrowseOverlayHost.kt`
  - Navigation & Power Browse: `BrowseDrawerAndTabs.kt` (`ModalNavigationDrawer` lưu trữ/shortcut + tab bar + `archive://` tab), `BrowseQuickFilterBar.kt` (lọc nhanh trong thư mục + chip category), `BrowseGesturesModifier.kt` (drag-to-select & pinch-to-zoom grid columns), `BrowseDualPaneHost.kt` (song song 2 bảng, chọn độc lập & kéo-thả chuyển file giữa 2 bảng/thư mục)
  - Overlays & Dialogs: `ArchiveActionDialogs.kt`, `TransferConflictDialogs.kt`, `PropertiesAndTagDialogs.kt`, `PowerBrowseDialogs.kt`, `FolderDiffDialog.kt`, `ArchiveBrowserSheet.kt` (hỗ trợ mở thành tab ảo `archive://`), `ShelfModalSheet.kt`, `QuickLookPopupDialog.kt`
  - Split Rich File Viewers: `RichFileViewerSheet.kt`, `RichViewerTextAndInspectors.kt`, `RichViewerImageAndPdf.kt`, `RichViewerAudioPlayer.kt` (nút thu nhỏ ra Mini Player), `RichViewerVideoPlayer.kt` (cử chỉ vuốt độ sáng/âm lượng/tua)
  - Test: `BrowseViewModelTest.kt`
- **`:feature-search`** (`feature-search/src/main/kotlin/com/nexo/filemanager/feature/search/`):
  - `SearchViewModel.kt`, `SearchUiModels.kt`, `SearchScreen.kt`
  - Test: `SearchViewModelTest.kt`
- **`:feature-tasks`** (`feature-tasks/src/main/kotlin/com/nexo/filemanager/feature/tasks/`):
  - `TasksViewModel.kt`, `TasksUiModels.kt`, `TasksScreen.kt`
  - Test: `TasksViewModelTest.kt`
- **`:feature-settings`** (`feature-settings/src/main/kotlin/com/nexo/filemanager/feature/settings/`):
  - `SettingsViewModel.kt`, `SettingsUiModels.kt`, `SettingsScreen.kt`, `SettingsHubPage.kt`, `SettingsDetailRouter.kt`, `SettingsSubPages.kt`, `SettingsTypographyCard.kt` (cỡ chữ ở Giao diện; nhập font tùy chỉnh chuyển vào Developer Console), `SettingsDeveloperModels.kt`, `SettingsDeveloperPage.kt`, `SettingsDeveloperTerminalTab.kt`, `SettingsAppLogcatSheet.kt` (bắt logcat riêng từng app: chọn app gần đây, dump/liên tục, `logcat -c`, xuất Terminal hoặc `.txt` kèm Mở/Chia sẻ)
  - Split pages: `SettingsAppearanceAndFilePages.kt` (có `FilterChip` chọn Icon Style `Modern`/`Classic`/`Minimal` nối `onSetFileIconTheme` và gắn `TypographySettingsCard`), `SettingsCompressionAndStoragePages.kt`, `SettingsSecurityAndAccessPages.kt` (chạm 7 lần mở Developer Console), `SettingsUpdatesAndTrashPages.kt`, `SettingsDiagnosticsPages.kt`
  - Test: `SettingsViewModelTest.kt`

### 3.8 `:app` (`app/src/main/java/com/nexo/filemanager/app/`) — Shell, DI & Services
- **Entry & Navigation**: `NexoApplication.kt`, `MainActivity.kt` (shell ~370 dòng), `NexoRoutes.kt` (`NexoRoute`), `MainAppShell.kt` (điều hướng 5 tab, SnackBar Undo tức thì), `MainAppNavChrome.kt` (`BadgedBox` tiến trình chạy nền, `AudioMiniPlayerBar` nổi, phím tắt desktop `Ctrl+A/C/X/V/Z/T/W/Tab/Esc/F`), `NexoMainViewModel.kt` (facade điều phối `StateFlow` & lifecycle ~1.462 dòng), `ui/GlobalOverlaysHost.kt`, `ui/MainPluginModalsHost.kt`, `onboarding/OnboardingScreen.kt`. Baseline profile: `app/src/main/baseline-prof.txt` khớp namespace `com/nexo/filemanager/app/**`.
- **Manual DI**: `di/NexoAppContainer.kt` — khởi tạo singleton/manager (`dispatchers`, `prefsRepo`, `orchestrator`, `storageRegistry`, `shizukuManager`, `cacheBudgetManager`, `cacheEngine`, `archiveManager`, `storageAnalyzer`, `appInventory`, `lanManager`, `database`, `journalStore`, `pluginRegistry`, `fileSystemRouter`), fallback fuzzy Search qua `NativeCore.fuzzyScoreBatch`, và `ViewModelProvider.Factory` cho `NexoMainViewModel` + 5 feature ViewModels.
- **Coordinators** (`coordinators/`): `ArchiveOperationsCoordinator.kt`, `CleanupAndJournalCoordinator.kt`, `DiagnosticsAndBenchmarkCoordinator.kt`, `VaultSecurityCoordinator.kt`, `BrowseModels.kt`, `BrowseNavigationCoordinator.kt`, `BrowseTabsAndDualPaneCoordinator.kt`, `FileSelectionAndShelfCoordinator.kt`, `FileMutationAndTrashCoordinator.kt`, `SearchAndStorageCoordinator.kt`, `NetworkAndWebServerCoordinator.kt`, `AppUpdateAndPreferencesCoordinator.kt`, `AppManagerAndMiniPlayerCoordinator.kt`, `IncomingIntentCoordinator.kt`.
- **Prefs, Security, Plugins, Runtime & Apps**:
  - `prefs/NexoPreferences.kt`, `prefs/CustomFontStorage.kt` (copy streaming giới hạn 15 MB vào `filesDir/custom_fonts/`, kiểm tra SFNT & `Typeface.createFromFile`, dọn file cũ), `prefs/NexoSecurityManager.kt` (`PBKDF2WithHmacSHA256` 100k vòng + tương thích ngược hash cũ), `security/SecurityLockUi.kt`
  - `plugins/BuiltInPlugins.kt`, `runtime/NexoRuntimeManager.kt`, `apps/AppManagerModal.kt`
- **Android Services & Process** (`app/src/main/AndroidManifest.xml`, đều có `onTimeout` cho `dataSync`):
  - `.TaskForegroundService`
  - `.WebServerService`
  - `.WifiTransferService`
  - `com.nexo.filemanager.fileaccess.ArchiveIsolationService` (`android:process=":archive"`)
  - Providers: `FileProvider` (`${applicationId}.fileprovider`), `rikka.shizuku.ShizukuProvider`
- **Tests**:
  - Unit/Robolectric: `AppSecurityAndIntentRegressionTest.kt`, `CustomFontInspectionTest.kt`, `ExampleUnitTest.kt`, `ExampleRobolectricTest.kt`, `GitHubAutoUpdaterRobolectricTest.kt`, `PluginSystemRobolectricTest.kt`, `TrashAndVaultFeatureTest.kt`, `WebServerEngineRobolectricTest.kt`.
  - Instrumented stub: `app/src/androidTest/.../ExampleInstrumentedTest.kt`.

### 3.9 `:benchmark` & `:baselineprofile`
- `:benchmark`: `SyntheticBenchmarkHarness.kt`; tests `ArchiveAndIndexBaselineBenchmarkTest.kt`, `Stress100kBenchmarkTest.kt`.
- `:baselineprofile`: `BaselineProfileGenerator.kt` (mở rộng multi-fling lên/xuống + tap `browse_scroll_to_top`), `StartupBenchmarks.kt`.

---

## 4. Luồng dữ liệu, luồng xử lý & CI/CD

### Threading & Concurrency
- **Main Thread**: Compose UI, thu thập `StateFlow` và tương tác nhẹ.
- **`Dispatchers.IO`**: Truy cập DB SQLite, SAF/Local/Shizuku/LAN, đọc/ghi file, `MediaPlayer` mini audio và tác vụ `CentralTaskOrchestrator`.
- **`Dispatchers.Default`**: Phân tích ngôn ngữ tự nhiên, quick filter & sắp xếp / chấm điểm fuzzy.
- **Native Worker Threads (`std::thread`)**: `tree_scanner.cpp` (quét cây song song), `dir_scanner.cpp` (`BatchStats` bất đồng bộ) và `hasher.cpp` (`computeHashBatch`, tối đa 4 thread) tách hoàn toàn khỏi `JNIEnv*`.

### CI/CD, Versioning & Scripts
- `.github/workflows/`: `ci-validate.yml`, `build-reusable.yml` (chạy unit/Robolectric/architecture test trước khi build APK phát hành), `release-beta.yml`, `release-stable.yml` (cùng `.github/WORKFLOW_LIFECYCLE.md`, `.github/workflow-version.json` `1.4.0`).
- `scripts/ci/build_php_android.sh`: Script biên dịch PHP CGI cho Android trên CI.
- `gradle/versioning.gradle.kts`: Đọc `version.json`, kiểm tra lịch sử và sinh `CHANGELOG.md` / `CHANGELOG_BETA.md`.
- Lệnh kiểm tra local chuẩn (không build APK):
  ```bash
  ./gradlew verifyModuleArchitecture validateVersionHistory
  ./gradlew :native:compileReleaseKotlin :native:testDebugUnitTest :index:testDebugUnitTest :fileaccess:testDebugUnitTest :app:testDebugUnitTest
  ```

---

## 5. Điểm lệch / ghi chú đồng bộ đã phát hiện trong repo
1. **Tài liệu cũ cần đồng bộ khi rảnh**:
   - `CONTEXT.md` còn ghi header `v3.1.0 / v3.2.0-beta.1` và `Kotlin 2.0+`, trong khi `version.json` hiện là `3.1.3 / 3.2.3-beta.1` và `libs.versions.toml` là Kotlin `2.4.21`.
   - `docs/performance.md` còn nhắc `Schema v2` và `JVM FNV-64`, trong khi code hiện tại là **SQLite Schema v3** và **XXH64**.
2. **Thư viện `.so` (`libnexo_native.so`)**: Có thể được GitHub Actions build và commit vào `native/src/main/jniLibs/arm64-v8a/` & `armeabi-v7a/` theo workflow CI; luôn kiểm tra hoặc dùng CI build `.so` khi thay đổi C++.
