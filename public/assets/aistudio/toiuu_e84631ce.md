# Nexo File — Đề xuất tối ưu (dựa trên source hiện tại + học từ Arke)

Phạm vi: offline, ưu tiên tốc độ, không có cloud.
Mỗi mục có 4 phần: **Arke làm gì**, **Nexo hiện đang thế nào** (đã đọc code, ghi rõ file), **Sửa ở đâu**, **Sửa thế nào**.

---

## 1. UI: tận dụng màn hình (đồng bộ lề, thu gọn header)

Vấn đề: mỗi màn tự đặt lề riêng (Browse 8/12dp, Search/Tasks/Home 16dp), top bar mặc định cao 64dp, tab Tệp chồng 4 tầng header (top bar, hàng tab, breadcrumb, hàng sắp xếp) chiếm khoảng 200dp, lề hàng file lệch (trái 20dp, phải 12dp).

Việc cần làm:

1. **Thêm token chung** trong `NexoSpacingTokens` (`designsystem/.../theme/NexoTheme.kt`): `screenHorizontal = 12.dp`, `compactBarHeight = 48.dp`.
2. **Top bar gọn:** thêm `expandedHeight = spacing.compactBarHeight` (hoặc `48.dp`) cho mọi `TopAppBar` ở `HomeScreen.kt`, `TasksScreen.kt`, `SettingsScreen.kt`, và cả hai `TopAppBar` trong `BrowseTopBarHost` (`BrowseScreenComponents.kt`, chế độ thường và chế độ đang chọn).
3. **Tab Tệp (`BrowseScreen.kt`):**
   - Hàng tab chỉ hiện khi `listState.tabs.size > 1` (hiện là `isNotEmpty()`); padding hàng này `horizontal = 8.dp, vertical = 2.dp`.
   - Hàng `ToolbarPill`: padding `horizontal = 8.dp, vertical = 2.dp`, khoảng cách giữa các pill 6dp.
   - `contentPadding` danh sách: `start/end = 4.dp, top = 2.dp, bottom = 84.dp`; lưới: `start/end = 8.dp, top = 6.dp, bottom = 84.dp`.
4. **Breadcrumb (`NexoBreadcrumbBar` trong `NexoFileItems.kt`):** padding `horizontal = 8.dp, vertical = 0.dp`; nút Home dùng `Modifier.size(36.dp)` thay cho `minimumInteractiveComponentSize()`.
5. **Hàng file (`NexoFileItems.kt`):** padding đầu hàng `spacing.xs` (8dp) thay cho `spacing.sm` (12dp), để lề trái và phải khớp nhau (12dp mỗi bên khi cộng với `contentPadding`).
6. **Home (`HomeScreen.kt`):** `contentPadding` ngang `spacing.screenHorizontal`; khoảng cách giữa các khối `spacing.sm`.
7. **Tasks (`TasksScreen.kt`):** hàng chip `horizontal = spacing.screenHorizontal, vertical = 2.dp`, khoảng cách chip 6dp; danh sách `horizontal = spacing.screenHorizontal, vertical = spacing.xs`, khoảng cách thẻ `spacing.xs`.
8. **Search (`SearchScreen.kt`):** padding trên của cột chính 4dp (đang 12dp); mọi lề ngang 16dp đổi thành 12dp (ô tìm kiếm, hàng chip phạm vi, hàng chip diễn giải, danh sách lịch sử); danh sách kết quả `horizontal = 4.dp, vertical = 2.dp`; khoảng cách giữa ô tìm và hàng chip 6dp.
9. **Các modal và sub-page** (`StorageAnalyzerModal`, `PluginCenterModal`, `WebServerModal`, `LanClientsModal`, `SettingsSubPages`, `SettingsDiagnosticsPages`): đổi lề ngang 16dp sang `screenHorizontal`.
10. **Tablet (`maxWidth >= 600dp`):** nội dung danh sách giới hạn `widthIn(max = 840.dp)` và căn giữa.
11. **Ẩn hàng sắp xếp khi cuộn xuống** ở Browse (`TopAppBarDefaults.enterAlwaysScrollBehavior()` + `nestedScroll`), hiện lại khi cuộn lên.
12. **Chế độ ngang:** thêm `WindowInsets.displayCutout` cho phần ngang để nội dung không dính tai thỏ.

