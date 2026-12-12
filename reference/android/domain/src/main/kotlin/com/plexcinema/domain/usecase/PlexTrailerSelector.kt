package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.PlexExtra
import com.plexcinema.domain.model.PlexExtraSource
import com.plexcinema.domain.model.PlexExtraType
import com.plexcinema.domain.model.PlexTrailer

/**
 * Deterministic selection of Plex-native trailers from `/library/metadata/{ratingKey}/extras` (M6.9).
 * Strictly filters to `PlexExtraType.TRAILER` so deleted scenes, interviews, featurettes, and
 * behind-the-scenes clips are never mislabelled as trailers.
 */
object PlexTrailerSelector {

    fun selectBest(
        extras: List<PlexExtra>,
        preferredLanguage: String? = "de"
    ): PlexTrailer? {
        val prefLang = preferredLanguage?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val bestExtra = extras
            .asSequence()
            .filter { it.type == PlexExtraType.TRAILER }
            .filter { it.ratingKey.isNotBlank() || it.partKey?.isNotBlank() == true }
            .sortedWith(
                compareByDescending<PlexExtra> { inferOfficialFromTitle(it.title) == true }
                    .thenByDescending { prefLang != null && it.language?.lowercase() == prefLang }
                    .thenByDescending { it.source == PlexExtraSource.LOCAL }
                    .thenByDescending { resolutionRank(it.videoResolution) }
                    .thenBy { it.title.lowercase() }
            )
            .firstOrNull() ?: return null

        return PlexTrailer(
            extra = bestExtra,
            isOfficial = inferOfficialFromTitle(bestExtra.title),
            language = bestExtra.language
        )
    }

    private fun inferOfficialFromTitle(title: String): Boolean? {
        val lower = title.trim().lowercase()
        return if (lower.contains("official") || lower.contains("offiziell")) true else null
    }

    private fun resolutionRank(resolution: String?): Int = when (resolution?.trim()?.lowercase()) {
        "4k", "2160" -> 2160
        "1080" -> 1080
        "720" -> 720
        "480" -> 480
        else -> resolution?.toIntOrNull() ?: 0
    }
}
