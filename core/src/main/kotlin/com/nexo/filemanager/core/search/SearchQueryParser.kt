package com.nexo.filemanager.core.search

import com.nexo.filemanager.core.model.FileCategory
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

enum class SearchScope {
    CURRENT_FOLDER,
    CURRENT_WITH_SUBFOLDERS,
    ALL_DEVICE,
}

enum class EntryKindFilter {
    ANY,
    FILE_ONLY,
    FOLDER_ONLY,
}

enum class SizePreset(val label: String, val minBytes: Long, val maxBytes: Long) {
    EMPTY("empty", 0L, 0L),
    TINY("tiny", 1L, 16 * 1024L),
    SMALL("small", 16 * 1024L + 1, 1024 * 1024L),
    MEDIUM("medium", 1024 * 1024L + 1, 16 * 1024 * 1024L),
    LARGE("large", 16 * 1024 * 1024L + 1, 128 * 1024 * 1024L),
    HUGE("huge", 128 * 1024 * 1024L + 1, 1024L * 1024L * 1024L),
    GIGANTIC("gigantic", 1024L * 1024L * 1024L + 1, Long.MAX_VALUE),
}

data class SizeFilterRange(
    val minBytes: Long = 0L,
    val maxBytes: Long = Long.MAX_VALUE,
    val rawToken: String,
)

data class DateFilterRange(
    val startMillis: Long,
    val endMillis: Long,
    val rawToken: String,
)

data class ParsedSearchQuery(
    val rawQuery: String,
    val textTerms: List<String> = emptyList(),
    val categoryFilters: Set<FileCategory> = emptySet(),
    val extensions: Set<String> = emptySet(),
    val sizeRange: SizeFilterRange? = null,
    val dateRange: DateFilterRange? = null,
    val kindFilter: EntryKindFilter = EntryKindFilter.ANY,
    val folderPathFragment: String? = null,
    val contentTerm: String? = null,
    val tagFilters: Set<Int> = emptySet(),
) {
    val isFilterOnly: Boolean
        get() = textTerms.isEmpty() && contentTerm == null &&
            (categoryFilters.isNotEmpty() || extensions.isNotEmpty() || sizeRange != null ||
                dateRange != null || kindFilter != EntryKindFilter.ANY || folderPathFragment != null ||
                tagFilters.isNotEmpty())

    fun toCanonicalQuery(): String {
        val parts = mutableListOf<String>()
        if (categoryFilters.isNotEmpty()) {
            val typeTokens = categoryFilters.map { cat ->
                when (cat) {
                    FileCategory.IMAGES -> "image"
                    FileCategory.VIDEOS -> "video"
                    FileCategory.AUDIO -> "audio"
                    FileCategory.DOCUMENTS -> "doc"
                    FileCategory.ARCHIVES -> "archive"
                    FileCategory.APK -> "apk"
                    FileCategory.DOWNLOADS -> "downloads"
                    FileCategory.FOLDERS -> "folder"
                    FileCategory.OTHER -> "other"
                }
            }
            parts.add("type:${typeTokens.joinToString(";")}")
        }
        if (extensions.isNotEmpty()) {
            parts.add("ext:${extensions.joinToString(";")}")
        }
        if (tagFilters.isNotEmpty()) {
            val tagLabels = tagFilters.map { tag ->
                when (tag) {
                    1 -> "red"
                    2 -> "amber"
                    3 -> "green"
                    4 -> "blue"
                    5 -> "purple"
                    else -> "any"
                }
            }
            parts.add("tag:${tagLabels.joinToString(";")}")
        }
        if (kindFilter == EntryKindFilter.FILE_ONLY) parts.add("file:")
        if (kindFilter == EntryKindFilter.FOLDER_ONLY) parts.add("folder:")
        sizeRange?.let { parts.add("size:${it.rawToken}") }
        dateRange?.let { parts.add("dm:${it.rawToken}") }
        folderPathFragment?.let { parts.add("$it\\") }
        contentTerm?.let { parts.add("content:$it") }
        parts.addAll(textTerms)
        return parts.joinToString(" ").trim()
    }
}

