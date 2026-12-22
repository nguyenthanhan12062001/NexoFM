# NexoFM 3.1.1 — Phân tích lỗi khựng/rung khi vuốt & Đề xuất tối ưu, nâng cấp

> **Phạm vi điều tra**: `feature-browse` (`BrowseScreen.kt`, `BrowseScreenComponents.kt`), `designsystem` (`NexoScrollbar.kt`, `ThumbnailLoader.kt`, `NexoFileItems.kt`).  
> **Triệu chứng**: Khi vuốt lên lần đầu hoặc vuốt lên mạnh (fast fling), danh sách bị khựng (frame drop) và thanh công cụ/danh sách bị rung (jitter/oscillation).

---

## Phần 1: Nguyên nhân gốc rễ (Root Causes)

### 1. Vòng lặp `onSizeChanged` + `.layout` trên thanh công cụ thu gọn (Gây **rung & khựng**)
**Vị trí**: `feature-browse/src/main/kotlin/com/nexo/filemanager/feature/browse/BrowseScreen.kt` (dòng 522–527, 754–862)

```kotlin
.onSizeChanged { measured ->
    if (measured.height > 0 && toolbarFullHeightPx != measured.height) {
        toolbarFullHeightPx = measured.height
        toolbarScrollBehavior.state.heightOffsetLimit = -measured.height.toFloat()
    }
}
.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val offset = if (toolbarFullHeightPx > 0) toolbarScrollBehavior.state.heightOffset else 0f
    val visibleHeight = (placeable.height + offset).roundToInt().coerceIn(0, placeable.height)
    layout(placeable.width, visibleHeight) {
        placeable.placeRelative(0, offset.roundToInt())
    }
}
```

- **Tại sao bị rung (jitter)**:
  - Trong Jetpack Compose, modifier bọc từ ngoài vào trong nên `.onSizeChanged` nhận kích thước **đã bị cắt (`visibleHeight`)** trả về từ `.layout`, không phải chiều cao gốc (`placeable.height`).
  - Ở cú **vuốt lên lần đầu**, `heightOffset` giảm xuống (ví dụ `-20f`), `.layout` thu nhỏ `visibleHeight` (ví dụ `120px` -> `100px`). Ngay lập tức `onSizeChanged` nhận `100 != 120` và **ghi đè `heightOffsetLimit = -100f`**, rồi `-80f`, `-60f`... cho đến khi `visibleHeight == 0` (lúc này `heightOffsetLimit` bị kẹt ở một giá trị âm rất nhỏ như `-4f`).
  - Khi **vuốt lên mạnh (fling)** hoặc buông tay, `TopAppBarDefaults.enterAlwaysScrollBehavior()` chạy `flingAnimationSpec` và `snapAnimationSpec` dựa trên `heightOffsetLimit` đã bị hỏng, khiến `heightOffset` bị kẹp/giật qua lại và làm toàn bộ danh sách rung lắc.
- **Tại sao bị khựng (stutter)**:
  - `PullToRefreshBox` chứa `LazyColumn`/`LazyVerticalGrid` dùng `Modifier.weight(1f)` nằm ngay bên dưới thanh công cụ trong cùng một `Column`.
  - Mỗi frame `visibleHeight` thay đổi, `Column` phải **re-measure và re-layout toàn bộ `LazyColumn`/`LazyVerticalGrid`**, đồng thời làm lộ các item mới ở cạnh dưới đúng lúc người dùng vừa bắt đầu vuốt -> gây rớt frame ngay cú vuốt đầu tiên.

---

### 2. `NexoVerticalScrollbar` recompose mỗi frame & sai dấu offset
**Vị trí**: `designsystem/src/main/kotlin/com/nexo/filemanager/designsystem/components/NexoScrollbar.kt` (dòng 40–250)

1. **Đọc `state.layoutInfo` trực tiếp trong Composition** (dòng 60 & 171): khiến `NexoVerticalScrollbar` (cả bản `LazyListState` và `LazyGridState`) **recompose ở mọi frame cuộn (60–120fps)** thay vì đọc trong `derivedStateOf` hoặc `graphicsLayer`/`Canvas`.
2. **Sai dấu `firstVisibleItem.offset`** (dòng 77 & 196):
   ```kotlin
   // Hiện tại:
   val currentScrollOffset = (firstVisibleItem.index * averageItemSize) + firstVisibleItem.offset
   ```
   Trong Compose, `firstVisibleItem.offset` (và `offset.y`) là **số âm hoặc 0** khi item đầu tiên cuộn qua mép trên. Cộng số âm làm `currentScrollOffset` bị âm ở item 0 rồi nhảy bậc khi chuyển sang item 1, khiến thanh trượt bị giật. Phải là `- firstVisibleItem.offset`.
