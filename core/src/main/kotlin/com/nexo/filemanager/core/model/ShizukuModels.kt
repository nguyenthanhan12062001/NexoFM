package com.nexo.filemanager.core.model

enum class ShizukuAccessStatus {
    NOT_INSTALLED,
    SERVICE_NOT_RUNNING,
    PERMISSION_REQUIRED,
    PERMISSION_DENIED_PERMANENTLY,
    READY,
}

data class ShizukuStatusSnapshot(
    val status: ShizukuAccessStatus = ShizukuAccessStatus.SERVICE_NOT_RUNNING,
    val shizukuVersion: Int = 0,
    val privilegeUid: Int? = null,
    val isServiceBound: Boolean = false,
    val useShizuku: Boolean = false,
) {
    val isGranted: Boolean
        get() = status == ShizukuAccessStatus.READY

    val isActive: Boolean
        get() = status == ShizukuAccessStatus.READY && useShizuku

    val privilegeLabel: String
        get() = when (privilegeUid) {
            0 -> "root (UID 0)"
            2000 -> "shell (UID 2000)"
            null -> "Shizuku"
            else -> "UID $privilegeUid"
        }
}
