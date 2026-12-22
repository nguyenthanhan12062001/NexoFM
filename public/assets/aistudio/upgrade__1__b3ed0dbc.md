# Đề xuất nâng cấp Giao diện (UI), Trải nghiệm người dùng (UX) & Thao tác tương tác cho Nexo File (`NexoFM 3.1.2`)

> Tài liệu tổng hợp từ quá trình phân tích kiến trúc và mã nguồn `NexoFM-3.1.2` (`app`, `designsystem`, `native`, `feature-home`, `feature-browse`, `feature-search`, `feature-tasks`, `feature-settings`), đối chiếu với chuẩn tương tác của các ứng dụng quản lý tệp phổ biến trên Android (Solid Explorer, MiXplorer, Material Files, Files by Google, CX File Explorer).

---

## 1. Đánh giá nhanh hiện trạng

### Điểm mạnh sẵn có
- Kiến trúc **Multi-module Jetpack Compose Material 3** rõ ràng, tách biệt tốt giữa `:core`, `:native`, `:fileaccess`, `:index`, `:orchestrator`, `:designsystem` và các module `feature-*`.
- Tối ưu hiệu năng rất tốt: collapsible overlay toolbar không gây re-measure danh sách, `NexoVerticalScrollbar` zero-recomposition có bubble section, thumbnail prefetching theo tốc độ cuộn, incremental metadata formatting trên `Dispatchers.Default`.
- Hệ sinh thái tính năng phong phú: **Shelf** (kệ tạm đa thư mục), **Quick Look**, **Dual-Pane**, **Native C++17** scanner/hasher, **Isolated `:archive` process**, **Undo/Redo Journal** (`FileOpJournalStore`), **Safe Vault / `.nxvault`**, **Web Server + PHP 8.3 CGI**.

### Khoảng trống cần nâng cấp
- Thao tác chạm/vuốt/kéo trực tiếp trên từng item còn ít (phần lớn phụ thuộc vào nhấn giữ `onLongClick` và menu 3 chấm `MoreVert`).
- Chế độ **Dual-Pane**, **Tabs**, **Home** và **Archive** chưa tận dụng hết cử chỉ vuốt, kéo-thả hoặc thao tác một tay.
- Thiếu một số phản hồi tức thì (tổng dung lượng đang chọn, Snackbar Undo ngay tại màn hình Browse, badge tiến độ tác vụ trên thanh điều hướng, lọc nhanh tại chỗ).

---

## 2. Đề xuất nâng cấp Thao tác & Cử chỉ (Interactions & Gestures)

### 2.1. Chạm vào Icon/Thumbnail bên trái để chọn nhanh (Tap-Icon to Select)
- **Hiện trạng (`designsystem/.../NexoFileItems.kt` — `NexoFileRow`):** Vùng icon/thumbnail chỉ cho phép chạm để chọn khi *đã* ở trong `isSelectionMode`. Ở trạng thái bình thường, người dùng bắt buộc phải nhấn giữ (`onLongClick`) mới vào được chế độ chọn.
- **Đề xuất:** Học theo **Material Files / Files by Google**: chạm trực tiếp vào vùng icon/thumbnail bên trái sẽ bật/tắt chọn ngay lập tức (rất thuận tiện khi dùng một tay), còn chạm vào phần tên/thân hàng vẫn mở file hoặc thư mục bình thường. Giữ nguyên thao tác nhấn giữ thumbnail để mở Quick Look.

### 2.2. Kéo để chọn hàng loạt (Drag-to-Select)
- **Hiện trạng (`feature-browse/.../BrowseScreenComponents.kt`):** Để chọn nhiều mục liên tiếp, người dùng phải chọn 2 mục đầu–cuối rồi bấm nút `RangeSelect` trên TopBar.
- **Đề xuất:** Hỗ trợ nhấn giữ một mục (hoặc chạm giữ vào vùng chọn) rồi **kéo ngón tay trượt dọc/ngang** qua các hàng hoặc ô lưới để chọn liên hoàn (tương tự Google Photos, Solid Explorer), kèm tự động cuộn khi ngón tay chạm gần mép trên/dưới danh sách.

