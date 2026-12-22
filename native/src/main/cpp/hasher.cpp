#include <algorithm>
#include <atomic>
#include <climits>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <string>
#include <sys/stat.h>
#include <thread>
#include <vector>

namespace nexo {

namespace {

constexpr uint64_t kPrime1 = 0x9E3779B185EBCA87ULL;
constexpr uint64_t kPrime2 = 0xC2B2AE3D27D4EB4FULL;
constexpr uint64_t kPrime3 = 0x165667B19E3779F9ULL;
constexpr uint64_t kPrime4 = 0x85EBCA77C2B2AE63ULL;
constexpr uint64_t kPrime5 = 0x27D4EB2F165667C5ULL;

constexpr size_t kIoHashBufferBytes = 256 * 1024;
constexpr int64_t kDefaultHeadTailBytes = 16 * 1024;
constexpr int64_t kMinHeadTailBytes = 1024;
constexpr int64_t kMaxHeadTailBytes = 128 * 1024;

inline uint64_t rotl64(uint64_t x, int r) {
    return (x << r) | (x >> (64 - r));
}

inline uint64_t xxhRound(uint64_t acc, uint64_t input) {
    return rotl64(acc + input * kPrime2, 31) * kPrime1;
}

inline uint64_t xxhMergeRound(uint64_t acc, uint64_t valIn) {
    return (acc ^ xxhRound(0ULL, valIn)) * kPrime1 + kPrime4;
}

inline uint64_t readLe64(const uint8_t* buf) {
    return static_cast<uint64_t>(buf[0]) |
           (static_cast<uint64_t>(buf[1]) << 8) |
           (static_cast<uint64_t>(buf[2]) << 16) |
           (static_cast<uint64_t>(buf[3]) << 24) |
           (static_cast<uint64_t>(buf[4]) << 32) |
           (static_cast<uint64_t>(buf[5]) << 40) |
           (static_cast<uint64_t>(buf[6]) << 48) |
           (static_cast<uint64_t>(buf[7]) << 56);
}

inline uint32_t readLe32(const uint8_t* buf) {
    return static_cast<uint32_t>(buf[0]) |
           (static_cast<uint32_t>(buf[1]) << 8) |
           (static_cast<uint32_t>(buf[2]) << 16) |
           (static_cast<uint32_t>(buf[3]) << 24);
}

/**
 * Streaming XXH64 implementation matching NativeCore.Xxh64Stream bit-for-bit.
 */
class Xxh64Stream {
public:
    explicit Xxh64Stream(uint64_t seed = 0ULL)
        : seed_(seed),
          v1_(seed + kPrime1 + kPrime2),
          v2_(seed + kPrime2),
          v3_(seed),
          v4_(seed - kPrime1) {}

    void update(const uint8_t* input, size_t len) {
        if (!input || len == 0) return;
        totalLen_ += static_cast<uint64_t>(len);
        const uint8_t* p = input;
        size_t remaining = len;

        if (memSize_ + remaining < 32) {
            std::memcpy(mem64_ + memSize_, p, remaining);
            memSize_ += remaining;
            return;
        }

        if (memSize_ > 0) {
            const size_t fill = 32 - memSize_;
            std::memcpy(mem64_ + memSize_, p, fill);
            v1_ = xxhRound(v1_, readLe64(mem64_));
            v2_ = xxhRound(v2_, readLe64(mem64_ + 8));
            v3_ = xxhRound(v3_, readLe64(mem64_ + 16));
            v4_ = xxhRound(v4_, readLe64(mem64_ + 24));
            p += fill;
            remaining -= fill;
            memSize_ = 0;
        }

        if (remaining >= 32) {
            uint64_t lv1 = v1_;
            uint64_t lv2 = v2_;
            uint64_t lv3 = v3_;
            uint64_t lv4 = v4_;
            while (remaining >= 32) {
                lv1 = xxhRound(lv1, readLe64(p));
                lv2 = xxhRound(lv2, readLe64(p + 8));
                lv3 = xxhRound(lv3, readLe64(p + 16));
                lv4 = xxhRound(lv4, readLe64(p + 24));
                p += 32;
                remaining -= 32;
            }
            v1_ = lv1;
            v2_ = lv2;
            v3_ = lv3;
            v4_ = lv4;
        }

        if (remaining > 0) {
            std::memcpy(mem64_, p, remaining);
            memSize_ = remaining;
        }
    }

