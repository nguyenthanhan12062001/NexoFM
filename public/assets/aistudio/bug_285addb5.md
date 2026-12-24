# NexoFM: danh sách lỗi

Rà tại commit `8908cfe` (bản stable 3.1.6). Các lỗi được suy ra từ việc đọc mã, **chưa tái hiện trên máy**. Chỉ thử bằng file nháp. Phạm vi rà chưa bao phủ toàn bộ mã nguồn.

## P0: Mất dữ liệu

### [ ] 1. Di chuyển thư mục vào thư mục con của chính nó
- File: `FileOperationsExecutor.kt`, `copyOrMove`
- Tái hiện: chuyển `A` vào `A/B`.
- Nguyên nhân: `renameTo` thất bại, app chép vào `A/B/A` rồi xóa toàn bộ `A`, gồm cả bản vừa chép.

### [ ] 2. Dán vào cùng thư mục rồi chọn “Ghi đè”
- File: `FileOperationsExecutor.kt`, `copyOrMove`
- Nguyên nhân: đích trùng nguồn, `target.deleteRecursively()` xóa file gốc.

Cách sửa lỗi 1 và 2 (đặt sau khi tạo `target`, trước khi hỏi ghi đè và trước nhánh Shizuku):

```kotlin
val src = srcFile.canonicalFile
val dst = target.canonicalFile
val samePath = src == dst
if (dst.toPath().startsWith(src.toPath()) && !(samePath && !move) ||
    src.toPath().startsWith(dst.toPath()) && !samePath
) {
    failed[srcPath] = "Đích trùng hoặc lồng với nguồn"
    return@forEachIndexed
}
if (samePath) target = uniqueTargetFile(destFolder, srcFile.name)
```

### [ ] 3. Ghi đè xóa bản cũ trước khi chép xong
- File: `FileOperationsExecutor.kt`
- Hậu quả: chép lỗi hoặc bị hủy thì mất bản cũ.
- Sửa: chép ra file tạm, thành công mới thay bản cũ.

### [ ] 4. Nén trùng tên xóa file nén cũ
- File: `ArchiveManager.kt`, `compressFiles`
- Nguyên nhân: file đích bị xóa ngay đầu hàm. Nếu file đích cũng nằm trong danh sách nguồn thì bị xóa trước khi đọc.
- Sửa: hỏi hoặc thêm `(1)`, nén ra file tạm rồi đổi tên.

### [ ] 5. Di chuyển mục trong ZIP có thể làm mất file
- File: `ArchiveManager.kt`, `copyOrMoveZipEntriesInside`
- Nguyên nhân: xóa mục khỏi ZIP trước khi thêm vào chỗ mới. Thêm lỗi thì thư mục tạm cũng bị xóa.
- Sửa: thao tác trên bản sao của ZIP, xong mới thay bản gốc.

### [ ] 6. Hoàn tác “Sao chép” thư mục xóa cả file thêm sau đó
- File: `FileOpJournalStore.kt`, `executeUndo`
- Nguyên nhân: xóa vĩnh viễn cả bản sao, không kiểm tra nội dung thư mục đã đổi.
- Sửa: đưa vào thùng rác.

### [ ] 7. Thùng rác qua Shizuku có thể xóa vĩnh viễn
- File: `FileOperationsExecutor.kt`, `moveToTrash`
- Nguyên nhân: không chép được vào thùng rác thì xóa thẳng.
- Sửa: dừng lại và hỏi người dùng.

### [ ] 22. App khác có thể ghi đè file riêng của NexoFM (ưu tiên cao nhất)
- File: `NexoMainViewModel.kt`, `materializeUri` và `importSharedUrisToCurrentFolder`
- Nguyên nhân: dùng `DISPLAY_NAME` do app gửi cung cấp làm tên file mà không lọc. Tên kiểu `../../shared_prefs/x.xml` sẽ thoát khỏi thư mục đích. `MainActivity` được export nên app khác gọi vào được.
- Sửa (áp dụng cho cả hai hàm):

```kotlin
val safeName = name.substringAfterLast('/').substringAfterLast('\\')
    .takeUnless { it.isBlank() || it == "." || it == ".." }
    ?: "opened_${System.currentTimeMillis()}"
```

## P1: Bảo mật, crash, giới hạn

### [ ] 8. Chia sẻ Wi-Fi/FTP mặc định không có PIN
- File: `WifiTransferServer.kt`
- Ai cùng mạng cũng đọc, ghi được; qua FTP còn xóa được.
- Sửa: tự sinh PIN mặc định.

### [ ] 9. PIN Wi-Fi/FTP dễ bị dò và truyền không mã hóa
- Sửa: giới hạn số lần thử, không đưa PIN lên URL.

### [ ] 10. Tên file chứa `+` hoặc `%` bị lỗi, có thể văng app
- File: `WifiTransferServer.kt`, `resolveSafeFile`
- Nguyên nhân: giải mã URL hai lần (HTTP); FTP giải mã thừa. `100%.pdf` ném ngoại lệ không được bắt.
- Sửa: chỉ giải mã ở lớp phân tích HTTP.