### 2.3. Thao tác vuốt ngang trên từng dòng (Swipe Actions)
- **Hiện trạng (`NexoFileRow`):** Chưa có gesture vuốt ngang.
- **Đề xuất:** Tích hợp `SwipeToDismissBox` hoặc custom horizontal drag có ngưỡng phản hồi haptic:
  - **Vuốt phải:** Chọn nhanh hoặc **Thêm vào Shelf** (kệ tạm).
  - **Vuốt trái:** **Xóa vào Trash** (kèm Snackbar Undo) hoặc mở nhanh hành động người dùng tự cấu hình trong Settings.

### 2.4. Nâng cấp Dual-Pane & Kéo-thả (Drag & Drop)
- **Hiện trạng (`feature-browse/.../BrowseScreen.kt`):** Dual-Pane hiện xếp dọc cố định `height(210.dp)` ở nửa dưới với danh sách phụ tối giản (chỉ có icon + tên, thiếu thumbnail, selection, sắp xếp và context menu riêng).
- **Đề xuất:**
  - Trên màn hình rộng (`isExpandedScreen`) hoặc khi xoay ngang: chia **2 cột trái–phải (50/50)** có thanh kéo thay đổi tỷ lệ; cả 2 pane đều có đầy đủ breadcrumb, sort, view mode và selection độc lập.
  - Hỗ trợ **kéo-thả** (`dragAndDropSource` / `dragAndDropTarget` trong Compose) để kéo file từ pane này sang pane kia hoặc thả vào thư mục con, tương tự Solid Explorer.

### 2.5. Chụm/Mở 2 ngón (Pinch-to-Zoom) trong Grid & Vuốt chuyển Tab
- Trong chế độ Grid (`BrowseScreen.kt`), hỗ trợ **pinch-to-zoom** để đổi nhanh số cột (`2 ↔ 3 ↔ 4 ↔ 5`) hoặc chuyển đổi mật độ hiển thị (`Compact / Medium / Expanded`).
- Khi mở nhiều Tab (`tabs.size > 1`), cho phép **vuốt ngang trên thanh Tab/Header** để chuyển tab mượt như trình duyệt hoặc MiXplorer.

### 2.6. Mở rộng Phím tắt Bàn phím & Chuột (Tablet / Desktop / Samsung DeX)
- **Hiện trạng (`app/.../MainActivity.kt`):** Mới hỗ trợ `Ctrl+F`, `Alt+Left`, `Delete`.
- **Đề xuất:** Bổ sung đầy đủ phím tắt chuẩn desktop:
  - `Ctrl+C` (Sao chép), `Ctrl+X` (Cắt), `Ctrl+V` (Dán)
  - `Ctrl+A` (Chọn tất cả), `Esc` (Bỏ chọn / Đóng overlay)
  - `F2` (Đổi tên), `Ctrl+Shift+N` (Tạo thư mục mới)
  - `Ctrl+T` / `Ctrl+W` (Mở / Đóng Tab), `Ctrl+Z` (Hoàn tác)
  - **Chuột phải (Right-click):** Mở menu ngữ cảnh (`EntryContextMenuSheet` hoặc popup menu) ngay tại vị trí con trỏ.

---

## 3. Đề xuất nâng cấp Giao diện (UI)

### 3.1. Trang chủ (`feature-home/.../HomeScreen.kt`)
- **Thanh Search Pill ngay trên đầu Home:** Đặt một thanh tìm kiếm bo tròn ngay dưới TopAppBar (chạm vào là chuyển thẳng sang `Search` và bật bàn phím), giúp tìm file ngay khi vừa mở app (giống Files by Google / Solid Explorer).
- **Lưới Danh mục nhanh (Quick Categories Grid):** Hiển thị lưới 2×4 hoặc 3×2 các nhóm tệp (*Ảnh, Video, Âm thanh, Tài liệu, Tải xuống, APK, File nén, Đã gắn Tag*) kèm số lượng & dung lượng ngay trên Home, thay vì phải bấm vào thẻ Storage Hero mới xem được phân tích.
- **Hoàn thiện tương tác mục Gần đây (`recentFiles`):** Hiện `onLongClick = {}` đang bỏ trống và `onMoreClick` chỉ mở thư mục chứa. Cần cho phép **nhấn giữ / bấm 3 chấm** để mở đầy đủ `EntryContextMenuSheet` (Chia sẻ, Đổi tên, Xóa, Thêm vào Shelf...) ngay từ Home; đồng thời hiển thị ảnh/video gần đây dạng **dải thumbnail cuộn ngang (Horizontal Media Strip)**.

