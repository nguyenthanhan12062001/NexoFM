package com.nexo.filemanager.core

import com.nexo.filemanager.core.model.AppLogcatCaptureMode
import com.nexo.filemanager.core.model.DeveloperInspectorSnapshot
import com.nexo.filemanager.core.model.DeveloperShellCatalog
import com.nexo.filemanager.core.model.HackerAccentVariant
import com.nexo.filemanager.core.model.ShellLogcatLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeveloperShellCatalogTest {

    @Test
    fun destructiveDetectionFlagsRiskyCommandsAndAllowsSafeOnes() {
        assertTrue(DeveloperShellCatalog.isPotentiallyDestructive("rm -rf /sdcard/tmp"))
        assertTrue(DeveloperShellCatalog.isPotentiallyDestructive("rm -fr foo"))
        assertTrue(DeveloperShellCatalog.isPotentiallyDestructive("pm uninstall --user 0 com.example.app"))
        assertTrue(DeveloperShellCatalog.isPotentiallyDestructive("pm clear com.nexo.filemanager.app"))
        assertTrue(DeveloperShellCatalog.isPotentiallyDestructive("settings put global animator_duration_scale 0"))
        assertTrue(DeveloperShellCatalog.isPotentiallyDestructive("reboot"))

        assertFalse(DeveloperShellCatalog.isPotentiallyDestructive("ls -la /sdcard"))
        assertFalse(DeveloperShellCatalog.isPotentiallyDestructive("df -h"))
        assertFalse(DeveloperShellCatalog.isPotentiallyDestructive("logcat -d *:E"))
        assertFalse(DeveloperShellCatalog.isPotentiallyDestructive("pm list packages -3"))
        assertFalse(DeveloperShellCatalog.isPotentiallyDestructive("getprop ro.product.model"))
    }

    @Test
    fun buildLogcatCommandAppliesLevelTagAndPidProperly() {
        assertEquals(
            "logcat -v time",
            DeveloperShellCatalog.buildLogcatCommand(ShellLogcatLevel.ALL, "", null),
        )
        assertEquals(
            "logcat -v time *:E",
            DeveloperShellCatalog.buildLogcatCommand(ShellLogcatLevel.ERROR, "", null),
        )
        assertEquals(
            "logcat -v time --pid=4321 NexoFMbad:W *:S",
            DeveloperShellCatalog.buildLogcatCommand(ShellLogcatLevel.WARN, "NexoFM;bad!", 4321),
        )
    }

    @Test
    fun presetsCoverEveryCategoryAndAccentVariantParsesSafely() {
        val presetCategories = DeveloperShellCatalog.presets.map { it.category }.toSet()
        DeveloperShellCatalog.categories.forEach { category ->
            assertTrue("Missing preset for $category", category in presetCategories)
        }
        assertEquals(HackerAccentVariant.GREEN, HackerAccentVariant.fromToken("unknown"))
        assertEquals(HackerAccentVariant.AMBER, HackerAccentVariant.fromToken("amber"))
        assertEquals(HackerAccentVariant.CYAN, HackerAccentVariant.fromToken("CYAN"))
    }

    @Test
    fun suggestionsAndSummaryFormatCorrectly() {
        val hits = DeveloperShellCatalog.suggestCommands("pm", listOf("pm list packages -e"))
        assertTrue(hits.isNotEmpty())
        assertTrue(hits.first() == "pm list packages -e")

        val summary = DeveloperShellCatalog.formatDeviceInfoSummary(
            DeveloperInspectorSnapshot(
                nativeLoaded = true,
                abi = "arm64-v8a",
                appVersion = "3.1.5",
                androidSdk = 35,
                deviceModel = "Pixel Test",
                shizukuActive = true,
                shizukuUid = 2000,
                indexedEntriesCount = 1234,
                ftsEntriesCount = 1234,
                dbSizeBytes = 65536L,
            ),
        )
        assertTrue(summary.contains("arm64-v8a"))
        assertTrue(summary.contains("uid=2000"))
        assertTrue(summary.contains("1234"))
    }

    @Test
    fun buildAppLogcatCommandHandlesApi29UidAndLegacyPidofAndClearFlag() {
        assertEquals(
            "logcat -d -v time --uid=10245",
            DeveloperShellCatalog.buildAppLogcatCommand(
                packageName = "com.example.demo",
                uid = 10245,
                sdkInt = 31,
                level = ShellLogcatLevel.ALL,
                captureMode = AppLogcatCaptureMode.DUMP_ALL,
                clearBufferFirst = false,
            ),
        )
        assertEquals(
            "logcat -c 2>/dev/null; logcat -v time --uid=10245 *:E",
            DeveloperShellCatalog.buildAppLogcatCommand(
                packageName = "com.example.demo",
                uid = 10245,
                sdkInt = 31,
                level = ShellLogcatLevel.ERROR,
                captureMode = AppLogcatCaptureMode.CONTINUOUS,
                clearBufferFirst = true,
            ),
        )
        val legacyDump = DeveloperShellCatalog.buildAppLogcatCommand(
            packageName = "com.example.demo; rm -rf /",
            uid = 10245,
            sdkInt = 28,
            level = ShellLogcatLevel.WARN,
            captureMode = AppLogcatCaptureMode.DUMP_ALL,
            clearBufferFirst = false,
        )
        assertTrue(legacyDump.contains("pidof -s com.example.demorm-rf"))
        assertTrue(legacyDump.contains("logcat -d -v time --pid=\"\$PID\" *:W"))
        assertFalse(legacyDump.contains("; rm"))

        val legacyLoop = DeveloperShellCatalog.buildAppLogcatCommand(
            packageName = "com.example.demo",
            uid = null,
            sdkInt = 28,
            level = ShellLogcatLevel.INFO,
            captureMode = AppLogcatCaptureMode.CONTINUOUS,
            clearBufferFirst = true,
        )
        assertTrue(legacyLoop.startsWith("logcat -c 2>/dev/null; while true;"))
        assertTrue(legacyLoop.contains("logcat -v time --pid=\"\$PID\" *:I"))
    }
}
