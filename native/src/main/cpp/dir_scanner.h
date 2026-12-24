#pragma once

#include <atomic>
#include <cstdint>
#include <dirent.h>
#include <string>
#include <thread>
#include <vector>

namespace nexo {

class NativeDirScanSession {
public:
    static NativeDirScanSession* open(
        const char* dirPath,
        bool includeHidden,
        bool eagerStat
    );
    ~NativeDirScanSession();

    NativeDirScanSession(const NativeDirScanSession&) = delete;
    NativeDirScanSession& operator=(const NativeDirScanSession&) = delete;

    int32_t pollChunk(uint8_t* outBuffer, int32_t bufferCapacity);

private:
    NativeDirScanSession(DIR* dir, int dfd, bool includeHidden, bool eagerStat)
        : dir_(dir), dfd_(dfd), includeHidden_(includeHidden), eagerStat_(eagerStat) {}

    DIR* dir_ = nullptr;
    int dfd_ = -1;
    bool includeHidden_ = false;
    bool eagerStat_ = true;
    bool eof_ = false;

    bool hasPending_ = false;
    uint8_t pendingFlags_ = 0;
    int64_t pendingSize_ = 0;
    int64_t pendingMtime_ = 0;
    std::string pendingName_;
};

int scanDirectoryChunked(
    const char* dirPath,
    bool includeHidden,
    bool eagerStat,
    uint8_t* outBuffer,
    int32_t bufferCapacity,
    int32_t* outWrittenBytes,
    int32_t* outEntryCount
);

void computeRecursiveStats(
    const char* rootPath,
    bool includeHidden,
    int64_t* outTotalBytes,
    int64_t* outFileCount,
    int64_t* outDirCount
);

int32_t getPosixMode(const char* filePath);

class NativeBatchStatsSession {
public:
    NativeBatchStatsSession(std::vector<std::string> paths, bool includeHidden);
    ~NativeBatchStatsSession();

    NativeBatchStatsSession(const NativeBatchStatsSession&) = delete;
    NativeBatchStatsSession& operator=(const NativeBatchStatsSession&) = delete;

    void cancel();
    void join();
    bool poll(int64_t* outTotalBytes, int64_t* outFileCount, int64_t* outDirCount) const;

private:
    void run();

    std::vector<std::string> paths_;
    bool includeHidden_;
    std::atomic<bool> cancelled_{false};
    std::atomic<bool> done_{false};
    std::atomic<int64_t> totalBytes_{0};
    std::atomic<int64_t> fileCount_{0};
    std::atomic<int64_t> dirCount_{0};
    std::thread worker_;
};

} // namespace nexo
