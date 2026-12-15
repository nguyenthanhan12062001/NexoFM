# NexoFM — Đánh giá kiến trúc & đề xuất nâng cấp

Ngày đánh giá: 2026-12-15 · Phiên bản xem xét: stable v2.19.0 / beta v2.20.0-beta.1

> **Phạm vi & giới hạn.** Số liệu về NexoFM lấy trực tiếp từ source trong file zip (đếm bằng lệnh, đọc code).
> Phần so sánh với **Material Files** (zhanghai/MaterialFiles) dựa trên hiểu biết của mình về kiến trúc upstream,
> **chưa đối chiếu lại code upstream hôm nay** — nếu "material file" bạn nói là thứ khác thì cho mình biết để chỉnh phần so sánh.
> Mình chưa build/chạy app, nên các đề xuất về hiệu năng là suy luận từ code, chưa đo.

---

## 1. Kết luận ngắn

NexoFM **không non kém ở mức tính năng** — nhiều thứ vượt Material Files: index SQLite FTS5, native C++ scanner, undo/redo journal,
archive chạy process riêng, benchmark 10k/100k, Shizuku, vault mã hóa. Phần đó làm tốt.

Chỗ "non" là **kiến trúc & kỷ luật kỹ thuật**: nhìn bên ngoài là 14 module, nhưng bên trong logic vẫn dồn vào `:app` và một God-ViewModel;
tầng truy cập file gắn chặt vào `String path` + `java.io.File`; không có DI, ít test cho tầng trên cùng, build chưa có convention/lint.
Những thứ đó là thứ phân biệt một dự án mà *một người có thể giữ trong đầu* với một dự án *có thể mở rộng nhiều backend và nhiều người cùng đóng góp*.

| Hạng mục | NexoFM hiện tại | Material Files (theo hiểu biết của mình) |
|---|---|---|
| Trừu tượng hóa filesystem | `String` path + `java.io.File`; gateway rẽ nhánh theo `content://` / Shizuku | `java.nio.file.Path` + `FileSystemProvider` cho mọi backend (local, archive, SFTP, SMB, root…) |
| Remote (FTP/SFTP/SMB/WebDAV) | API riêng (`LanNetworkManager`, `LanFileEntry`), không đi chung pipeline copy/move | Cùng một abstraction với local, thao tác copy/move dùng chung |
| Archive | Modal/sheet riêng (`ArchiveBrowserSheet`) | Archive là một filesystem, duyệt như thư mục |
| State/ViewModel | 1 ViewModel 3.839 dòng | ViewModel nhỏ theo màn hình |
| DI | Tự `new` thủ công trong ViewModel | Không dùng framework nặng nhưng tách rõ provider/singleton |
| Lỗi | ~426 `runCatching`/`catch` ở code chính | Exception có kiểu, hiển thị có chủ đích |

---

## 2. Số liệu đo được từ source

- ~48.000 dòng Kotlin, 14 module Gradle.
- `:app` ≈ 9.976 dòng trong khi 5 module `feature-*` cộng lại ≈ 16.800 dòng **chỉ là UI** (không có ViewModel nào ở đó).
- `NexoMainViewModel.kt`: **3.839 dòng**, 248 hàm thành viên (229 công khai), 19 `MutableStateFlow` khai báo và 35 `StateFlow` công khai, khởi tạo trực tiếp ~25 đối tượng (`FileAccessGateway`, `FileOperationsExecutor`, `ArchiveManager`, `NexoIndexDatabase`, `GitHubAutoUpdater`, `PluginRegistry`, …).
- `BrowseScreen` có 2 overload, mỗi cái ~80–90 tham số callback (dòng 120–212 và 306–383).
- File lớn: `NexoIndexDatabase` 2.385, `SettingsSubPages` 2.047, `RichFileViewerSheet` 1.833, `BrowseScreen` 1.335, `WebServerModal` 1.212, `MainActivity` 1.188.
- `java.io.File` xuất hiện ở 52 file; `java.nio.file` chỉ ở 14 file.
- `Dispatchers.IO/Default` gọi trực tiếp 136 chỗ; chỉ `CentralTaskOrchestrator` nhận dispatcher qua tham số.
- Test: 22 file, ~77 `@Test` (một phần là benchmark). **5 module `feature-*` không có thư mục test nào.** `NexoMainViewModel` không có test. `ExampleUnitTest` vẫn là `2 + 2`. `androidTest` chỉ có file mẫu.
- 29 file Kotlin còn nằm trong package `com.example` (namespace của `:app`), trong khi `applicationId` là `com.nexo.filemanager.an`.
- `SavedStateHandle` không được dùng ở đâu cả → trạng thái duyệt thư mục không có đường khôi phục sau khi hệ thống kill process (xem mục 3.6).

---

## 3. Vấn đề chính và đề xuất (xếp theo mức ưu tiên)

### P0 — Làm trước vì chặn mọi thứ khác

#### 3.1 Tách God-ViewModel và đưa logic về đúng module
**Vấn đề.** `NexoMainViewModel` vừa là DI container, vừa giữ state của Home/Browse/Search/Tasks/Settings/Vault/LAN/Plugin/Update, vừa chứa logic nghiệp vụ.
Hệ quả: khó test, khó review, mọi thay đổi đều đụng một file, và các module `feature-*` thực chất không độc lập (chúng chỉ nhận state + callback từ `:app`).

