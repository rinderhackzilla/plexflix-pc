package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.MediaItem

/**
 * H5 (A8/S5, Bericht 10 §17): Plex items outside the catalog (Plex „similar“, `searchLocal`) count only when they come
 * from a pinned video library. The library is identified by [MediaItem.librarySectionId]; an item without one is
 * dropped, because its library cannot be confirmed (one card less is safe, a 4K or unpinned library never shows).
 */
object PinnedLibraryFilter {
    fun filter(items: List<MediaItem>, pinnedSectionIds: Set<String>): List<MediaItem> {
        if (pinnedSectionIds.isEmpty()) return emptyList()
        return items.filter { item -> item.librarySectionId?.trim()?.takeIf { it.isNotEmpty() } in pinnedSectionIds }
    }
}
