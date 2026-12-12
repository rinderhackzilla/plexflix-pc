package com.plexcinema.domain.model

import com.plexcinema.core.common.AppText

/**
 * Compact meta line of the Home „Für dich empfohlen“ cards.
 *
 * - Film: `Film · Genre · 148 Minuten` (first Plex genre, runtime from `duration`, else the minute field).
 * - Serie: `Serie`. The season count is left out: the list only carries Plex `childCount`, which includes
 *   Specials, and an extra request per series is not wanted.
 * Missing fields drop out without placeholders.
 */
fun recommendationSubline(item: MediaItem): String? = when {
    item.mediaKind == PlexMediaKind.EPISODE || item.mediaKind == PlexMediaKind.SEASON -> null
    item.type == MediaType.MOVIE -> listOfNotNull(
        AppText.pick("Film", "Movie"),
        item.genres.firstOrNull { it.isNotBlank() } ?: item.genre?.takeIf { it.isNotBlank() },
        item.detailRuntimeMinutes()?.let { AppText.pick("$it Minuten", "$it minutes") },
    ).joinToString(" · ")
    else -> AppText.pick("Serie", "Series")
}
