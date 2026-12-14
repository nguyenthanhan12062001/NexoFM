# NEXO FILE (NEXOFM) — COMPREHENSIVE PROJECT CONTEXT
Updated: 2026-12-14
Current Version: Stable v2.18.0 (Code: 21802) / Beta v2.19.0-beta.1 (Code: 21901)
Author: Nguyen Thanh An (GitHub: @nguyenthanhan12062001 / @thanhann224)

---

## 1. Project Overview & Identity
- **App Name**: Nexo File (NexoFM)
- **Application ID**: `com.nexo.filemanager.an`
- **Android Namespace**: `com.example`
- **Target SDK**: 36 (Android 16+), Min SDK: 26 (Android 8.0+)
- **Core Languages & Runtimes**: Kotlin 2.0+, Jetpack Compose (M3, BOM `2025.11.01`), Native C++17 (`libnexo_native.so`), Embedded PHP 8.3.17 CGI (`libphp_cgi.so`).
- **Core Philosophy**: A high-performance, bloat-free, extensible Android file management platform and local server environment with strict privacy, zero cloud lock-in, and native multi-threaded acceleration.

---

## 2. Complete Architecture & Module Structure
Nexo File adheres to a Clean, Feature-oriented Multi-Module Architecture with strict separation of presentation, domain logic, data persistence, and native components:

```
├── app/                  # App shell, MainActivity, Navigation, Preferences, Coordinators, Services
├── baselineprofile/      # Macrobenchmark Baseline Profile & Startup Profile generator
├── benchmark/            # Core & index microbenchmarks (SyntheticBenchmarkHarness)
├── core/                 # Shared domain models, formatting, search query parser, feature flags, NL search
├── designsystem/         # Material 3 theme, adaptive colors, icons, Coil WebP loaders, custom components
├── index/                # Normalized SQLite v2 + FTS5 indexing engine, FileOpJournalStore, cache & analyzer
├── fileaccess/           # File ops, CacheBudgetManager (64 MB LRU), ArchiveIsolationClient, WebServer, LAN
├── orchestrator/         # Central background task queue & progress coordinator (TaskForegroundService)
├── native/               # Native C++ core (libnexo_native.so) & JNI bridge (fstatat tree crawler, fast hasher)
├── feature-home/         # Home dashboard, storage summary, donut chart, recent files, plugin launcher
├── feature-browse/       # File explorer, split states, breadcrumbs, dual-pane, rich file viewers, archive sheet
├── feature-search/       # Full-text search screen, category, extension & color tag filters, NL search chips
├── feature-tasks/        # Active background tasks, progress meters, cancellation, Undo Journal viewer
└── feature-settings/     # Settings, Nexo Storage breakdown, plugin center, security lock, diagnostics benchmark
```

---

## 3. Key Subsystems & Technical Implementation

### A. Blazing-Fast Indexing & Search Engine (`:index`, `:native`, `:core`)
- **Native C++ Tree Scanner**: Multi-threaded POSIX `fstatat` system calls via JNI (`libnexo_native.so`) for near-instant recursive directory statistics, excluding noisy trees (`.git`, `node_modules`, `.cache`, `Android/media/*/cache`) by default.
- **Normalized SQLite v2 + FTS5**: Uses a normalized `dirs` table, integer category/MIME codes, partial size index (`>= 1 MB`), MediaStore pre-warming, and incremental `mtime` change pruning to cut index footprint by 50–60%.
- **Natural Language Search (`NaturalLanguageSearchParser`)**: Translates conversational Vietnamese and English queries (e.g., "tìm ảnh tuần này > 2mb", "large videos today") into structured FTS5 queries and interactive filter chips.

### B. Plugin System & Background Runtime (`:app`, `:fileaccess`, `:core`)
- **Modular Plugin Architecture**: Core features run as discoverable plugins (`PluginRegistry`, `BuiltInPluginCatalog`) that can be enabled or disabled dynamically with zero data loss.
- **Web Server Plugin**: Standalone HTTP server supporting static web hosting and full **PHP 8.3.17 CGI** with SQLite3/PDO_SQLITE and OpenSSL 3.3.2 compiled via Android NDK 27.
- **Background Persistence**: Backed by `NexoRuntimeManager` and foreground task services so web applications and background tasks continue running reliably.

### C. Advanced Archive & Isolated Worker (`:fileaccess`, `:feature-browse`)
- **Isolated Archive Process (`:archive`)**: Heavy archive listing and extraction run in an isolated Android process (`ArchiveIsolationService`) via AIDL (`IArchiveIsolationService`), protecting the main UI process from corruption or OOM.
- **O(1) Archive Tree Indexer (`ArchiveTreeIndexer`)**: Pre-indexes archive directory trees in memory to make 10,000+ entry navigation instantaneous (~0.138ms cold / ~0.046ms warm).
- **Interactive ZIP Management**: Browse subdirectories inside ZIP files like regular folders, view file previews, add clipboard items into archives, and copy/move/delete entries directly without full extraction.

### D. Storage Bloat Defense & Transparency (`:fileaccess`, `:index`)
- **Unified 64 MB Cache Budget (`CacheBudgetManager`)**: Enforces a shared 64 MB disk LRU cap across Coil image/thumbnail cache (192px WebP q70), archive previews, share/open staging, and web server temp files.
- **Volume-Local Trash (`.NexoTrash`)**: Non-duplicating trash directly on each storage volume/SD card with scheduled auto-cleanup (7, 14, 30 days) and single-tap Restore All / Empty Trash.
- **Operations Undo Journal (`FileOpJournalStore`)**: SQLite-backed `ops_journal` recording Copy, Move, Rename, and Batch Rename with preflight integrity verification before reverting changes.

### E. Security, Vault & UI Polish (`:app`, `:feature-settings`, `:designsystem`)
- **Safe Vault & `.nxvault` Encryption**: Hardware-backed biometric + PIN lock with configurable auto-lock timeout (Immediate, 1/5/15m, Never) plus portable PBKDF2-HMAC-SHA256 + AES-256-GCM `.nxvault` encrypted containers with zip-slip protection.
- **Hidden Diagnostics & Benchmark**: 7-tap version trigger in Settings › About opening the offline benchmark console (10k archive tree & 5k SQLite FTS5 tests).
- **Shizuku Integration**: Manage protected `/Android/data` and `/Android/obb` directories without full root access.
- **Quality Gates**: Gradle task `verifyModuleArchitecture` enforcing strict module boundaries (`:core` has no Android imports, `feature-*` modules never depend on `:app`), automated `open_source_licenses.json` generation (49 libraries), and Itemized Device Wipe dialog.

---

## 4. Build, Testing & CI/CD Pipelines
- **Centralized Versioning (`version.json`)**: Single source of truth driving `versionName`, `versionCode`, release notes, and OTA update manifests for dual channels (`stable` and `beta`).
- **Automated Workflows**: GitHub Actions CI/CD pipeline validating version monotonicity, workflow schemas, native `.so` synchronization, and architecture boundaries.
- **Robolectric & Unit Tests**: Comprehensive local JVM tests across `:core`, `:orchestrator`, `:index`, `:fileaccess`, `:native`, `:benchmark`, and `:app` configured with `@Config(sdk = [36])`.