**Đề xuất.**
1. Mỗi `feature-*` có ViewModel riêng (`BrowseViewModel`, `SearchViewModel`, `TasksViewModel`, `SettingsViewModel`, `HomeViewModel`) + `UiState` + `UiEvent`/`Action` sealed interface, đặt **trong chính module đó**.
2. Dùng pattern `State + onAction(Action)` thay cho 80 callback: `BrowseScreen(state, onAction)`; `Action` là `sealed interface` (`NavigateTo(path)`, `ToggleSelect(id)`, `Delete`, …). Giảm chữ ký 80 tham số xuống 2–3, dễ preview và test.
3. Chuyển logic không thuộc UI (clipboard, conflict resolution, vault prompt, LAN cache, cleanup) thành **use case/repository** nhỏ trong `:core`/`:fileaccess`, ViewModel chỉ điều phối.
4. Làm theo từng bước, mỗi PR tách một màn hình: bắt đầu từ `Tasks` (đơn giản nhất, 685 dòng) làm mẫu, rồi `Search`, `Settings`, cuối cùng `Browse`.

**Tiêu chí xong:** không file ViewModel nào > ~600 dòng; `:app` chỉ còn shell (Activity, NavHost, Service, wiring DI).

#### 3.2 Thêm DI (có thể không cần Hilt)
**Vấn đề.** Mọi dependency được dựng bằng tay trong ViewModel, nên không thể thay bằng fake khi test, và thứ tự khởi tạo ngầm (ví dụ lambda `isShizukuEnabled = { appPrefs.value.useShizuku }` tham chiếu `appPrefs` khai báo phía sau).

**Đề xuất.** Chọn một trong hai:
- **Hilt/Dagger** (chuẩn Android, tích hợp ViewModel/WorkManager/Service); hoặc
- **Koin** hoặc **DI thủ công có kiểm soát** (`AppContainer` trong `Application`, các `ViewModelProvider.Factory`) nếu muốn tránh KSP/kapt thêm thời gian build. Dự án đã có KSP nên Hilt không quá nặng.

Quy tắc đi kèm: module `:fileaccess`, `:index` công khai **interface** (`FileRepository`, `IndexRepository`, `TrashRepository`…) và ẩn implementation (`internal`).

#### 3.3 Trừu tượng hóa filesystem — thay cho `String path` + `java.io.File`
**Vấn đề.** Đây là chỗ khác biệt lớn nhất với Material Files.
- `FileAccessGateway.listDirectory(pathOrUri: String)` rẽ nhánh bằng `startsWith("content://")`, rồi nhánh Shizuku, rồi `NativeCore.scanDirectory`.
- `FileOperationsExecutor` (copy/move/rename/trash) làm việc trên `java.io.File`, nên không áp dụng được cho SAF, Shizuku, archive hay remote.
- `LanNetworkManager` là một API **song song** (`downloadFile`/`uploadFile`/`LanFileEntry`) — không thể copy trực tiếp remote → remote, hay remote → SAF, mà phải qua tải về file tạm.
- Archive được xem qua một sheet riêng, không phải "thư mục".

Mỗi backend mới (Google Drive/WebDAV/root…) sẽ phải nhân bản code hiển thị, chọn, copy, undo, search.

**Đề xuất.** Thiết kế `NexoFileSystem` (trong `:core`, pure Kotlin):
```kotlin
@JvmInline value class FileRef(val uri: String)          // scheme://authority/path, ví dụ file:///…, saf:…, sftp://host/…, archive:…!/…
interface NexoFileSystem {
    val scheme: String
    val capabilities: Set<FsCapability>                  // Write, Rename, AtomicMove, RandomAccess, Symlink, Permissions…
    suspend fun list(dir: FileRef): Flow<FileEntry>      // stream, không build List 100k phần tử
    suspend fun stat(ref: FileRef): FileEntry
    suspend fun openRead(ref: FileRef, offset: Long = 0): Source
    suspend fun openWrite(ref: FileRef, append: Boolean = false): Sink
    suspend fun mkdir(ref: FileRef); suspend fun delete(ref: FileRef); suspend fun rename(from: FileRef, to: FileRef)
}
```
Các provider: `LocalNativeFs` (dùng `NativeCore`), `SafFs`, `ShizukuFs`, `ArchiveFs` (read-only, dùng `ArchiveTreeIndexer`), `SftpFs`, `SmbFs`, `FtpFs`, `WebDavFs`. Một `FileSystemRouter` chọn provider theo scheme.

Lợi ích: `FileOperationsExecutor` chỉ còn **một** thuật toán copy/move (stream + progress + conflict + verify-hash + journal), chạy được giữa mọi cặp backend; archive thành thư mục thật; Quick Look/viewer đọc qua `openRead` nên xem được file remote mà không tải toàn bộ.
Có thể chọn **dùng thẳng `java.nio.file`** (như Material Files) hoặc interface riêng như trên; với minSdk 26 `java.nio.file` dùng được, nhưng interface riêng + `okio` thường gọn hơn và dễ fake khi test. Mình nghiêng về interface riêng.