object SearchQueryParser {
    fun parse(query: String, nowMillis: Long = System.currentTimeMillis()): ParsedSearchQuery {
        val tokens = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val textTerms = mutableListOf<String>()
        val categories = mutableSetOf<FileCategory>()
        val extensions = mutableSetOf<String>()
        var sizeRange: SizeFilterRange? = null
        var dateRange: DateFilterRange? = null
        var kindFilter = EntryKindFilter.ANY
        var folderFragment: String? = null
        var contentTerm: String? = null
        val tagFilters = mutableSetOf<Int>()

        for (token in tokens) {
            val lower = token.lowercase(Locale.ROOT)
            when {
                lower.startsWith("type:") -> {
                    lower.removePrefix("type:").split(Regex("[,;]"))
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .forEach { value ->
                            mapTypeToCategory(value)?.let { categories.add(it) }
                        }
                }
                lower.startsWith("ext:") -> {
                    lower.removePrefix("ext:").split(Regex("[,;]")).map { it.trim().trimStart('.') }
                        .filter { it.isNotEmpty() }
                        .forEach { extensions.add(it) }
                }
                lower.startsWith("tag:") -> {
                    lower.removePrefix("tag:").split(Regex("[,;]")).map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .forEach { tagToken ->
                            mapTagToken(tagToken)?.let { tagFilters.add(it) }
                        }
                }
                lower.startsWith("*.") && lower.length > 2 -> {
                    extensions.add(lower.removePrefix("*."))
                }
                lower.startsWith("size:") -> {
                    parseSizeToken(lower.removePrefix("size:"))?.let { sizeRange = it }
                }
                lower.startsWith("dm:") -> {
                    parseDateToken(lower.removePrefix("dm:"), nowMillis)?.let { dateRange = it }
                }
                lower == "file:" -> kindFilter = EntryKindFilter.FILE_ONLY
                lower.startsWith("file:") -> {
                    kindFilter = EntryKindFilter.FILE_ONLY
                    val term = token.substringAfter(':')
                    if (term.isNotEmpty()) textTerms.add(term)
                }
                lower == "folder:" -> kindFilter = EntryKindFilter.FOLDER_ONLY
                lower.startsWith("folder:") -> {
                    kindFilter = EntryKindFilter.FOLDER_ONLY
                    val term = token.substringAfter(':')
                    if (term.isNotEmpty()) textTerms.add(term)
                }
                lower.startsWith("content:") -> {
                    val term = token.substringAfter(':')
                    if (term.isNotEmpty()) contentTerm = term
                }
                token.contains('\\') -> {
                    val parts = token.split('\\')
                    val dir = parts.dropLast(1).joinToString("/").trim('/')
                    val namePart = parts.lastOrNull().orEmpty()
                    if (dir.isNotEmpty()) folderFragment = dir
                    if (namePart.isNotEmpty()) textTerms.add(namePart)
                }
                else -> textTerms.add(token)
            }
        }

        return ParsedSearchQuery(
            rawQuery = query,
            textTerms = textTerms,
            categoryFilters = categories,
            extensions = extensions,
            sizeRange = sizeRange,
            dateRange = dateRange,
            kindFilter = kindFilter,
            folderPathFragment = folderFragment,
            contentTerm = contentTerm,
            tagFilters = tagFilters,
        )
    }

    private fun mapTagToken(value: String): Int? = when (value) {
        "red", "1" -> 1
        "amber", "yellow", "orange", "2" -> 2
        "green", "3" -> 3
        "blue", "4" -> 4
        "purple", "violet", "5" -> 5
        "any", "*" -> -1
        else -> null
    }

    private fun mapTypeToCategory(value: String): FileCategory? = when (value) {
        "image", "img", "photo" -> FileCategory.IMAGES
        "video", "vid" -> FileCategory.VIDEOS
        "audio", "music" -> FileCategory.AUDIO
        "doc", "document", "docs" -> FileCategory.DOCUMENTS
        "archive", "zip" -> FileCategory.ARCHIVES
        "apk" -> FileCategory.APK
        "downloads", "download" -> FileCategory.DOWNLOADS
        "folder", "dir" -> FileCategory.FOLDERS
        else -> null
    }

    private fun parseSizeToken(value: String): SizeFilterRange? {
        SizePreset.entries.firstOrNull { it.label == value }?.let { preset ->
            return SizeFilterRange(preset.minBytes, preset.maxBytes, value)
        }
        return when {
            value.startsWith(">") -> parseHumanBytes(value.drop(1))?.let {
                SizeFilterRange(it + 1, Long.MAX_VALUE, value)
            }
            value.startsWith("<") -> parseHumanBytes(value.drop(1))?.let {
                SizeFilterRange(0L, (it - 1).coerceAtLeast(0L), value)
            }
            value.contains("..") -> {
                val (a, b) = value.split("..", limit = 2)
                val min = parseHumanBytes(a) ?: return null
                val max = parseHumanBytes(b) ?: return null
                SizeFilterRange(min, max, value)
            }
            else -> null
        }
    }

    private fun parseHumanBytes(raw: String): Long? {
        val m = Regex("^(\\d+(?:\\.\\d+)?)(b|kb|mb|gb|tb)?$").matchEntire(raw.trim().lowercase(Locale.ROOT))
            ?: return null
        val number = m.groupValues[1].toDoubleOrNull() ?: return null
        val mult = when (m.groupValues[2]) {
            "", "b" -> 1L
            "kb" -> 1024L
            "mb" -> 1024L * 1024L
            "gb" -> 1024L * 1024L * 1024L
            "tb" -> 1024L * 1024L * 1024L * 1024L
            else -> 1L
        }
        return (number * mult).toLong()
    }

