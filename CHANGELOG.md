# Nexo File — Stable Changelog

_Tự động tổng hợp từ `version.json` và lịch sử Git. Kênh `stable` hoàn toàn tách biệt._

## 2.11.0 (Code: 21102) — 2026-12-10
- **Kênh:** `stable` · **Tag:** `v2.11.0`
- Introduced Nexo File Plugin System & Background Runtime with Plugin Center, Web Server Plugin (Static + PHP 8.3.17 CGI with PDO_SQLITE & OpenSSL), Safe Vault disable gating, and automated CI .so artifact push.

## 2.10.0 (Code: 21002) — 2026-12-10
- **Kênh:** `stable` · **Tag:** `v2.10.0`
- App & user-data storage optimization: release R8 shrinking (72.7 MB -> 10.5 MB DEX) with ABI filters, automatic OTA APK/.part cleanup, bounded disk caches (Coil 48 MB, Thumbnails 36 MB, Archive preview 24 MB), SQLite incremental auto_vacuum & WAL truncation, shared .NexoTrash placement + orphan cleanup, backup exclusions, and real disk-backed Clear Cache.

## 2.9.0 (Code: 20902) — 2026-12-10
- **Kênh:** `stable` · **Tag:** `v2.9.0`
- Overhauled video player with TextureView aspect-ratio fix, rotation-aware sizing, Fit/Crop toggle, ±10s double-tap seek, 0.5x–2x speed, mute/loop, pinch zoom, and auto-hiding controls; upgraded image gallery with conflict-free zoom/swipe, prefetching, 90° rotation, EXIF details, and fullscreen chrome.

## 2.8.0 (Code: 20802) — 2026-12-10
- **Kênh:** `stable` · **Tag:** `v2.8.0`
- Fixed cold-start auto-reindexing race, excluded video/OS thumbnail caches from image search & category, enabled direct file viewing/actions in Search, fixed Search status bar insets & keyboard auto-popup, re-tap Browse to return root, Home storage distribution donut chart, APK-as-ZIP browsing, Properties size cleanup, Trash Restore All / Clear All, and toolbar/folder color pickers.

## 2.7.0 (Code: 20705) — 2026-12-10
- **Kênh:** `stable` · **Tag:** `v2.7.0`
- Major startup & media viewer speed optimization, interactive ZIP management, SQLite-backed Storage Analyzer with chart & smart duplicate rules, thumbnail disk cache, file color tags, inline folder sizes, dual-pane diff, scheduled Trash auto-cleanup, and foreground task notifications.

## 2.6.3 (Code: 20605) — 2026-12-10
- **Kênh:** `stable` · **Tag:** `v2.6.3`
- Fixed startup onboarding flicker, resolved repeated indexing & rescan state races, fixed Storage Analyzer duplicate-scan hangs/deadlock, and significantly reduced Storage Analyzer CPU usage.

## 2.6.2 (Code: 20604) — 2026-12-09
- **Kênh:** `stable` · **Tag:** `v2.6.2`
- Added Native C++ Core status indicator (green/gray dot) in the About settings screen.

## 2.6.1 (Code: 20603) — 2026-12-09
- **Kênh:** `stable` · **Tag:** `v2.6.1`
- Fixed JNI UnsatisfiedLinkError issues with robust graceful fallback in NativeCore and general stability fixes.

## 2.6.0 (Code: 20602) — 2026-12-09
- **Kênh:** `stable` · **Tag:** `v2.6.0`
- Comprehensive power-user suite: Storage Analyzer, Rich File Viewers (.md, .jks, .p12, Hex, PDF), Multi-Format Archives (AES-256 ZIP, 7Z, TAR, RAR4), Multi-Tab & Dual-Pane Browsing, Batch Rename & Deep Properties, Wi-Fi Share & LAN clients, Biometric + PIN Lock with Quick-Peek & Recovery, Safe Vault, App Manager, and OS Intents.

## 2.5.0 (Code: 20502) — 2026-12-09
- **Kênh:** `stable` · **Tag:** `v2.5.0`
- Automatic SQLite index corruption self-healing, real-time FileObserver auto-refresh, verified file deletion & Trash across native/SAF/Shizuku, and complete 10-locale localization synchronization.