Lộ trình: (1) định nghĩa interface + `LocalNativeFs`/`SafFs` bọc code hiện có; (2) chuyển `FileAccessGateway` thành router; (3) chuyển `FileOperationsExecutor` sang `FileRef`; (4) đưa LAN vào làm provider; (5) archive thành provider.

> Ghi chú: `FileEntry.path` là `String` được dùng làm khóa trong index DB, journal, shelf, pinned. Cần quyết định format `FileRef` (string URI) **trước** để tránh migrate DB hai lần.

---

### P1 — Chất lượng & khả năng bảo trì

#### 3.4 Mô hình lỗi có kiểu
~426 `runCatching`/`catch` ở code chính; nhiều chỗ nuốt lỗi hoặc chỉ trả `Result<File>`. Người dùng thường chỉ thấy snackbar chung chung.
→ Tạo `sealed interface NexoError` (`PermissionDenied`, `NotFound`, `AlreadyExists`, `NoSpace`, `Network(cause)`, `AuthFailed`, `ArchiveEncrypted`, `Cancelled`…) trong `:core`; mọi API `suspend` trả `Either/Result<T, NexoError>` hoặc ném exception có kiểu; UI ánh xạ sang chuỗi i18n + hành động ("Cấp quyền", "Thử lại"). `CancellationException` tuyệt đối không được `runCatching` nuốt — nên rà soát toàn bộ chỗ dùng.

#### 3.5 Dispatcher & scope có thể tiêm
136 chỗ gọi `Dispatchers.IO/Default` trực tiếp → test phải chạy thật, khó kiểm soát thời gian.
→ `interface DispatcherProvider { io; default; main }` tiêm qua DI; trong test dùng `StandardTestDispatcher`. Tương tự, scope dài hạn (indexing, orchestrator) nhận `CoroutineScope` từ ngoài thay vì tự tạo `SupervisorJob`.

#### 3.6 Bảo toàn trạng thái & vòng đời
Không dùng `SavedStateHandle`; `AndroidViewModel` giữ `Application` context và tự dựng `localizedContext` để lấy chuỗi.
→ Dùng `SavedStateHandle` cho đường dẫn hiện tại, tab, selection, sort; ViewModel không gọi `getString` mà phát ra `UiText` (resId + args) để UI resolve — loại bỏ phụ thuộc `Context` trong ViewModel, dễ unit test (không cần Robolectric). Kiểm tra thêm: hàng đợi `CentralTaskOrchestrator` có persist qua process death không (mình chưa tìm thấy cơ chế lưu; `FileOpJournalStore` có journal nhưng đó là undo, không phải resume).

#### 3.7 Chiến lược test
Hiện tại test tập trung vào index/benchmark; phần UI/ViewModel/file-ops gần như không có.
→ (a) Test cho ViewModel mới bằng fake repository (JVM thuần, không Robolectric); (b) test hợp đồng (contract test) dùng chung cho mọi `NexoFileSystem` — một bộ test chạy với `LocalFs`, fake in-memory, và SFTP/SMB qua container trong CI; (c) test `copyOrMove` với conflict/cancel/hết dung lượng; (d) screenshot test (Paparazzi/Roborazzi) cho `designsystem` và vài màn hình chính; (e) bật **Kover** với ngưỡng tối thiểu theo module; (f) xóa `ExampleUnitTest`/`ExampleInstrumentedTest`, viết ít nhất một smoke test `androidTest` cho luồng duyệt → copy → undo.

#### 3.8 Dọn residue của template AI Studio
- Package `com.example` → `com.nexo.filemanager.app` (namespace + 29 file). Giữ nguyên `applicationId` để không phá bản cài hiện có; đổi `namespace` không ảnh hưởng người dùng.
- Xóa `.aistudio/`, `public/assets/aistudio/`, comment "Do not remove … AI Studio" trong `app/build.gradle.kts` khi không còn cần.
- Đường dẫn cứng `/home/appuser/.m2/...` trong `testOptions` → đưa vào `gradle.properties`/biến môi trường.
- `debug.keystore` mật khẩu `android` nằm trong build file: chấp nhận được cho debug, nhưng nên tách ra file không commit.

---

### P2 — Build, CI, phụ thuộc

#### 3.9 Convention plugins (`build-logic/`)
14 module lặp lại cấu hình Android/Kotlin/Compose/test. → Tạo `build-logic` với `nexo.android.library`, `nexo.android.feature`, `nexo.jvm.library`; áp `compileSdk/minSdk/jvmTarget/composeCompiler` một chỗ. Giảm sai lệch giữa module và rút ngắn mỗi `build.gradle.kts` còn vài dòng.

#### 3.10 Kiểm tra kiến trúc bằng công cụ thay cho regex
`verifyModuleArchitecture` hiện đọc text của `build.gradle.kts` và grep `import android.`. Nó bắt được lỗi cơ bản nhưng:
- không phát hiện phụ thuộc sai chiều bằng cách khác (ví dụ `:index` phụ thuộc `:fileaccess`, và `:fileaccess` phụ thuộc `:orchestrator` — tầng "data" đang phụ thuộc ngang nhau);
- không kiểm tra import giữa các feature, hay `internal` visibility.
→ Dùng **Konsist** (hoặc test dựa trên `ArchUnit`) để viết luật dạng test: "feature-* chỉ được phụ thuộc `:core`, `:designsystem`", "`:core` không import `android.*`", "chỉ `:app` được thấy implementation của repository". Đồng thời thêm module `:domain`/`:data` rõ ràng nếu `:core` phình ra.