    private fun parseDateToken(value: String, nowMillis: Long): DateFilterRange? {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        return when (value) {
            "today" -> {
                val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
                DateFilterRange(start, nowMillis, value)
            }
            "yesterday" -> {
                val y = today.minusDays(1)
                DateFilterRange(
                    y.atStartOfDay(zone).toInstant().toEpochMilli(),
                    today.atStartOfDay(zone).toInstant().toEpochMilli() - 1,
                    value,
                )
            }
            "7d" -> DateFilterRange(today.minusDays(7).atStartOfDay(zone).toInstant().toEpochMilli(), nowMillis, value)
            "30d" -> DateFilterRange(today.minusDays(30).atStartOfDay(zone).toInstant().toEpochMilli(), nowMillis, value)
            else -> if (value.contains("..")) {
                val (startStr, endStr) = value.split("..", limit = 2)
                val startDate = runCatching { LocalDate.parse(startStr) }.getOrNull() ?: return null
                val endDate = runCatching { LocalDate.parse(endStr) }.getOrNull() ?: return null
                DateFilterRange(
                    startDate.atStartOfDay(zone).toInstant().toEpochMilli(),
                    endDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1,
                    value,
                )
            } else null
        }
    }

    /**
     * Computes contiguous or fuzzy character highlight ranges in [candidate] for [terms].
     */
    fun findMatchRanges(candidate: String, terms: List<String>): List<IntRange> {
        if (terms.isEmpty()) return emptyList()
        val lowerCandidate = candidate.lowercase(Locale.ROOT)
        val ranges = mutableListOf<IntRange>()
        for (term in terms) {
            val lowerTerm = term.lowercase(Locale.ROOT)
            val idx = lowerCandidate.indexOf(lowerTerm)
            if (idx >= 0) {
                ranges.add(idx until (idx + lowerTerm.length))
            } else {
                // Fuzzy subsequence match
                var ci = 0
                for (ch in lowerTerm) {
                    val found = lowerCandidate.indexOf(ch, ci)
                    if (found < 0) break
                    ranges.add(found..found)
                    ci = found + 1
                }
            }
        }
        return ranges
    }

    /**
     * Scores [candidate] against all [terms] using exact-substring + ordered subsequence matching.
     * Returns `null` if any term in [terms] does not match as a subsequence.
     * Higher scores indicate contiguous or word-boundary matches.
     */
    /**
     * Scores [candidate] against all [terms] using exact-substring + ordered subsequence matching.
     * Returns `null` if any term in [terms] does not match as a subsequence.
     * Higher scores indicate contiguous or word-boundary matches.
     */
    fun fuzzySubsequenceScore(candidate: String, terms: List<String>): Int? {
        if (terms.isEmpty() || candidate.isEmpty()) return null
        val lowerCandidate = candidate.lowercase(Locale.ROOT)
        val lowerTerms = ArrayList<String>(terms.size)
        for (i in 0 until terms.size) {
            val trimmed = terms[i].trim()
            if (trimmed.isNotEmpty()) {
                lowerTerms.add(trimmed.lowercase(Locale.ROOT))
            }
        }
        return fuzzySubsequenceScoreLowered(candidate, lowerCandidate, lowerTerms)
    }

    /**
     * Allocation-free scorer accepting pre-lowercased [lowerCandidate] (e.g. from SQLite `name_lower`)
     * and pre-lowercased trimmed [lowerTerms].
     */
    fun fuzzySubsequenceScoreLowered(
        candidate: String,
        lowerCandidate: String,
        lowerTerms: List<String>,
    ): Int? {
        if (lowerTerms.isEmpty() || candidate.isEmpty() || lowerCandidate.isEmpty()) return null
        val candLen = candidate.length
        val lowerLen = lowerCandidate.length
        var totalScore = 0
        var matchedAny = false

        for (t in 0 until lowerTerms.size) {
            val lowerTerm = lowerTerms[t]
            val termLen = lowerTerm.length
            if (termLen == 0) continue
            matchedAny = true

            val exactIdx = lowerCandidate.indexOf(lowerTerm)
            if (exactIdx >= 0) {
                val boundaryBonus = when {
                    exactIdx == 0 -> 220
                    exactIdx < candLen && !candidate[exactIdx - 1].isLetterOrDigit() -> 150
                    exactIdx < candLen && candidate[exactIdx].isUpperCase() && candidate[exactIdx - 1].isLowerCase() -> 120
                    else -> 0
                }
                totalScore += 1_000 + boundaryBonus - (candLen - termLen).coerceAtMost(200)
                continue
            }

            var ci = 0
            var prevMatch = -2
            var termScore = 0
            for (k in 0 until termLen) {
                val ch = lowerTerm[k]
                val found = lowerCandidate.indexOf(ch, ci)
                if (found < 0 || found >= lowerLen) return null
                termScore += 15
                if (found == prevMatch + 1) {
                    termScore += 30
                }
                val isWordStart = found == 0 ||
                    (found < candLen && (!candidate[found - 1].isLetterOrDigit() ||
                        (candidate[found].isUpperCase() && candidate[found - 1].isLowerCase())))
                if (isWordStart) {
                    termScore += 20
                }
                termScore -= (found - ci).coerceAtMost(20)
                prevMatch = found
                ci = found + 1
            }
            termScore -= (candLen / 2).coerceAtMost(80)
            totalScore += termScore
        }
        return if (matchedAny) totalScore else null
    }
}
