package com.nexo.filemanager.fileaccess

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.nexo.filemanager.core.model.InstalledAppEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class AppInventoryManager(private val context: Context) {

    suspend fun listLauncherApps(includeSystem: Boolean = false): List<InstalledAppEntry> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val seen = HashSet<String>()
        val results = ArrayList<InstalledAppEntry>(resolved.size)

        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (!seen.add(pkg)) continue

            val pkgInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
            }.getOrNull() ?: continue

            val appInfo = pkgInfo.applicationInfo ?: continue
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (!includeSystem && isSystem) continue

            val apkPath = appInfo.publicSourceDir ?: appInfo.sourceDir ?: continue
            val apkFile = File(apkPath)
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }

            results.add(
                InstalledAppEntry(
                    packageName = pkg,
                    appName = pm.getApplicationLabel(appInfo).toString(),
                    versionName = pkgInfo.versionName ?: "1.0",
                    versionCode = versionCode,
                    isSystemApp = isSystem,
                    apkPath = apkPath,
                    apkSizeBytes = if (apkFile.exists()) apkFile.length() else 0L,
                    installedAtMillis = pkgInfo.firstInstallTime,
                )
            )
        }
        results.sortedBy { it.appName.lowercase() }
    }

    suspend fun backupApkToFolder(app: InstalledAppEntry, destDirPath: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(app.apkPath)
            if (!src.exists() || !src.canRead()) error("APK source unavailable")
            val destDir = File(destDirPath).apply { mkdirs() }
            val safeName = app.appName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val destFile = File(destDir, "${safeName}_v${app.versionName}.apk")
            src.copyTo(destFile, overwrite = true)
            destFile
        }
    }

    fun shareAppApk(app: InstalledAppEntry) {
        val apkFile = File(app.apkPath)
        if (!apkFile.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, app.appName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openAppInfoSettings(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = android.net.Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
