# NEXO FILE (NEXOFM) — CONTEXT.md
Updated: 2026-12-14
Version: Stable v2.18.0 (Code: 21802) / Beta v2.19.0-beta.1 (Code: 21901)
Author: Nguyen Thanh An

## 1. Project Overview
- **App Name**: Nexo File (NexoFM)
- **Package ID**: `com.nexo.filemanager.an`
- **Namespace**: `com.example`
- **Tech Stack**: Kotlin 2.0+, Jetpack Compose (M3, BOM `2025.11.01`), Native C++17 (`libnexo_native.so`), Embedded PHP 8.3.17 CGI (`libphp_cgi.so`), Normalized SQLite v2 + FTS5.

## 2. Key Achievements & Features (v2.18.0)
- **Isolated Archive Worker (`:archive`)**: Heavy archive extraction and listing run in a separate process (`android:process=":archive"`) via AIDL (`IArchiveIsolationService`), preventing OOM or crashes on the main UI process.
- **O(1) Archive Tree Indexer**: Pre-indexed archive directory trees handling 10,000+ entries instantly (navigation latency reduced from ~199ms to 0.138ms cold / 0.046ms warm).
- **Natural Language Search**: Translates Vietnamese and English conversational phrases (e.g., "tìm ảnh tuần này > 2mb", "large videos today") into structured FTS5 queries and filter chips.
- **Operations Undo Journal**: SQLite-backed `ops_journal` recording Copy, Move, Rename, and Batch Rename operations with preflight conflict checking before reverting actions.
- **Confirmed Junk Cleanup**: Deterministic rule-based Storage Analyzer cleanup scanner (`.tmp`, `.log`, stale installers >7d, OS thumbs) with preview/selection confirmation and Trash or permanent deletion.
- **Secure Vault & `.nxvault` Containers**: Hardware-backed biometric + PIN lock with configurable auto-lock timeouts (Immediate, 1/5/15m, Never) plus portable AES-256-GCM `.nxvault` encryption with zip-slip validation.
- **Hidden Diagnostics & Benchmark Screen**: 7-tap version trigger in Settings › About opening the offline benchmark suite (10k archive tree & 5k SQLite FTS5 tests).
- **Quality Gates & Open Source Manifest**: Gradle task `verifyModuleArchitecture` ensuring strict separation (`:core` has no Android imports, `feature-*` modules never depend on `:app`), automated `open_source_licenses.json` generation (49 libraries), and Itemized Device Wipe dialog.

## 3. Build & Test Verification
- All unit and Robolectric tests (`:core:test`, `:orchestrator:test`, `:index:testDebugUnitTest`, `:fileaccess:testDebugUnitTest`, `:native:testDebugUnitTest`, `:benchmark:testDebugUnitTest`, `:app:testDebugUnitTest`) pass successfully.
- Gradle build and version history validation (`validateVersionHistory`, `generateChangelog`, `validateWorkflows`, `verifyModuleArchitecture`, `generateOpenSourceLicenses`) verified successfully.
