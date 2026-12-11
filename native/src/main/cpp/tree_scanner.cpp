#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdint>
#include <cstring>
#include <deque>
#include <dirent.h>
#include <fcntl.h>
#include <mutex>
#include <string>
#include <sys/stat.h>
#include <thread>
#include <unordered_map>
#include <vector>

namespace nexo {

namespace {

constexpr size_t kTargetChunkBytes = 256 * 1024;
constexpr size_t kMaxChunkBytes = 480 * 1024;
constexpr size_t kMaxQueuedChunks = 8;

constexpr uint8_t kDirFlagRescanned = 0x01;
constexpr uint8_t kDirFlagSingleChunk = 0x02;

inline void appendUint8(std::vector<uint8_t>& buf, uint8_t v) {
    buf.push_back(v);
}

inline void appendUint16(std::vector<uint8_t>& buf, uint16_t v) {
    const size_t pos = buf.size();
    buf.resize(pos + sizeof(v));
    std::memcpy(buf.data() + pos, &v, sizeof(v));
}

inline void appendInt32(std::vector<uint8_t>& buf, int32_t v) {
    const size_t pos = buf.size();
    buf.resize(pos + sizeof(v));
    std::memcpy(buf.data() + pos, &v, sizeof(v));
}

inline void appendInt64(std::vector<uint8_t>& buf, int64_t v) {
    const size_t pos = buf.size();
    buf.resize(pos + sizeof(v));
    std::memcpy(buf.data() + pos, &v, sizeof(v));
}

inline void writeInt32At(std::vector<uint8_t>& buf, size_t offset, int32_t v) {
    std::memcpy(buf.data() + offset, &v, sizeof(v));
}

inline void appendBytes(std::vector<uint8_t>& buf, const char* data, size_t len) {
    const size_t pos = buf.size();
    buf.resize(pos + len);
    std::memcpy(buf.data() + pos, data, len);
}

inline int64_t statMtimeMillis(const struct stat& st) {
    return static_cast<int64_t>(st.st_mtim.tv_sec) * 1000LL +
           static_cast<int64_t>(st.st_mtim.tv_nsec) / 1000000LL;
}

inline std::string normalizeDirPath(const std::string& path) {
    if (path.size() <= 1) return path;
    size_t end = path.size();
    while (end > 1 && path[end - 1] == '/') {
        --end;
    }
    return path.substr(0, end);
}

struct PackedChunk {
    std::vector<uint8_t> bytes;
    int32_t entryCount = 0;
};

} // namespace

/**
 * Multi-threaded C++ work-stealing filesystem tree scanner.
 * Worker threads never touch JNI; they push compact packed binary chunks into a bounded queue,
 * and the single JNI consumer thread polls chunks into a reused DirectByteBuffer.
 *
 * Chunk binary format (little-endian):
 *   [4 bytes] int32 dir_block_count
 *   Repeated dir_block_count times:
 *     [2 bytes] uint16 parentPathLenBytes
 *     [P bytes] UTF-8 parentPath
 *     [8 bytes] int64 dirMtimeMillis
 *     [1 byte]  uint8 dirFlags (bit 0 = rescanned, bit 1 = complete single chunk)
 *     [4 bytes] int32 fileEntryCount
 *     Repeated fileEntryCount times:
 *       [1 byte]  flags (bit 0 = isDir, bit 1 = isHidden, bit 2 = hasStat)
 *       [8 bytes] int64 size
 *       [8 bytes] int64 mtimeMillis
 *       [2 bytes] uint16 nameLengthBytes
 *       [N bytes] UTF-8 filename
 */
class NativeTreeScanSession {
public:
    NativeTreeScanSession(
        std::string rootPath,
        bool includeHidden,
        bool skipAndroidDir,
        std::vector<std::string> excludedPrefixes,
        std::unordered_map<std::string, int64_t> knownDirMtimes,
        int requestedThreads
    ) : includeHidden_(includeHidden),
        skipAndroidDir_(skipAndroidDir),
        excludedPrefixes_(std::move(excludedPrefixes)),
        knownDirMtimes_(std::move(knownDirMtimes)) {

        const std::string normalizedRoot = normalizeDirPath(rootPath);
        int threads = requestedThreads;
        if (threads <= 0) {
            const unsigned hw = std::thread::hardware_concurrency();
            threads = (hw >= 6) ? 4 : (hw >= 3 ? 3 : 2);
        }
        if (threads > 6) threads = 6;

        dirQueue_.push_back(normalizedRoot);
        pendingDirs_.store(1, std::memory_order_release);
        runningWorkers_.store(threads, std::memory_order_release);

        workers_.reserve(static_cast<size_t>(threads));
        for (int i = 0; i < threads; ++i) {
            workers_.emplace_back([this]() { workerLoop(); });
        }
    }

