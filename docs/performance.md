# Nexo File (NexoFM) — Performance & Stress Benchmarks

This document records verified baseline and stress benchmarks for Nexo File's indexing, archive traversal, search, file integrity hashing, and bulk trash subsystems.

## Test Environment

- **Runtime**: Android Gradle Test Executor (JVM + Robolectric SDK 36, `AndroidSQLiteDriver` WAL mode)
- **Dataset Generator**: `com.nexo.filemanager.benchmark.SyntheticBenchmarkHarness`
- **Archive Indexer**: `com.nexo.filemanager.core.archive.ArchiveTreeIndexer`
- **Index Engine**: `com.nexo.filemanager.index.NexoIndexDatabase` (Normalized Schema v2 + SQLite FTS5 trigram)
- **Hash Engine**: `com.nexo.filemanager.nativecore.NativeCore.fastHash64` (JNI native C++ / JVM FNV-64 fallback in JVM unit test runner)

---

## 1. Archive Tree Navigation (`10,000` Entries: Legacy O(N) Scan vs O(1) Pre-Indexed Tree)

Reproduced via:
```bash
./gradlew :benchmark:testDebugUnitTest --tests "*.ArchiveAndIndexBaselineBenchmarkTest" --no-daemon
```

| Metric | Legacy Scan (Before) | `ArchiveTreeIndexer` (After) | Improvement |
| --- | ---: | ---: | --- |
| Background Index Build | 71.826 ms (folder scan) | 58.408 ms (one-time BG) | Off main thread |
| Cold Navigation (10 folders) | 59.510 ms | **0.093 ms** | **~640x faster** |
| Warm Median Navigation (10 folders) | 27.836 ms | **0.033 ms** | **~843x faster** |

---

## 2. Comprehensive Quick (`10k`) & Stress (`100k`) Benchmark Suites

Reproduced via:
```bash
./gradlew :benchmark:testDebugUnitTest --tests "*.Stress100kBenchmarkTest" --no-daemon
```
Also runnable interactively on any physical Android device via **Settings › About › tap Version 7 times** (supports switching between `Quick (10k)` and `Stress (100k)` presets and exporting JSON reports).

### 2.1 Archive Tree & Navigation Latency

| Metric | `Quick (10k)` | `Stress (100k)` |
| --- | ---: | ---: |
| Entries / Folders | 10,000 / 200 | 100,000 / 1,000 |
| Background Tree Build | 119.12 ms | 520.30 ms |
| Cold Lookup (10 navs) | 0.056 ms | 0.038 ms |
| Warm Lookup p50 (10 navs) | 0.004 ms | 0.003 ms |
| Warm Lookup p95 (10 navs) | 0.026 ms | 0.021 ms |
| Index Heap Delta | 18.00 MB | 22.92 MB |

### 2.2 SQLite Normalized v2 + FTS5 Engine

| Metric | `Quick (10k)` | `Stress (100k)` |
| --- | ---: | ---: |
| Bulk Insert + FTS5 Rebuild | 612.01 ms | 1,173.65 ms |
| Open 1st Page (`LIMIT 100`) | 53.57 ms | 374.90 ms |
| Deep Pagination (`OFFSET 5k` / `50k`) | 52.63 ms | 614.48 ms |
| Sort Switch (3x `SIZE`/`MODIFIED`/`NAME`) | 73.98 ms | 651.29 ms |
| FTS5 Filtered Query (`asset_005 ext:pdf`) | 13.01 ms | 58.14 ms |
| Compacted DB + WAL Footprint | 1.94 MB | 18.34 MB |

### 2.3 Operations, Trash Batching, Fuzzy Fallback & Preview TTFF

| Operation | `Quick (10k)` | `Stress (100k)` | Notes |
| --- | ---: | ---: | --- |
| Batch Trash (`2,000` rows, single TX) | **22.99 ms** | **7.34 ms** | vs 364.97 ms / 267.63 ms single-row loop (**15.9x–36.5x faster**) |
| Fuzzy Subsequence Fallback (`20k` candidates) | 239.82 ms | 2,339.15 ms | Runs on `Dispatchers.Default`, cancellable via `ensureActive()` |
| `NativeCore.fastHash64` Throughput | 221.2 MB/s | 373.6 MB/s | Recursive copy-verify (`8 MB` / `16 MB` payload; JVM FNV-64 path) |
| Quick Look `128 KB` Text TTFF | 5.984 ms | 2.292 ms | Bounded `128 KB` head read for instant popup preview |
| Total Suite Heap Delta | 25.00 MB | 45.51 MB | Peak heap headroom stays safely within 256–512 MB app limits |