    uint64_t digest() const {
        uint64_t h64;
        if (totalLen_ >= 32) {
            h64 = rotl64(v1_, 1) + rotl64(v2_, 7) + rotl64(v3_, 12) + rotl64(v4_, 18);
            h64 = xxhMergeRound(h64, v1_);
            h64 = xxhMergeRound(h64, v2_);
            h64 = xxhMergeRound(h64, v3_);
            h64 = xxhMergeRound(h64, v4_);
        } else {
            h64 = seed_ + kPrime5;
        }
        h64 += totalLen_;

        size_t p = 0;
        while (p + 8 <= memSize_) {
            const uint64_t k1 = xxhRound(0ULL, readLe64(mem64_ + p));
            h64 ^= k1;
            h64 = rotl64(h64, 27) * kPrime1 + kPrime4;
            p += 8;
        }
        if (p + 4 <= memSize_) {
            h64 ^= static_cast<uint64_t>(readLe32(mem64_ + p)) * kPrime1;
            h64 = rotl64(h64, 23) * kPrime2 + kPrime3;
            p += 4;
        }
        while (p < memSize_) {
            h64 ^= static_cast<uint64_t>(mem64_[p]) * kPrime5;
            h64 = rotl64(h64, 11) * kPrime1;
            ++p;
        }

        h64 ^= h64 >> 33;
        h64 *= kPrime2;
        h64 ^= h64 >> 29;
        h64 *= kPrime3;
        return h64 ^ (h64 >> 32);
    }

private:
    uint64_t seed_;
    uint64_t totalLen_ = 0ULL;
    uint64_t v1_;
    uint64_t v2_;
    uint64_t v3_;
    uint64_t v4_;
    uint8_t mem64_[32] = {};
    size_t memSize_ = 0;
};

} // namespace

uint64_t computeFastXxh64(const char* filePath, int64_t maxBytes) {
    if (!filePath || filePath[0] == '\0') return 0ULL;
    struct stat st {};
    if (stat(filePath, &st) != 0 || !S_ISREG(st.st_mode)) return 0ULL;
    FILE* fp = std::fopen(filePath, "rb");
    if (!fp) return 0ULL;

    Xxh64Stream hasher;
    std::vector<uint8_t> buf(kIoHashBufferBytes);
    int64_t remaining = maxBytes > 0 ? maxBytes : INT64_MAX;
    while (remaining > 0) {
        const size_t toRead = static_cast<size_t>(
            remaining < static_cast<int64_t>(buf.size())
                ? remaining
                : static_cast<int64_t>(buf.size())
        );
        const size_t n = std::fread(buf.data(), 1, toRead, fp);
        if (n == 0) break;
        hasher.update(buf.data(), n);
        remaining -= static_cast<int64_t>(n);
    }

    std::fclose(fp);
    return hasher.digest();
}

uint64_t computeHeadTailHash64(const char* filePath, int64_t sampleBytes) {
    if (!filePath || filePath[0] == '\0') return 0ULL;
    struct stat st {};
    if (stat(filePath, &st) != 0 || !S_ISREG(st.st_mode)) return 0ULL;
    FILE* fp = std::fopen(filePath, "rb");
    if (!fp) return 0ULL;

    const uint64_t fsize = static_cast<uint64_t>(st.st_size);
    const int64_t cap = std::clamp<int64_t>(
        sampleBytes > 0 ? sampleBytes : kDefaultHeadTailBytes,
        kMinHeadTailBytes,
        kMaxHeadTailBytes
    );
    const size_t bufCap = static_cast<size_t>(cap);

    Xxh64Stream hasher;
    uint8_t sizeLe[8];
    for (int b = 0; b < 8; ++b) {
        sizeLe[b] = static_cast<uint8_t>((fsize >> (b * 8)) & 0xFFULL);
    }
    hasher.update(sizeLe, sizeof(sizeLe));

    std::vector<uint8_t> buf(bufCap);
    const size_t headRead = std::fread(buf.data(), 1, bufCap, fp);
    if (headRead > 0) {
        hasher.update(buf.data(), headRead);
    }

    if (fsize > static_cast<uint64_t>(bufCap)) {
        const off_t tailOffset = static_cast<off_t>(fsize - static_cast<uint64_t>(bufCap));
        if (fseeko(fp, tailOffset, SEEK_SET) == 0) {
            const size_t tailRead = std::fread(buf.data(), 1, bufCap, fp);
            if (tailRead > 0) {
                hasher.update(buf.data(), tailRead);
            }
        }
    }

    std::fclose(fp);
    return hasher.digest();
}

void computeHashBatch(
    const std::vector<std::string>& paths,
    int32_t mode,
    int64_t param,
    int32_t workerThreads,
    std::vector<uint64_t>* outHashes
) {
    const size_t count = paths.size();
    outHashes->assign(count, 0ULL);
    if (count == 0) return;

    const bool headTail = (mode == 1);
    const int32_t threads = std::clamp<int32_t>(workerThreads > 0 ? workerThreads : 4, 1, 4);

    auto computeOne = [headTail, param](const std::string& path) -> uint64_t {
        if (path.empty()) return 0ULL;
        return headTail
            ? computeHeadTailHash64(path.c_str(), param)
            : computeFastXxh64(path.c_str(), param);
    };

    if (count <= 4 || threads == 1) {
        for (size_t i = 0; i < count; ++i) {
            (*outHashes)[i] = computeOne(paths[i]);
        }
        return;
    }

    std::atomic<size_t> nextIndex{0};
    const size_t workerCount = std::min<size_t>(static_cast<size_t>(threads), count);
    std::vector<std::thread> workers;
    workers.reserve(workerCount);
    for (size_t w = 0; w < workerCount; ++w) {
        workers.emplace_back([&paths, outHashes, &nextIndex, count, &computeOne]() {
            while (true) {
                const size_t idx = nextIndex.fetch_add(1, std::memory_order_relaxed);
                if (idx >= count) break;
                (*outHashes)[idx] = computeOne(paths[idx]);
            }
        });
    }
    for (auto& t : workers) {
        t.join();
    }
}

bool isLikelyBinaryFile(const char* filePath, int32_t probeBytes) {
    if (!filePath || filePath[0] == '\0') return false;
    FILE* fp = std::fopen(filePath, "rb");
    if (!fp) return false;
    const size_t cap = static_cast<size_t>(
        probeBytes > 0 ? std::min<int32_t>(probeBytes, 65536) : 8192
    );
    std::vector<uint8_t> buf(cap);
    const size_t n = std::fread(buf.data(), 1, cap, fp);
    std::fclose(fp);
    if (n == 0) return false;

    size_t nonText = 0;
    for (size_t i = 0; i < n; ++i) {
        const uint8_t ch = buf[i];
        if (ch == 0) return true; // NUL byte almost certainly binary
        if (ch < 0x20 && ch != '\n' && ch != '\r' && ch != '\t' && ch != '\f' && ch != '\b') {
            nonText++;
        }
    }
    return (nonText * 100 / n) > 15;
}

} // namespace nexo
