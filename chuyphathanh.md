# Lưu ý trước khi phát hành công khai (Google Play / Store)

Hiện tại NexoFM được tối ưu để dùng cá nhân trên **Motorola Edge 2021** (gỡ lỗi, lấy Logcat từng app, chạy shell ADB qua Shizuku). Nếu sau này bạn phát hành công khai lên **Google Play**, hãy rà soát và gỡ/điều chỉnh các mục sau:

---

## 1. Mục cần gỡ bỏ bắt buộc (Google Play Policy)

### 1.1 Quyền `QUERY_ALL_PACKAGES`
- **Vị trí:** `app/src/main/AndroidManifest.xml`
  ```xml
  <uses-permission
      android:name="android.permission.QUERY_ALL_PACKAGES"
      tools:ignore="QueryAllPackagesPermission" />
  ```
- **Lý do:** Quyền này chỉ được Google Play duyệt cho ứng dụng diệt virus, launcher hoặc quản lý thiết bị doanh nghiệp. Trình quản lý tệp thông thường sẽ bị từ chối nếu không giải trình được nhu cầu quét toàn bộ app.
- **Cách xử lý khi phát hành:**
  - Xóa dòng `QUERY_ALL_PACKAGES` khỏi `AndroidManifest.xml`.
  - Giữ lại khối `<queries>` (`android.intent.action.MAIN` + `LAUNCHER` và `moe.shizuku.privileged.api`) — đủ để App Logcat thấy các app có icon trên màn hình chính và chính NexoFM mà vẫn hợp lệ Play Store.

### 1.2 Tự cập nhật APK từ GitHub & quyền `REQUEST_INSTALL_PACKAGES`
- **Vị trí:**
  - `app/src/main/AndroidManifest.xml` (`<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />`)
  - `fileaccess/.../GitHubAutoUpdater.kt` & phần kiểm tra cập nhật trong `feature-settings` / `NexoMainViewModel.kt`.
- **Lý do:** Google Play cấm ứng dụng tải và tự cài APK từ nguồn ngoài Play Store (GitHub Releases).
- **Cách xử lý khi phát hành:** Gỡ luồng tải/cài APK trong app (hoặc chuyển sang Google Play In-App Updates) và gỡ `REQUEST_INSTALL_PACKAGES` nếu không cần cài APK cục bộ từ người dùng.

---

## 2. Mục cần cân nhắc ẩn/gỡ theo bản phát hành

### 2.1 Màn hình Nhà phát triển ẩn (Terminal, App Logcat, Shizuku Shell)
- **Vị trí chính:**
  - `app/src/main/java/com/nexo/filemanager/app/dev/DeveloperConsoleCoordinator.kt`
  - `fileaccess/src/main/kotlin/com/nexo/filemanager/fileaccess/LocalShellExecutor.kt`
  - `fileaccess/src/main/kotlin/com/nexo/filemanager/fileaccess/ShizukuFileService.kt` (hàm `execCommandStream` / `stopCommand` / `getCommandExitCode`)
  - `feature-settings/src/main/kotlin/com/nexo/filemanager/feature/settings/SettingsDeveloperPage.kt`
  - `feature-settings/src/main/kotlin/com/nexo/filemanager/feature/settings/SettingsDeveloperTerminalTab.kt`
  - `feature-settings/src/main/kotlin/com/nexo/filemanager/feature/settings/SettingsAppLogcatSheet.kt`
- **Lưu ý:**
  - Hiện tính năng này ẩn sau thao tác chạm 7 lần vào dòng Phiên bản trong phần Giới thiệu (`SettingsSecurityAndAccessPages.kt`), không lộ ra người dùng thường.
  - Nếu phát hành bản Play thuần cho người dùng phổ thông và không muốn giữ shell tùy ý (`sh -c`), có thể vô hiệu hóa thao tác mở khóa 7 lần hoặc cắt phần `DeveloperConsoleCoordinator`.

### 2.2 Khai báo `MANAGE_EXTERNAL_STORAGE`
- **Vị trí:** `app/src/main/AndroidManifest.xml`
- **Lưu ý:** Cần điền biểu mẫu *All files access* trên Google Play Console khi phát hành (hợp lệ cho ứng dụng File Manager chính thống).

---

## 3. Tóm tắt checklist nhanh trước khi build bản Play Store
1. Xóa `<uses-permission android:name="android.permission.QUERY_ALL_PACKAGES" ... />` trong `app/src/main/AndroidManifest.xml`.
2. Tắt/gỡ `GitHubAutoUpdater` (tự tải APK ngoài Store) và cân nhắc quyền `REQUEST_INSTALL_PACKAGES`.
3. Kiểm tra lại thông tin `applicationId`, keystore release và khai báo Play Console (All Files Access + Data Safety).
4. Chạy lại `./gradlew verifyModuleArchitecture :core:test :fileaccess:testDebugUnitTest :feature-settings:testDebugUnitTest :app:testDebugUnitTest`.
