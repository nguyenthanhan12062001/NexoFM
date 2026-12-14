# Đề xuất nâng cấp và tối ưu Nexo File (NexoFM 2.17.0)

Tài liệu này tổng hợp các phương án đã thảo luận. Phần 1 là phương án đã chốt. Phần 2 đánh giá lựa chọn thư viện giao diện. Phần 3 là backlog cho các hướng nâng cấp tính năng.

Lưu ý: các nhận định dưới đây dựa trên đọc mã, chưa đo bằng công cụ. Trước khi triển khai, cần đo số liệu gốc theo mục 1.4.

---

## 1. Tối ưu giao diện duyệt archive (đã chốt)

### 1.1. Vấn đề

Giao diện duyệt archive trong `feature-browse/.../ArchiveBrowserSheet.kt` chậm hơn đáng kể so với ZArchiver. Ba nguyên nhân chính:

1. **Tính toán nặng trên main thread trong composition.** `buildArchiveFolderChildren(entries, currentSubPath)` quét toàn bộ entry mỗi lần điều hướng. `collectAllFoldersInZip(entries)` chạy lại mỗi lần mở archive. Cả hai nằm trong `remember(...)` của composable.
2. **Tham số không ổn định với Compose.** `List<ArchiveEntry>` không được coi là stable. `stability_config.conf` cố ý không thêm `kotlin.collections.*`, nên `ArchiveBrowserSheet` và các thành phần con hầu như không được skip khi recompose.
3. **Trạng thái overlay gộp chung và lambda mới mỗi lần.** `overlayState` được đọc trong `MainActivity.kt`, và các callback như `onOpenEntry = { viewModel.openArchiveEntry(...) }` được tạo mới. Khi tiến trình, clipboard hoặc loading cập nhật qua `_browseOverlayRaw`, toàn bộ sheet bị vẽ lại.

### 1.2. Giải pháp

**a. Dựng chỉ mục một lần ở ViewModel**
- Khi nạp archive xong, tính trên `Dispatchers.Default`:
  - `Map<folderPath, List<Node>>` để tra cứu nội dung từng thư mục.
  - Danh sách thư mục phục vụ dialog chọn đích.
  - Chuỗi kích thước đã format (`ByteSizeFormatter`) và nhãn hiển thị, để không gọi lại trong từng row.
- Khi điều hướng, chỉ tra cứu `map[currentSubPath]`.

**b. Đưa dữ liệu về kiểu immutable**
- Bọc kết quả trong một class `@Immutable`, ví dụ `ArchiveListing(nodes, folders, ...)`, hoặc dùng `kotlinx.collections.immutable`.
- Không sửa `stability_config.conf` để thêm wildcard collection, vì file đó đã ghi rõ là nên tránh.

**c. Tách overlay thành nhiều StateFlow nhỏ**
- Tách thành các flow riêng: archive đang xem, clipboard, tiến trình thao tác, dialog.
- Cập nhật tiến trình không làm vẽ lại sheet duyệt archive.

**d. Ổn định callback**
- Dùng `remember` cho lambda, hoặc truyền tham chiếu hàm của ViewModel.
- Không tạo lambda mới trong vòng lặp `items`.

**e. Tối ưu LazyColumn**
- Giữ `key = { it.entryPath }`.
- Thêm `contentType` (thư mục hoặc file) để Compose tái sử dụng row tốt hơn.

### 1.3. Phạm vi thay đổi

| File | Thay đổi |
|---|---|
| `NexoMainViewModel.kt` | Dựng chỉ mục archive trên `Dispatchers.Default`, phát `ArchiveListing` |
| `ArchiveBrowserSheet.kt` | Bỏ tính toán trong `remember`, dùng chỉ mục, thêm `contentType` |
| `MainActivity.kt` | Thu gọn `overlayState` đọc trong composition, ổn định callback |
| `core/.../FileModels.kt` | Thêm model immutable cho listing nếu cần |
| `index/` hoặc `fileaccess/` | Không đổi |

### 1.4. Đo trước và sau

Lập bảng số liệu với cùng một archive (khoảng 10.000 entry):