### 3.2. Menu ngữ cảnh (`EntryContextMenuSheet`) dạng Quick Action Row
- **Hiện trạng (`feature-browse/.../BrowseDialogs.kt`):** Liệt kê toàn bộ hành động theo danh sách dọc dài, phải cuộn trên màn hình nhỏ.
- **Đề xuất:** Đưa **4–5 hành động dùng nhiều nhất** (*Sao chép, Di chuyển, Đổi tên, Chia sẻ, Xóa*) lên thành **hàng nút icon tròn/pill nằm ngang ngay đầu sheet** (giống Solid Explorer / iOS Files), các tùy chọn nâng cao (Nén, Tag màu, Vault, Properties...) giữ ở danh sách bên dưới.

### 3.3. Speed-Dial FAB thay cho FAB đơn
- **Hiện trạng (`BrowseScreenComponents.kt` — `BrowseFabHost`):** FAB chỉ có 1 chức năng tạo thư mục mới (`CreateNewFolder`); tạo file trống đang bị giấu trong menu 3 chấm trên TopBar.
- **Đề xuất:** Nâng cấp thành **Expandable Speed-Dial FAB** (`+` bung ra: *Thư mục mới*, *Tệp mới*, và *Dán từ Clipboard* nếu đang có dữ liệu trong clipboard).

### 3.4. Thanh Selection Bar thông minh hơn
- **Hiện trạng (`BrowseTopBarHost` & `BrowseBottomBarHost`):** TopBar chỉ hiện số lượng mục đang chọn (`browse_selected_count`), thanh tác vụ đáy gắn cố định dễ làm thay đổi chiều cao vùng hiển thị.
- **Đề xuất:**
  - Hiển thị thêm **tổng dung lượng các file đang chọn** ngay cạnh số lượng (ví dụ: `4 mục · 128.4 MB`).
  - Chuyển thanh tác vụ dưới cùng thành **Floating Pill Bar** nổi gọn phía trên thanh điều hướng, giúp thao tác dễ với tay và không làm nhảy layout.

### 3.5. Media-First Grid cho thư mục Ảnh/Video
- **Hiện trạng (`NexoFileItems.kt` — `NexoGridTile`):** Thumbnail nằm trong khung cố định `height(78.dp)` với nền xung quanh, hợp với tài liệu nhưng hơi chật với ảnh/video.
- **Đề xuất:** Khi duyệt thư mục ảnh/video (hoặc bật chế độ *Media Grid*), hiển thị **thumbnail tràn viền tỷ lệ 1:1 hoặc 4:3** (`ContentScale.Crop`), có badge thời lượng ở góc dưới (với video) và nút check tròn ở góc trên bên phải.

---

## 4. Đề xuất nâng cấp Trải nghiệm người dùng (UX), Media & Archive

### 4.1. Lọc nhanh tại chỗ (In-place Quick Filter) trên Browse
- Thêm ô/chip **Lọc nhanh** ngay trong thanh công cụ cuộn của `BrowseScreen` để lọc tức thì danh sách đang mở theo tên hoặc loại file (Ảnh, Video, Tài liệu, APK) mà không rời khỏi thư mục, kèm nút mở rộng sang Search toàn thiết bị.

### 4.2. Breadcrumb tương tác sâu hơn & Edge Drawer
- **Breadcrumb (`NexoBreadcrumbBar`):** Bấm vào dấu phân cách `>` giữa các segment sẽ xổ ra **dropdown danh sách thư mục con** ở cấp đó, giúp nhảy ngang sang thư mục anh em chỉ với 1 lần chạm.
- **Navigation Drawer trượt cạnh (Edge Drawer):** Trên điện thoại, bổ sung Drawer trượt từ cạnh trái liệt kê nhanh: *Bộ nhớ trong, Thẻ nhớ, Thư mục đã ghim, LAN/SMB, WebDAV, Thùng rác, Két an toàn* — giúp chuyển nguồn lưu trữ chỉ bằng 1 cú vuốt (chuẩn Solid Explorer / MiXplorer).

