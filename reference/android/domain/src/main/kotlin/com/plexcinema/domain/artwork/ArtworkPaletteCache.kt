package com.plexcinema.domain.artwork

/**
 * Two-level palette cache (in memory, LRU):
 * - fingerprint -> palette: the same pixels never get extracted twice, even under a new URL;
 * - identity -> fingerprint: the last known palette of a source without loading its image (fallback level 4).
 *
 * A changed image under an unchanged URL has a new fingerprint and therefore gets a new palette.
 */
class ArtworkPaletteCache(private val maxEntries: Int = 256) {
    private val byFingerprint = lru<Long, ArtworkPalette>()
    private val byIdentity = lru<ArtworkIdentity, Long>()

    var hits: Int = 0
        private set
    var misses: Int = 0
        private set

    /** Palette for these pixels; extracts only on a fingerprint miss. */
    @Synchronized
    fun resolve(identity: ArtworkIdentity, sample: ArtworkSample, mode: ArtworkFallbackMode): ArtworkPalette {
        byIdentity[identity] = sample.fingerprint
        val cached = byFingerprint[sample.fingerprint]
        if (cached != null && cached.fallbackMode.modeMatches(mode)) {
            hits++
            return cached
        }
        misses++
        return ArtworkPaletteExtractor.extract(sample, mode).also { byFingerprint[sample.fingerprint] = it }
    }

    /** Last palette seen for [identity], without touching its image. */
    @Synchronized
    fun lastKnown(identity: ArtworkIdentity): ArtworkPalette? = byIdentity[identity]?.let { byFingerprint[it] }

    @Synchronized
    fun clear() {
        byFingerprint.clear()
        byIdentity.clear()
    }

    @get:Synchronized
    val size: Int get() = byFingerprint.size

    private fun ArtworkFallbackMode.modeMatches(requested: ArtworkFallbackMode) =
        this == requested || this == ArtworkFallbackMode.NEUTRAL

    private fun <K, V> lru() = object : LinkedHashMap<K, V>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?) = size > maxEntries
    }
}
