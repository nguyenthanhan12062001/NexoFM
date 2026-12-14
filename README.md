# Nexo File

<p align="center">
  <img src="docs/screenshots/home.png" alt="Nexo File Logo" width="120"/>
</p>
<h3 align="center">A high-performance, extensible Android file manager & local server platform powered by Kotlin, Jetpack Compose, Native C++, and embedded PHP Runtime.</h3>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026%2B)-green?logo=android" alt="Platform"/>
  <img src="https://img.shields.io/badge/Language-Kotlin%20%7C%20C%2B%2B17%20%7C%20PHP%208.3-blue?logo=kotlin" alt="Language"/>
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20(M3)-purple?logo=jetpackcompose" alt="Jetpack Compose"/>
  <img src="https://img.shields.io/badge/Stable-v2.18.0-success?logo=github" alt="Stable Version"/>
  <img src="https://img.shields.io/badge/Beta-v2.19.0--beta.1-orange?logo=github" alt="Beta Version"/>
  <img src="https://img.shields.io/badge/License-MIT-yellow" alt="License"/>
</p>

<p align="center">
  <a href="#-overview">Overview</a> •
  <a href="#-key-features">Key Features</a> •
  <a href="#-plugin-system--background-runtime">Plugin System</a> •
  <a href="#-screenshots">Screenshots</a> •
  <a href="#-architecture">Architecture</a> •
  <a href="#-technology-stack">Tech Stack</a> •
  <a href="#-building--development">Building</a> •
  <a href="#-ci--automated-releases">CI/CD</a> •
  <a href="#-license">License</a>
</p>

---

## 📖 Overview

**Nexo File (NexoFM)** is an open-source, feature-packed Android file management platform designed for speed, security, and extensibility. Going beyond standard file operations, Nexo File pairs a high-speed SQLite FTS5 search engine and native C++ file crawler (`libnexo_native.so`) with a modular **Plugin Architecture** and a standalone **Background Runtime** capable of running static and PHP 8.x CGI web servers right from your Android device.

Whether inspecting 100,000+ files instantly, running deep storage deduplication, managing compressed archives, sharing files over LAN/Wi-Fi, or developing local web applications with PHP & SQLite, Nexo File provides a modern, bloat-free Material Design 3 experience without telemetry or cloud lock-in.

---

## ✨ Key Features

### 🧩 Plugin System & Power Tools
- **Plugin Center** – Built-in modular plugins that can be enabled, disabled, and configured independently with zero data loss.
- **Web Server Plugin** – Standalone HTTP server supporting static web hosting and full **PHP 8.3.17 CGI** with SQLite3/PDO_SQLITE and OpenSSL.
- **Storage Analyzer** – Visual donut chart distribution, largest file detection, and smart duplicate detection with automated retention policies.
- **Wi-Fi Transfer & LAN Network** – Browser-based local file transfer and local network client discovery.
- **Safe Vault & `.nxvault` Encryption** – Hardware-backed biometric + PIN lock with configurable auto-lock timeout (Immediate, 1/5/15m, Never) plus portable PBKDF2-HMAC-SHA256 + AES-256-GCM `.nxvault` encrypted archive containers with zip-slip protection.
- **Confirmed Junk Cleanup** – Rule-based Storage Analyzer cleanup scanner (`.tmp`/`.log`, stale installers, OS thumb junk, empty folders) with preview/selection confirmation and Trash or permanent delete execution.
- **Operations Undo Journal** – SQLite-backed `ops_journal` recording Copy, Move, Rename, and Batch Rename with preflight integrity verification before reverting changes.
- **App Manager** – Inspect installed user and system packages, export APKs, view signatures, and explore APK internal assets.

### ⚡ Blazing-Fast Indexing & Search
- **Native C++ Tree Scanner** – Leverages multi-threaded POSIX `fstatat` system calls via JNI (`libnexo_native.so`) for near-instant recursive directory statistics, excluding noisy trees (`.git`, `node_modules`, `.cache`, `Android/media/*/cache`) by default.
- **Normalized SQLite v2 + FTS5 Search** – Uses a normalized `dirs` table, integer category/MIME codes, partial size index (`>= 1 MB`), MediaStore pre-warming, and incremental `mtime` change pruning to cut index footprint by 50–60% while keeping keyword & filter searches instant.
- **Natural Language & Smart Query Filters** – Instant filtering by categories, color tags (`tag:red`), and natural-language phrases (e.g. "large videos", "pdf this week", "apk files") rendered as interactive filter chips.

