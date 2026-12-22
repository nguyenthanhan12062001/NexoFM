package com.nexo.filemanager.app

import com.nexo.filemanager.designsystem.theme.CustomFontConfig
import com.nexo.filemanager.designsystem.theme.CustomFontSlot
import com.nexo.filemanager.designsystem.theme.inspectFontFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.io.path.createTempDirectory

class CustomFontInspectionTest {

    @Test
    fun `detects static and variable sfnt headers and rejects garbage`() {
        val tempDir = createTempDirectory(prefix = "nexo_font_test").toFile()
        try {
            val badFile = File(tempDir, "broken.ttf").apply { writeBytes(ByteArray(64) { 0x11 }) }
            assertFalse(inspectFontFile(badFile).isValidSfnt)

            val staticTtf = File(tempDir, "static.ttf")
            writeFakeSfnt(staticTtf, sfntVersion = 0x00010000, tables = listOf("head", "name", "glyf"))
            val staticResult = inspectFontFile(staticTtf)
            assertTrue(staticResult.isValidSfnt)
            assertFalse(staticResult.isVariableWeight)

            val variableOtf = File(tempDir, "var.otf")
            writeFakeSfnt(variableOtf, sfntVersion = 0x4F54544F, tables = listOf("CFF2", "fvar", "name"))
            val varResult = inspectFontFile(variableOtf)
            assertTrue(varResult.isValidSfnt)
            assertTrue(varResult.isVariableWeight)

            val cfg = CustomFontConfig(
                displayName = "Inter",
                regularPath = variableOtf.absolutePath,
                boldPath = staticTtf.absolutePath,
                isVariableWeight = true,
            )
            assertTrue(cfg.isActive)
            assertEquals(variableOtf.absolutePath, cfg.pathFor(CustomFontSlot.REGULAR))
            assertEquals("", cfg.pathFor(CustomFontSlot.MEDIUM))
            assertEquals(staticTtf.absolutePath, cfg.pathFor(CustomFontSlot.BOLD))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun writeFakeSfnt(file: File, sfntVersion: Int, tables: List<String>) {
        DataOutputStream(FileOutputStream(file)).use { out ->
            out.writeInt(sfntVersion)
            out.writeShort(tables.size)
            out.writeShort(0) // searchRange
            out.writeShort(0) // entrySelector
            out.writeShort(0) // rangeShift
            tables.forEach { tag ->
                out.writeBytes(tag.padEnd(4, ' ').take(4))
                out.writeInt(0) // checksum
                out.writeInt(0) // offset
                out.writeInt(0) // length
            }
        }
    }
}
