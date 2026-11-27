package com.nandi.srctenthouse

import android.app.Application
import android.app.ActivityManager
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.nandi.srctenthouse.data.AppConfigRepository
import com.nandi.srctenthouse.data.PhotoRepository

class DecorApplication : Application(), ImageLoaderFactory {
    val appConfigRepository: AppConfigRepository by lazy { AppConfigRepository() }
    val photoRepository: PhotoRepository by lazy { PhotoRepository() }

    override fun newImageLoader(): ImageLoader {
        val activityManager = getSystemService(ActivityManager::class.java)
        val memoryCachePercent = if (activityManager.isLowRamDevice) 0.10 else 0.20

        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(memoryCachePercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizePercent(0.03) // ~3% of device storage for cached originals
                    .build()
            }
            .crossfade(false) // swipe -> image, no fade delay
            .respectCacheHeaders(false) // Firebase Storage URLs are stable; always trust our cache
            .build()
    }
}