### 🗜️ Advanced Archive Operations
- **Isolated Archive Worker (`:archive`) & O(1) Tree Index** – Heavy ZIP/7Z/TAR/RAR parsing runs in an isolated Android process (`ArchiveIsolationService`) backed by a prebuilt O(1) `ArchiveTreeIndexer` (10,000-entry 10-step navigation improved from `199.167 ms` -> `0.138 ms` cold / `59.390 ms` -> `0.046 ms` warm in JVM microbenchmarks).
- **Interactive ZIP Management** – Browse subdirectories inside ZIP files like regular folders, view file previews, add clipboard items into archives, and copy/move/delete entries directly without full extraction.
- **Multi-Format Extraction** – Support for standard ZIP, password-protected AES-256 ZIP, 7Z, TAR, and RAR4 archives.
- **Inspect APKs as ZIP** – Seamlessly open and inspect `.apk`, `.apks`, and `.xapk` bundles.

### 🎬 Rich Media Viewers & Compose Smoothness
- **Pre-Compiled Baseline Profile** – Dedicated `:baselineprofile` Macrobenchmark module + `profileinstaller` for AOT compilation of cold start, Browse scrolling, ZIP inspection, and Search without Play Store cloud profiles.
- **Zero-Jank UI Pipeline** – Compose 1.9 BOM (`2025.11.01`) with stability configuration, decoupled route-scoped `StateFlow` collection, 250ms throttled indexing progress, precomputed row metadata on `Dispatchers.Default`, and 20-item-ahead Coil thumbnail prefetching.
- **Aspect-Ratio Accurate Video Player** – Hardware-accelerated `TextureView` player with rotation correction, Fit/Crop toggling, ±10s double-tap seeking, and 0.5x–2.0x playback speed.
- **Smooth Image Gallery** – Conflict-free zoom/swipe pager with ahead-of-time prefetching and EXIF metadata viewer.
- **Rich File Previews** – Built-in previewers for Markdown (`.md`), Java KeyStores (`.jks`, `.p12`), Hex viewer, PDF viewer, text, code, and audio.

### 🛡️ Storage Bloat Defense & Transparency
- **Unified 64 MB Cache Budget** – `CacheBudgetManager` enforces a shared 64 MB disk LRU cap across Coil image/thumbnail cache (192px WebP q70), archive previews, share/open staging, and web server temp files (with automatic `tmp/` cleanup on server stop).
- **Nexo Storage Inspector** – Dedicated **Settings → Nexo Storage** page displaying exact per-category disk usage (thumbnails, archive previews, staging, web server temp/sessions, update APKs, SQLite index + WAL, fallback trash) with per-category clear/compact controls.
- **Optimized Binary Size** – Production release R8 shrinking (reducing DEX from ~72.7 MB down to ~10.5 MB) with strict ABI filtering (`arm64-v8a`, `armeabi-v7a`).
- **Database Self-Healing** – Incremental SQLite `auto_vacuum`, WAL truncation, index corruption recovery, and non-blocking background index rebuilds.
- **Volume-Local Trash** – Non-duplicating `.NexoTrash` directly on each storage volume/SD card with scheduled auto-cleanup (7, 14, 30 days) and single-tap Restore All / Empty Trash.

### ☁️ Cloud Storage (Đang cập nhật)
- **Google Drive / OneDrive / Dropbox:** *Đang cập nhật* — Hiện tại Nexo File tập trung tối ưu lưu trữ cục bộ, LAN (SMB/FTP/SFTP/WebDAV) và Wi-Fi Transfer; tích hợp lưu trữ đám mây đang được cập nhật trong các phiên bản tới.

### 🔓 Elevated System Access
- **Shizuku Integration** – Manage protected `/Android/data` and `/Android/obb` directories without requiring full root access.

---

## 🔌 Plugin System & Background Runtime

