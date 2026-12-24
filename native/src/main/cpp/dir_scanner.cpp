#include "dir_scanner.h"

#include <cstring>
#include <dirent.h>
#include <fcntl.h>
#include <sys/stat.h>
#include <unordered_set>

namespace nexo {

namespace {
inline void writeInt32(uint8_t* dst, int32_t v) {
    std::memcpy(dst, &v, sizeof(v));
}

inline void writeInt64(uint8_t* dst, int64_t v) {
    std::memcpy(dst, &v, sizeof(v));
}

inline int64_t statMtimeMillis(const struct stat& st) {
    return static_cast<int64_t>(st.st_mtim.tv_sec) * 1000LL +
           static_cast<int64_t>(st.st_mtim.tv_nsec) / 1000000LL;
}

inline void writePackedRecord(
    uint8_t* dst,
    uint8_t flags,
    int64_t size,
    int64_t mtimeMillis,
    const char* name,
    size_t nameLen
) {
    dst[0] = flags;
    writeInt64(dst + 1, size);
    writeInt64(dst + 9, mtimeMillis);
    uint16_t len16 = static_cast<uint16_t>(nameLen);
    std::memcpy(dst + 17, &len16, sizeof(len16));
    std::memcpy(dst + 19, name, nameLen);
}
} // namespace

NativeDirScanSession* NativeDirScanSession::open(
    const char* dirPath,
    bool includeHidden,
    bool eagerStat
) {
    if (!dirPath) return nullptr;
    DIR* dir = opendir(dirPath);
    if (!dir) return nullptr;
    return new NativeDirScanSession(dir, dirfd(dir), includeHidden, eagerStat);
}

NativeDirScanSession::~NativeDirScanSession() {
    if (dir_) {
        closedir(dir_);
        dir_ = nullptr;
        dfd_ = -1;
    }
}

int32_t NativeDirScanSession::pollChunk(uint8_t* outBuffer, int32_t bufferCapacity) {
    if (!outBuffer || bufferCapacity < 24) return -2;
    if (eof_ || !dir_) {
        writeInt32(outBuffer, 0);
        return 0;
    }

    int32_t offset = 4; // reserve 4 bytes for entry count
    int32_t count = 0;

    if (hasPending_) {
        const size_t nameLen = pendingName_.size();
        const int32_t recordSize = 19 + static_cast<int32_t>(nameLen);
        if (offset + recordSize > bufferCapacity) {
            return -5;
        }
        writePackedRecord(
            outBuffer + offset,
            pendingFlags_,
            pendingSize_,
            pendingMtime_,
            pendingName_.data(),
            nameLen
        );
        offset += recordSize;
        count++;
        hasPending_ = false;
        pendingName_.clear();
    }

    struct dirent* entry;
    while ((entry = readdir(dir_)) != nullptr) {
        const char* name = entry->d_name;
        if (name[0] == '.' && (name[1] == '\0' || (name[1] == '.' && name[2] == '\0'))) {
            continue;
        }
        bool isHidden = (name[0] == '.');
        if (!includeHidden_ && isHidden) {
            continue;
        }

        size_t nameLen = std::strlen(name);
        if (nameLen == 0 || nameLen > 4096) continue;

        bool isDir = (entry->d_type == DT_DIR);
        bool hasStat = false;
        int64_t size = 0;
        int64_t mtimeMillis = 0;

        if (eagerStat_ || entry->d_type == DT_UNKNOWN || entry->d_type == DT_LNK) {
            struct stat st {};
            if (dfd_ >= 0 && fstatat(dfd_, name, &st, AT_SYMLINK_NOFOLLOW) == 0) {
                isDir = S_ISDIR(st.st_mode);
                size = isDir ? 0 : static_cast<int64_t>(st.st_size);
                mtimeMillis = statMtimeMillis(st);
                hasStat = true;
            }
        }

        uint8_t flags = 0;
        if (isDir) flags |= 0x01;
        if (isHidden) flags |= 0x02;
        if (hasStat) flags |= 0x04;

        const int32_t recordSize = 19 + static_cast<int32_t>(nameLen);
        if (offset + recordSize > bufferCapacity) {
            pendingFlags_ = flags;
            pendingSize_ = size;
            pendingMtime_ = mtimeMillis;
            pendingName_.assign(name, nameLen);
            hasPending_ = true;
            if (count == 0) {
                return -5;
            }
            writeInt32(outBuffer, count);
            return count;
        }

        writePackedRecord(outBuffer + offset, flags, size, mtimeMillis, name, nameLen);
        offset += recordSize;
        count++;
    }

    eof_ = true;
    closedir(dir_);
    dir_ = nullptr;
    dfd_ = -1;

    writeInt32(outBuffer, count);
    return count;
}

/**
 * Packed binary record format in DirectByteBuffer (little-endian):
 * [4 bytes] int32 record_count (written at offset 0)
 * Followed by records:
 *   [1 byte]  flags (bit 0 = isDirectory, bit 1 = isHidden, bit 2 = hasStat)
 *   [8 bytes] int64 size
 *   [8 bytes] int64 mtimeMillis
 *   [2 bytes] uint16 nameLengthBytes
 *   [N bytes] UTF-8 filename
 *
 * Returns:
 *   0  on success
 *  -1  if opendir failed
 *  -5  if bufferCapacity was insufficient (caller may retry with larger buffer)
 */
int scanDirectoryChunked(
    const char* dirPath,
    bool includeHidden,
    bool eagerStat,
    uint8_t* outBuffer,
    int32_t bufferCapacity,
    int32_t* outWrittenBytes,
    int32_t* outEntryCount
) {
    DIR* dir = opendir(dirPath);
    if (!dir) return -1;

    const int dfd = dirfd(dir);
    int32_t offset = 4; // reserve 4 bytes for entry count
    int32_t count = 0;

    struct dirent* entry;
    while ((entry = readdir(dir)) != nullptr) {
        const char* name = entry->d_name;
        if (name[0] == '.' && (name[1] == '\0' || (name[1] == '.' && name[2] == '\0'))) {
            continue;
        }
        bool isHidden = (name[0] == '.');
        if (!includeHidden && isHidden) {
            continue;
        }

        size_t nameLen = std::strlen(name);
        if (nameLen > 4096) continue;
        int32_t recordSize = 1 + 8 + 8 + 2 + static_cast<int32_t>(nameLen);
        if (offset + recordSize > bufferCapacity) {
            closedir(dir);
            return -5;
        }

        bool isDir = (entry->d_type == DT_DIR);
        bool hasStat = false;
        int64_t size = 0;
        int64_t mtimeMillis = 0;

        if (eagerStat || entry->d_type == DT_UNKNOWN || entry->d_type == DT_LNK) {
            struct stat st {};
            if (dfd >= 0 && fstatat(dfd, name, &st, AT_SYMLINK_NOFOLLOW) == 0) {
                isDir = S_ISDIR(st.st_mode);
                size = isDir ? 0 : static_cast<int64_t>(st.st_size);
                mtimeMillis = statMtimeMillis(st);
                hasStat = true;
            }
        }

        uint8_t flags = 0;
        if (isDir) flags |= 0x01;
        if (isHidden) flags |= 0x02;
        if (hasStat) flags |= 0x04;

        writePackedRecord(outBuffer + offset, flags, size, mtimeMillis, name, nameLen);

        offset += recordSize;
        count++;
    }

    closedir(dir);
    writeInt32(outBuffer, count);
    *outWrittenBytes = offset;
    *outEntryCount = count;
    return 0;
}

void computeRecursiveStats(
    const char* rootPath,
    bool includeHidden,
    int64_t* outTotalBytes,
    int64_t* outFileCount,
    int64_t* outDirCount
) {
    int64_t totalBytes = 0;
    int64_t fileCount = 0;
    int64_t dirCount = 0;

    struct stat rootSt {};
    if (lstat(rootPath, &rootSt) != 0) {
        *outTotalBytes = 0;
        *outFileCount = 0;
        *outDirCount = 0;
        return;
    }
    if (!S_ISDIR(rootSt.st_mode)) {
        *outTotalBytes = static_cast<int64_t>(rootSt.st_size);
        *outFileCount = 1;
        *outDirCount = 0;
        return;
    }

    std::vector<std::string> stack;
    stack.emplace_back(rootPath);
    while (!stack.empty()) {
        std::string current = std::move(stack.back());
        stack.pop_back();
        DIR* dir = opendir(current.c_str());
        if (!dir) continue;
        const int dfd = dirfd(dir);
        const std::string prefix = (current == "/") ? "/" : (current + "/");
        struct dirent* entry;
        while ((entry = readdir(dir)) != nullptr) {
            const char* name = entry->d_name;
            if (name[0] == '.' && (name[1] == '\0' || (name[1] == '.' && name[2] == '\0'))) {
                continue;
            }
            if (!includeHidden && name[0] == '.') {
                continue;
            }
            if (entry->d_type == DT_LNK) continue;
            struct stat st {};
            if (dfd >= 0 && fstatat(dfd, name, &st, AT_SYMLINK_NOFOLLOW) == 0) {
                if (S_ISDIR(st.st_mode)) {
                    dirCount++;
                    stack.emplace_back(prefix + name);
                } else if (S_ISREG(st.st_mode)) {
                    fileCount++;
                    totalBytes += static_cast<int64_t>(st.st_size);
                }
            }
        }
        closedir(dir);
    }

    *outTotalBytes = totalBytes;
    *outFileCount = fileCount;
    *outDirCount = dirCount;
}

int32_t getPosixMode(const char* filePath) {
    struct stat st {};
    if (lstat(filePath, &st) != 0) return -1;
    return static_cast<int32_t>(st.st_mode & 07777);
}

NativeBatchStatsSession::NativeBatchStatsSession(
    std::vector<std::string> paths,
    bool includeHidden
) : paths_(std::move(paths)), includeHidden_(includeHidden) {
    worker_ = std::thread([this]() { run(); });
}

NativeBatchStatsSession::~NativeBatchStatsSession() {
    cancel();
    join();
}

void NativeBatchStatsSession::cancel() {
    cancelled_.store(true, std::memory_order_relaxed);
}

void NativeBatchStatsSession::join() {
    if (worker_.joinable()) {
        worker_.join();
    }
}

bool NativeBatchStatsSession::poll(
    int64_t* outTotalBytes,
    int64_t* outFileCount,
    int64_t* outDirCount
) const {
    *outTotalBytes = totalBytes_.load(std::memory_order_relaxed);
    *outFileCount = fileCount_.load(std::memory_order_relaxed);
    *outDirCount = dirCount_.load(std::memory_order_relaxed);
    return done_.load(std::memory_order_acquire);
}

void NativeBatchStatsSession::run() {
    std::vector<std::string> stack;
    std::unordered_set<uint64_t> visitedDirs;
        for (const auto& rawPath : paths_) {
            if (cancelled_.load(std::memory_order_relaxed)) break;
            if (rawPath.empty()) continue;
            struct stat rootSt {};
            if (lstat(rawPath.c_str(), &rootSt) != 0) continue;
            if (S_ISDIR(rootSt.st_mode)) {
                const uint64_t key =
                    (static_cast<uint64_t>(rootSt.st_dev) << 32) ^ static_cast<uint64_t>(rootSt.st_ino);
                if (visitedDirs.insert(key).second) {
                    dirCount_.fetch_add(1, std::memory_order_relaxed);
                    stack.emplace_back(rawPath);
                }
            } else if (S_ISREG(rootSt.st_mode)) {
                fileCount_.fetch_add(1, std::memory_order_relaxed);
                totalBytes_.fetch_add(static_cast<int64_t>(rootSt.st_size), std::memory_order_relaxed);
            }
        }

        while (!stack.empty() && !cancelled_.load(std::memory_order_relaxed)) {
            std::string current = std::move(stack.back());
            stack.pop_back();
            DIR* dir = opendir(current.c_str());
            if (!dir) continue;
            const int dfd = dirfd(dir);
            const std::string prefix = (current == "/") ? "/" : (current + "/");
            struct dirent* entry;
            while ((entry = readdir(dir)) != nullptr) {
                if (cancelled_.load(std::memory_order_relaxed)) break;
                const char* name = entry->d_name;
                if (name[0] == '.' && (name[1] == '\0' || (name[1] == '.' && name[2] == '\0'))) {
                    continue;
                }
                if (!includeHidden_ && name[0] == '.') {
                    continue;
                }
                if (entry->d_type == DT_LNK) continue;
                struct stat st {};
                if (dfd >= 0 && fstatat(dfd, name, &st, AT_SYMLINK_NOFOLLOW) == 0) {
                    if (S_ISDIR(st.st_mode)) {
                        const uint64_t key =
                            (static_cast<uint64_t>(st.st_dev) << 32) ^ static_cast<uint64_t>(st.st_ino);
                        if (visitedDirs.insert(key).second) {
                            dirCount_.fetch_add(1, std::memory_order_relaxed);
                            stack.emplace_back(prefix + name);
                        }
                    } else if (S_ISREG(st.st_mode)) {
                        fileCount_.fetch_add(1, std::memory_order_relaxed);
                        totalBytes_.fetch_add(static_cast<int64_t>(st.st_size), std::memory_order_relaxed);
                    }
                }
            }
            closedir(dir);
        }

    done_.store(true, std::memory_order_release);
}

} // namespace nexo