Tiêu chí hoàn thành: header tab Tệp thấp hơn khoảng 60–70dp so với hiện tại; lề trái/phải của danh sách bằng nhau; Home, Browse, Search, Tasks cùng một lề ngang 12dp; không còn `16.dp` ngang rải rác trong các màn tab.

---

## 2. Học từ Arke và áp dụng vào Nexo

### 2.1. Xóa vào thùng rác nhanh, UI không chờ

- **Arke làm gì:** thư mục lớn vào Recycle Bin gần như tức thì (20.000 file khoảng 0,25 giây thay vì 40 giây) vì bỏ các bước kiểm tra từng file; UI không bị chặn.
- **Nexo hiện tại:**
  - `FileOperationsExecutor.moveToTrash()` đã dùng `renameTo` cho từng mục (nhanh, không phải chỗ nghẽn).
  - Nghẽn nằm ở `NexoMainViewModel.movePathsToTrash()` (khoảng dòng 1647): với mỗi file gọi `database.insertTrashEntry(...)`, mỗi lần là một giao dịch ghi riêng (`withWriteRecovery`). Chọn 2.000 file là 2.000 giao dịch.
  - Sau khi xóa, code gọi `loadDirectory(activeDir, forceDiskRefresh = true)` và chạy lại tìm kiếm nếu đang có truy vấn, nên giao diện phải đợi quét lại cả thư mục mới cập nhật.
- **Sửa ở đâu:** `NexoIndexDatabase.kt` (quanh `insertTrashEntry`, dòng 1888), `NexoMainViewModel.kt` (`movePathsToTrash`).
- **Sửa thế nào:**
  1. Thêm `insertTrashEntries(list)` chạy trong **một** giao dịch (`BEGIN ... COMMIT`, chuẩn bị statement một lần, bind lặp lại).
  2. Cập nhật lạc quan: ngay khi bấm xóa, loại các path đã chọn khỏi `_browseListRaw.entries` rồi mới chạy I/O ở nền; chỉ hoàn lại nếu `failedErrors` có mục.
  3. Bỏ `forceDiskRefresh = true` khi tất cả thành công (đã loại khỏi danh sách rồi, `FileObserver` sẽ đồng bộ); chỉ làm mới khi có lỗi.
  4. Chỉ chạy lại `executeSearch` khi màn Search đang hiển thị.
- **Kết quả mong đợi:** xóa nhiều file hiện danh sách mới ngay, thời gian tổng giảm theo số lượng file (giao dịch gộp giảm rất mạnh so với từng dòng).

### 2.2. Thư mục mạng: lỗi nhanh và hiện nội dung đã biết

- **Arke làm gì:** chia sẻ mạng "fail fast" khi máy chủ tắt và vẫn cho xem nội dung lần cuối đã biết.
- **Nexo hiện tại:**
  - `LanNetworkManager.kt`: OkHttp `connectTimeout` 10 giây, `readTimeout` 30 giây (dòng 38–40); FTP `connectTimeout` 10 giây, `defaultTimeout` 20 giây (dòng 156–157). Máy chủ tắt nghĩa là người dùng đợi tới 10 giây.
  - `isCachedData` chỉ được dùng cho thư mục cục bộ (`NexoMainViewModel.loadDirectory`); danh sách LAN không có cache.
- **Sửa ở đâu:** `LanNetworkManager.kt`, `LanClientsModal.kt`, `NexoMainViewModel.kt` (phần `_lanRawState`).
- **Sửa thế nào:**
  1. Thao tác liệt kê dùng timeout riêng, ngắn hơn: kết nối 4 giây, đọc 8 giây; tải file lớn vẫn giữ timeout dài.
  2. Lưu bản liệt kê thành công gần nhất theo khóa `serverId + path` (LRU trong bộ nhớ, tùy chọn ghi xuống bảng SQLite nhỏ).
  3. Khi lỗi/hết thời gian: hiện bản cache kèm nhãn "Ngoại tuyến · cập nhật lúc HH:mm" và nút Thử lại, thay vì màn hình lỗi trống.

### 2.3. Khay (Shelf): gom file từ nhiều thư mục