Nexo File features a decoupled runtime architecture designed for long-running and modular background services:

```
Nexo File Platform
├── Plugin API & Registry (PluginRegistry, Built-in Plugins)
│   ├── Storage Analyzer Plugin
│   ├── Web Server Plugin (Static + PHP 8.3 CGI)
│   ├── Wi-Fi Transfer Plugin
│   ├── Safe Vault Plugin
│   ├── App Manager Plugin
│   └── LAN Network Plugin
├── Nexo Runtime Manager (Lifecycle, Coroutine Scopes, Foreground Tasks)
└── Background Services (TaskForegroundService, Web Server Daemon)
```

### Web Server Plugin & Embedded PHP Runtime
The Web Server Plugin turns your Android device into a local development server:
- **Static Hosting:** High-throughput HTTP static file server with custom port selection, document root binding, directory listings, and automatic MIME-type detection.
- **Embedded PHP 8.3.17 CGI:** Cross-compiled natively with Android NDK 27 for `arm64-v8a` and `armeabi-v7a` (`libphp_cgi.so`).
- **Standard Extensions:** Statically linked with **OpenSSL 3.3.2**, **SQLite 3.47.2** (`pdo_sqlite`, `sqlite3`), `zlib`, `mbstring`, `session`, `ctype`, `filter`, `tokenizer`, `fileinfo`, and `posix`.
- **Zero External Dependencies:** Works out-of-the-box on non-rooted Android 8.0+ devices without requiring Termux, PRoot, or third-party package managers.
- **Background Persistence:** Backed by `NexoRuntimeManager` and Android Foreground Services so your web application continues serving requests even when switching apps or locking the screen.

---

## 📸 Screenshots

<p align="center">
  <img src="docs/screenshots/home.png" width="260" alt="Home Screen"/>
  <img src="docs/screenshots/detail.png" width="260" alt="Browse Screen"/>
  <img src="docs/screenshots/settings.png" width="260" alt="Settings Screen"/>
</p>

---

## 🛠️ Technology Stack

| Layer | Technologies |
|---|---|
| **Language** | Kotlin 2.0+, C++17 (POSIX/NDK), PHP 8.3 |
| **UI Framework** | Jetpack Compose (BOM `2025.11.01` / Compose 1.9), Material Design 3 (M3) |
| **Performance** | Baseline Profile (`:baselineprofile` + `profileinstaller`), Compose Stability Config |
| **Concurrency** | Kotlin Coroutines, Scoped `StateFlow`, Sampled Pipeline |
| **Database & Indexing** | Normalized SQLite v2 + FTS5 (Bundled SQLite Driver), WAL Mode |
| **Native Core (C++)** | `libnexo_native.so` (`fstatat` directory crawler, 64-bit fast hasher) |
| **Native Web Runtime** | `libphp_cgi.so` (PHP 8.3.17 + OpenSSL 3.3.2 + SQLite 3.47.2) |
| **Archive Engine** | Zip4j (AES-256 ZIP), Apache Commons Compress, 7-Zip |
| **Image & Media** | Coil 2.7 (unified 64 MB LRU, 192px WebP decoders), SurfaceView |
| **System Access** | Shizuku API (v13+), Storage Access Framework (SAF) |
| **Security & Auth** | AndroidX Biometric, EncryptedSharedPreferences |
| **Build System** | Gradle (Kotlin DSL), AGP 9.x, Android NDK r27b, CMake 3.22 |

---

## 🏗️ Architecture

Nexo File adheres to a Clean, Feature-oriented Architecture with strict separation of presentation, domain logic, data persistence, and native modules:

```
├── app/                  # App shell, MainActivity, Navigation, Preferences, Services
├── baselineprofile/      # Macrobenchmark Baseline Profile & Startup Profile generator
├── benchmark/            # Core & index microbenchmarks
├── core/                 # Shared domain models, formatting, search query parser
├── designsystem/         # Material 3 theme, adaptive colors, icons, Coil WebP loaders
├── index/                # Normalized SQLite v2 + FTS5 indexing engine, cache & analyzer
├── fileaccess/           # File ops, CacheBudgetManager (64 MB LRU), Archive, WebServer, LAN
├── orchestrator/         # Central background task queue & progress coordinator
├── native/               # Native C++ core (libnexo_native.so) & JNI bridge
├── feature-home/         # Home dashboard, storage summary, recent files, plugin launcher
├── feature-browse/       # File explorer, split states, breadcrumbs, dual-pane, viewers
├── feature-search/       # Full-text search screen, category & color tag filters
├── feature-tasks/        # Active background tasks, progress meters, cancellation
└── feature-settings/     # Settings, Nexo Storage breakdown, plugin center, security, OTA
```

