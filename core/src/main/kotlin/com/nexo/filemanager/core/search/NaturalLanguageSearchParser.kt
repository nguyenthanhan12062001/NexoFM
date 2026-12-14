package com.nexo.filemanager.core.search

import com.nexo.filemanager.core.model.FileCategory
import java.util.Locale

data class NaturalLanguageParseResult(
    val parsedQuery: ParsedSearchQuery,
    val canonicalFilterQuery: String,
    val interpretedChips: List<String>,
    val wasTranslated: Boolean,
)

/**
 * Translates common English and Vietnamese natural-language search phrases
 * into structured [ParsedSearchQuery] filters (categories, extensions, size, date).
 * Never alters queries that already use explicit filter syntax or match no NL cues.
 */
object NaturalLanguageSearchParser {

    private val hasExplicitOperatorRegex = Regex("""\b(type|ext|size|dm|tag|content|file|folder):""", RegexOption.IGNORE_CASE)

    fun parse(query: String, nowMillis: Long = System.currentTimeMillis()): NaturalLanguageParseResult {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || hasExplicitOperatorRegex.containsMatchIn(trimmed)) {
            val base = SearchQueryParser.parse(trimmed, nowMillis)
            return NaturalLanguageParseResult(
                parsedQuery = base,
                canonicalFilterQuery = base.toCanonicalQuery(),
                interpretedChips = emptyList(),
                wasTranslated = false,
            )
        }

        var working = trimmed.lowercase(Locale.ROOT)
        val tokensToInject = mutableListOf<String>()
        val chips = mutableListOf<String>()

        fun consumePhrase(regex: Regex, token: String, chip: String) {
            if (regex.containsMatchIn(working)) {
                tokensToInject.add(token)
                chips.add(chip)
                working = regex.replace(working, " ").trim()
            }
        }

        // Size comparisons e.g. "> 10mb", "trên 10mb", "< 5mb", "dưới 5mb"
        val gtMatch = Regex("""(?:>|trên|lớn hơn|over|above|more than)\s*(\d+(?:\.\d+)?)\s*(b|kb|mb|gb|tb)\b""").find(working)
        if (gtMatch != null) {
            val sizeExpr = ">${gtMatch.groupValues[1]}${gtMatch.groupValues[2]}"
            tokensToInject.add("size:$sizeExpr")
            chips.add("size:$sizeExpr")
            working = working.removeRange(gtMatch.range).trim()
        }
        val ltMatch = Regex("""(?:<|dưới|nhỏ hơn|under|below|less than)\s*(\d+(?:\.\d+)?)\s*(b|kb|mb|gb|tb)\b""").find(working)
        if (ltMatch != null) {
            val sizeExpr = "<${ltMatch.groupValues[1]}${ltMatch.groupValues[2]}"
            tokensToInject.add("size:$sizeExpr")
            chips.add("size:$sizeExpr")
            working = working.removeRange(ltMatch.range).trim()
        }

        // Size adjectives
        consumePhrase(Regex("""\b(rất lớn|khổng lồ|siêu nặng|huge|gigantic)\b"""), "size:huge", "size:huge")
        consumePhrase(Regex("""\b(lớn|nặng|cỡ lớn|large|big|heavy)\b"""), "size:large", "size:large")
        consumePhrase(Regex("""\b(nhỏ|nhẹ|small|tiny)\b"""), "size:small", "size:small")
        consumePhrase(Regex("""\b(rỗng|trống|0 byte|empty)\b"""), "size:empty", "size:empty")

        // Date phrases
        consumePhrase(Regex("""\b(hôm nay|today)\b"""), "dm:today", "dm:today")
        consumePhrase(Regex("""\b(hôm qua|yesterday)\b"""), "dm:yesterday", "dm:yesterday")
        consumePhrase(Regex("""\b(tuần này|7 ngày|7 ngày qua|this week|past week|last week|recent)\b"""), "dm:7d", "dm:7d")
        consumePhrase(Regex("""\b(tháng này|30 ngày|30 ngày qua|this month|last month)\b"""), "dm:30d", "dm:30d")

        // Category & extension phrases
        consumePhrase(Regex("""\b(ảnh|hình ảnh|bức ảnh|photos?|pictures?|images?)\b"""), "type:image", "type:image")
        consumePhrase(Regex("""\b(videos?|clips?|movies?|phim)\b"""), "type:video", "type:video")
        consumePhrase(Regex("""\b(nhạc|âm thanh|audio|music|songs?)\b"""), "type:audio", "type:audio")
        consumePhrase(Regex("""\b(tài liệu|văn bản|documents?|docs?)\b"""), "type:doc", "type:doc")
        consumePhrase(Regex("""\b(tệp nén|file nén|nén|archives?)\b"""), "type:archive", "type:archive")
        consumePhrase(Regex("""\b(bộ cài|ứng dụng|cài đặt|installers?|apks?)\b"""), "type:apk", "type:apk")
        consumePhrase(Regex("""\b(thư mục|folders?|directories)\b"""), "folder:", "folder:")

        if (chips.isEmpty()) {
            val base = SearchQueryParser.parse(trimmed, nowMillis)
            return NaturalLanguageParseResult(
                parsedQuery = base,
                canonicalFilterQuery = base.toCanonicalQuery(),
                interpretedChips = emptyList(),
                wasTranslated = false,
            )
        }

        // Strip common Vietnamese/English filler stop-words once NL intent was detected
        val stopWords = setOf("tìm", "tệp", "file", "các", "những", "trong", "của", "từ", "với", "find", "show", "me", "all", "files", "the", "from", "with")
        val remainingTerms = working.split(Regex("\\s+"))
            .map { it.trim(',', '.', ';', ':') }
            .filter { it.isNotEmpty() && it !in stopWords }

        val combinedQuery = (tokensToInject + remainingTerms).joinToString(" ").trim()
        val parsed = SearchQueryParser.parse(combinedQuery, nowMillis)
        return NaturalLanguageParseResult(
            parsedQuery = parsed,
            canonicalFilterQuery = parsed.toCanonicalQuery(),
            interpretedChips = chips,
            wasTranslated = true,
        )
    }
}
