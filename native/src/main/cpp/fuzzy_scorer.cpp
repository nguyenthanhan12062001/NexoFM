#include "utf8_unicode.h"

#include <algorithm>
#include <climits>
#include <cstdint>
#include <vector>

namespace nexo {

namespace {

constexpr int32_t kNoMatchScore = INT32_MIN;

inline bool isUpperUnicode(char32_t cp) {
    if (cp >= 'A' && cp <= 'Z') return true;
    if (cp < 0x80) return false;
    return utf8::toLowerUnicode(cp) != cp;
}

inline bool isLowerUnicode(char32_t cp) {
    if (cp >= 'a' && cp <= 'z') return true;
    if (cp < 0x80) return false;
    if ((cp >= 0x00DF && cp <= 0x00F6) || (cp >= 0x00F8 && cp <= 0x00FF)) return true;
    if (cp >= 0x0101 && cp <= 0x012F && (cp & 1) == 1) return true;
    if (cp >= 0x0133 && cp <= 0x0137 && (cp & 1) == 1) return true;
    if (cp >= 0x013A && cp <= 0x0148 && (cp & 1) == 0) return true;
    if (cp >= 0x014B && cp <= 0x0177 && (cp & 1) == 1) return true;
    if (cp >= 0x017A && cp <= 0x017E && (cp & 1) == 0) return true;
    if (cp == 0x01A1 || cp == 0x01B0) return true;
    if (cp >= 0x1EA1 && cp <= 0x1EF9 && (cp & 1) == 1) return true;
    if (cp >= 0x03B1 && cp <= 0x03CB) return true;
    if (cp >= 0x0430 && cp <= 0x044F) return true;
    if (cp == 0x0451) return true;
    return false;
}

inline bool isLetterOrDigitUnicode(char32_t cp) {
    if ((cp >= 'A' && cp <= 'Z') || (cp >= 'a' && cp <= 'z') || (cp >= '0' && cp <= '9')) {
        return true;
    }
    if (cp < 0xC0) return false;
    // Common non-alphanumeric Unicode punctuation/spaces/symbols
    if (cp == 0x00D7 || cp == 0x00F7 || cp == 0x3000) return false;
    if (cp >= 0x2000 && cp <= 0x206F) return false;
    if (cp >= 0x2190 && cp <= 0x27BF) return false;
    if (cp >= 0x3001 && cp <= 0x303F) return false;
    if (cp >= 0xFF00 && cp <= 0xFF0F) return false;
    if (cp >= 0xFF1A && cp <= 0xFF20) return false;
    if (cp >= 0xFF3B && cp <= 0xFF40) return false;
    if (cp >= 0xFF5B && cp <= 0xFF65) return false;
    return true;
}

inline int32_t findSubstring(
    const std::vector<char32_t>& haystack,
    const std::vector<char32_t>& needle
) {
    const size_t hLen = haystack.size();
    const size_t nLen = needle.size();
    if (nLen == 0 || nLen > hLen) return -1;
    const size_t maxStart = hLen - nLen;
    const char32_t first = needle[0];
    for (size_t i = 0; i <= maxStart; ++i) {
        if (haystack[i] != first) continue;
        bool match = true;
        for (size_t j = 1; j < nLen; ++j) {
            if (haystack[i + j] != needle[j]) {
                match = false;
                break;
            }
        }
        if (match) return static_cast<int32_t>(i);
    }
    return -1;
}

inline int32_t findChar(const std::vector<char32_t>& haystack, char32_t ch, int32_t startIdx) {
    const size_t hLen = haystack.size();
    for (size_t i = static_cast<size_t>(startIdx); i < hLen; ++i) {
        if (haystack[i] == ch) return static_cast<int32_t>(i);
    }
    return -1;
}

/**
 * Mirrors SearchQueryParser.fuzzySubsequenceScoreLowered scoring semantics.
 */
int32_t scoreCandidateLowered(
    const std::vector<char32_t>& candidate,
    const std::vector<char32_t>& lowerCandidate,
    const std::vector<std::vector<char32_t>>& lowerTerms
) {
    if (lowerTerms.empty() || candidate.empty() || lowerCandidate.empty()) {
        return kNoMatchScore;
    }

    const int32_t candLen = static_cast<int32_t>(candidate.size());
    const int32_t lowerLen = static_cast<int32_t>(lowerCandidate.size());
    int32_t totalScore = 0;
    bool matchedAny = false;

    for (const auto& lowerTerm : lowerTerms) {
        const int32_t termLen = static_cast<int32_t>(lowerTerm.size());
        if (termLen == 0) continue;
        matchedAny = true;

        const int32_t exactIdx = findSubstring(lowerCandidate, lowerTerm);
        if (exactIdx >= 0) {
            int32_t boundaryBonus = 0;
            if (exactIdx == 0) {
                boundaryBonus = 220;
            } else if (exactIdx < candLen && !isLetterOrDigitUnicode(candidate[exactIdx - 1])) {
                boundaryBonus = 150;
            } else if (exactIdx < candLen &&
                       isUpperUnicode(candidate[exactIdx]) &&
                       isLowerUnicode(candidate[exactIdx - 1])) {
                boundaryBonus = 120;
            }
            const int32_t lenPenalty = std::min<int32_t>(std::max<int32_t>(0, candLen - termLen), 200);
            totalScore += 1000 + boundaryBonus - lenPenalty;
            continue;
        }

        int32_t ci = 0;
        int32_t prevMatch = -2;
        int32_t termScore = 0;
        for (int32_t k = 0; k < termLen; ++k) {
            const char32_t ch = lowerTerm[k];
            const int32_t found = findChar(lowerCandidate, ch, ci);
            if (found < 0 || found >= lowerLen) {
                return kNoMatchScore;
            }
            termScore += 15;
            if (found == prevMatch + 1) {
                termScore += 30;
            }
            const bool isWordStart = (found == 0) ||
                (found < candLen && (
                    !isLetterOrDigitUnicode(candidate[found - 1]) ||
                    (isUpperUnicode(candidate[found]) && isLowerUnicode(candidate[found - 1]))
                ));
            if (isWordStart) {
                termScore += 20;
            }
            termScore -= std::min<int32_t>(found - ci, 20);
            prevMatch = found;
            ci = found + 1;
        }
        termScore -= std::min<int32_t>(candLen / 2, 80);
        totalScore += termScore;
    }

    return matchedAny ? totalScore : kNoMatchScore;
}

} // namespace

void decodeUtf16ToCodePoints(const uint16_t* data, size_t len, std::vector<char32_t>& out) {
    out.clear();
    out.reserve(len);
    for (size_t i = 0; i < len; ++i) {
        const uint16_t u = data[i];
        if (u >= 0xD800 && u <= 0xDBFF && i + 1 < len) {
            const uint16_t low = data[i + 1];
            if (low >= 0xDC00 && low <= 0xDFFF) {
                const char32_t cp =
                    0x10000U +
                    ((static_cast<char32_t>(u - 0xD800)) << 10) +
                    static_cast<char32_t>(low - 0xDC00);
                out.push_back(cp);
                ++i;
                continue;
            }
        }
        out.push_back(static_cast<char32_t>(u));
    }
}

int32_t fuzzyScoreBatch(
    const uint8_t* namesBuffer,
    size_t bufferCapacity,
    const int32_t* offsets,
    const int32_t* lengths,
    int32_t count,
    const std::vector<std::vector<char32_t>>& lowerTerms,
    int32_t* outScores
) {
    if (!namesBuffer || !offsets || !lengths || !outScores || count < 0) {
        return -1;
    }
    if (count == 0) return 0;

    if (lowerTerms.empty()) {
        std::fill(outScores, outScores + count, kNoMatchScore);
        return 0;
    }

    std::vector<char32_t> cand;
    std::vector<char32_t> candLower;
    int32_t matchCount = 0;

    for (int32_t i = 0; i < count; ++i) {
        const int32_t off = offsets[i];
        const int32_t len = lengths[i];
        if (off < 0 || len < 0 ||
            static_cast<int64_t>(off) + static_cast<int64_t>(len) > static_cast<int64_t>(bufferCapacity)) {
            return -2;
        }
        if (len == 0) {
            outScores[i] = kNoMatchScore;
            continue;
        }
        utf8::decodeUtf8(namesBuffer + off, static_cast<size_t>(len), cand);
        candLower.resize(cand.size());
        for (size_t k = 0; k < cand.size(); ++k) {
            candLower[k] = utf8::toLowerUnicode(cand[k]);
        }
        const int32_t score = scoreCandidateLowered(cand, candLower, lowerTerms);
        outScores[i] = score;
        if (score != kNoMatchScore) {
            ++matchCount;
        }
    }

    return matchCount;
}

} // namespace nexo
