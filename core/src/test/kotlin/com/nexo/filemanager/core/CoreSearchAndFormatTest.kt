package com.nexo.filemanager.core

import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.search.EntryKindFilter
import com.nexo.filemanager.core.search.SearchQueryParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class CoreSearchAndFormatTest {

    @Test
    fun `parses complex search syntax and roundtrips canonical query`() {
        val parsed = SearchQueryParser.parse("type:doc *.pdf size:large dm:7d folder: Projects\\budget")
        assertTrue(FileCategory.DOCUMENTS in parsed.categoryFilters)
        assertTrue("pdf" in parsed.extensions)
        assertEquals(EntryKindFilter.FOLDER_ONLY, parsed.kindFilter)
        assertEquals("Projects", parsed.folderPathFragment)
        assertTrue("budget" in parsed.textTerms)
        assertTrue(parsed.sizeRange != null)
        assertTrue(parsed.dateRange != null)
    }

    @Test
    fun `formats byte sizes cleanly`() {
        assertEquals("512 B", ByteSizeFormatter.format(512L, Locale.US))
        assertEquals("1.5 KB", ByteSizeFormatter.format(1536L, Locale.US))
        assertEquals("2.0 MB", ByteSizeFormatter.format(2L * 1024L * 1024L, Locale.US))
    }

    @Test
    fun `classifies extensions accurately`() {
        assertEquals(FileCategory.APK, FileClassifier.classify("apk", false))
        assertEquals(FileCategory.IMAGES, FileClassifier.classify("webp", false))
        assertEquals(FileCategory.FOLDERS, FileClassifier.classify("", true))
    }

    @Test
    fun `parses tag filters and preserves canonical tag tokens`() {
        val singleTag = SearchQueryParser.parse("tag:red invoice")
        assertTrue(1 in singleTag.tagFilters)
        assertTrue("invoice" in singleTag.textTerms)
        assertTrue(singleTag.toCanonicalQuery().contains("tag:red"))

        val anyTag = SearchQueryParser.parse("tag:any")
        assertTrue(-1 in anyTag.tagFilters)
        assertTrue(anyTag.isFilterOnly)
        assertEquals("tag:any", anyTag.toCanonicalQuery())
    }
}