- Thời gian từ bấm mở archive đến khi thấy danh sách.
- Thời gian từ bấm vào thư mục đến khi frame đầu tiên được vẽ.
- Số frame bị quá 16ms khi cuộn (dùng Perfetto hoặc JankStats).
- Số lần recompose của `ArchiveBrowserSheet` và `ArchiveRow` (Layout Inspector, "Show recomposition counts").
- Kiểm tra Compose compiler metrics để xác nhận các composable đã skippable.

**Tiêu chí hoàn thành:**
- Điều hướng vào thư mục không còn quét toàn bộ entry trên main thread.
- Cập nhật tiến trình không làm vẽ lại danh sách.
- Frame bị quá 16ms khi cuộn giảm rõ rệt so với số liệu gốc.

---

## 2. Đánh giá lựa chọn thư viện giao diện

### 2.1. Hiện trạng

- **Compose BOM 2025.11.01 với Material3**: phiên bản hợp lý, không cần đổi nền tảng.
- **Mã giao diện chủ yếu là Compose**. Chỉ có 4 chỗ dùng `AndroidView`, phần lớn có lẽ cho video `TextureView`.
- **`material-icons-extended`**: app dùng 106 icon khác nhau. Thư viện này rất lớn về số lượng class. R8 đã loại bớt khi build release, nhưng vẫn làm chậm build và tăng kích thước khi debug.
- **Coil 2.7.0**: vẫn dùng được nhưng là phiên bản cũ. Coil 3 là hướng phát triển hiện tại.
- **Room, Firebase, Retrofit, Moshi** có khai báo trong `libs.versions.toml`, nhưng không thấy dùng trong code và không được include trong module. Không ảnh hưởng hiệu năng, nhưng nên dọn để tránh nhầm lẫn.

### 2.2. Kết luận

Nguyên nhân chậm không nằm ở việc chọn Compose. Compose đủ nhanh cho danh sách archive khi dữ liệu được chuẩn bị đúng cách và trạng thái được tách hợp lý. Vấn đề nằm ở cách dùng: tính toán nặng trong composition, tham số không stable, và overlay gộp chung.

Việc chuyển sang View cổ điển (RecyclerView) chỉ nên cân nhắc sau khi đã làm mục 1 và đo lại. Nếu vẫn chậm sau khi tối ưu, mới đánh giá lại. Chuyển đổi toàn bộ sẽ tốn nhiều công và có rủi ro hồi quy cao.

### 2.3. Đề xuất thư viện

| Hạng mục | Đề xuất | Ưu tiên |
|---|---|---|
| Giữ Compose + Material3 | Giữ nguyên | Bắt buộc |
| Coil 2 → Coil 3 | Nâng cấp, kiểm tra thumbnail và cache 64MB | Trung bình |
| Giảm `material-icons-extended` | Chỉ giữ icon thật sự dùng, hoặc vẽ thành `ImageVector` riêng cho icon ít dùng | Thấp (chủ yếu cải thiện build) |
| Dọn Room, Firebase, Retrofit, Moshi khỏi toml nếu không dùng | Xóa khai báo thừa | Thấp |
| Baseline Profile cho màn hình archive | Thêm kịch bản vào module `baselineprofile` | Trung bình |

---

## 3. Backlog nâng cấp tính năng

Các hướng này đã được đề xuất trước đó. Chưa triển khai, cần thiết kế riêng trước khi làm.

**Tính năng nổi bật**
- Tìm kiếm bằng ngôn ngữ tự nhiên, chuyển câu hỏi thành truy vấn FTS5 và bộ lọc có cấu trúc. Kết hợp với Nexo Assistant.
- Thư viện thông minh: gắn nhãn ảnh on-device bằng ML Kit, nhóm theo thời gian và địa điểm EXIF.
- Chế độ quản lý từ PC qua giao diện web (xem, đổi tên, kéo thả).
- Quét tài liệu thành PDF có OCR on-device.

**Đồng bộ và chia sẻ**
- Truy cập từ PC qua WebDAV hoặc SMB, kiểm tra mức độ hoàn thiện hiện tại trước khi quyết định.
- Đồng bộ ảnh và video tự động lên PC trong cùng mạng, dùng lại `WifiTransferServer` và `LanNetworkManager`.
- Đồng bộ hai chiều dựa trên hash nội dung (`native/hasher.cpp`).
- Liên kết chia sẻ có thời hạn và giới hạn lượt tải qua Web Server.