#### 3.11 Lint/format/static analysis
Hiện chỉ có `:app:lintDebug`. → Thêm **ktlint/Spotless** (format thống nhất), **detekt** (ngưỡng độ dài hàm/file — sẽ tự bắt các file 2.000+ dòng và hàm 80 tham số), chạy lint cho mọi module (không chỉ `:app`), và `dependencyGuard`/`dependency-analysis-gradle-plugin` để dọn `implementation` thừa (`:app` đang khai báo nhiều thư viện mà các module khác đã dùng).

#### 3.12 Phụ thuộc cũ
- `okhttp 4.10.0` (có bản 4.12.x vá lỗi); `commons-compress`, `jsch`, `smbj`, `junrar` cần rà CVE định kỳ (bật Dependabot/Renovate).
- `coil 2.7.0` → cân nhắc Coil 3 (multiplatform, API mới) khi `NexoMediaThumbFetcher`/`AppIconFetcher` ổn định.
- Lifecycle/navigation còn ở dòng 2.8.x trong khi Compose BOM 2025.11 — nên nâng đồng bộ.
- Đảm bảo `libs.versions.toml` dùng `[bundles]` cho nhóm lặp lại.
(Số phiên bản mình đọc từ `libs.versions.toml`; chưa kiểm tra bản mới nhất hôm nay — hãy chạy Renovate/`dependencyUpdates` để xác nhận.)

#### 3.13 Binary được commit & tái lập build
`native/src/main/jniLibs/*/libnexo_native.so` (~660 KB) và `php-runtime.stamp` được commit; CI có bước "đồng bộ `.so`". → Build native bằng CMake/NDK ngay trong pipeline (`externalNativeBuild`) và **không commit `.so`**; hoặc nếu bắt buộc commit, lưu checksum + kiểm bằng CI để bảo đảm khớp với `cpp/`. Cũng cho PHP runtime: publish thành artifact có phiên bản.

---

### P3 — Sản phẩm & kiến trúc dài hạn

#### 3.14 Tách tính năng "nặng" thành module tùy chọn
Web server + PHP CGI 8.3, Wi-Fi transfer, LAN clients là phần mở rộng bề mặt tấn công và kích thước APK so với một file manager. Hệ thống plugin hiện chỉ bật/tắt lúc chạy (`BuiltInPlugins`).
→ Chuyển sang **dynamic feature module** (Play Feature Delivery) hoặc APK riêng cho `:plugin-webserver` / `:plugin-php`; giao tiếp qua interface trong `:core`. Giữ plugin bật/tắt mặc định **tắt** cho tính năng mở cổng mạng.

#### 3.15 Tách tài nguyên
- Font `plus_jakarta_sans.ttf` và `jetbrains_mono.ttf` **trùng byte-by-byte** ở `app/res/font` và `designsystem/res/font` → giữ một bản ở `designsystem`.
- Toàn bộ chuỗi (9 locale) nằm trong `designsystem`, kể cả chuỗi riêng từng feature → chuyển chuỗi về module sở hữu; `designsystem` chỉ giữ chuỗi dùng chung. Cân nhắc Weblate/Crowdin cho cộng đồng dịch.

#### 3.16 Chia nhỏ file khổng lồ
`NexoIndexDatabase` (2.385) → tách `Schema`/`Migrations`/`EntriesDao`/`FtsDao`/`TrashDao`/`PrefsDao`; thêm migration test cho từng bước `user_version`. `SettingsSubPages`, `RichFileViewerSheet` → mỗi trang/loại viewer một file. Đặt luật detekt để không tái phát.

#### 3.17 Tuân thủ & phát hành
`MANAGE_EXTERNAL_STORAGE`, `REQUEST_INSTALL_PACKAGES`, FGS `dataSync`, tự cập nhật qua GitHub: giữ `docs/skills/play-policy.md` làm checklist, nhưng nên tách **hai flavor** (`play` bỏ auto-updater/web server/install-packages; `github` đầy đủ) để một codebase đáp ứng cả hai kênh phân phối.

---

## 4. Lộ trình gợi ý

| Giai đoạn | Việc | Ước lượng* | Rủi ro |
|---|---|---|---|
| 0 — nền móng (1–2 tuần) | Đổi package, dọn residue, ktlint+detekt, convention plugins, Kover, DispatcherProvider | thấp | thấp |
| 1 — tách ViewModel (3–5 tuần) | DI; `Tasks` → `Search` → `Settings` → `Home` → `Browse`; State+Action | trung bình | trung bình (hồi quy UI) |
| 2 — filesystem abstraction (4–8 tuần) | `FileRef` + `NexoFileSystem`, Local/SAF/Shizuku, router, chuyển file-ops, contract tests | **cao** | cao (migrate khóa path trong DB) |
| 3 — hợp nhất remote & archive (3–5 tuần) | LAN → provider, archive → provider, copy chéo backend | trung bình | trung bình |
| 4 — chuẩn hóa lỗi & test (liên tục) | `NexoError`, screenshot/instrumented test, Konsist | thấp | thấp |
| 5 — tách module tùy chọn (2–4 tuần) | dynamic feature/flavor cho web server, PHP | trung bình | trung bình |