- **Arke làm gì:** "shelf" cho phép gom file từ nhiều thư mục, rồi thả vào một nơi.
- **Nexo hiện tại:** vùng chọn bị xóa mỗi khi đổi thư mục: `NexoMainViewModel.loadDirectory` có `if (prevPath != path) _browseSelectionState.value = BrowseSelectionState()` (khoảng dòng 1016). Muốn chuyển file từ nhiều thư mục phải làm từng lượt.
- **Sửa ở đâu:** `NexoMainViewModel.kt` (state mới), `BrowseStateModels.kt`, `BrowseScreenComponents.kt` (`BrowseBottomBarHost`), thêm một sheet nhỏ trong `feature-browse`.
- **Sửa thế nào:**
  1. Thêm `ShelfState(paths: LinkedHashSet<String>)` trong ViewModel, **không** bị xóa khi đổi thư mục.
  2. Mục "Thêm vào khay" trong thanh hành động khi đang chọn file; biểu tượng khay có số đếm trên top bar.
  3. Mở khay: danh sách file đã gom, nút Sao chép/Chuyển vào thư mục hiện tại, Nén, Chia sẻ, Xóa khỏi khay. Thực thi qua các tác vụ copy/move có sẵn trong orchestrator (không viết lại logic).
  4. Khi file trong khay không còn tồn tại thì tự bỏ khi mở khay.

### 2.4. Hàng đợi theo ổ lưu trữ và xác minh sau khi sao chép

- **Arke làm gì:** các tác vụ trên cùng một ổ xếp hàng, ổ khác nhau chạy song song; có tạm dừng; tùy chọn xác minh sau khi sao chép.
- **Nexo hiện tại:** `CentralTaskOrchestrator.kt` dùng semaphore toàn cục: `uiGate = Semaphore(4)`, `mutationGate = Semaphore(2)`, `backgroundGate = Semaphore(1)` (dòng 96–98), không phân biệt ổ. Tạm dừng/tiếp tục đã có. Có hàm băm nhanh trong `:native` nhưng chưa dùng để xác minh sau copy.
- **Sửa ở đâu:** `CentralTaskOrchestrator.kt`, `FileOperationsExecutor.kt`, `Settings` (một công tắc).
- **Sửa thế nào:**
  1. Thay `mutationGate` bằng `Map<volumeId, Semaphore(1)>`; tác vụ lấy khóa của ổ nguồn và ổ đích (theo thứ tự cố định để tránh deadlock). Bộ nhớ trong và thẻ SD sẽ chạy song song được.
  2. Thêm tùy chọn "Xác minh sau khi sao chép": so hash nguồn và đích bằng hasher native; lỗi thì đánh dấu tác vụ thất bại và không xóa nguồn khi là di chuyển giữa hai ổ.

### 2.5. Cú pháp lọc: nhận cả `;` giữa các giá trị

- **Arke làm gì:** `type:image;video`, `ext:pdf;docx` (kiểu Everything).
- **Nexo hiện tại:** `SearchQueryParser.kt` dòng 119–122: `ext:` chỉ tách bằng dấu phẩy. `type:` (dòng 115–118) truyền nguyên chuỗi vào `mapTypeToCategory(value)`, nên `type:image;video` không được tách.
- **Sửa thế nào:** tách bằng `[,;]` cho `ext:`, `type:`, `tag:`; `type:` nhận nhiều loại và thêm hết vào `categories`. Cập nhật `toCanonicalQuery()` và test trong `CoreSearchAndFormatTest.kt`. Sửa nhỏ, rủi ro thấp.

### 2.6. Gõ sai vẫn tìm ra (fuzzy)

