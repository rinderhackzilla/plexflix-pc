package com.plexcinema.domain.model

/**
 * Data of the card that opened a detail page (M5 AP3). It fills the first hero while the detail request
 * runs, so title, artwork and the primary action stand at once. Only what the card already had is shown;
 * nothing is invented (no backdrop from a poster, no description placeholder).
 */
object DetailSeedStore {
    private const val MAX_SEEDS = 8

    private val seeds = object : LinkedHashMap<String, MediaItem>(MAX_SEEDS, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MediaItem>?) = size > MAX_SEEDS
    }

    @Synchronized
    fun put(item: MediaItem) {
        if (item.id.isNotBlank()) seeds[item.id] = item
    }

    @Synchronized
    fun peek(id: String): MediaItem? = seeds[id]

    /** What the hero shows: the loaded detail of [id], else the seed of [id], else nothing. */
    fun heroFor(id: String, loaded: MediaItem?): MediaItem? = loaded?.takeIf { it.id == id } ?: peek(id)
}
