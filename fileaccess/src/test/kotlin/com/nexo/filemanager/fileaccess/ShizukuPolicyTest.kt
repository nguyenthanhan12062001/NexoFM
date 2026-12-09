package com.nexo.filemanager.fileaccess

import com.nexo.filemanager.core.model.ShizukuAccessStatus
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuPolicyTest {

    @Test
    fun `detects Android data and obb as restricted scoped paths`() {
        assertTrue(ShizukuPathPolicy.isRestrictedScopedPath("/storage/emulated/0/Android/data"))
        assertTrue(ShizukuPathPolicy.isRestrictedScopedPath("/storage/emulated/0/Android/data/com.example/files"))
        assertTrue(ShizukuPathPolicy.isRestrictedScopedPath("/storage/emulated/0/Android/obb"))
        assertTrue(ShizukuPathPolicy.isRestrictedScopedPath("/data/local/tmp"))

        assertFalse(ShizukuPathPolicy.isRestrictedScopedPath("/storage/emulated/0/Download"))
        assertFalse(ShizukuPathPolicy.isRestrictedScopedPath("/storage/emulated/0/Android/media"))
    }

    @Test
    fun `snapshot reports active only when ready and enabled`() {
        val readyEnabled = ShizukuStatusSnapshot(
            status = ShizukuAccessStatus.READY,
            privilegeUid = 2000,
            useShizuku = true,
        )
        assertTrue(readyEnabled.isGranted)
        assertTrue(readyEnabled.isActive)
        assertEquals("shell (UID 2000)", readyEnabled.privilegeLabel)

        val readyDisabled = readyEnabled.copy(useShizuku = false)
        assertTrue(readyDisabled.isGranted)
        assertFalse(readyDisabled.isActive)

        val rootMode = readyEnabled.copy(privilegeUid = 0)
        assertEquals("root (UID 0)", rootMode.privilegeLabel)
    }
}
