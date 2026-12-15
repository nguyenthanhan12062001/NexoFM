package com.nexo.filemanager.app

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.StrictMode
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.nexo.filemanager.app.di.NexoAppContainer
import com.nexo.filemanager.designsystem.components.NexoAppIconFetcher
import com.nexo.filemanager.designsystem.components.NexoAppIconKeyer
import com.nexo.filemanager.designsystem.components.NexoMediaThumbFetcher
import com.nexo.filemanager.designsystem.components.NexoMediaThumbKeyer
import java.io.File

/**
 * Configures StrictMode in debug builds, initializes [NexoAppContainer],
 * and provides a bounded Coil ImageLoader (48 MB disk cache, 15% heap memory cache).
 */
class NexoApplication : Application(), ImageLoaderFactory {

    lateinit var container: NexoAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = NexoAppContainer(this)
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .detectActivityLeaks()
                    .penaltyLog()
                    .build()
            )
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(NexoMediaThumbKeyer())
                add(NexoMediaThumbFetcher.Factory(this@NexoApplication))
                add(NexoAppIconKeyer())
                add(NexoAppIconFetcher.Factory(this@NexoApplication))
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.15)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, COIL_DISK_CACHE_DIR))
                    .maxSizeBytes(MAX_COIL_DISK_CACHE_BYTES)
                    .build()
            }
            .crossfade(false)
            .build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            runCatching {
                coil.Coil.imageLoader(this).memoryCache?.clear()
            }
        }
    }

    companion object {
        const val COIL_DISK_CACHE_DIR = "image_cache"
        const val MAX_COIL_DISK_CACHE_BYTES = 48L * 1024L * 1024L
    }
}