3. **`pointerInput(totalItemsCount, viewportHeight)` bị restart liên tục**: khi thanh công cụ thu gọn làm đổi `viewportHeight` hoặc khi `renderedLimit` tăng, `pointerInput` hủy và khởi tạo lại coroutine gesture.

---

### 3. Quá tải khi vuốt mạnh (Fast Fling) ở thư mục nhiều file
1. **Prefetch thumbnail không kiểm soát tốc độ cuộn** (`BrowseScreen.kt`, dòng 545–588):
   - Mỗi lần `lastVisible` thay đổi 1 đơn vị, `snapshotFlow` lập tức build và `enqueue` 20 `ImageRequest` vào Coil (gồm cả decode frame video `MediaMetadataRetriever`, trang đầu PDF `PdfRenderer`, icon APK...).
   - Khi vuốt mạnh qua nhiều item, hàng trăm request bị đẩy vào hàng đợi dù item đó đã trôi khỏi màn hình, gây áp lực bộ nhớ/GC và khựng UI.
2. **Format lại toàn bộ metadata khi mở rộng slice** (`BrowseScreen.kt`, dòng 495–518):
   - Khi cuộn qua mốc `renderedLimit` (`500`, `1000`, `1500`...), `displayedEntries` thay đổi làm `produceState` chạy lại `NexoFileMetadataFormatter.formatBatch` trên **toàn bộ danh sách từ đầu** thay vì chỉ format phần mới mở rộng.
3. **Recompose từng item khi thumbnail tải xong** (`ThumbnailLoader.kt`, dòng 300–322):
   - `NexoFileThumbnailOrBadge` dùng `var hasLoadedThumb by remember { mutableStateOf(false) }` để ẩn `NexoFileBadgeIcon` trong `onSuccess` của `AsyncImage`, gây thêm 1 lần recompose cho mỗi row/tile ngay trong lúc cuộn.

---

## Phần 2: Hướng dẫn Fix lỗi chi tiết (Code Fixes)

### Fix 1: Loại bỏ vòng lặp `onSizeChanged` & tránh re-measure `LazyColumn`/`LazyVerticalGrid`
**File**: `feature-browse/src/main/kotlin/com/nexo/filemanager/feature/browse/BrowseScreen.kt`

#### Cách A (Khuyên dùng — Mượt tuyệt đối, 0 re-measure):
Đặt thanh công cụ Sort/View/Hidden làm **overlay** trong `Box` phía trên danh sách và dùng `graphicsLayer` để trượt theo `heightOffset`, đồng thời truyền `contentPadding.top` (hoặc giữ khoảng trống đầu danh sách) để `LazyColumn`/`LazyVerticalGrid` **không bao giờ đổi chiều cao viewport**.

#### Cách B (Sửa trực tiếp trên cấu trúc `Column` hiện tại, ít thay đổi layout nhất):
Bỏ `toolbarFullHeightPx` + `.onSizeChanged`, cập nhật `heightOffsetLimit` từ `placeable.height` **bên trong `.layout`** (chỉ cập nhật khi `placeable.height` thực sự thay đổi):

```kotlin
// Bỏ: var toolbarFullHeightPx by remember { mutableIntStateOf(0) }
// Bỏ: .onSizeChanged { ... }

Row(
    modifier = Modifier
        .fillMaxWidth()
        .clipToBounds()
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val targetLimit = -placeable.height.toFloat()
            if (placeable.height > 0 && toolbarScrollBehavior.state.heightOffsetLimit != targetLimit) {
                toolbarScrollBehavior.state.heightOffsetLimit = targetLimit
            }
            val offset = toolbarScrollBehavior.state.heightOffset.coerceIn(targetLimit, 0f)
            val visibleHeight = (placeable.height + offset).roundToInt().coerceIn(0, placeable.height)
            layout(placeable.width, visibleHeight) {
                placeable.placeRelative(0, offset.roundToInt())
            }
        }
        .graphicsLayer {
            alpha = (1f - toolbarScrollBehavior.state.collapsedFraction).coerceIn(0f, 1f)
        }
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 8.dp, vertical = 2.dp),
    ...
)
```

