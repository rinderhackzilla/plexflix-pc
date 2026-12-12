package com.plexcinema

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.plexcinema.core.common.AppLogger
import com.plexcinema.data.repository.PlexArtworkAuthProvider
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltAndroidApp
class PlexCinemaApp : Application(), ImageLoaderFactory {
    @Inject
    lateinit var logger: AppLogger

    @Inject
    lateinit var sharedOkHttpClient: OkHttpClient

    @Inject
    lateinit var artworkAuthProvider: PlexArtworkAuthProvider

    override fun onCreate() {
        super.onCreate()
        logger.i("APP", "Plexflix gestartet (Velvet Gallery, Live-PMS, kein GMS, kein Room)")
    }

    override fun newImageLoader(): ImageLoader {
        val coilClient = sharedOkHttpClient.newBuilder()
            .addInterceptor(artworkAuthProvider.createCoilInterceptor())
            .build()
        return ImageLoader.Builder(this)
            .okHttpClient(coilClient)
            .crossfade(true)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.18)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_artwork_cache"))
                    .maxSizeBytes(96L * 1024L * 1024L)
                    .build()
            }
            .build()
    }
}
