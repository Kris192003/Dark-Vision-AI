package com.digitalcraft.aiwallpaper

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import java.io.File

/**
 * Persists downloaded wallpaper image responses in Coil's disk cache.
 * Cached images remain available when the network is temporarily unavailable.
 */
class DarkVisionApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        val cacheDirectory = File(cacheDir, "wallpaper_image_cache").apply { mkdirs() }
        return ImageLoader.Builder(this)
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDirectory)
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