> **Lưu ý thêm**: Nếu vẫn thấy hơi giật khi buông tay ở cuối cú vuốt (do `enterAlwaysScrollBehavior` tự snap), có thể dùng `TopAppBarDefaults.enterAlwaysScrollBehavior(snapAnimationSpec = null)` hoặc `pinnedScrollBehavior()` để không tự giật lại chiều cao `LazyColumn` sau khi ngón tay rời màn hình.

---

### Fix 2: Tối ưu `NexoVerticalScrollbar` (Zero-Recomposition khi cuộn + sửa dấu offset)
**File**: `designsystem/src/main/kotlin/com/nexo/filemanager/designsystem/components/NexoScrollbar.kt`

1. Sửa dấu offset từ `+` thành `-`:
   - Cho `LazyListState`:
     ```kotlin
     val currentScrollOffset = (firstVisibleItem.index * averageItemSize) - firstVisibleItem.offset
     ```
   - Cho `LazyGridState`:
     ```kotlin
     val currentScrollOffset = (firstVisibleRow * averageItemSize) - firstVisibleItem.offset.y
     ```
2. Bọc tính toán `ScrollbarMetrics` bằng `remember(state) { derivedStateOf { ... } }` và chỉ đọc giá trị đó bên trong `graphicsLayer { translationY = ... }` hoặc `Canvas` (`drawBehind`) để **không recompose** composable ở mỗi frame cuộn.
3. Trong `pointerInput`, dùng `val currentTotalItems by rememberUpdatedState(totalItemsCount)` và `val currentViewportHeight by rememberUpdatedState(viewportHeight)` với `Modifier.pointerInput(Unit)` để không bị hủy gesture giữa chừng.

---

### Fix 3: Fling-aware Thumbnail Prefetch & tránh recompose `AsyncImage`
**File 1**: `feature-browse/src/main/kotlin/com/nexo/filemanager/feature/browse/BrowseScreen.kt` (dòng 545–588)

Dùng `collectLatest` kết hợp `delay(70L)` (chỉ prefetch khi người dùng dừng fling hoặc cuộn chậm) và kiểm tra `isScrollInProgress`:

```kotlin
LaunchedEffect(
    displayedEntries,
    listState.currentPath,
    displayPrefs.viewMode,
    displayPrefs.showThumbnails,
    displayPrefs.pdfThumbnails,
    displayPrefs.videoThumbnails,
    displayPrefs.musicArtwork,
    displayPrefs.apkIcons,
) {
    if (!displayPrefs.showThumbnails || displayedEntries.isEmpty()) return@LaunchedEffect
    snapshotFlow {
        val lastVisible = if (displayPrefs.viewMode == ViewMode.DETAILS) {
            lazyListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        } else {
            lazyGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        }
        val isScrolling = if (displayPrefs.viewMode == ViewMode.DETAILS) {
            lazyListState.isScrollInProgress
        } else {
            lazyGridState.isScrollInProgress
        }
        lastVisible to isScrolling
    }.distinctUntilChanged().collectLatest { (lastVisible, isScrolling) ->
        if (displayedEntries.isEmpty()) return@collectLatest
        if (isScrolling) {
            delay(80L) // Tránh spam decode khi đang fling tốc độ cao
        }
        val start = (lastVisible + 1).coerceAtLeast(0)
        val end = (lastVisible + 20).coerceAtMost(displayedEntries.lastIndex)
        if (start > end) return@collectLatest
        val requests = withContext(Dispatchers.Default) {
            // build requests...
        }
        val loader = context.imageLoader
        for (req in requests) {
            loader.enqueue(req)
        }
    }
}
```

**File 2**: `designsystem/src/main/kotlin/com/nexo/filemanager/designsystem/components/ThumbnailLoader.kt` (dòng 300–322)
- Loại bỏ `var hasLoadedThumb by remember(...) { mutableStateOf(false) }` và `onSuccess`/`onError` state toggle.
- Dùng `rememberAsyncImagePainter(model = request)` kết hợp kiểm tra `painter.state is AsyncImagePainter.State.Success` hoặc render `NexoFileBadgeIcon` làm nền bên dưới `AsyncImage` mà không cần toggle `Boolean` state (hoặc đặt `alpha` trong `graphicsLayer`).

