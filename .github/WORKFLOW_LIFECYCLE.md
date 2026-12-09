# Hệ thống Quản lý Vòng đời Workflow GitHub (CI/CD Lifecycle)

Tài liệu này quy định cách quản lý độc lập các tệp tự động hóa (`.github/workflows/`, `.github/actions/`, `scripts/ci/`, `gradle/versioning.gradle.kts`) tách biệt hoàn toàn với phiên bản ứng dụng (`version.json`, tag `v*`).

## 1. Quy ước đánh mốc phiên bản Workflow
- Tiền tố Git tag riêng cho CI/CD: **`ci-v<MAJOR>.<MINOR>.<PATCH>`** (ví dụ `ci-v1.0.0`).
- **Tuyệt đối không** dùng tag `v*` của ứng dụng để đánh dấu thay đổi workflow.
- Quy tắc tăng mốc (cập nhật trong `.github/workflow-version.json`):
  - **PATCH**: Sửa lỗi nhỏ, tối ưu cache, chỉnh sửa thông điệp log. Không bắt buộc tạo tag `ci-v*` cho mọi lần tinh chỉnh nhỏ.
  - **MINOR**: Thêm bước kiểm tra/báo cáo tương thích ngược, thêm đầu vào tùy chọn.
  - **MAJOR (Breaking)**: Thay đổi cấu trúc `workflow_call`, đổi tên secrets, thay đổi quy tắc ký APK hoặc vị trí artifact xuất ra. **Bắt buộc tạo tag `ci-v*` mới**.

## 2. Truy xuất & So sánh thay đổi Workflow
Sử dụng công cụ `scripts/ci/workflow_lifecycle.py`:
- Kiểm tra tính hợp lệ YAML, permissions, secrets và tham chiếu reusable actions:
  ```bash
  python3 scripts/ci/workflow_lifecycle.py --validate
  ```
- So sánh hai mốc/commit workflow và liệt kê job bị ảnh hưởng:
  ```bash
  python3 scripts/ci/workflow_lifecycle.py --diff ci-v1.0.0 HEAD
  ```
- Xem lịch sử thay đổi các tệp workflow:
  ```bash
  python3 scripts/ci/workflow_lifecycle.py --history
  ```

## 3. Rollback Workflow Độc lập (Không chạm source code ứng dụng)
Khi workflow mới gặp sự cố nhưng source code Android vẫn ổn định:
1. Kiểm tra commit/tag workflow ổn định gần nhất:
   ```bash
   git log --oneline -- .github/ scripts/ci/
   ```
2. Khôi phục **chỉ** thư mục workflow về mốc trước đó (tạo commit mới, giữ nguyên lịch sử Git và không di chuyển tag `v*` của app):
   ```bash
   python3 scripts/ci/workflow_lifecycle.py --rollback-plan <commit-or-ci-tag>
   git checkout <commit-or-ci-tag> -- .github/ scripts/ci/
   git commit -m "ci: rollback workflows to <commit-or-ci-tag>"
   ```
3. Kiểm tra lại bằng `./gradlew validateWorkflows` trước khi đẩy lên nhánh chính.

## 4. Truy nguyên mỗi lần thực thi (Provenance)
Mỗi bản build đều xuất tệp `build-provenance.json` đính kèm trong artifact và GitHub Release ghi rõ:
- `workflowFile`, `workflowRef`, `workflowVersion`
- `sourceCommitSha`, `gitRef`
- `appChannel`, `appVersionName`, `appVersionCode`
- `artifactName`, `artifactSha256`
- `externalActionsUsed`