### [ ] 11. Upload qua Wi-Fi nạp cả file vào RAM (tới 512 MB)
- Sửa: ghi thẳng xuống đĩa theo từng khối.

### [ ] 12. Upload trùng tên ghi đè không hỏi
- File: `WifiTransferServer.kt`

### [ ] 13. Thư mục quá lớn không mở được
- File: `NativeCore.kt`, `scanDirectory`
- Vùng đệm tối đa 4 MB, khoảng 107.000 file với tên 20 ký tự. Bản release ném `IllegalStateException`.
- Sửa: trả kết quả theo từng lô.

### [ ] 23. Đổi tên hàng loạt tự đổi đuôi file thành chữ thường
- File: `PowerFileTools.kt`, `buildBatchRenamePreview`
- Nguyên nhân: ghép lại đuôi từ `entry.extension` đã bị chuyển chữ thường. `anh.JPG` thành `.jpg` dù không yêu cầu.
- Sửa: lấy đuôi từ `entry.name`.

### [ ] 24. Đổi hoa/thường hàng loạt bị báo trùng tên
- File: `PowerFileTools.kt`, `buildBatchRenamePreview`
- Nguyên nhân: bộ nhớ chung không phân biệt hoa thường, nên `File.exists()` thấy chính file đang đổi.
- Sửa: bỏ qua trường hợp chỉ khác hoa thường, đổi qua tên tạm.

### [ ] 26. Chia sẻ Wi-Fi/FTP văng app khi có lỗi mạng (crash, sửa sớm)
- File: `WifiTransferServer.kt`, `start`, `handleHttpClient`, `handleFtpClient`
- Nguyên nhân: các coroutine xử lý client không có `catch` và scope không có `CoroutineExceptionHandler`.
- Kích hoạt: hủy tải trên trình duyệt (broken pipe), kết nối không gửi gì quá 30 giây, FTP để yên quá 60 giây.
- Sửa:

```kotlin
launch {
    try { handleHttpClient(client, canonicalRoot, pinCode) }
    catch (e: Exception) { Log.w("WifiShare", "client error", e) }
}
```
Làm tương tự cho FTP. Lỗi này cũng chặn việc văng app do tên file ở lỗi 10.

### [ ] 27. Dịch vụ nền `dataSync` không xử lý giới hạn thời gian
- File: `WifiTransferService.kt`, `WebServerService.kt`, `TaskForegroundService.kt`
- Nguyên nhân: `targetSdk` 36, Android 15+ giới hạn dịch vụ `dataSync` khoảng 6 giờ trong 24 giờ khi app chạy nền. Không thấy `onTimeout`, hết hạn hệ thống sẽ làm văng app.
- Sửa: cài đặt `onTimeout(startId, fgsType)` và gọi `stopSelf()`.

### [ ] 28. PHP chạy quá giờ hoặc in quá nhiều
- File: `PhpCgiExecutor.kt`
- `readBytes()` không giới hạn, dễ hết bộ nhớ. Lệnh đọc chặn luồng nên `withTimeoutOrNull` không ngắt được script lặp vô hạn.
- Sửa: giới hạn dung lượng đầu ra, hủy tiến trình bằng bộ hẹn giờ riêng.

## P2: Nên cải thiện

- [ ] 14. Chép thư mục vào chính nó qua Shizuku bị lặp lồng nhau (đoạn chặn ở lỗi 1 xử lý được).
- [ ] 15. Tự dọn thùng rác xóa bản ghi trước khi xóa file, có thể để sót file (`purgeExpiredTrash`).
- [ ] 16. Giải nén `.nxvault` ghi đè file trùng tên.
- [ ] 17. Web server đọc cả nội dung request vào RAM.
- [ ] 18. PIN khóa app băm SHA-256 4.096 vòng, nên dùng PBKDF2 nhiều vòng hơn.
- [ ] 19. Workflow “CI & Version Validation” thất bại ở các lần chạy đã xem, nhưng “Release Stable” vẫn phát hành vì không chạy test.
- [ ] 20. README còn ghi phiên bản 2.11.0.
- [ ] 21. `NexoMainViewModel.kt` hơn 4.500 dòng, nên tách nhỏ.

- [ ] 25. File được chia sẻ vào app vẫn được chép khi app đang khóa (`handleIncomingIntent` không kiểm tra khóa).

## Test nên thêm

- Hủy tải giữa chừng và để FTP rảnh hơn 60 giây.
- Rút ngắn giới hạn dịch vụ nền bằng `adb` để thử `onTimeout`.

- Di chuyển/sao chép khi đích trùng, lồng trong, hoặc chứa nguồn.
- Hủy giữa chừng khi ghi đè, nén, di chuyển trong ZIP.
- Tên file có `+`, `%`, dấu cách, tiếng Việt qua HTTP và FTP.
- Nhận file có `DISPLAY_NAME` chứa `../`.
- Một thư mục 200.000 file trên bản release.