**Tự động hoá và dọn dẹp**
- Rule engine: ví dụ chuyển ảnh chụp màn hình cũ vào Archive, xóa APK đã cài, nén video lớn.
- Dọn dẹp có xác nhận: nhóm file tạm, log cũ, cache app đã gỡ, hiển thị dung lượng ước tính, không tự động xóa.

**Bảo mật**
- Khóa Safe Vault theo ngữ cảnh: tự khóa sau N phút rời app, hoặc khi kết nối mạng không tin cậy.
- Container mã hóa có thể chia sẻ (AES-GCM với khóa từ passphrase).

**Hạ tầng và chất lượng**
- Cải thiện khởi động: chuyển `runBlocking` trong `init` của `NexoMainViewModel` sang coroutine nền.
- Kiểm tra updater xử lý thế nào khi `sha256` rỗng trong `version.json`.
- Tách `NexoMainViewModel` (3.651 dòng), `NexoIndexDatabase` (2.299 dòng), `MainActivity` (1.386 dòng) thành các module nhỏ theo feature.
- Đồng bộ README và CHANGELOG với phiên bản hiện tại (README đang ghi 2.11 và 2.12 beta).
- Bổ sung test cho Safe Vault, Trash và phân quyền Web Server. Hiện có 13 file test cho khoảng 41.000 dòng.
- Xem lại `allowBackup="true"` và `backup_rules.xml` để đảm bảo dữ liệu Safe Vault không bị sao lưu.
- Cập nhật README: mục "Cloud Storage" đang nói "Đang cập nhật", nhưng cần làm rõ trạng thái thực tế.

---

## 4. Thứ tự thực hiện đề xuất

1. **Đo số liệu gốc** cho archive (mục 1.4). Không sửa gì trước bước này.
2. **Thực hiện mục 1** (tối ưu giao diện duyệt archive). Đo lại và so sánh.
3. **Làm sạch thư viện** (mục 2.3): dọn khai báo thừa, cân nhắc Coil 3.
4. **Hạ tầng**: sửa `runBlocking` khởi động và kiểm tra updater với sha256 rỗng.
5. **Chọn một tính năng** từ backlog mục 3 để thiết kế chi tiết, ưu tiên tìm kiếm ngôn ngữ tự nhiên hoặc dọn dẹp có xác nhận.

---

## 5. Học từ kiến trúc Arke

Arke (file explorer cho Windows, viết bằng Rust và GPUI) không thể sao chép trực tiếp sang Android. Mục này chỉ lấy nguyên tắc và phương pháp làm việc. Nhận định về Arke dựa trên README và cấu trúc thư mục công khai, chưa đọc chi tiết mã nguồn từng crate.

### 5.1. Nguyên tắc kiến trúc cần học

1. **Tách lõi thuần khỏi nền tảng.** `crates/core` không phụ thuộc Windows. `crates/app` và `crates/indexd` mới chạm vào hệ thống.
2. **Tiến trình nền tách riêng.** Index chạy trong service riêng. Shell extension chạy ở process khác để một bản lỗi không kéo sập app.
3. **Đo đạc là một tính năng.** Có lệnh `--bench` để người dùng tự kiểm chứng số liệu.
4. **Phát hành tự động và có kiểm chứng.** Có `xtask`, changeset, SHA-256, attestation và danh sách license sinh tự động.
5. **Lint và kiểm tra chặt từ đầu.** Có lệnh `cargo lint` giống CI, toolchain được ghim.
6. **Trạng thái tính năng minh bạch.** Ghi rõ "experimental" và có đường gỡ sạch.

### 5.2. Đề xuất áp dụng cho Nexo

**A. Tách lõi thuần Kotlin khỏi Android**
- Chuyển logic thuần (xây chỉ mục archive, sắp xếp, lọc, tính đường dẫn con, kiểm tra đường dẫn an toàn) sang module Kotlin JVM không import `android.*`. Test bằng JUnit thường, nhanh hơn Robolectric.
- Tách `NexoMainViewModel` (3.651 dòng) theo feature: browse, archive, search, tasks, settings. Mỗi feature có state và intent riêng, ViewModel tổng chỉ ghép lại.
- Quy tắc phụ thuộc: `feature-*` không phụ thuộc trực tiếp vào `app`. Kiểm tra bằng quy tắc trong Gradle.

