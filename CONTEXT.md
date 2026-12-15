# NEXO FILE (NEXOFM) — COMPREHENSIVE PROJECT CONTEXT
Updated: 2026-12-15
Current Version: Stable v3.1.0 (Code: 31000) / Beta v3.2.0-beta.1 (Code: 32001)
Author: Nguyen Thanh An (GitHub: @nguyenthanhan12062001 / @thanhann224)

---

## 1. Project Overview & Identity
- **App Name**: Nexo File (NexoFM)
- **Application ID**: `com.nexo.filemanager.an`
- **Android Namespace (`:app`)**: `com.nexo.filemanager.app`
- **Target SDK**: 36 (Android 16+), Min SDK: 26 (Android 8.0+)
- **Core Languages & Runtimes**: Kotlin 2.0+, Jetpack Compose (M3, BOM `2025.11.01`), Native C++17 (`libnexo_native.so`), Embedded PHP 8.3.17 CGI (`libphp_cgi.so`).
- **Core Philosophy**: A high-performance, bloat-free, extensible Android file management platform and local server environment with strict privacy, zero cloud lock-in, and native multi-threaded acceleration.

---

## 2. Complete Architecture & Module Structure
Nexo File adheres to a Clean, Feature-oriented Multi-Module Architecture with manual constructor DI (`NexoAppContainer` + `ViewModelProvider.Factory`) and per-feature `State + Action + Event` ViewModels:

```
├── app/                  # App shell, MainActivity, NexoAppContainer, Navigation Compose, Coordinators, Services
├── baselineprofile/      # Macrobenchmark Baseline Profile & Startup Profile generator
├── benchmark/            # Core & index microbenchmarks (SyntheticBenchmarkHarness 10k/100k)
├── core/                 # Pure JVM domain models, FileRef, NexoOutcome/NexoError, NaturalOrderComparator, NL search
├── designsystem/         # Material 3 theme tokens (AccentChoice), UiText, icons, Coil WebP loaders, components
├── index/                # Normalized SQLite v3 + FTS5 indexing engine, Schema/Query/Maintenance DAOs, FileOpJournalStore
├── fileaccess/           # Unified NexoFileSystem (Local/SAF/Shizuku/Archive/SMB/WebDAV) + FileSystemRouter, CacheBudget, WebServer
├── orchestrator/         # Per-volume background task queue & progress coordinator (TaskForegroundService)
├── native/               # Native C++ core (libnexo_native.so) & JNI bridge (fstatat tree crawler, 4-lane XXH64 hasher)
├── feature-home/         # HomeViewModel & dashboard, storage summary, donut chart, recent files, LAN cache
├── feature-browse/       # BrowseViewModel (SavedStateHandle), explorer, Shelf, Quick Look, split Rich File Viewers
├── feature-search/       # SearchViewModel, FTS5 full-text search, multi-value filters, fuzzy subsequence, NL chips
├── feature-tasks/        # TasksViewModel, active background tasks, progress meters, cancellation, Undo/Redo Journal
└── feature-settings/     # SettingsViewModel, modular Settings pages, Nexo Storage breakdown, plugin center, security lock
```

---

## 3. Key Subsystems & Technical Implementation

### A. Blazing-Fast Indexing & Search Engine (`:index`, `:native`, `:core`)
- **Native C++ Tree Scanner**: Multi-threaded POSIX `fstatat` system calls via JNI (`libnexo_native.so`) for near-instant recursive directory statistics, excluding noisy trees (`.git`, `node_modules`, `.cache`, `Android/media/*/cache`) by default.
- **Normalized SQLite v3 + FTS5**: Uses normalized `dirs` & `mime_types` tables, `name_lower` index-backed sorting, keyset cursor pagination (`queryDirectoryKeyset`), partial size index (`>= 1 MB`), MediaStore pre-warming, and incremental `mtime` change pruning.
- **Natural Language & Fuzzy Subsequence Search (`SearchQueryParser`, `NaturalLanguageSearchParser`)**: Supports multi-value `ext:`/`tag:`/`cat:` (`;` or `,`), conversational Vietnamese/English queries, and cancellable `Dispatchers.Default` fuzzy subsequence fallback over 20k SQL-filtered candidates.