\* Ước lượng thô cho một lập trình viên làm part-time, chưa tính thời gian review/QA.

**Thứ tự quan trọng:** làm giai đoạn 2 *sau* giai đoạn 1, vì ViewModel nhỏ mới có chỗ để gắn `FileRef`; nhưng **chốt định dạng `FileRef` ngay từ giai đoạn 0–1** để mọi bảng DB mới đã dùng nó.

---

## 5. Những thứ nên giữ nguyên (đừng "làm lại cho giống người khác")

- Index SQLite normalized v2 + FTS5 trigram và native scanner — lợi thế thật so với Material Files.
- `CentralTaskOrchestrator` (hàng đợi theo volume, khóa có thứ tự chống deadlock) — chỉ cần thêm persist/resume.
- Archive chạy process riêng (`:archive`) qua AIDL — thiết kế tốt về cô lập lỗi; giữ khi chuyển thành `ArchiveFs`.
- Undo/Redo journal với kiểm tra hash trước khi xóa nguồn.
- Bộ benchmark + `docs/performance.md` — hiếm thấy ở dự án cùng quy mô.
- Kiểm tra version/workflow bằng CI.

## 6. Câu hỏi cần bạn quyết định

1. Có định hỗ trợ cloud (Drive/OneDrive) hoặc root ở roadmap không? Nếu có, mục 3.3 nên làm sớm hơn.
2. Dùng Hilt hay DI thủ công/Koin? (ảnh hưởng thời gian build và cách test)
3. Chấp nhận đổi `namespace` (`com.example` → package mới) ngay bây giờ chứ? Không ảnh hưởng người dùng nhưng sẽ tạo diff lớn.
4. Có muốn phát hành lên Google Play không? Nếu có, mục 3.17 (flavor) trở thành P1.

---

## 7. Bổ sung: module `:designsystem`

Đây là module **tốt nhất** trong dự án về mặt tổ chức, nên chỉ cần chỉnh nhỏ.

**Điểm tốt (giữ):** token qua `CompositionLocal` (`LocalNexoSpacing`, `LocalNexoSurfaces`, `LocalNexoCategories`, `LocalReducedMotion`), hỗ trợ Material You dynamic color, chế độ AMOLED, tôn trọng reduced-motion, kích thước chạm tối thiểu 48dp, có scrollbar tùy biến. Làm tốt hơn nhiều dự án cùng cỡ.

**Vấn đề và đề xuất:**
1. **Font có thể bị giả đậm.** `PlusJakartaSans` đăng ký 4 trọng số (Normal/Medium/SemiBold/Bold) nhưng cùng trỏ vào một file `plus_jakarta_sans.ttf` (29 KB) mà mình kiểm tra **không phải variable font** (không có bảng `fvar`). Khi đó Android tự tổng hợp (faux bold), Medium và SemiBold hầu như không khác Normal. → Dùng bản variable font hoặc thêm đủ file tĩnh theo từng trọng số (`Font(R.font.x, weight, variationSettings = …)` cho variable). `jetbrains_mono.ttf` (57 KB) cũng nên kiểm tra tương tự.
2. **Logic tải dữ liệu nằm trong design system.** `ThumbnailLoader.kt` (458 dòng) và `AppIconFetcher.kt` (215 dòng) là Coil fetcher/keyer, phụ thuộc `:core` — đây là hạ tầng media, không phải thành phần thiết kế. → Chuyển sang module `:media` (hoặc `:fileaccess`), để `:designsystem` chỉ chứa theme + component thuần UI và không cần `:core`.
3. **Chuỗi i18n nằm ở đây** (820 mục `<string>` × 9 locale) kể cả chuỗi riêng từng màn hình — trùng với mục 3.15. Chuyển về module sở hữu.
4. **Màu hard-code ngoài theme:** ~21 chỗ `Color(0x…)` trong `feature-*`/`app` (ngoài thư mục `theme/`). → Đưa thành token (`NexoSurfaceTokens`/`NexoCategoryPalette`) để đổi giao diện ở một nơi và kiểm tra tương phản.
5. **Chưa có tài liệu/kiểm thử cho component.** Chỉ 5 `@Preview` trong `:designsystem`, 5 trong tất cả `feature-*`. → Thêm một "catalog" màn hình preview cho mọi component (light/dark/AMOLED, font 200%, RTL) và screenshot test (Roborazzi/Paparazzi) — rất hợp với module này vì không cần ViewModel.
6. **`NexoFileItems.kt` 789 dòng** gom nhiều component (hàng danh sách, lưới, cột, chọn nhiều…). → Tách theo component, mỗi file một thứ, kèm preview.
7. **Tham số `toolbarColor: String` / `folderColor: String = "Default"`** trong `NexoTheme` là "stringly-typed". → Đổi sang `enum`/`sealed interface AccentChoice` để compiler kiểm tra.

---

