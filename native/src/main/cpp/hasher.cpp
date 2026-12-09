#include <cstdint>
#include <cstdio>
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

} // namespace nexo
