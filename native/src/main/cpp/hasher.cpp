#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <sys/stat.h>
#include <vector>

namespace nexo {

uint64_t computeFastFnv64(const char* filePath, int64_t maxBytes) {
    FILE* fp = std::fopen(filePath, "rb");
    if (!fp) return 0ULL;

    constexpr uint64_t kOffsetBasis = 14695981039346656037ULL;
    constexpr uint64_t kPrime = 1099511628211ULL;
    uint64_t hash = kOffsetBasis;

    std::vector<uint8_t> buf(64 * 1024);
    int64_t remaining = maxBytes > 0 ? maxBytes : INT64_MAX;
    while (remaining > 0) {
        size_t toRead = static_cast<size_t>(
            remaining < static_cast<int64_t>(buf.size()) ? remaining : static_cast<int64_t>(buf.size())
        );
        size_t n = std::fread(buf.data(), 1, toRead, fp);
        if (n == 0) break;
        for (size_t i = 0; i < n; ++i) {
            hash ^= buf[i];
            hash *= kPrime;
        }
        remaining -= static_cast<int64_t>(n);
    }

    std::fclose(fp);
    return hash;
}

uint64_t computeHeadTailHash64(const char* filePath, int64_t sampleBytes) {
    struct stat st {};
    if (lstat(filePath, &st) != 0 || !S_ISREG(st.st_mode)) return 0ULL;
    FILE* fp = std::fopen(filePath, "rb");
    if (!fp) return 0ULL;

    constexpr uint64_t kOffsetBasis = 14695981039346656037ULL;
    constexpr uint64_t kPrime = 1099511628211ULL;
    uint64_t hash = kOffsetBasis;

    const uint64_t fsize = static_cast<uint64_t>(st.st_size);
    for (int b = 0; b < 8; ++b) {
        hash ^= (fsize >> (b * 8)) & 0xFFULL;
        hash *= kPrime;
    }

    const int64_t cap = sampleBytes > 0 ? sampleBytes : 16384;
    std::vector<uint8_t> buf(static_cast<size_t>(std::min<int64_t>(cap, 128 * 1024)));

    const size_t headRead = std::fread(buf.data(), 1, buf.size(), fp);
    for (size_t i = 0; i < headRead; ++i) {
        hash ^= buf[i];
        hash *= kPrime;
    }

    if (static_cast<int64_t>(fsize) > cap) {
        const off_t tailOffset = static_cast<off_t>(fsize - static_cast<uint64_t>(buf.size()));
        if (fseeko(fp, tailOffset, SEEK_SET) == 0) {
            const size_t tailRead = std::fread(buf.data(), 1, buf.size(), fp);
            for (size_t i = 0; i < tailRead; ++i) {
                hash ^= buf[i];
                hash *= kPrime;
            }
        }
    }

    std::fclose(fp);
    return hash;
}

bool isLikelyBinaryFile(const char* filePath, int32_t probeBytes) {
    FILE* fp = std::fopen(filePath, "rb");
    if (!fp) return false;
    const size_t cap = static_cast<size_t>(probeBytes > 0 ? std::min<int32_t>(probeBytes, 65536) : 8192);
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