## 8. Bổ sung: chỗ nào nên chuyển sang C++ để tăng tốc

> **Cách đọc.** Mình xếp theo *bằng chứng* trong code và `docs/performance.md`, không theo cảm tính "C++ thì nhanh".
> Mức tăng tốc ghi bên dưới là **ước lượng từ phân tích, chưa đo trên thiết bị**; mỗi mục có bước "đo trước" để xác nhận trước khi viết C++.
> Nguyên tắc chung: JNI có chi phí mỗi lần gọi, nên chỉ đáng khi (a) vòng lặp nóng chạy hàng chục nghìn lần, hoặc (b) đổi được thuật toán/thư viện.
> Luôn gọi **theo lô** (một lần JNI cho cả danh sách, truyền qua `DirectByteBuffer`) — đúng mẫu `scanDirectoryToBuffer` đã dùng, hãy giữ mẫu này.

### 8.0 Hiện trạng native (để biết đang đứng đâu)

- Đã có trong `libnexo_native.so`: quét thư mục (`dir_scanner.cpp`), quét cây đa luồng (`tree_scanner.cpp`, được `#include` thẳng vào `nexo_native.cpp`), `fastHash64` / `headTailHash64`, `isLikelyBinary`, `computeRecursiveStats`, `getPosixMode`. Tổng ~1.080 dòng C++. Mỗi hàm đều có bản dự phòng JVM — thiết kế tốt.
- `NativeCore.listArchiveEntries` / `extractSingleEntry` **tên gọi là native nhưng thực tế dùng `java.util.zip`**, và không có nơi nào gọi chúng → mã chết gây hiểu nhầm. Xóa hoặc thực sự làm native (mục 8.4).
- Con số `fastHash64 = 221–373 MB/s` trong `docs/performance.md` được đo ở **JVM unit test với đường dự phòng FNV-64 bằng Kotlin** (chính tài liệu ghi vậy), tức không phản ánh bản C++ trên máy thật. Cần đo lại trên thiết bị trước khi quyết định (xem 8.2).

### 8.1 Ưu tiên cao — có bằng chứng chậm và đổi được thuật toán

**A. Fuzzy subsequence fallback (tìm kiếm mờ)** — `SearchQueryParser.fuzzySubsequenceScore`
- Bằng chứng: **240 ms (10k) và 2.339 ms (100k)** cho 20k ứng viên, chạy trên `Dispatchers.Default`. 2,3 giây là độ trễ người dùng thấy rõ khi FTS trả ít hơn 5 kết quả.
- Nguyên nhân thấy ngay trong code: mỗi ứng viên gọi `candidate.lowercase(Locale.ROOT)` (cấp phát chuỗi mới), mỗi ký tự dùng `indexOf(ch, ci)` trên `String`, cộng `isLetterOrDigit`/`isUpperCase` theo từng ký tự. Hai bộ số 10k vs 100k chênh ~10 lần cho cùng 20k ứng viên — nên profile xem phần chênh đến từ đâu (độ dài đường dẫn? truy vấn `queryFuzzyCandidates`?).
- Cách làm theo 2 bước:
  1. **Trước khi viết C++**: lưu sẵn cột `name_lower` trong DB, chấm điểm trên `CharArray`/không cấp phát. Thường đủ giảm vài lần.
  2. **Nếu vẫn chậm**: `nativeFuzzyScoreBatch(namesBuffer: ByteBuffer, offsets: IntArray, terms: Array<String>, out: IntArray)`; xử lý UTF-8 theo byte cho ASCII, rơi về codepoint cho phần còn lại; có thể chia luồng. Kỳ vọng nhanh hơn Kotlin hiện tại rất nhiều lần (ước lượng 10–50×), đưa 100k về dưới ~100 ms.
- Rủi ro: tiếng Việt có dấu. Cần test tương đương điểm số giữa bản Kotlin và C++ (kể cả chuẩn hóa "đ", dấu). Giữ bản Kotlin làm oracle trong test.

**B. Băm file: thay FNV-1a bằng xxHash3 (hoặc XXH64) + đọc tối ưu** — `hasher.cpp`
- Bằng chứng: FNV-1a xử lý từng byte với phép nhân phụ thuộc chuỗi → thường dưới ~1 GB/s trên một lõi ARM hiện đại; xxHash3 dùng NEON và thường nhanh hơn nhiều lần. Dùng ở 7 chỗ (`fastHash64`), nặng nhất là **xác minh sau copy** (đọc lại *cả nguồn và đích*) và trình tìm trùng lặp.
- Cải tiến kèm theo: thay `fopen/fread` (stdio có thêm một lớp đệm) bằng `open` + `read`/`pread` với buffer 256 KB–1 MB, `posix_fadvise(SEQUENTIAL)`; băm nguồn và đích **song song 2 luồng** khi xác minh.
- Lưu ý tương thích: đổi thuật toán làm đổi giá trị hash. Giá trị hash hiện không được lưu lâu dài? — cần kiểm `FileOpJournalStore`/DB trước; nếu có lưu thì thêm cột phiên bản thuật toán.
- Đo trước: benchmark native trên máy thật (cùng payload 8/16 MB, và 1 GB) để có baseline thật.