### 4.3. Shelf dạng Edge Handle / Floating Pill
- Khi Shelf đang chứa file (`shelfCount > 0`), hiển thị một **floating pill nhỏ** ở cạnh phải hoặc góc dưới màn hình; cho phép chạm để mở nhanh `ShelfModalSheet` hoặc kéo-thả trực tiếp file vào pill đó.

### 4.4. Quick Look, Media Player & Archive Browser
- **Quick Look (`QuickLookPopupDialog.kt`):** Nâng cấp thành `HorizontalPager` để **vuốt ngang xem trước file kế tiếp/trước đó** trong cùng thư mục, kèm **3 nút thao tác nhanh ở footer** (*Chia sẻ, Thêm vào Shelf, Xóa*).
- **Video Player (`RichViewerVideoPlayer`):** Thêm cử chỉ **vuốt dọc nửa trái chỉnh độ sáng**, **nửa phải chỉnh âm lượng**, và **vuốt ngang để tua nhanh**.
- **Mini Audio Player nổi (`RichViewerAudioPlayer`):** Cho phép thu nhỏ trình phát nhạc thành **mini-bar gọn ở đáy màn hình** để tiếp tục duyệt file mà không bị tắt nhạc.
- **Archive Browser (`ArchiveBrowserSheet.kt`):** Hỗ trợ mở `.zip`/`.7z`/`.apk` như một **Tab thư mục ảo ngay trong `BrowseScreen`** (để dùng chung Dual-Pane/kéo-thả), đồng thời thêm lọc tên & sắp xếp bên trong file nén.

### 4.5. Cá nhân hóa, Undo Snackbar & Tasks Badge
- **Nhớ kiểu xem theo từng thư mục (`folder_prefs`):** Phơi bày tùy chọn *"Nhớ riêng cho thư mục này"* (bảng `folder_prefs` đã có sẵn trong SQLite) để `DCIM` tự nhớ *Media Grid + Mới nhất*, `Documents` tự nhớ *List + A→Z*.
- **Empty State thông minh:** Nếu thư mục trống mà Clipboard/Shelf đang có dữ liệu, hiển thị nút **"Dán N mục vào đây"**.
- **Undo tức thì qua Snackbar & Badge Tasks:** Ngay sau khi Xóa (Trash), Đổi tên, Di chuyển tại `BrowseScreen`, hiện Snackbar kèm nút **Hoàn tác** nối với `FileOpJournalStore`; đồng thời gắn `BadgedBox` lên icon tab **Tasks** ở `MainActivity.kt` để báo số tác vụ đang chạy.

---

## 5. Nhắc nhở: Tính năng nào NÊN code bằng C++ (`:native`) vs Kotlin/Compose

> **Quy tắc kiến trúc của dự án (`CODEBASE_MAP.md`):**
> - Bản **Release** (`BuildConfig.DEBUG == false`) trong `:native` (`libnexo_native.so`) **không fallback** sang Kotlin/JVM. Mọi hàm `external` mới trong `NativeCore.kt` bắt buộc phải export tương ứng trong `native/src/main/cpp/nexo_native.cpp`.
> - Worker thread C++ (`std::thread`) phải tách hoàn toàn khỏi `JNIEnv*` và hỗ trợ hủy tác vụ (`cancel`) như `NativeTreeScanSession`.

### 5.1. Các tính năng NÊN code / tăng tốc bằng C++ (`:native`)

