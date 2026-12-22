#include <algorithm>
#include <climits>
#include <cstdint>
#include <vector>

namespace nexo {

namespace {

constexpr int32_t kNoMatchScore = INT32_MIN;

inline void decodeUtf8(const uint8_t* data, size_t len, std::vector<char32_t>& out) {
    out.clear();
    out.reserve(len);
    size_t i = 0;
    while (i < len) {
        const uint8_t b0 = data[i];
        if (b0 < 0x80) {
            out.push_back(static_cast<char32_t>(b0));
            ++i;
        } else if ((b0 & 0xE0) == 0xC0 && i + 1 < len) {
            const uint8_t b1 = data[i + 1];
            if ((b1 & 0xC0) == 0x80) {
                const char32_t cp =
                    ((static_cast<char32_t>(b0 & 0x1F)) << 6) |
                    static_cast<char32_t>(b1 & 0x3F);
                out.push_back(cp >= 0x80 ? cp : 0xFFFD);
                i += 2;
            } else {
                out.push_back(0xFFFD);
                ++i;
            }
        } else if ((b0 & 0xF0) == 0xE0 && i + 2 < len) {
            const uint8_t b1 = data[i + 1];
            const uint8_t b2 = data[i + 2];
            if ((b1 & 0xC0) == 0x80 && (b2 & 0xC0) == 0x80) {
                const char32_t cp =
                    ((static_cast<char32_t>(b0 & 0x0F)) << 12) |
                    ((static_cast<char32_t>(b1 & 0x3F)) << 6) |
                    static_cast<char32_t>(b2 & 0x3F);
                const bool valid = cp >= 0x800 && !(cp >= 0xD800 && cp <= 0xDFFF);
                out.push_back(valid ? cp : 0xFFFD);
                i += 3;
            } else {
                out.push_back(0xFFFD);
                ++i;
            }
        } else if ((b0 & 0xF8) == 0xF0 && i + 3 < len) {
            const uint8_t b1 = data[i + 1];
            const uint8_t b2 = data[i + 2];
            const uint8_t b3 = data[i + 3];
            if ((b1 & 0xC0) == 0x80 && (b2 & 0xC0) == 0x80 && (b3 & 0xC0) == 0x80) {
                const char32_t cp =
                    ((static_cast<char32_t>(b0 & 0x07)) << 18) |
                    ((static_cast<char32_t>(b1 & 0x3F)) << 12) |
                    ((static_cast<char32_t>(b2 & 0x3F)) << 6) |
                    static_cast<char32_t>(b3 & 0x3F);
                out.push_back((cp >= 0x10000 && cp <= 0x10FFFF) ? cp : 0xFFFD);
                i += 4;
            } else {
                out.push_back(0xFFFD);
                ++i;
            }
        } else {
            out.push_back(0xFFFD);
            ++i;
        }
    }
}

inline char32_t toLowerUnicode(char32_t cp) {
    if (cp >= 'A' && cp <= 'Z') return cp + 32;
    if (cp < 0x80) return cp;
    // Latin-1 Supplement
    if ((cp >= 0x00C0 && cp <= 0x00D6) || (cp >= 0x00D8 && cp <= 0x00DE)) return cp + 0x20;
    // Latin Extended-A (includes Đ 0x0110 -> đ 0x0111)
    if (cp >= 0x0100 && cp <= 0x012E && (cp & 1) == 0) return cp + 1;
    if (cp >= 0x0132 && cp <= 0x0136 && (cp & 1) == 0) return cp + 1;
    if (cp >= 0x0139 && cp <= 0x0147 && (cp & 1) == 1) return cp + 1;
    if (cp >= 0x014A && cp <= 0x0176 && (cp & 1) == 0) return cp + 1;
    if (cp == 0x0178) return 0x00FF;
    if (cp >= 0x0179 && cp <= 0x017D && (cp & 1) == 1) return cp + 1;
    // Latin Extended-B (Vietnamese Ơ/ơ, Ư/ư)
    if (cp == 0x01A0 || cp == 0x01AF) return cp + 1;
    // Latin Extended Additional (Vietnamese precomposed)
    if (cp >= 0x1EA0 && cp <= 0x1EF8 && (cp & 1) == 0) return cp + 1;
    // Basic Greek & Cyrillic
    if (cp >= 0x0391 && cp <= 0x03AB && cp != 0x03A2) return cp + 0x20;
    if (cp >= 0x0410 && cp <= 0x042F) return cp + 0x20;
    if (cp == 0x0401) return 0x0451;
    return cp;
}

inline bool isUpperUnicode(char32_t cp) {
    if (cp >= 'A' && cp <= 'Z') return true;
    if (cp < 0x80) return false;
    return toLowerUnicode(cp) != cp;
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
        decodeUtf8(namesBuffer + off, static_cast<size_t>(len), cand);
        candLower.resize(cand.size());
        for (size_t k = 0; k < cand.size(); ++k) {
            candLower[k] = toLowerUnicode(cand[k]);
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