---

## 🚀 Building & Development

### Prerequisites
- **Android Studio:** Ladybug / Meerkat or newer.
- **JDK:** OpenJDK 17 or 21.
- **Android SDK:** Platform API 36, Build-Tools 36.0.0.
- **Android NDK:** Version `27.2.12479018` and CMake `3.22.1` (optional for standard app development; prebuilt native `.so` libraries are bundled in the repository).

### Clone & Build

```bash
# Clone the repository
git clone https://github.com/nguyenthanhan12062001/NexoFM.git
cd NexoFM

# Validate version metadata and workflows
./gradlew validateVersionHistory validateWorkflows

# Run unit and Robolectric tests
./gradlew :core:test :fileaccess:testDebugUnitTest :app:testDebugUnitTest

# Build Debug APK
./gradlew :app:assembleDebug

# Build Release APK (with R8 shrinking & ABI filters)
./gradlew :app:assembleRelease
```

### Compiling PHP 8.x Runtime (Cross-Compilation)
The automated script in `scripts/ci/build_php_android.sh` cross-compiles static zlib, OpenSSL, SQLite, and PHP 8.3.17 (`php-cgi`) using the Android NDK for `arm64-v8a` and `armeabi-v7a`:

```bash
export ANDROID_NDK_ROOT="/path/to/android-ndk-r27b"
chmod +x scripts/ci/build_php_android.sh
./scripts/ci/build_php_android.sh
```
Output binaries are placed in `app/src/main/jniLibs/{arm64-v8a,armeabi-v7a}/libphp_cgi.so`.

---

## 🔄 CI/CD & Automated Releases

Nexo File utilizes a production-grade GitHub Actions pipeline with dual-channel versioning:

- **Centralized Metadata (`version.json`):** Single source of truth driving `versionName`, `versionCode`, release notes, and update manifests.
- **Dual Channels:** Independent `stable` (e.g. `v2.18.0`) and `beta` (e.g. `v2.19.0-beta.1`) release streams.
- **Automated Native Sync:** GitHub Actions builds native C++ (`libnexo_native.so`) and PHP (`libphp_cgi.so`), caches outputs, and pushes prebuilt binaries back to `jniLibs` with safe rebase-retry mechanisms.
- **Built-in OTA Auto-Updater:** Nexo File checks `version.json` on GitHub Releases, notifies the user of new updates, verifies required SHA-256 release manifest checksums, and installs updates directly in-app.
- **Diagnostics & Architecture Verification:** Built-in 7-tap version diagnostics & microbenchmark console, Feature Flags manager, generated Open Source Licenses manifest, and Gradle `verifyModuleArchitecture` boundary checks.

---

## 🤝 Contributing

Contributions are warmly welcomed!

1. Fork the repository.
2. Create a feature branch: `git checkout -b feature/my-new-feature`.
3. Commit your changes: `git commit -m 'feat: add support for XYZ'`.
4. Run validation checks: `./gradlew validateVersionHistory validateWorkflows`.
5. Push to the branch: `git push origin feature/my-new-feature`.
6. Open a Pull Request.

---

## 📄 License

This project is licensed under the **MIT License** - see the [LICENSE](LICENSE) file for details.

---

## 👨‍💻 Author

**Nguyen Thanh An**
- GitHub: [@nguyenthanhan12062001](https://github.com/nguyenthanhan12062001) / [@thanhann224](https://github.com/thanhann224)
- Repository: [nguyenthanhan12062001/NexoFM](https://github.com/nguyenthanhan12062001/NexoFM)
- Email: thanhann224@gmail.com

<p align="center">
  Made with ❤️ for high-performance Android file management.
</p>