| Tính năng đề xuất | Lý do nên dùng C++ (`libnexo_native.so`) | Gợi ý triển khai trong `:native` |
| --- | --- | --- |
| **In-place Quick Filter** (lọc tức thì 10k–100k file trên Browse & Archive) | Lọc trên Main/Default bằng Kotlin dễ gây khựng khung hình khi gõ nhanh ở thư mục cực lớn | Dùng sẵn `NativeCore.fuzzyScoreBatch` (`fuzzy_scorer.cpp`) hoặc bổ sung hàm `nativeFilterBatch` UTF-8 đa luồng *(Lưu ý: cần đồng bộ lại `NexoAppContainer.kt` dòng ~298 đang gọi fallback Kotlin thay vì `NativeCore.fuzzyScoreBatch`)* |
| **Tổng dung lượng các mục đang chọn** (`4 mục · 128.4 MB`) & **Show Folder Sizes** | Khi người dùng chọn nhiều thư mục lớn, đệ quy bằng `java.io.File` rất chậm và tốn RAM/GC | Tận dụng `nativeComputeRecursiveStats` (`dir_scanner.cpp` dùng POSIX `fstatat`) hoặc mở rộng `nativeComputeBatchStats` có hỗ trợ **cancel token** khi người dùng bỏ chọn/chuyển thư mục |
| **Kiểm tra trùng lặp & Xác minh toàn vẹn khi Kéo-thả / Dual-Pane / Folder Diff** | So sánh nhanh file giống tên/kích thước trước khi hiện dialog xung đột hoặc xác minh sau copy | Dùng sẵn `nativeHeadTailHash64` và `nativeHashBatch` (`hasher.cpp` — 4 worker threads XXH64) |
| **Sắp xếp tự nhiên (Natural Sort) cho danh sách cực lớn (> 50.000 file)** | Khi mở thư mục lớn chưa kịp index SQLite, sort `NaturalOrderComparator` trên JVM tạo nhiều object tạm | Chuyển thuật toán `natcmp` UTF-8 sang C++ (`std::sort` trên index array) rồi trả về mảng chỉ số đã sắp xếp |
| **Đọc nhanh kích thước ảnh / header cho Media-First Grid** *(tùy chọn nâng cao)* | Trước khi Coil decode thumbnail, việc đọc nhanh width/height (JPEG/PNG/WebP header) cho hàng nghìn ảnh bằng C++ `pread`/header parser giúp layout Grid ổn định không bị giật | Viết parser nhẹ đọc SOF/IHDR/VP8 header trong C++ cho batch path (không decode pixel) |

### 5.2. Các tính năng KHÔNG nên code bằng C++ (giữ nguyên Kotlin / Jetpack Compose)
- **Toàn bộ UI & Cử chỉ chạm:** Tap-icon to select, Drag-to-select, Swipe actions, Pinch-to-zoom, Speed-Dial FAB, Quick Action Row, Floating Pill Bar, `HorizontalPager` (Quick Look / Tabs), Edge Drawer, Brightness/Volume swipe trên Video Player, Mini Audio Player — **bắt buộc viết bằng Jetpack Compose (Kotlin)** để đồng bộ với cây giao diện và animation hệ thống.
- **Logic điều phối & Lưu trạng thái:** `folder_prefs` (SQLite DAO ở `:index`), Snackbar Undo (`FileOpJournalStore`), Badge tab Tasks, Phím tắt bàn phím & Right-click (`MainActivity.kt`), Empty state theo ngữ cảnh.

---

## 6. Lộ trình ưu tiên triển khai

| Giai đoạn | Hạng mục | Độ khó | Tác động UX |
| --- | --- | --- | --- |
| **Giai đoạn 1** *(Nhanh, hiệu quả cao)* | Tap-icon chọn nhanh; Quick Action Row trong `EntryContextMenuSheet`; Tổng dung lượng đang chọn (C++ `fstatat` nếu chọn thư mục); Badge trên tab Tasks; Snackbar Undo tức thì; Sửa `recentFiles` trên Home | Thấp | Rất cao |
| **Giai đoạn 2** *(Cử chỉ & Cải tiến lõi)* | Swipe actions trên `NexoFileRow`; Speed-Dial FAB; In-place Quick Filter (gọi C++ `fuzzyScoreBatch`); Breadcrumb dropdown & Edge Drawer; Quick Categories & Search Pill trên Home; Quick Look `HorizontalPager` | Trung bình | Cao |
| **Giai đoạn 3** *(Power User & Tablet)* | Drag-to-Select; Pinch-to-Zoom đổi cột Grid; Dual-Pane 2 cột 50/50 + Drag & Drop; Mở Archive như Tab; Video gestures & Mini Audio Player; Phím tắt `Ctrl+C/X/V/Z`, `F2`, Right-click | Cao | Rất cao (Tablet/Pro) |