    ~NativeTreeScanSession() {
        cancel();
        joinAll();
    }

    void cancel() {
        cancelled_.store(true, std::memory_order_release);
        workCv_.notify_all();
        chunkCv_.notify_all();
    }

    /**
     * Returns:
     *  > 0 : entryCount copied into outBuffer (or 0? Wait: dir-only updates may have 0 file entries?
     *        We always ensure caller distinguishes 0=EOF vs -2=timeout/retry via return codes!)
     * Return contract:
     *  > 0  : total file/dir entries in this chunk (written to outBuffer)
     *   -1  : timed out waiting for next chunk (no chunk ready yet, scan still active; check pause/cancel)
     *    0  : scan finished completely (EOF, no more chunks)
     *  < -1 : error (e.g. null/small buffer)
     */
    int32_t pollChunk(uint8_t* outBuffer, int32_t bufferCapacity, int32_t waitMillis) {
        if (!outBuffer || bufferCapacity < 1024) return -2;

        std::unique_lock<std::mutex> lock(chunkMutex_);
        if (readyChunks_.empty() && !producerFinished_ && !cancelled_.load(std::memory_order_acquire)) {
            if (waitMillis > 0) {
                chunkCv_.wait_for(lock, std::chrono::milliseconds(waitMillis), [this]() {
                    return !readyChunks_.empty() || producerFinished_ || cancelled_.load(std::memory_order_acquire);
                });
            }
        }

        if (readyChunks_.empty()) {
            if (producerFinished_ || cancelled_.load(std::memory_order_acquire)) {
                return 0;
            }
            return -1; // Timeout, keep polling
        }

        PackedChunk chunk = std::move(readyChunks_.front());
        readyChunks_.pop_front();
        chunkCv_.notify_all();
        lock.unlock();

        if (chunk.bytes.size() > static_cast<size_t>(bufferCapacity)) {
            return -3;
        }
        std::memcpy(outBuffer, chunk.bytes.data(), chunk.bytes.size());
        return chunk.entryCount;
    }

    void joinAll() {
        for (auto& t : workers_) {
            if (t.joinable()) t.join();
        }
        workers_.clear();
    }

private:
    static bool isDefaultExcludedDirName(const char* name) {
        if (!name || name[0] == '\0') return false;
        return std::strcmp(name, ".git") == 0 ||
               std::strcmp(name, "node_modules") == 0 ||
               std::strcmp(name, ".cache") == 0 ||
               std::strcmp(name, ".gradle") == 0 ||
               std::strcmp(name, "__pycache__") == 0 ||
               std::strcmp(name, ".thumbnails") == 0 ||
               std::strcmp(name, ".thumbs") == 0 ||
               std::strcmp(name, ".NexoTrash") == 0;
    }

    static bool endsWithAndroidMediaPkg(const std::string& parentDirPath) {
        // Matches .../Android/media/<pkg>
        const size_t pos = parentDirPath.rfind("/Android/media/");
        if (pos == std::string::npos) return false;
        const size_t after = pos + 15; // strlen("/Android/media/")
        if (after >= parentDirPath.size()) return false;
        return parentDirPath.find('/', after) == std::string::npos;
    }

