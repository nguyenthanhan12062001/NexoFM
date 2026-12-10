package com.nexo.filemanager.fileaccess

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import androidx.core.content.ContextCompat
import com.nexo.filemanager.core.model.StorageSourceType
import com.nexo.filemanager.core.model.StorageVolumeInfo
import java.io.File

/**
 * Discovers storage volumes (Internal, SD Card, USB OTG, and persisted SAF trees)
 * and checks Android storage permissions cleanly across API 26..36.
 */
class StorageSourceRegistry(private val context: Context) {

    fun hasStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun discoverVolumes(): List<StorageVolumeInfo> {
        val volumes = mutableListOf<StorageVolumeInfo>()
        val seenRoots = mutableSetOf<String>()

        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        if (storageManager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            for (sv in storageManager.storageVolumes) {
                val dir = sv.directory ?: continue
                val path = dir.absolutePath
                if (!seenRoots.add(path)) continue
                val (total, avail) = readStatFs(path)
                val type = when {
                    sv.isPrimary -> StorageSourceType.INTERNAL
                    sv.isRemovable && sv.getDescription(context).contains("USB", ignoreCase = true) ->
                        StorageSourceType.USB_OTG
                    sv.isRemovable -> StorageSourceType.SD_CARD
                    else -> StorageSourceType.INTERNAL
                }
                volumes.add(
                    StorageVolumeInfo(
                        id = sv.uuid ?: if (sv.isPrimary) "internal" else path.hashCode().toString(),
                        label = sv.getDescription(context).ifBlank { "Storage" },
                        rootPath = path,
                        type = type,
                        totalBytes = total,
                        availableBytes = avail,
                        isAvailable = dir.canRead(),
                        isRemovable = sv.isRemovable,
                    )
                )
            }
        }

        if (volumes.isEmpty()) {
            val primary = Environment.getExternalStorageDirectory()
            if (primary != null && seenRoots.add(primary.absolutePath)) {
                val (total, avail) = readStatFs(primary.absolutePath)
                volumes.add(
                    StorageVolumeInfo(
                        id = "internal",
                        label = "Internal Storage",
                        rootPath = primary.absolutePath,
                        type = StorageSourceType.INTERNAL,
                        totalBytes = total,
                        availableBytes = avail,
                        isAvailable = primary.canRead(),
                        isRemovable = false,
                    )
                )
            }

            // Fallback discovery for removable media on API 26-29
            context.getExternalFilesDirs(null).drop(1).filterNotNull().forEach { appDir ->
                val marker = "/Android/data/"
                val rootPath = appDir.absolutePath.substringBefore(marker)
                if (rootPath.isNotBlank() && seenRoots.add(rootPath)) {
                    val (total, avail) = readStatFs(rootPath)
                    volumes.add(
                        StorageVolumeInfo(
                            id = rootPath.hashCode().toString(),
                            label = File(rootPath).name.ifBlank { "SD Card" },
                            rootPath = rootPath,
                            type = StorageSourceType.SD_CARD,
                            totalBytes = total,
                            availableBytes = avail,
                            isAvailable = File(rootPath).canRead(),
                            isRemovable = true,
                        )
                    )
                }
            }
        }

        // Include persisted SAF tree URIs
        runCatching {
            context.contentResolver.persistedUriPermissions.forEach { perm ->
                if (perm.isReadPermission) {
                    val uriStr = perm.uri.toString()
                    if (seenRoots.add(uriStr)) {
                        volumes.add(
                            StorageVolumeInfo(
                                id = "saf_${uriStr.hashCode()}",
                                label = perm.uri.lastPathSegment ?: "SAF Volume",
                                rootPath = uriStr,
                                type = StorageSourceType.SAF,
                                totalBytes = 0L,
                                availableBytes = 0L,
                                isAvailable = true,
                                isRemovable = true,
                            )
                        )
                    }
                }
            }
        }

        return volumes
    }

    private fun readStatFs(path: String): Pair<Long, Long> {
        return runCatching {
            val stat = StatFs(path)
            stat.totalBytes to stat.availableBytes
        }.getOrDefault(0L to 0L)
    }
}
