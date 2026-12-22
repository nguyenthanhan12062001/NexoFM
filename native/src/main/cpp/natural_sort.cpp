#include "utf8_unicode.h"

#include <algorithm>
#include <cstdint>
#include <numeric>
#include <vector>

namespace nexo {

namespace {

inline bool isAsciiDigit(char32_t cp) {
    return cp >= '0' && cp <= '9';
}

inline int compareNaturalCodePoints(
    const std::vector<char32_t>& a,
    const std::vector<char32_t>& b
) {
    size_t ia = 0;
    size_t ib = 0;
    const size_t la = a.size();
    const size_t lb = b.size();

    while (ia < la && ib < lb) {
        const char32_t ca = a[ia];
        const char32_t cb = b[ib];
        const bool da = isAsciiDigit(ca);
        const bool db = isAsciiDigit(cb);

        if (da && db) {
            size_t zeroA = 0;
            while (ia < la && a[ia] == '0') {
                ++zeroA;
                ++ia;
            }
            size_t zeroB = 0;
            while (ib < lb && b[ib] == '0') {
                ++zeroB;
                ++ib;
            }

            const size_t startA = ia;
            while (ia < la && isAsciiDigit(a[ia])) ++ia;
            const size_t startB = ib;
            while (ib < lb && isAsciiDigit(b[ib])) ++ib;

            const size_t lenA = ia - startA;
            const size_t lenB = ib - startB;
            if (lenA != lenB) {
                return lenA < lenB ? -1 : 1;
            }

            for (size_t k = 0; k < lenA; ++k) {
                if (a[startA + k] != b[startB + k]) {
                    return a[startA + k] < b[startB + k] ? -1 : 1;
                }
            }

            if (zeroA != zeroB) {
                return zeroA < zeroB ? -1 : 1;
            }
        } else {
            const char32_t lca = utf8::toLowerUnicode(ca);
            const char32_t lcb = utf8::toLowerUnicode(cb);
            if (lca != lcb) {
                return lca < lcb ? -1 : 1;
            }
            if (ca != cb) {
                return ca < cb ? -1 : 1;
            }
            ++ia;
            ++ib;
        }
    }

    if (la == lb) return 0;
    return la < lb ? -1 : 1;
}

} // namespace

int32_t naturalSortIndices(
    const uint8_t* namesBuffer,
    size_t bufferCapacity,
    const int32_t* offsets,
    const int32_t* lengths,
    const uint8_t* isDirs,
    int32_t count,
    bool foldersFirst,
    bool ascending,
    int32_t* outIndices
) {
    if (!offsets || !lengths || !isDirs || !outIndices || count < 0) {
        return -1;
    }
    if (count == 0) return 0;
    if (!namesBuffer) return -1;

    std::vector<std::vector<char32_t>> decoded(static_cast<size_t>(count));
    for (int32_t i = 0; i < count; ++i) {
        const int32_t off = offsets[i];
        const int32_t len = lengths[i];
        if (off < 0 || len < 0 ||
            static_cast<int64_t>(off) + static_cast<int64_t>(len) > static_cast<int64_t>(bufferCapacity)) {
            return -2;
        }
        if (len > 0) {
            utf8::decodeUtf8(namesBuffer + off, static_cast<size_t>(len), decoded[static_cast<size_t>(i)]);
        }
        outIndices[i] = i;
    }

    std::sort(
        outIndices,
        outIndices + count,
        [&](int32_t idxA, int32_t idxB) {
            if (foldersFirst) {
                const bool dirA = isDirs[idxA] != 0;
                const bool dirB = isDirs[idxB] != 0;
                if (dirA != dirB) {
                    return dirA;
                }
            }
            const int cmp = compareNaturalCodePoints(
                decoded[static_cast<size_t>(idxA)],
                decoded[static_cast<size_t>(idxB)]
            );
            if (cmp == 0) return idxA < idxB;
            return ascending ? (cmp < 0) : (cmp > 0);
        }
    );

    return 0;
}

} // namespace nexo