---

### Fix 4: Format metadata tăng dần (Incremental Metadata Formatting)
**File**: `feature-browse/src/main/kotlin/com/nexo/filemanager/feature/browse/BrowseScreen.kt` (dòng 501–518)

Thay vì gọi `formatBatch` lại từ `0..renderedLimit` mỗi lần `renderedLimit` tăng thêm 500:
- Dùng `mutableStateMapOf` hoặc tích lũy `Map<String, String>` theo `currentPath` + `sort/displayPrefs`, chỉ gọi `formatBatch` cho phần `entries.subList(formattedCount, displayedEntries.size)`.

---

## Phần 3: Đề xuất nâng cấp tính năng & tối ưu mượt hơn

### 1. Nâng cấp Fast Scroll Bubble thông minh (Context-Aware Scrubber)
- **Hiện tại**: `NexoVerticalScrollbar` chỉ hiển thị số thứ tự `${approxIndex + 1}` (`1, 2, 3...`).
- **Đề xuất**: Truyền thêm `sectionLabelProvider: (Int) -> String` vào `NexoVerticalScrollbar` để hiển thị:
  - Ký tự đầu tên file (`A`, `B`, `C`...) khi sort theo **Name**.
  - Tháng/Năm (`12/2026`, `11/2026`...) khi sort theo **Date**.
  - Mốc dung lượng (`> 100 MB`, `10 MB`...) khi sort theo **Size**.
- Kết hợp `HapticFeedbackType.TextHandleMove` nhẹ mỗi khi chữ cái/nhóm thay đổi.

### 2. Nút "Lên đầu trang" (Scroll-to-Top) & Chạm Breadcrumb để cuộn lên đầu
- Khi `firstVisibleItemIndex > 10`, hiển thị nút mini pill "Lên đầu" (hoặc cho phép chạm vào tiêu đề thư mục trên `TopAppBar`) để gọi `lazyListState.animateScrollToItem(0)` và reset `toolbarScrollBehavior.state.heightOffset = 0f`.

### 3. Tối ưu Compose Stability (`@Immutable` + `remember`)
- Đánh dấu `@Immutable` cho `FileRowUiModel` (trong `designsystem`) và bọc `remember(...)` quanh việc tạo `FileRowUiModel` cũng như các lambda `onClick`/`onLongClick`/`onMoreClick` trong `BrowseSelectableRowSlot` và `BrowseSelectableGridSlot` (`BrowseScreenComponents.kt`).
- Giúp Compose Compiler skip hoàn toàn việc recompose các row không thay đổi trạng thái selection khi cuộn.

### 4. Bổ sung kịch bản cuộn vào `baselineprofile`
- Dự án đã có sẵn module `:baselineprofile` và `androidx.profileinstaller`.
- Nên bổ sung kịch bản **mở thư mục lớn + cuộn nhanh (fling) lên/xuống nhiều lần** vào `BaselineProfileGenerator` để AOT-compile trước các hot-path của `BrowseScreen`, `LazyColumn`, `LazyVerticalGrid` và `Coil` vào bản release APK, loại bỏ hoàn toàn hiện tượng khựng do JIT ở lần cuộn đầu tiên sau khi cài app.


---

## Phần 4: Điều tra & Đề xuất nâng cấp giao diện (Rõ nét, Tương phản, Icon)

> **Vấn đề ghi nhận**: Giao diện hiện tại có cảm giác mờ nhạt, thiếu độ tách bạch giữa thư mục và tệp, độ đậm nhạt chữ không phân cấp rõ.

### 1. Nguyên nhân gốc rễ về giao diện
1. **Lỗi Font Weight (`NexoTheme.kt`, dòng 114–119)**:
   - File `designsystem/src/main/res/font/plus_jakarta_sans.ttf` chỉ nặng **29 KB** (bản static Regular 400).
   - Tuy nhiên `PlusJakartaSans` trong `NexoTheme.kt` lại gán cả `Normal`, `Medium`, `SemiBold`, `Bold` trỏ vào cùng 1 file này:
     ```kotlin
     val PlusJakartaSans = FontFamily(
         Font(R.font.plus_jakarta_sans, FontWeight.Normal),
         Font(R.font.plus_jakarta_sans, FontWeight.Medium),
         Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
         Font(R.font.plus_jakarta_sans, FontWeight.Bold),
     )
     ```
   - Hệ quả: Toàn bộ chữ `SemiBold` / `Bold` (tiêu đề, tên thư mục) đều bị render ở độ dày Regular (400), làm mất hoàn toàn sự phân cấp đậm/nhạt.