**B. Cô lập tiến trình cho xử lý archive**
- Đưa việc liệt kê và giải nén archive vào process `:archive` bằng `android:process`, giao tiếp qua AIDL hoặc Messenger.
- Các thư viện parse RAR, 7z và zip nhận dữ liệu từ bên ngoài, và loại thư viện này có lịch sử lỗ hổng. Nếu parser crash hoặc treo, app chính không bị ảnh hưởng.
- Cách này cũng giảm tranh chấp tài nguyên với process UI, góp phần giải quyết vấn đề giật giao diện.
- Project đã có mô hình tương tự: `ShizukuFileService` qua AIDL và PHP CGI chạy riêng.

**C. Biến benchmark thành lệnh có thể chạy**
- Thêm màn hình debug ẩn (ví dụ bấm 7 lần vào phiên bản trong About) hoặc intent đặc biệt để chạy benchmark.
- Kết quả ghi vào file log, kèm cấu hình máy và điều kiện thử (cache ấm hay lạnh, số lần chạy, median).
- Ghi phương pháp đo vào README để số liệu kiểm chứng được.
- Nền tảng sẵn có: module `benchmark` và `SyntheticBenchmarkHarness`.

**D. Pipeline phát hành bằng Gradle task**
- Task tự sinh `version.json`, điền SHA-256 của APK, và sinh CHANGELOG từ changeset hoặc git log.
- Updater phải từ chối APK nếu SHA-256 không khớp. Hiện `sha256` đang rỗng trong `version.json`, cần sửa.
- Thêm GitHub artifact attestation vào `release-stable.yml`.

**E. Cổng chất lượng trước khi merge**
- Thêm detekt hoặc ktlint, và coi cảnh báo Android Lint là lỗi trong CI.
- Sinh danh sách license tự động, thay vì viết tay, và dùng danh sách này cho trang Settings › Licenses.
- Bật `StrictMode` trong debug để phát hiện I/O trên main thread. Nếu khả thi, thêm lint rule hoặc test cảnh báo khi ViewModel gọi I/O trực tiếp.

**F. Thao tác file có journal để hoàn tác**
- Mỗi thao tác copy, move, rename ghi một bản ghi journal kèm thao tác ngược: copy ngược là xoá đích, move ngược là move lại, rename ngược là đổi lại tên.
- Lưu journal trong SQLite, giới hạn số bản ghi để không chiếm dung lượng.
- Nếu thao tác ngược không an toàn (file đã bị sửa đổi, đích đã bị xoá), hiện cảnh báo thay vì tự ý thực hiện.

**G. Trạng thái tính năng và đường gỡ**
- Dùng feature flag với ba trạng thái: `stable`, `experimental`, `disabled`. Hiển thị nhãn trong Settings.
- Trang About có mục "Gỡ Nexo khỏi thiết bị", liệt kê rõ những gì sẽ bị xoá: Safe Vault (cần xác nhận riêng), cache, index và cấu hình.

### 5.3. Thứ tự ưu tiên của phần học từ Arke

| Giai đoạn | Hạng mục | Lý do |
|---|---|---|
| Ngắn hạn (vài ngày) | C (benchmark), E (cổng chất lượng và kiểm tra I/O trên main thread) | Giúp đo và giữ chất lượng cho các việc sau |
| Trung hạn | A (tách lõi và ViewModel), D (pipeline phát hành) | Nền tảng để tính năng sau dễ làm và dễ kiểm thử |
| Dài hạn | B (process `:archive`), F (journal hoàn tác) | Thay đổi cách hoạt động, cần thiết kế kỹ |
| Song song, nhỏ | G (trạng thái tính năng và đường gỡ) | Cải thiện tài liệu và niềm tin người dùng |

### 5.4. Việc cần làm tiếp

- Đọc `CONTRIBUTING.md` và `Cargo.toml` của Arke để hiểu quy ước đặt tên, cấu trúc workspace và quy trình release cụ thể. https://github.com/Koimsurai/Arke
- Đối chiếu từng hạng mục trên với mã nguồn Nexo trước khi bắt đầu, vì một số phần có thể đã được làm một phần.
