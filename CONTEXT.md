# NEXO FILE (NEXOFM) — COMPREHENSIVE PROJECT CONTEXT
Updated: 2026-12-14
Current Version: Stable v2.19.0 (Code: 21902) / Beta v2.20.0-beta.1 (Code: 22001)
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
├── benchmark/            # Core & index microbenchmarks (SyntheticBenchmarkHarness 10k/100k)
├── core/                 # Shared domain models, formatting, search query parser, feature flags, NL search
├── designsystem/         # Material 3 theme, adaptive colors, icons, Coil WebP loaders, custom components
├── index/                # Normalized SQLite v2 + FTS5 indexing engine, FileOpJournalStore, cache & analyzer
├── fileaccess/           # File ops, CacheBudgetManager (64 MB LRU), ArchiveIsolationClient, WebServer, LAN
├── orchestrator/         # Per-volume background task queue & progress coordinator (TaskForegroundService)
├── native/               # Native C++ core (libnexo_native.so) & JNI bridge (fstatat tree crawler, fast hasher)
├── feature-home/         # Home dashboard, storage summary, donut chart, recent files, LAN offline cache modal
├── feature-browse/       # File explorer, Multi-Folder Shelf, Quick Look popup, dual-pane, rich file viewers
├── feature-search/       # Full-text search screen, multi-value filters, fuzzy subsequence fallback, NL chips
├── feature-tasks/        # Active background tasks, progress meters, cancellation, Undo/Redo Journal viewer
└── feature-settings/     # Settings, Nexo Storage breakdown, plugin center, security lock, 10k/100k benchmark
```

---

## 3. Key Subsystems & Technical Implementation

### A. Blazing-Fast Indexing & Search Engine (`:index`, `:native`, `:core`)
- **Native C++ Tree Scanner**: Multi-threaded POSIX `fstatat` system calls via JNI (`libnexo_native.so`) for near-instant recursive directory statistics, excluding noisy trees (`.git`, `node_modules`, `.cache`, `Android/media/*/cache`) by default.
- **Normalized SQLite v2 + FTS5**: Uses a normalized `dirs` table, integer category/MIME codes, partial size index (`>= 1 MB`), MediaStore pre-warming, and incremental `mtime` change pruning to cut index footprint by 50–60%.
- **Natural Language & Fuzzy Subsequence Search (`SearchQueryParser`, `NaturalLanguageSearchParser`)**: Supports multi-value `ext:`/`tag:`/`cat:` (`;` or `,`), conversational Vietnamese/English queries, and cancellable `Dispatchers.Default` fuzzy subsequence fallback over 20k SQL-filtered candidates when FTS returns fewer than 5 results.

### B. Plugin System & Background Runtime (`:app`, `:fileaccess`, `:core`)
- **Modular Plugin Architecture**: Core features run as discoverable plugins (`PluginRegistry`, `BuiltInPluginCatalog`) that can be enabled or disabled dynamically with zero data loss.
- **Web Server Plugin**: Standalone HTTP server supporting static web hosting and full **PHP 8.3.17 CGI** with SQLite3/PDO_SQLITE and OpenSSL 3.3.2 compiled via Android NDK 27.
- **Background Persistence & Per-Volume Queues (`CentralTaskOrchestrator`)**: Serializes same-volume mutations to avoid thrashing while allowing parallel cross-volume transfers with deadlock-free sorted lock acquisition.

### C. Advanced Archive, Shelf & Quick Look (`:fileaccess`, `:feature-browse`)
- **Isolated Archive Process (`:archive`)**: Heavy archive listing and extraction run in an isolated Android process (`ArchiveIsolationService`) via AIDL (`IArchiveIsolationService`), protecting the main UI process from corruption or OOM.
- **O(1) Archive Tree Indexer (`ArchiveTreeIndexer`)**: Pre-indexes archive directory trees in memory to make 10,000+ entry navigation instantaneous (~0.093ms cold / ~0.033ms warm).
- **Multi-Folder Shelf (`ShelfModalSheet`) & Quick Look (`QuickLookPopupDialog`)**: Persistent cross-folder staging shelf for batch Copy/Move/Share/Compress plus instant read-only Quick Look preview (downsampled images, PDF page 1, 128 KB bounded text, ZIP entry peek) on thumbnail long-press.

### D. Storage Bloat Defense, Safety & Undo/Redo (`:fileaccess`, `:index`)
- **Unified 64 MB Cache Budget (`CacheBudgetManager`)**: Enforces a shared 64 MB disk LRU cap across Coil image/thumbnail cache (192px WebP q70), archive previews, share/open staging, and web server temp files.
- **Volume-Local Trash (`.NexoTrash`) & Batch Inserts**: Non-duplicating trash with single-transaction `insertTrashEntries` batching and scheduled auto-cleanup (7, 14, 30 days).
- **Operations Undo & Redo Journal (`FileOpJournalStore`)**: SQLite-backed `ops_journal` supporting Undo and Redo across Copy, Move, Rename, and Batch Rename with preflight integrity verification and recursive `NativeCore.fastHash64` copy verification before source removal.

### E. Security, Diagnostics & Benchmarks (`:app`, `:feature-settings`, `:benchmark`)
- **Safe Vault & `.nxvault` Encryption**: Hardware-backed biometric + PIN lock with configurable auto-lock timeout plus portable PBKDF2-HMAC-SHA256 + AES-256-GCM `.nxvault` encrypted containers.
- **Hidden Diagnostics & 100k Stress Benchmark**: 7-tap version trigger in Settings › About supporting both `Quick (10k)` and `Stress (100k)` presets (archive p50/p95, deep SQLite pagination, sort switch, batch vs single trash, 20k fuzzy, `fastHash64` throughput, Quick Look TTFF, DB/heap footprint) with JSON export and `docs/performance.md`.
- **Shizuku Integration & Quality Gates**: `/Android/data` and `/Android/obb` management via Shizuku, `verifyModuleArchitecture`, `validateVersionHistory`, `validateWorkflows`, and CI `:app:lintDebug`.

---

## 4. Build, Testing & CI/CD Pipelines
- **Centralized Versioning (`version.json`)**: Single source of truth driving `versionName`, `versionCode`, release notes, and OTA update manifests for dual channels (`stable` and `beta`).
- **Automated Workflows**: GitHub Actions CI/CD pipeline validating version monotonicity, workflow schemas, native `.so` synchronization, Android Lint (`:app:lintDebug`), and architecture boundaries.
- **Robolectric & Unit Tests**: Comprehensive local JVM tests across `:core`, `:orchestrator`, `:index`, `:fileaccess`, `:native`, `:benchmark`, and `:app` configured with `@Config(sdk = [36])`.