2. **Icon Thư mục & Tệp dùng chung một khung mờ (`NexoFileIcons.kt`, dòng 110–134)**:
   - `NexoTintedIconBox` bọc mọi icon (cả thư mục lẫn tệp) vào ô vuông bo góc `tint.copy(alpha = 0.14f)` + viền `0.22f`, bên trong là icon nhỏ `56%` (`~23.5.dp`). Thư mục và tệp trông na ná nhau, thiếu độ nổi khối.
3. **Độ tương phản màu chữ & nền thấp (`NexoTheme.kt`, dòng 126–200)**:
   - **Dark Mode**: `onSurface` (`0xFFE6F0F4`) hơi xám, `onSurfaceVariant` (`0xFF91A7B3`) chìm trên nền tối `0xFF070E12`, metadata dùng `labelSmall` (`11.sp`) nên khó đọc nhanh.
   - **Light Mode**: `background` (`0xFFF3F8FA`) và `surface` (`0xFFF7FBFC`) quá sát nhau, thiếu sự tách lớp rõ ràng.

---

### 2. Đề xuất nâng cấp giao diện cụ thể

#### A. Sửa Font & Phân cấp kiểu chữ (Typography)
- **Thay hoặc bổ sung đủ bộ font weight**:
  - Thêm đủ 4 file weight (`regular`, `medium`, `semibold`, `bold`) cho `Plus Jakarta Sans` (hoặc dùng Variable Font như `Inter` / `Roboto Flex`), hoặc chuyển về `FontFamily.SansSerif` (Roboto hệ thống có sẵn đủ weight 400/500/600/700 rất sắc nét).
- **Phân cấp rõ trong `NexoFileItems.kt` (dòng 363–382)**:
  - **Tên thư mục**: `FontWeight.SemiBold` (600), `15.5.sp`–`16.sp`, màu `onSurface` sáng/đậm rõ.
  - **Tên tệp**: `FontWeight.Medium` (500), `15.sp`.
  - **Metadata (size, ngày, số mục)**: nâng từ `11.sp` lên `12.sp` (`bodySmall`) để đọc thoáng và rõ hơn.

#### B. Thiết kế lại Icon Thư mục & Tệp (Kiểu Material Files / ZArchiver)
1. **Tách biệt Thư mục (Folder) khỏi khung mờ**:
   - Bỏ khung vuông `alpha = 0.14f` cho thư mục. Vẽ **Folder Icon dạng đặc (Filled / Two-Tone)** kích thước lớn hơn (`34.dp–38.dp`) với màu vàng hổ phách ấm (`#F59E0B`) hoặc màu Accent, phần gáy tab trên đậm hơn phần thân để tạo khối.
   - **Smart Folder Badges**: Tự động hiển thị icon nhỏ bên trong thư mục cho các thư mục phổ biến (`Download`, `DCIM`, `Pictures`, `Music`, `Documents`, `Android`) giống Material Files.
2. **Icon Tệp (File) sắc nét hơn**:
   - Dùng icon tờ giấy gập góc có **nhãn đuôi file ngắn** (`PDF`, `ZIP`, `APK`, `MP4`) hoặc tăng độ đậm nền badge (`alpha = 0.18f–0.24f`) để tách hẳn với khối ngang của Thư mục.
3. **Tùy chọn Icon Style trong Settings**:
   - Cho phép người dùng chọn giữa *Material Solid*, *Classic Z (ZArchiver-style)*, và *Minimal Tinted*.

#### C. Nâng độ tương phản bảng màu (`NexoTheme.kt`)
- **Dark Mode**:
  - `onBackground` / `onSurface`: nâng lên `0xFFF3F7F9` (trắng sạch hơn).
  - `onSurfaceVariant`: nâng từ `0xFF91A7B3` lên `0xFFADC0CA`.
- **Light Mode**:
  - `surface` / nền danh sách: dùng trắng sạch `0xFFFFFFFF`, còn `background` / toolbar dùng `0xFFEEF4F7` để tách lớp rõ.
  - `onSurfaceVariant`: làm đậm hơn (`0xFF3A4C55`).
