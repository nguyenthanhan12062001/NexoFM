# Ghi chú ý tưởng: Màn hình ẩn cho nhà phát triển (NexoFM)

> **Ngày tạo:** 2026-12-22
> **Trạng thái:** Đang thảo luận (chưa triển khai code)

Ý tưởng này **rất hay và hoàn toàn khả thi** trên kiến trúc hiện tại của NexoFM (đặc biệt khi app phát hành APK GitHub và đã có sẵn Shizuku). Đánh giá chi tiết từng phần dựa trên mã nguồn hiện tại:

## 1. Cách mở màn hình ẩn
- Làm kiểu kinh điển như Android: chạm **7 lần vào dòng Phiên bản** trong Cài đặt → lưu cờ `developerModeUnlocked` trong `NexoPreferences` để lần sau hiện mục riêng (kèm nút tắt/ẩn lại).
- Có thể kết hợp luôn `NexoFeatureFlagCatalog` và `SettingsDiagnosticsPages` sẵn có để gọn gàng.

## 2. Terminal gọn nhẹ chạy lệnh "ADB"
- **Thực tế kỹ thuật:** App Android không thể tự gọi binary `adb` để kết nối vào chính thiết bị. Cách đúng và thực tế nhất là chạy **`adb shell` thông qua Shizuku (UID 2000)**.
- **Trên NexoFM hiện tại:** `IShizukuFileService.aidl` mới chỉ có các hàm thao tác file (`listDirectoryEncoded`, `copyPath`, `deletePath`,...), chưa có hàm chạy lệnh shell.
- **Cách làm hợp lý:**
  - Mở rộng `IShizukuFileService.aidl` thêm hàm `execCommand(cmd, timeoutMs)` (chạy nền, giới hạn dung lượng output tránh OOM, hỗ trợ hủy/timeout và escape/log an toàn không ghi dữ liệu nhạy cảm).
  - Nếu **có Shizuku**: chạy được lệnh quyền shell (`getprop`, `pm list packages`, `ls /sdcard/Android/data`, `logcat -d`, `df -h`...).
  - Nếu **chưa bật Shizuku**: chỉ chạy được lệnh cơ bản trong quyền sandbox của app (kèm banner gợi ý bật Shizuku).
  - Nên có vài **chip lệnh mẫu nhanh** (`ls`, `df -h`, `getprop`, `logcat`), lịch sử lệnh và nút Clear/Copy output.
- **Lưu ý bảo mật / Play Policy:** Nếu chỉ phát hành qua GitHub APK thì ổn (nhớ thêm cảnh báo rõ khi thực thi lệnh). Nếu sau này muốn đưa lên Google Play, tính năng shell tùy ý dễ bị xét duyệt gắt hơn.
- **Lưu ý tương thích:** Mở rộng `IShizukuFileService.aidl` đồng nghĩa với việc người dùng đã cấp Shizuku trước đó cần cập nhật/bind lại service.

## 3. Đưa tính năng đổi font vào màn hình ẩn?
- **Khuyên giữ đổi font cơ bản ở Giao diện**, hoặc tách đôi:
  - *Giữ ở Giao diện:* Người dùng thường cũng thích đổi font đẹp/dễ đọc (đây là điểm cộng UX lớn).
  - *Đưa vào màn hình ẩn:* Các tinh chỉnh "nâng cao" như gán từng ô độ đậm Medium/SemiBold/Bold, kiểm tra metadata SFNT/Variable font, hoặc tinh chỉnh letter-spacing / line-height.
- Tất nhiên, nếu muốn giấu hẳn toàn bộ tính năng nhập font vào màn hình ẩn để màn Cài đặt gọn hơn thì vẫn chuyển rất nhanh.