**C. Trình tìm file trùng lặp — băm theo lô, song song** — `StorageAnalyzerEngine.findDuplicateGroups`
- Hiện tại: vòng `for` tuần tự, mỗi file một lần JNI (`headTailHash64`, rồi `fastHash64`), `yield()` sau từng file. Một luồng duy nhất nên chỉ dùng một phần băng thông UFS/NVMe.
- Làm: `nativeHashBatch(paths: Array<String>, mode, threads): LongArray` (thread pool 3–4 luồng, hủy được qua cờ atomic), kết hợp B. Giữ phần gom nhóm theo size và logic nhóm ở Kotlin.
- Kỳ vọng: tăng tốc theo số luồng cho thiết bị flash nhanh (ước lượng 2–3×), ít phụ thuộc vào đĩa chậm/thẻ SD.

### 8.2 Ưu tiên trung bình — thử cách rẻ hơn trước, native nếu thắng

**D. Sao chép file (copy/move liên volume)** — `FileOperationsExecutor.copyRecursive`
- Hiện: vòng `read`/`write` với buffer 64 KB qua `FileInputStream`/`FileOutputStream`.
- Thứ tự thử: (1) tăng buffer 256 KB–1 MB; (2) `FileChannel.transferTo` (nhiều bản Android dùng `sendfile` bên dưới); (3) native `copy_file_range`/`sendfile` qua JNI, trong đó hỗ trợ hủy giữa chừng và báo tiến độ theo khối. `copy_file_range` có sẵn trong libc từ API 34 (trước đó phải gọi syscall — mình chưa kiểm tra chắc, cần xác nhận khi làm).
- Cảnh báo thực tế: `/storage/emulated/0` đi qua lớp FUSE; cách offload trong kernel có thể không mang lại lợi ích lớn như trên ext4 thuần. **Bắt buộc đo** trước khi giữ native. Lợi ích chắc chắn nhất là giảm sao chép bộ nhớ và áp lực GC chứ chưa chắc là thông lượng.
- Cùng chỗ này: tách "ghi progress + hủy + journal" khỏi "vòng đọc ghi" để một hàm native thay thế được mà không đụng logic.

**E. Duyệt cây trong `CleanupScanner`** — `walk()` đệ quy bằng `java.io.File.listFiles()`
- Không cần viết C++ mới: **dùng lại** `NativeCore.scanTreeToChannel` / `computeRecursiveStats` đã có (đường quét `fstatat` đa luồng). `listFiles()` tạo một đối tượng `File` cho mỗi mục và gọi `stat` nhiều lần.
- Đây là việc "nối dây" rẻ nhất trong cả danh sách; kiểm tra thêm các nơi khác còn dùng `File.walk`/`listFiles` cho thư mục lớn (`FolderDiffDialog`, kích thước thư mục `folderSizeJob`).

**F. Sắp xếp danh sách lớn** — `NexoMainViewModel.sortEntries`
- Hiện: `sortedWith` + `compareTo(ignoreCase = true)` trên từng cặp (so sánh từng ký tự có đổi hoa/thường).
- Đề xuất: tính khóa sắp xếp một lần (tên đã lowercase / khóa tự nhiên) rồi sort theo khóa; **đây là chỗ nên sửa bằng Kotlin trước**. Chỉ cân nhắc native (sort chỉ số trên mảng khóa trong buffer) nếu đo thấy > ~50 ms ở 100k mục trên máy trung bình.
- Cộng thêm một thay đổi chức năng đáng làm: **natural sort** ("file2" trước "file10") — hiện chỉ so sánh chuỗi thường, người dùng file manager thường mong sắp xếp tự nhiên như Material Files.

**G. Giải nén/nén lưu trữ bằng libarchive + liblzma (NDK)** — `ArchiveManager` (1.060 dòng)
- Hiện: `commons-compress` (XZ, 7z, tar, bzip2 thuần Java), `zip4j`, `junrar` — dung lượng phụ thuộc lớn, và XZ/7z thuần Java thường chậm hơn bản native đáng kể.
- Material Files dùng libarchive qua JNI để đọc nhiều định dạng. Với Nexo có thêm lợi thế đặc biệt: **archive đã chạy trong process `:archive` cô lập** (`ArchiveIsolationService`), nên lỗi bộ nhớ trong thư viện native không làm sập UI — rủi ro lớn nhất của việc đưa code giải nén C/C++ vào ứng dụng đã được giảm sẵn.
- Phạm vi gợi ý: **đọc/liệt kê/giải nén** `tar.*`, `7z`, `xz`, `bz2`, `zst`, `iso`, `cab`… qua libarchive; giữ `zip4j` cho tạo ZIP có mã hóa AES; giữ `junrar` hoặc dùng UnRAR chỉ khi giấy phép phù hợp (`junrar` ghi nhãn "LGPL / UnRAR Restriction" trong dự án).
- Chi phí: tăng kích thước APK (ước lượng vài trăm KB đến ~1–2 MB mỗi ABI, chưa đo), thêm pipeline build thư viện bên thứ ba cho NDK (liên quan mục 3.13), cần fuzz/ASan.
- Cách đánh giá nhanh: đo giải nén cùng một `.tar.xz` và `.7z` ~200 MB bằng bản hiện tại trước, rồi làm prototype libarchive trong process `:archive`. Nếu nhanh hơn rõ rệt hoặc cho phép bỏ 2 thư viện Java, mới triển khai đầy đủ.
- Dọn mã chết (`listArchiveEntries`, `extractSingleEntry` ở 8.0) khi làm mục này.

