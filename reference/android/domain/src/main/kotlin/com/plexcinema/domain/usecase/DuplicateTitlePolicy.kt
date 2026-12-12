package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.MediaItem

/** The same title can sit in several libraries (4K and HD); their posters then name the resolution. */
object DuplicateTitlePolicy {
    // Plex resolution labels: 4K, 1080p, 720p, 480, SD. Everything else in `badges` is audio.
    private val RESOLUTION = Regex("[0-9]+[kKpP]?|SD")

    private fun key(item: MediaItem): String = "${item.type}|${item.title.trim().lowercase()}|${item.year}"

    fun duplicateKeys(catalog: List<MediaItem>): Set<String> =
        catalog.distinctBy { it.id }.groupBy(::key).filterValues { it.size > 1 }.keys

    fun resolutionBadge(item: MediaItem, duplicateKeys: Set<String>): String? =
        if (key(item) in duplicateKeys) item.badges.firstOrNull(RESOLUTION::matches) else null
}