- **Arke làm gì:** khớp mờ, gõ `rprt` ra `report`.
- **Nexo hiện tại:** `SearchQueryParser` có hàm tính vùng tô sáng theo dãy con ("Fuzzy subsequence match", dòng 271–283), nhưng việc **lọc** dựa trên FTS5 trigram, tức là khớp chuỗi con. `rprt` không phải chuỗi con của `report`, nên kiểu gõ thiếu chữ như `rprt` không khớp được.
- **Sửa ở đâu:** `NexoIndexDatabase.kt` (hàm tìm kiếm quanh dòng 1660), `NexoMainViewModel.executeSearch`.
- **Sửa thế nào:** khi truy vấn FTS trả ít kết quả (ví dụ dưới 5), chạy bước dự phòng: lấy tối đa N tên (ví dụ 20.000, giới hạn theo phạm vi tìm) rồi lọc bằng khớp dãy con trong Kotlin và xếp theo điểm (liên tiếp, đầu từ). Dùng lại logic dãy con đã có ở phần tô sáng. Chạy ở `Dispatchers.Default`, hủy được khi người dùng gõ tiếp.

### 2.7. Hoàn tác có Làm lại (Redo)

- **Arke làm gì:** Ctrl+Z / Ctrl+Y cho thao tác file.
- **Nexo hiện tại:** có Undo (`undoLastTrash`, `FileOpJournalStore` cho Copy/Move/Rename); tìm trong `app`, `core`, `index` không thấy Redo.
- **Sửa ở đâu:** `FileOpJournalStore.kt`, `CleanupAndJournalCoordinator.kt`, màn Tasks (Undo Journal viewer).
- **Sửa thế nào:** khi hoàn tác một mục, đánh dấu trạng thái `UNDONE` thay vì xóa; thêm nút "Làm lại" cho mục `UNDONE` (chạy lại thao tác gốc sau kiểm tra trước). Mục mới sau khi hoàn tác thì xóa các mục `UNDONE` phía sau, giống lịch sử Undo thông thường.

### 2.8. Xem nhanh bằng nhấn giữ (Quick Look)

- **Arke làm gì:** Space để xem nhanh ảnh, PDF, văn bản, markdown, archive mà không mở trình xem đầy đủ.
- **Nexo hiện tại:** có `RichFileViewerSheet.kt` (1.833 dòng) hỗ trợ nhiều loại file, nhưng mở là mở đầy đủ.
- **Sửa thế nào:** nhấn giữ vào icon/thumbnail hiện cửa sổ nhỏ (popup) chỉ đọc, tái dùng các pane có sẵn trong `RichFileViewerSheet` (ảnh, text, markdown, mục lục archive). Không thêm thư viện mới. Chạm ra ngoài để đóng, chạm vào để mở viewer đầy đủ.

### 2.9. Quy trình chất lượng

- **Arke làm gì:** lint nghiêm (cảnh báo là lỗi), kiểm dependency thừa, kiểm chính tả, quy tắc cấm cụ thể trong code, tài liệu đo hiệu năng có phương pháp và lệnh tự chạy lại.
- **Nexo hiện tại:** có `verifyModuleArchitecture`, CI chạy lint Android và test; **chưa có** Detekt/ktlint/Spotless trong các file build; benchmark nằm ẩn trong About, chưa có tài liệu đo.
- **Sửa thế nào:**
  1. Thêm Detekt (hoặc ktlint) vào CI cho các module, bắt đầu bằng `:core` với `warningsAsErrors`; dùng baseline cho code cũ để không chặn ngay.
  2. Thêm luật Compose (compose-rules) để bắt I/O hay tính toán nặng trong composable.
  3. Viết `docs/performance.md`: máy đo, điều kiện, số liệu trước/sau của từng tối ưu ở mục 2.1–2.6, cách chạy lại (benchmark hiện có trong About và module `:benchmark`).

---

## 3. Thứ tự đề xuất

| Thứ tự | Mục | Lý do |
|---|---|---|
| 1 | 2.5 (`;` trong bộ lọc) | Sửa vài dòng, rủi ro thấp |
| 2 | 2.1 (xóa nhanh, UI tức thì) | Người dùng thấy ngay, sửa tập trung hai file |
| 3 | 2.2 (LAN lỗi nhanh + cache) | Hết cảm giác treo khi máy chủ tắt |
| 4 | 2.3 (Khay) | Tính năng mới đáng giá nhất cho điện thoại |
| 5 | 2.6 (fuzzy), 2.7 (redo) | Hoàn thiện tìm kiếm và hoàn tác |
| 6 | 2.4, 2.8, 2.9 | Lớn hơn hoặc mang tính quy trình |
| Song song | Mục 1 (UI còn lại) | Nhỏ, làm dần |
