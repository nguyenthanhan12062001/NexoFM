# Kinh nghiệm tối ưu dung lượng ứng dụng & dữ liệu người dùng (Nexo File)

Tài liệu tổng hợp nguyên nhân thực tế khiến **Dung lượng ứng dụng (>400 MB)** và **Dữ liệu người dùng (>700 MB)** tăng bất thường sau nhiều lần cập nhật và sử dụng, cùng nguyên tắc phòng tránh cho các phiên bản sau.

---

## 1. Vì sao Dung lượng ứng dụng (App Size) tăng >400 MB sau nhiều lần cập nhật?

1. **Bản Release tắt R8/ProGuard (`isMinifyEnabled = false`, `isShrinkResources = false`):**
   - Gói APK ban đầu mang theo **~72,7 MB mã `.dex` chưa rút gọn** (20 tệp `classes*.dex`), trong đó phần lớn đến từ bộ icon mở rộng (`material-icons-extended`), các lớp không dùng tới trong thư viện bên thứ ba (`bouncycastle`, `smbj`, `commons-compress`), và cả module `:benchmark`.
   - Khi ứng dụng được cập nhật và dùng qua nhiều ngày, tiến trình tối ưu hóa ART nền của Android (`bg-dexopt-job`) biên dịch trước toàn bộ lượng DEX khổng lồ này thành tệp `.odex` / `.vdex` / `.art`, khiến dung lượng phần mềm trên hệ thống phình gấp **3–5 lần** (vượt 400 MB).
   - **Cách xử lý:** Bật `isMinifyEnabled = true` và `isShrinkResources = true` cho `release` kèm bộ rule giữ phản chiếu (Kotlinx Serialization, Shizuku, SQLite JNI, Native JNI, ZIP/LAN), loại bỏ dependency `:benchmark` khỏi `:app`, lọc ABI di động (`arm64-v8a`, `armeabi-v7a`) cho bản Release và loại bỏ bảng tài nguyên không dùng (`picnic/**`). Sau khi rút gọn, DEX giảm từ **72,7 MB xuống ~10,5 MB**.

---

## 2. Vì sao Dữ liệu người dùng & Bộ nhớ đệm tăng >700 MB khi sử dụng và Auto-Update?

1. **Auto-Update không tự dọn tệp APK sau khi cài đặt thành công:**
   - `GitHubAutoUpdater` tải gói cài đặt về `cacheDir/updates/` nhưng không tự xóa APK cũ khi người dùng đã nâng cấp xong (`currentVersionCode >= apkVersionCode`), cũng không dọn các tệp `.part` tải dở quá hạn hoặc APK cũ khi kiểm tra thấy đã ở bản mới nhất (`UpToDate`).
   - **Cách xử lý:** Tự động quét và xóa mọi `.apk` đã cài/cũ hơn, `.part` quá 2 ngày khi khởi động và dọn sạch `updates/` khi trạng thái trả về `UpToDate`.

2. **Cơ sở dữ liệu chỉ mục (`nexo_index.db` + `-wal`) không bật `auto_vacuum` và không cắt WAL:**
   - `nexo_index.db` đặt trong `context.filesDir` (được Android tính 100% vào **Dữ liệu người dùng**). Bảng tìm kiếm toàn văn FTS5 (`tokenize='trigram'`) chiếm dung lượng lớn.
   - Sau các lần lập chỉ mục lại (`DELETE FROM entries`) hoặc nâng cấp phiên bản, SQLite không chạy `PRAGMA wal_checkpoint(TRUNCATE)` và không bật `PRAGMA auto_vacuum = INCREMENTAL` / `VACUUM`. Kết quả là trang trống (`freelist`) và tệp `nexo_index.db-wal` phình hàng trăm MB mà không bao giờ trả lại cho hệ thống.
   - **Cách xử lý:** Bật `PRAGMA auto_vacuum = INCREMENTAL`, tự động chuyển đổi + chạy `VACUUM` một lần cho dữ liệu cũ khi nâng cấp, luôn chạy `wal_checkpoint(TRUNCATE)` + `incremental_vacuum` sau bulk index / xóa hàng loạt / khởi động nếu phát hiện WAL hoặc trang trống vượt ngưỡng.

3. **Thùng rác (`.nexo_trash`) lưu trực tiếp vào thư mục dữ liệu riêng của ứng dụng:**
   - Trước đây khi xóa tệp từ bộ nhớ máy (`/storage/emulated/0/...`), ứng dụng chép/chuyển tệp đó vào `context.filesDir/.nexo_trash` — biến các video, ảnh, APK người dùng vừa xóa thành **Dữ liệu người dùng** của Nexo File và nhân đôi I/O do khác phân vùng. Ngoài ra, nếu mất liên kết bảng `trash` trong DB, tệp rác kẹt vĩnh viễn không thể xóa.
   - **Cách xử lý:** Với tệp nằm trên bộ nhớ dùng chung có quyền ghi, chuyển tức thì (O(1) `renameTo`) vào `/storage/emulated/0/.NexoTrash` (kèm `.nomedia` và loại trừ khỏi bộ lập chỉ mục), đồng thời đối soát và xóa tệp rác mồ côi khi khởi động.

4. **Bộ nhớ đệm Coil và các thư mục cache tự tạo không có giới hạn dung lượng:**
   - Ứng dụng chưa cấu hình `ImageLoaderFactory` riêng nên Coil dùng hạn mức mặc định **2% dung lượng trống bộ nhớ máy** (trên máy 128–512 GB có thể phình thành nhiều GB).
   - Các thư mục `nexo_thumbs/` (thumbnail video/PDF/audio/APK), `nexo_archive_preview/` (giải nén xem trước), `nexo_intent_files/` (mở tệp từ ứng dụng ngoài) và `nexo_*.tmp` trước đây **không có trần dung lượng và không tự dọn theo LRU/thời gian**.
   - **Cách xử lý:** Khởi tạo `NexoApplication` cấu hình Coil `DiskCache` tối đa **48 MB**; giới hạn `nexo_thumbs` tối đa **36 MB / 1.000 tệp** theo LRU; giới hạn `nexo_archive_preview` và `nexo_intent_files` tối đa **24 MB** và tự dọn các tệp quá hạn khi khởi động.

5. **Nút "Xóa bộ nhớ đệm" trong Cài đặt trước đây chỉ xóa RAM:**
   - `onClearCache` chỉ gọi `cacheEngine.clearAll()` (dọn `LruCache` trong bộ nhớ tạm RAM), hoàn toàn không xóa tệp đệm trên đĩa.
   - **Cách xử lý:** Đấu nối sang `clearAppCache()` để xóa toàn bộ cache đĩa (Coil, thumbnail, archive preview, intent temp, `.tmp`, APK update cache), đồng thời thu gọn CSDL và hiển thị chính xác dung lượng đã giải phóng.

6. **Android Auto Backup chưa loại trừ CSDL chỉ mục & thùng rác:**
   - `backup_rules.xml` và `data_extraction_rules.xml` trước đó để trống, có thể kéo theo tệp chỉ mục/thùng rác lớn khi sao lưu hoặc khôi phục thiết bị.
   - **Cách xử lý:** Cấu hình `<exclude>` cho `nexo_index.db*` và `.nexo_trash`.
