# Nexo File — Stable Changelog

_Tự động tổng hợp từ `version.json` và lịch sử Git. Kênh `stable` hoàn toàn tách biệt._

## 3.0.0 (Code: 30000) — 2026-12-14
- **Kênh:** `stable` · **Tag:** `v3.0.0`
- Comprehensive architectural overhaul (Modularization & Clean MVVM), SQLite v3 index upgrade with name_lower & keyset pagination, Native C++ 4-lane XXH64 hasher & UTF-8 fuzzy scorer, Manual DI container, and 100k stress test suite.

## 3.1.1 (Code: 31100) — 2026-12-15
- **Kênh:** `stable` · **Tag:** `v3.1.1`
- System version bump, optimized UI Modularization and release build stability.

## 3.1.2 (Code: 31200) — 2026-12-22
- **Kênh:** `stable` · **Tag:** `v3.1.2`
- Full multi-weight Vietnamese fonts (Plus Jakarta Sans 400–700, JetBrains Mono 400–500), sharper contrast, two-tone smart folder icons (Modern/Classic/Minimal), 120Hz scroll optimizations (overlay toolbar, zero-recomposition scrollbar & thumbnails, fling-aware prefetch, incremental metadata), scroll-to-top pill & section bubble, and :native XXH64/fuzzy JNI parity with release fail-fast.

## 3.1.3 (Code: 31300) — 2026-12-22
- **Kênh:** `stable` · **Tag:** `v3.1.3`
- Custom app-wide .ttf/.otf font import with optional weight slots; 3-phase Home/Browse UX & gesture overhaul (Quick Filter, Quick Look popup, Media-first grid, virtual archive:// tabs, storage drawer, Dual-Pane drag & drop, Audio Mini Player, instant Undo, desktop shortcuts); Native C++ naturalSortIndices/BatchStats/UTF-8 fuzzy; and hardened R8 keep rules.

## 3.1.4 (Code: 31400) — 2026-12-22
- **Kênh:** `stable` · **Tag:** `v3.1.4`
- Fix stuck spinner on runUiCritical TimeoutCancellationException, fix Baseline Profile package prefix to com/nexo/filemanager/app, upgrade FileOperationsExecutor copy (512 KB buffer, concurrent small files, byte/speed progress, mid-file pause/cancel + partial cleanup), and isolate background SQLite WAL read connection + debounce Home refresh.

## 3.1.5 (Code: 31500) — 2026-12-22
- **Kênh:** `stable` · **Tag:** `v3.1.5`
- Hidden Developer Console (7 taps on About version) with aShell-inspired Terminal (Shizuku ParcelFileDescriptor pipe streaming + app sandbox fallback, presets, bookmarks, history, macros, search/highlight, export .txt, destructive command warning), live Logcat viewer, Native & SQLite Inspector (VACUUM + Rebuild FTS5), Feature Flags reset, relocated custom font import (Font Size kept in Interface), unlockable Hacker Theme (Green/Amber/Cyan + blinking cursor), and dynamic Terminal launcher shortcut.