### 8.3 Ưu tiên thấp / không nên chuyển

| Thành phần | Lý do không chuyển sang C++ |
|---|---|
| Checksum MD5/SHA-1/SHA-256 (`PowerFileTools.computeChecksums`) | `MessageDigest` trên Android thường đã chạy qua cài đặt native (OpenSSL/BoringSSL). Cải thiện đáng giá hơn: **đọc file một lần** (đang làm đúng) và buffer lớn hơn 64 KB, chạy 3 hàm băm trên các luồng khác nhau nếu file rất lớn. Mình chưa đo nên coi đây là nhận định chưa kiểm chứng. |
| Mã hóa `.nxvault` AES-256-GCM | Dùng JCA/Conscrypt, đã tăng tốc phần cứng. Viết lại bằng C++ dễ **giảm** an toàn. Chỉ xem lại số vòng lặp PBKDF2 nếu mở vault bị chậm. |
| Truy vấn SQLite chậm (mở trang đầu 375 ms ở 100k, `OFFSET 50k` 614 ms, đổi sắp xếp 651 ms, insert hàng loạt 1,17 s) | Đây là vấn đề **chỉ mục/truy vấn SQL**, không phải ngôn ngữ. Dùng keyset pagination thay `OFFSET`, kiểm `EXPLAIN QUERY PLAN`, chỉ mục phủ cho từng kiểu sắp xếp, đặt `PRAGMA` hợp lý. C++ không giúp được gì ở đây. |
| Thumbnail / giải mã ảnh / WebP | `ImageDecoder`, `Bitmap.compress` đã là native. Tối ưu nằm ở kích thước mẫu, cache, hủy tải khi cuộn. |
| `ArchiveTreeIndexer` | Đã 0,003–0,093 ms; không còn gì để lấy. |
| Web server, LAN client | Chặn bởi mạng, không phải CPU. |
| `FileClassifier` (phân loại theo đuôi), định dạng hex dump, batch rename preview | Chi phí rất nhỏ; JNI còn đắt hơn phần việc. |

### 8.4 Việc nền tảng phải làm cùng (nếu mở rộng native)

1. **Thêm bộ benchmark native trên thiết bị** (macrobenchmark hoặc nút Diagnostics có sẵn) cho từng mục A–G; hiện tài liệu hiệu năng đo trên JVM nên dễ gây hiểu lầm.
2. **Bảo đảm tương đương bản dự phòng JVM**: mỗi hàm native mới có test so khớp kết quả với bản Kotlin trên bộ dữ liệu tổng hợp (đã có mẫu `NativeCoreTreeScanTest`).
3. **An toàn bộ nhớ**: build thử với ASan/UBSan trên thiết bị debug, fuzz các hàm nhận dữ liệu từ file không tin cậy (đặc biệt phần archive ở G).
4. **Cấu trúc source native**: `tree_scanner.cpp` đang được `#include` trực tiếp vào `nexo_native.cpp` nên không có trong danh sách `add_library` — chạy được nhưng dễ gây nhầm; chuyển sang header/biên dịch riêng và liệt kê trong `CMakeLists.txt` khi thêm file mới.
5. **Không commit `.so`** (mục 3.13): khi native mở rộng, file `.so` đã commit rất dễ lệch với `cpp/`; nếu `build.gradle.kts` phát hiện có NDK thì nó bỏ qua `jniLibs` sẵn, nên hai nguồn có thể cho hành vi khác nhau giữa máy dev và CI.
6. **Chỉ áp dụng cho `LocalNativeFs`**: sau khi có `NexoFileSystem` (mục 3.3), các tối ưu native chỉ dành cho provider cục bộ; SAF/SFTP/SMB vẫn đi đường stream chung.

### 8.5 Thứ tự đề xuất

| Thứ tự | Việc | Kiểu | Công sức (thô) | Rủi ro |
|---|---|---|---|---|
| 1 | E: dùng native scanner cho `CleanupScanner` | nối dây có sẵn | thấp | thấp |
| 2 | Đo native trên máy thật + sửa tài liệu hiệu năng | đo | thấp | thấp |
| 3 | A bước 1: tối ưu fuzzy bằng Kotlin (cột `name_lower`, không cấp phát) | Kotlin | thấp | thấp |
| 4 | B + C: xxHash3, đọc `pread`, băm theo lô đa luồng | C++ | trung bình | thấp–trung bình (đổi giá trị hash) |
| 5 | A bước 2: fuzzy native theo lô | C++ | trung bình | trung bình (tiếng Việt) |
| 6 | D: đo `transferTo`/`copy_file_range` | thử nghiệm | trung bình | trung bình |
| 7 | G: prototype libarchive trong process `:archive` | C++/NDK | cao | trung bình–cao (kích thước APK, giấy phép) |
| — | F, SQL: sửa bằng Kotlin/SQL, không dùng C++ | Kotlin/SQL | thấp–trung bình | thấp |