## 4. Theme "dễ thương" làm phần thưởng Easter Egg
- **Rất hợp và làm rất sạch!** `ThemeMode` trong `NexoTheme.kt` hiện có `SYSTEM`, `LIGHT`, `DARK`, `AMOLED`.
- Thêm một theme thưởng (ví dụ **Sakura / Pastel Peach** hoặc **Matcha / Lavender Cream**): tông pastel dịu mắt, bo góc mềm hơn một chút, vẫn đảm bảo tương phản chữ rõ khi duyệt file.
- Theme chỉ mở khóa và xuất hiện trong bộ chọn sau khi tìm ra màn hình ẩn (kèm một dialog/toast chúc mừng nhỏ).

---

## Quyết định đã chốt (cập nhật 2026-12-22)
1. **Font:** Chuyển **toàn bộ** phần đổi font (`TypographySettingsCard`) vào màn hình ẩn cho nhà phát triển (gỡ khỏi màn Giao diện thường).
2. **Theme thưởng (Easter Egg):** Phong cách **Hacker / Terminal** (nền đen sâu/charcoal `#050A07`, điểm nhấn xanh phosphor `#00FF66` hoặc cyan terminal, viền mảnh sắc nét, ưu tiên font monospace cho các thành phần code/metadata, vẫn đảm bảo tương phản dễ đọc). Chỉ mở khóa & hiển thị sau khi tìm ra màn hình ẩn.
3. **Tham khảo Terminal — `aShell` (`in.sunilpaulmathew.ashell`, F-Droid / GitHub, tác giả Sunil Paul Mathew):**
   - Hoạt động đúng theo hướng **chạy lệnh ADB cục bộ qua Shizuku** (không cần PC).
   - Các điểm rất đáng học hỏi để đưa vào terminal gọn nhẹ của NexoFM:
     - Gợi ý / danh sách **lệnh mẫu có sẵn** (preloaded command examples) & **bookmark** lệnh hay dùng.
     - Hỗ trợ lệnh chạy liên tục theo luồng (streaming output như `logcat`, `top`) kèm nút **Stop/Dừng**.
     - **Tìm kiếm trong output** và **xuất output ra file `.txt`** (rất hợp với NexoFM vì là trình quản lý file!).
   - *Lưu ý giấy phép:* aShell là mã nguồn mở trên GitHub (`sunilpaulmathew/ashell`), ta chỉ nên tham khảo ý tưởng/UX và tự viết gọn theo kiến trúc Shizuku AIDL + Coroutines của NexoFM.

## Thiết kế Theme thưởng: Hacker / Terminal (`HACKER`)
- **Bảng màu (Phosphor CRT / Cyber-Terminal):**
  - Nền chính (`background`): Đen sâu pha xanh rừng tối `#050907` (dịu mắt hơn đen thuần `#000000` khi đọc chữ xanh, vẫn cực ngầu trên màn AMOLED).
  - Bề mặt panel (`panelBase` / `panelElevated` / `panelInteractive`): `#09110D` / `#0D1812` / `#12231A`.
  - Màu chủ đạo (`primary` / accent): Xanh phosphor terminal `#00FF7F` (tươi, sắc, chuẩn vibe Linux terminal).
  - Màu phụ (`secondary` / `infoTint`): Xanh cyan terminal `#00E5FF` (phân biệt thư mục/metadata/link).
  - Màu chữ chính (`onBackground` / `onSurface`): Xanh bạc dịu `#D4FFE7` (đảm bảo đọc lâu không mỏi mắt và đạt độ tương phản cao).
  - Màu chữ phụ (`onSurfaceVariant`): `#6FA88B`.
  - Viền mảnh (`subtleBorder`): `#1A3D2B` (tạo khung cửa sổ kiểu TUI / console sắc nét).
  - Trạng thái: Success `#00E676`, Warning `#FFD600`, Danger `#FF5252` (giống log terminal ERROR/WARN/OK).
- **Hình khối & Chất liệu (Shapes & Borders):**
  - Bo góc vuông vức hơn (gần như sắc cạnh `4.dp`–`6.dp` thay vì bo tròn lớn), tạo cảm giác giao diện dòng lệnh / TUI chuyên nghiệp.
  - Ưu tiên **viền 1.dp mảnh** thay cho đổ bóng mềm, không lạm dụng hiệu ứng chói.