### B. Unified Storage Abstraction & Manual DI (`:fileaccess`, `:app`)
- **`NexoFileSystem` & `FileSystemRouter`**: Routes operations transparently across Local, SAF, Shizuku, Archive, SMB, and WebDAV backends via unified `FileRef` handles.
- **Manual DI (`NexoAppContainer`)**: Single source of dependency wiring for coordinators, repositories, storage backends, and `ViewModelProvider.Factory` instances across all 5 feature ViewModels (`HomeViewModel`, `BrowseViewModel`, `SearchViewModel`, `TasksViewModel`, `SettingsViewModel`).

### C. Plugin System & Background Runtime (`:app`, `:fileaccess`, `:core`)
- **Modular Plugin Architecture**: Core features run as discoverable plugins (`PluginRegistry`, `BuiltInPluginCatalog`) that can be enabled or disabled dynamically with zero data loss.
- **Web Server Plugin**: Standalone HTTP server supporting static web hosting and full **PHP 8.3.17 CGI** with SQLite3/PDO_SQLITE and OpenSSL 3.3.2 compiled via Android NDK 27.
- **Background Persistence & Per-Volume Queues (`CentralTaskOrchestrator`)**: Serializes same-volume mutations to avoid thrashing while allowing parallel cross-volume transfers with deadlock-free sorted lock acquisition.

### D. Advanced Archive, Shelf & Quick Look (`:fileaccess`, `:feature-browse`)
- **Isolated Archive Process (`:archive`)**: Heavy archive listing and extraction run in an isolated Android process (`ArchiveIsolationService`) via AIDL (`IArchiveIsolationService`), protecting the main UI process from corruption or OOM.
- **O(1) Archive Tree Indexer (`ArchiveTreeIndexer`)**: Pre-indexes archive directory trees in memory to make 10,000+ entry navigation instantaneous.
- **Multi-Folder Shelf & Quick Look**: Persistent cross-folder staging shelf plus instant read-only Quick Look preview, complemented by modular Rich File Viewers (Code/Markdown, KeyStore, Hex, Image Gallery, PDF, Audio, Video).

### E. Storage Bloat Defense, Safety & Undo/Redo (`:fileaccess`, `:index`)
- **Unified 64 MB Cache Budget (`CacheBudgetManager`)**: Enforces a shared 64 MB disk LRU cap across Coil image/thumbnail cache, archive previews, share/open staging, and web server temp files.
- **Volume-Local Trash (`.NexoTrash`) & Batch Inserts**: Non-duplicating trash with single-transaction `insertTrashEntries` batching and scheduled auto-cleanup.
- **Operations Undo & Redo Journal (`FileOpJournalStore`)**: SQLite-backed `ops_journal` supporting Undo and Redo across Copy, Move, Rename, and Batch Rename with recursive `NativeCore.fastHash64` copy verification.

### F. Security, Diagnostics & Quality Gates (`:app`, `:feature-settings`, `:benchmark`)
- **Safe Vault & `.nxvault` Encryption**: Biometric + PIN lock with auto-lock timeout plus PBKDF2-HMAC-SHA256 + AES-256-GCM `.nxvault` containers.
- **R8 Release Hardening**: Explicit ProGuard keep rules protecting JNI callbacks, AIDL IPC stubs, kotlinx-serialization models, and SQLite driver native symbols.
- **Diagnostics & Automated Checks**: 7-tap version trigger in Settings › About (10k/100k stress benchmark), `verifyModuleArchitecture`, `validateVersionHistory`, `validateWorkflows`, and per-feature JVM test suites.

---

## 4. Build, Testing & CI/CD Pipelines
- **Centralized Versioning (`version.json`)**: Single source of truth driving `versionName`, `versionCode`, release notes, and OTA update manifests for `stable` (`3.1.0`) and `beta` (`3.2.0-beta.1`).
- **Automated Workflows**: GitHub Actions CI/CD pipeline validating version monotonicity, workflow schemas, native `.so` synchronization, Android Lint, and architecture boundaries.
- **Unit & Robolectric Tests**: Local JVM tests across `:core`, `:orchestrator`, `:index`, `:fileaccess`, `:native`, all 5 `feature-*` modules, `:benchmark`, and `:app` configured with `@Config(sdk = [36])`.