## 2.4.0 (Code: 20402) — 2026-12-09
- **Kênh:** `stable` · **Tag:** `v2.4.0`
- Streaming ZIP archive compression/extraction & direct viewer, overwrite conflict & interactive paste dialogs, task cancel confirmation, one-finger fast scroll, PDF/Video/Audio/APK thumbnail loaders, and streamlined synchronized Settings UI.

## 2.3.0 (Code: 20302) — 2026-12-09
- **Kênh:** `stable` · **Tag:** `v2.3.0`
- Complete bilingual localization synchronization (Vietnamese & English) across all extended settings and refined settings UI.

## 2.2.0 (Code: 20200) — 2026-12-09
- **Kênh:** `stable` · **Tag:** `v2.2.0`
- Expanded comprehensive Settings suite with 4 advanced configuration groups (General, Interface, File Management, Compression).

## 2.1.0 (Code: 20100) — 2026-12-09
- **Kênh:** `stable` · **Tag:** `v2.1.0`
- Added smart dynamic fading scrollbars to Browse, Search, and Tasks tabs.

## 2.0.0 (Code: 20000) — 2026-12-09
- **Kênh:** `stable` · **Tag:** `v2.0.0`
- Nexo File 2.0 complete UI/UX redesign (Electric Cyan/Teal workspace, contextual Back & scroll state) and resilient GitHub Releases auto-updater.

## 1.2.0 (Code: 10202) — 2026-12-09
- **Kênh:** `stable` · **Tag:** `v1.2.0`
- Major indexing speedup: multi-threaded C++ fstatat tree scanner, producer-consumer Channel pipeline, MediaStore pre-warm, SQLite WAL concurrent read connection, name-only FTS5 bulk rebuild, and folder mtime incremental pruning.

## 1.1.0 (Code: 10102) — 2026-12-09
- **Kênh:** `stable` · **Tag:** `v1.1.0`
- Added Shizuku permission & elevated access for Android/data and Android/obb, prebuilt .so support, and CI Android SDK fixes.

## 1.0.0 (Code: 10000) — 2026-12-09
- **Kênh:** `stable` · **Tag:** `v1.0.0`
- Initial Stable release of Nexo File.

## 2.13.0 (Code: 21302) — 2026-12-11
- **Kênh:** `stable` · **Tag:** `v2.13.0`
- Comprehensive Compose performance overhaul, Baseline Profile, unified 64MB LRU cache budget, normalized SQLite v2 database, scan exclusions, and automated .so synchronization.

## 2.15.0 (Code: 21500) — 2026-12-11
- **Kênh:** `stable` · **Tag:** `v2.15.0`
- Added actual application icon rendering for Android/data and Android/obb folders with Coil WebP caching.

## 2.17.0 (Code: 21700) — 2026-12-11
- **Kênh:** `stable` · **Tag:** `v2.17.0`
- Restricted app icon rendering strictly to direct package root folders under Android/data and Android/obb.

## 2.18.0 (Code: 21802) — 2026-12-14
- **Kênh:** `stable` · **Tag:** `v2.18.0`
- Isolated :archive process, O(1) ArchiveTreeIndexer (10k entries), Natural Language Search, Undo Journal, Confirmed Cleanup, AES-256-GCM .nxvault + Safe Vault auto-lock, 7-tap Diagnostics Benchmark, Feature Flags, Open Source Licenses, Itemized Wipe, and CI/architecture gates.

## 2.19.0 (Code: 21902) — 2026-12-14
- **Kênh:** `stable` · **Tag:** `v2.19.0`
- Compact UI & collapsible toolbar, Multi-Folder Shelf, Fuzzy Subsequence search fallback & multi-value filters, Undo/Redo Operations Journal, Per-Volume task queues & recursive copy-verify hashing, Quick Look long-press preview, offline LAN cache, batched Trash inserts, 100k Stress Benchmarks (docs/performance.md), and CI Android Lint gate.