    bool isExcluded(const std::string& path) const {
        if (path.find("/Android/media/") != std::string::npos &&
            path.size() >= 6 &&
            path.compare(path.size() - 6, 6, "/cache") == 0) {
            return true;
        }
        for (const auto& prefix : excludedPrefixes_) {
            if (!prefix.empty() && path.rfind(prefix, 0) == 0) {
                return true;
            }
        }
        return false;
    }

    void pushChunk(PackedChunk&& chunk) {
        if (chunk.bytes.size() <= 4 || chunk.entryCount <= 0) return;
        std::unique_lock<std::mutex> lock(chunkMutex_);
        chunkCv_.wait(lock, [this]() {
            return readyChunks_.size() < kMaxQueuedChunks || cancelled_.load(std::memory_order_acquire);
        });
        if (cancelled_.load(std::memory_order_acquire)) return;
        readyChunks_.push_back(std::move(chunk));
        chunkCv_.notify_all();
    }

    void workerLoop() {
        std::vector<uint8_t> chunkBuf;
        chunkBuf.reserve(kTargetChunkBytes + 16 * 1024);
        appendInt32(chunkBuf, 0); // dir_block_count placeholder
        int32_t chunkDirCount = 0;
        int32_t chunkEntryCount = 0;

        auto flushLocalChunk = [&]() {
            if (chunkDirCount > 0 && chunkEntryCount > 0) {
                writeInt32At(chunkBuf, 0, chunkDirCount);
                PackedChunk pc;
                pc.bytes = std::move(chunkBuf);
                pc.entryCount = chunkEntryCount;
                pushChunk(std::move(pc));
            }
            chunkBuf.clear();
            chunkBuf.reserve(kTargetChunkBytes + 16 * 1024);
            appendInt32(chunkBuf, 0);
            chunkDirCount = 0;
            chunkEntryCount = 0;
        };

        std::vector<std::string> discoveredSubdirs;
        discoveredSubdirs.reserve(64);

        while (!cancelled_.load(std::memory_order_acquire)) {
            std::string dirPath;
            {
                std::unique_lock<std::mutex> qlock(queueMutex_);
                workCv_.wait(qlock, [this]() {
                    return cancelled_.load(std::memory_order_acquire) ||
                           !dirQueue_.empty() ||
                           scanningDone_;
                });
                if (cancelled_.load(std::memory_order_acquire) || (dirQueue_.empty() && scanningDone_)) {
                    break;
                }
                dirPath = std::move(dirQueue_.front());
                dirQueue_.pop_front();
            }

            discoveredSubdirs.clear();

            if (!isExcluded(dirPath)) {
                scanOneDirectory(
                    dirPath,
                    discoveredSubdirs,
                    chunkBuf,
                    chunkDirCount,
                    chunkEntryCount,
                    flushLocalChunk
                );
            }

            // Enqueue discovered subdirectories before decrementing pendingDirs_
            const int added = static_cast<int>(discoveredSubdirs.size());
            if (added > 0 && !cancelled_.load(std::memory_order_acquire)) {
                pendingDirs_.fetch_add(added, std::memory_order_acq_rel);
                {
                    std::lock_guard<std::mutex> qlock(queueMutex_);
                    for (auto& sub : discoveredSubdirs) {
                        dirQueue_.push_back(std::move(sub));
                    }
                }
                workCv_.notify_all();
            }

            const int prevPending = pendingDirs_.fetch_sub(1, std::memory_order_acq_rel);
            if (prevPending == 1) {
                {
                    std::lock_guard<std::mutex> qlock(queueMutex_);
                    scanningDone_ = true;
                }
                workCv_.notify_all();
            }

            if (chunkBuf.size() >= kTargetChunkBytes) {
                flushLocalChunk();
            }
        }

        flushLocalChunk();

        if (runningWorkers_.fetch_sub(1, std::memory_order_acq_rel) == 1) {
            std::lock_guard<std::mutex> clock(chunkMutex_);
            producerFinished_ = true;
            chunkCv_.notify_all();
        }
    }

