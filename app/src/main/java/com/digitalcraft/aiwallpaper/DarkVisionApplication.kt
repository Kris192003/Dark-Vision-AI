package com.digitalcraft.aiwallpaper

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File

/**
 * Keeps successfully loaded gallery images on disk so cards can still render
 * when the device temporarily loses connectivity.
 */
class DarkVisionApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        val cacheDirectory = File(cacheDir, "wallpaper_image_cache").apply { mkdirs() }
        val client = OkHttpClient.Builder()
            .cache(Cache(cacheDirectory, 64L * 1024L * 1024L))
            .build()
        return ImageLoader.Builder(this)
            .okHttpClient(client)
            .crossfade(true)
            .build()
    }
}