- **Typography:**
  - Nếu người dùng chưa chọn font tùy chỉnh riêng, tự động ưu tiên **JetBrains Mono** (đã có sẵn 400 & 500 trong `:designsystem`) cho tiêu đề kỹ thuật, đường dẫn breadcrumb, dung lượng, ngày giờ và output terminal để tạo đúng chất hacker; văn bản tiếng Việt dài vẫn giữ rõ nét.
- **Icon & Chi tiết phụ:**
  - Thư mục và nhãn loại file pha tông xanh phosphor/cyan gọn gàng, sạch sẽ.
  - Chỉ xuất hiện trong bộ chọn theme sau khi người dùng mở khóa màn hình ẩn (tặng kèm toast/dialog chúc mừng vui kiểu `> ACCESS GRANTED`).

## Quyết định đã chốt (cập nhật 2026-12-22)
1. **Font:** Chuyển **toàn bộ** phần đổi font (`TypographySettingsCard`) vào màn hình ẩn cho nhà phát triển (gỡ khỏi màn Giao diện thường).
2. **Theme thưởng:** Theme **Hacker** (`ThemeMode.HACKER`) như mô tả trên.
3. **Terminal (học đầy đủ theo `aShell`):**
   - Thực thi qua **Shizuku (`adb shell`, UID 2000)**; fallback thông báo rõ + lệnh cơ bản sandbox nếu chưa bật Shizuku.
   - **Streaming output thời gian thực** (cho `logcat`, `top`, `ping`, v.v.) kèm nút **Stop/Dừng** tức thì, giới hạn vòng đệm bộ nhớ để không gây OOM.
   - **Danh sách lệnh mẫu có sẵn** (theo nhóm: Hệ thống, Bộ nhớ, Gói ứng dụng, Logcat/Debug, Mạng) + **chạm để chèn nhanh**.
   - **Bookmark** các lệnh hay dùng + **lịch sử lệnh** gần đây.
   - **Tìm kiếm / lọc ngay trong output** (highlight kết quả).
   - **Copy** nhanh & **Xuất output ra file `.txt`** lưu thẳng vào bộ nhớ (kèm mở nhanh bằng trình duyệt file NexoFM).
   - Cảnh báo an toàn trước lệnh có nguy cơ phá hủy (ví dụ `rm -rf`).

## Trạng thái triển khai (2026-12-22 — `v3.1.5` / `v3.2.5-beta.1`)
- **Đã hoàn tất:**
  - Chuyển toàn bộ phần nhập font (`CustomFontImportCard`) vào màn hình ẩn Developer Console; giữ nguyên **Cỡ chữ** (`FontSizeCard`) ở màn Giao diện.
  - Bổ sung `ThemeMode.HACKER` (`Green` / `Amber` / `Cyan` + công tắc con trỏ nhấp nháy, bo góc sắc `2–6.dp`, font fallback `JetBrainsMono`).
  - Nâng cấp `IShizukuFileService.aidl` + `ShizukuFileService` (`.version(2)`) với `ParcelFileDescriptor.createPipe()` streaming và `LocalShellExecutor` (Shizuku + fallback sandbox).
  - Xây dựng `DeveloperConsoleDetailPage` (4 tab: **Terminal** kiểu aShell đầy đủ + Macro/Bookmark/History/Search/Export `.txt`/cảnh báo lệnh nguy hiểm, **Logcat** trực tiếp, **Inspector** Native/SQLite/VACUUM+FTS5/Feature Flags, **Font & Theme** thưởng + nút Ẩn Developer Console).
  - Đồng bộ lối tắt động `Terminal` trên launcher qua `ShortcutManagerCompat` khi mở khóa/ẩn.
  - Nâng cấp phiên bản lên **`3.1.5` (`31500`)** / **`3.2.5-beta.1` (`32501`)**.
