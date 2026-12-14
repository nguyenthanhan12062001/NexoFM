package com.nexo.filemanager.core

import com.nexo.filemanager.core.cleanup.CleanupRuleCategory
import com.nexo.filemanager.core.cleanup.CleanupRuleClassifier
import com.nexo.filemanager.core.features.FeatureStability
import com.nexo.filemanager.core.features.NexoFeatureFlagCatalog
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.search.NaturalLanguageSearchParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreFeaturesAndNlSearchTest {

    @Test
    fun `natural language parser translates Vietnamese and English filters cleanly`() {
        val vi = NaturalLanguageSearchParser.parse("tìm ảnh tuần này > 2mb")
        assertTrue(vi.wasTranslated)
        assertTrue(FileCategory.IMAGES in vi.parsedQuery.categoryFilters)
        assertNotNull(vi.parsedQuery.dateRange)
        assertNotNull(vi.parsedQuery.sizeRange)
        assertTrue(vi.parsedQuery.sizeRange!!.minBytes >= 2L * 1024L * 1024L)

        val en = NaturalLanguageSearchParser.parse("large videos today vacation")
        assertTrue(en.wasTranslated)
        assertTrue(FileCategory.VIDEOS in en.parsedQuery.categoryFilters)
        assertNotNull(en.parsedQuery.sizeRange)
        assertNotNull(en.parsedQuery.dateRange)
        assertTrue("vacation" in en.parsedQuery.textTerms)

        val plain = NaturalLanguageSearchParser.parse("invoice_2026_q4")
        assertFalse(plain.wasTranslated)
        assertEquals(listOf("invoice_2026_q4"), plain.parsedQuery.textTerms)

        val explicit = NaturalLanguageSearchParser.parse("ext:pdf size:>1mb report")
        assertFalse(explicit.wasTranslated)
        assertTrue("pdf" in explicit.parsedQuery.extensions)
    }

    @Test
    fun `cleanup classifier identifies temp logs stale apks and protects vault paths`() {
        val now = 1_765_500_000_000L
        val oldTime = now - (10L * 24L * 3600L * 1000L)

        val tmp = CleanupRuleClassifier.classifyFile("build.tmp", "/sdcard/Download/build.tmp", 1024L, now, now)
        assertEquals(CleanupRuleCategory.TEMP_LOGS, tmp?.category)

        val staleApk = CleanupRuleClassifier.classifyFile("old_app.apk", "/sdcard/Download/old_app.apk", 5_000_000L, oldTime, now)
        assertEquals(CleanupRuleCategory.STALE_INSTALLERS, staleApk?.category)

        val freshApk = CleanupRuleClassifier.classifyFile("new_app.apk", "/sdcard/Download/new_app.apk", 5_000_000L, now - 3600_000L, now)
        assertNull(freshApk)

        val protectedVault = CleanupRuleClassifier.classifyFile(
            "secret.tmp",
            "/sdcard/Vault/secret.tmp",
            100L,
            oldTime,
            now,
            protectedPaths = setOf("/sdcard/Vault/secret.tmp"),
        )
        assertNull(protectedVault)
    }

    @Test
    fun `feature flag resolver respects overrides and stability levels`() {
        val resolved = NexoFeatureFlagCatalog.resolve(
            mapOf(NexoFeatureFlagCatalog.FLAG_ISOLATED_ARCHIVE_PROCESS to false)
        )
        val iso = resolved.first { it.spec.id == NexoFeatureFlagCatalog.FLAG_ISOLATED_ARCHIVE_PROCESS }
        assertEquals(FeatureStability.EXPERIMENTAL, iso.spec.stability)
        assertFalse(iso.enabled)
        assertTrue(NexoFeatureFlagCatalog.isEnabled(NexoFeatureFlagCatalog.FLAG_CONFIRMED_CLEANUP, emptyMap()))
    }
}
