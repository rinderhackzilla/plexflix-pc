package com.plexcinema.core.designsystem.environment

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import com.plexcinema.domain.artwork.ArgbRows
import com.plexcinema.domain.artwork.ArtworkFallbackMode
import com.plexcinema.domain.artwork.ArtworkIdentity
import com.plexcinema.domain.artwork.ArtworkPalette
import com.plexcinema.domain.artwork.ArtworkPaletteCache
import com.plexcinema.domain.artwork.ArtworkPaletteExtractor
import com.plexcinema.domain.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

/**
 * One artwork ready for the stage: image and palette resolved together (atomic), tied by [identity].
 * [bitmap] is a software bitmap at source size (Plex and TMDB deliver 1280 x 720).
 */
class StageScene(
    val identity: ArtworkIdentity,
    val fingerprint: Long,
    val palette: ArtworkPalette,
    val bitmap: Bitmap,
) {
    internal val image: ImageBitmap by lazy { bitmap.asImageBitmap() }

    /** Same artwork pixels; used to decide whether a transition is needed. */
    fun sameArtwork(other: StageScene?): Boolean = other != null && identity == other.identity && fingerprint == other.fingerprint
}

/**
 * Loads an artwork once through the app's Coil loader (auth header, disk cache), samples it on a single
 * background thread and returns image and palette together. Never runs extraction on the main thread.
 */
class ArtworkEnvironmentResolver private constructor(private val context: Context) {

    val cache = ArtworkPaletteCache()

    /** Palette of a source seen before, without loading its image (fallback level 4). */
    fun lastKnown(item: MediaItem): ArtworkPalette? = identityOf(item)?.let(cache::lastKnown)

    /**
     * Software copies stay out of Coil's memory cache (they would pile up per slide). Instead the last
     * two scenes are kept here: the visible one and the preloaded next one.
     */
    private val recent = object : LinkedHashMap<ArtworkIdentity, StageScene>(4, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<ArtworkIdentity, StageScene>?) = size > 2
    }

    suspend fun resolve(item: MediaItem): StageScene? {
        val url = item.stageUrl() ?: return null
        val identity = identityOf(item) ?: return null
        synchronized(recent) { recent[identity] }?.let { return it }
        val mode = if (item.backdropUrl.isNullOrBlank()) ArtworkFallbackMode.POSTER_FALLBACK else ArtworkFallbackMode.CHROMATIC_VELVET
        val t0 = SystemClock.elapsedRealtimeNanos()
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(Size.ORIGINAL)
            .allowHardware(false) // pixels are read for the palette and for the pre-masked transition bitmaps
            .memoryCachePolicy(CachePolicy.DISABLED) // disk cache only, see [recent]
            .build()
        val result = context.imageLoader.execute(request) as? SuccessResult ?: return null
        val loaded = (result.drawable as? BitmapDrawable)?.bitmap ?: return null
        val t1 = SystemClock.elapsedRealtimeNanos()
        return withContext(worker) {
            val bitmap = if (loaded.config == Bitmap.Config.ARGB_8888) loaded else loaded.copy(Bitmap.Config.ARGB_8888, false)
            val sample = ArtworkPaletteExtractor.sample(BitmapRows(bitmap))
            val palette = cache.resolve(identity, sample, mode)
            if (Log.isLoggable(TAG, Log.DEBUG)) {
                val t2 = SystemClock.elapsedRealtimeNanos()
                Log.d(TAG, "resolve load=${(t1 - t0) / 1_000_000}ms sample+palette=${(t2 - t1) / 1_000_000}ms " +
                    "${bitmap.width}x${bitmap.height} hits=${cache.hits} misses=${cache.misses}")
            }
            StageScene(identity, sample.fingerprint, palette, bitmap).also { synchronized(recent) { recent[identity] = it } }
        }
    }

    private fun identityOf(item: MediaItem): ArtworkIdentity? =
        item.stageUrl()?.let { ArtworkIdentity.fromUrl(it, item.plexRef?.serverId) }

    private class BitmapRows(private val bitmap: Bitmap) : ArgbRows {
        override val width get() = bitmap.width
        override val height get() = bitmap.height
        override fun readRow(y: Int, dst: IntArray) = bitmap.getPixels(dst, 0, width, 0, y, width, 1)
    }

    companion object {
        internal const val TAG = "ChromaticEnv"

        @OptIn(ExperimentalCoroutinesApi::class)
        internal val worker = Dispatchers.Default.limitedParallelism(1)

        @Volatile
        private var instance: ArtworkEnvironmentResolver? = null

        fun get(context: Context): ArtworkEnvironmentResolver =
            instance ?: synchronized(this) {
                instance ?: ArtworkEnvironmentResolver(context.applicationContext).also { instance = it }
            }
    }
}

/** Backdrop first; a poster only when no backdrop exists (POSTER_FALLBACK), as the hero does today. */
internal fun MediaItem.stageUrl(): String? = backdropUrl?.takeIf { it.isNotBlank() } ?: posterUrl?.takeIf { it.isNotBlank() }