    template <typename FlushFn>
    void scanOneDirectory(
        const std::string& dirPath,
        std::vector<std::string>& outSubdirs,
        std::vector<uint8_t>& chunkBuf,
        int32_t& chunkDirCount,
        int32_t& chunkEntryCount,
        FlushFn& flushLocalChunk
    ) {
        DIR* dir = opendir(dirPath.c_str());
        if (!dir) return;

        const int dfd = dirfd(dir);
        struct stat dirSt {};
        int64_t dirMtimeMillis = 0;
        if (dfd >= 0 && fstat(dfd, &dirSt) == 0) {
            dirMtimeMillis = statMtimeMillis(dirSt);
        }

        bool dirUnchanged = false;
        if (dirMtimeMillis > 0 && !knownDirMtimes_.empty()) {
            auto it = knownDirMtimes_.find(dirPath);
            if (it != knownDirMtimes_.end() && it->second == dirMtimeMillis) {
                dirUnchanged = true;
            }
        }

        const std::string prefix = (dirPath == "/") ? "/" : (dirPath + "/");

        if (dirUnchanged) {
            // Fast path: folder mtime matches cache -> only discover subdirectories to walk,
            // skip fstatat and record packing for all unchanged regular files inside!
            struct dirent* entry;
            while ((entry = readdir(dir)) != nullptr) {
                if (cancelled_.load(std::memory_order_acquire)) break;
                const char* name = entry->d_name;
                if (name[0] == '.' && (name[1] == '\0' || (name[1] == '.' && name[2] == '\0'))) {
                    continue;
                }
                if (!includeHidden_ && name[0] == '.') {
                    continue;
                }
                if (skipAndroidDir_ && std::strcmp(name, "Android") == 0) {
                    continue;
                }
                if (entry->d_type == DT_LNK) {
                    continue; // Never follow symlinks
                }
                bool isDir = (entry->d_type == DT_DIR);
                if (entry->d_type == DT_UNKNOWN) {
                    struct stat st {};
                    if (dfd >= 0 && fstatat(dfd, name, &st, AT_SYMLINK_NOFOLLOW) == 0) {
                        isDir = S_ISDIR(st.st_mode);
                    }
                }
                if (isDir) {
                    if (isDefaultExcludedDirName(name) ||
                        (std::strcmp(name, "cache") == 0 && endsWithAndroidMediaPkg(dirPath))) {
                        continue;
                    }
                    outSubdirs.emplace_back(prefix + name);
                }
            }
            closedir(dir);
            return;
        }

        // Changed or new directory -> full fstatat pass & pack into chunk
        const size_t parentLen = dirPath.size();
        if (parentLen > 65535) {
            closedir(dir);
            return;
        }

        const size_t dirHeaderSize = 2 + parentLen + 8 + 1 + 4;
        if (chunkBuf.size() + dirHeaderSize + 512 > kMaxChunkBytes) {
            flushLocalChunk();
        }

        auto startDirBlock = [&](uint8_t flags) -> size_t {
            appendUint16(chunkBuf, static_cast<uint16_t>(parentLen));
            appendBytes(chunkBuf, dirPath.data(), parentLen);
            appendInt64(chunkBuf, dirMtimeMillis);
            appendUint8(chunkBuf, flags);
            const size_t countOffset = chunkBuf.size();
            appendInt32(chunkBuf, 0); // fileEntryCount placeholder
            chunkDirCount++;
            return countOffset;
        };

        bool splitAcrossChunks = false;
        size_t dirFlagsOffset = chunkBuf.size() + 2 + parentLen + 8;
        size_t dirCountOffset = startDirBlock(kDirFlagRescanned | kDirFlagSingleChunk);
        int32_t dirBlockEntries = 0;

        struct dirent* entry;
        while ((entry = readdir(dir)) != nullptr) {
            if (cancelled_.load(std::memory_order_acquire)) break;
            const char* name = entry->d_name;
            if (name[0] == '.' && (name[1] == '\0' || (name[1] == '.' && name[2] == '\0'))) {
                continue;
            }
            const bool isHidden = (name[0] == '.');
            if (!includeHidden_ && isHidden) {
                continue;
            }

            const size_t nameLen = std::strlen(name);
            if (nameLen == 0 || nameLen > 4096) continue;

            bool isDir = (entry->d_type == DT_DIR);
            const bool isSymlink = (entry->d_type == DT_LNK);
            bool hasStat = false;
            int64_t size = 0;
            int64_t mtimeMillis = 0;

            struct stat st {};
            if (dfd >= 0 && fstatat(dfd, name, &st, AT_SYMLINK_NOFOLLOW) == 0) {
                isDir = S_ISDIR(st.st_mode);
                size = isDir ? 0 : static_cast<int64_t>(st.st_size);
                mtimeMillis = statMtimeMillis(st);
                hasStat = true;
            }

            if (isDir) {
                if (isDefaultExcludedDirName(name) ||
                    (std::strcmp(name, "cache") == 0 && endsWithAndroidMediaPkg(dirPath))) {
                    continue;
                }
                if (!isSymlink && !(skipAndroidDir_ && std::strcmp(name, "Android") == 0)) {
                    outSubdirs.emplace_back(prefix + name);
                }
            }

            const size_t recordSize = 1 + 8 + 8 + 2 + nameLen;
            if (chunkBuf.size() + recordSize > kMaxChunkBytes) {
                if (!splitAcrossChunks) {
                    chunkBuf[dirFlagsOffset] = kDirFlagRescanned; // no longer single chunk
                    splitAcrossChunks = true;
                }
                writeInt32At(chunkBuf, dirCountOffset, dirBlockEntries);
                flushLocalChunk();
                dirFlagsOffset = chunkBuf.size() + 2 + parentLen + 8;
                dirCountOffset = startDirBlock(kDirFlagRescanned);
                dirBlockEntries = 0;
            }

            uint8_t flags = 0;
            if (isDir) flags |= 0x01;
            if (isHidden) flags |= 0x02;
            if (hasStat) flags |= 0x04;

            appendUint8(chunkBuf, flags);
            appendInt64(chunkBuf, size);
            appendInt64(chunkBuf, mtimeMillis);
            appendUint16(chunkBuf, static_cast<uint16_t>(nameLen));
            appendBytes(chunkBuf, name, nameLen);

            dirBlockEntries++;
            chunkEntryCount++;
        }

        closedir(dir);

        if (dirBlockEntries > 0) {
            writeInt32At(chunkBuf, dirCountOffset, dirBlockEntries);
        } else if (!splitAcrossChunks) {
            // Keep dir block with 0 entries so dir_mtimes & stale pruning can still apply,
            // and count it as 1 unit so pushChunk delivers it cleanly.
            writeInt32At(chunkBuf, dirCountOffset, 0);
            chunkEntryCount++;
        }
    }

    const bool includeHidden_;
    const bool skipAndroidDir_;
    const std::vector<std::string> excludedPrefixes_;
    const std::unordered_map<std::string, int64_t> knownDirMtimes_;

    std::mutex queueMutex_;
    std::condition_variable workCv_;
    std::deque<std::string> dirQueue_;
    std::atomic<int> pendingDirs_{0};
    bool scanningDone_ = false;

    std::mutex chunkMutex_;
    std::condition_variable chunkCv_;
    std::deque<PackedChunk> readyChunks_;
    bool producerFinished_ = false;

    std::atomic<int> runningWorkers_{0};
    std::atomic<bool> cancelled_{false};
    std::vector<std::thread> workers_;
};

} // namespace nexo
