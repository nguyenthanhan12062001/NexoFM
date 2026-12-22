#ifndef NEXO_UTF8_UNICODE_H
#define NEXO_UTF8_UNICODE_H

#include <cstddef>
#include <cstdint>
#include <vector>

namespace nexo::utf8 {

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

} // namespace nexo::utf8

#endif // NEXO_UTF8_UNICODE_H
