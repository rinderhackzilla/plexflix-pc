package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.repository.ExternalTrendingRepository
import com.plexcinema.domain.repository.SeerrRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Title logo of a Requests title (REQ-001), resolved like the Home hero: a real logo or none, never an invented one.
 *
 * 1. Seerr/TMDB logo from the Seerr detail (`images.logos`, language de → en → neutral), when Seerr delivers one.
 * 2. Plex Clear Logo from Plex's online metadata, matched exactly by TMDB id – the same logo source as Home.
 *
 * `null` means no logo; the page then shows the Manrope title (`PlexTitleLogoOrText` fallback).
 */
class RequestsTitleLogoResolver(
    private val seerrRepository: SeerrRepository,
    private val externalRepository: ExternalTrendingRepository,
) {
    suspend fun resolve(tmdbId: Long, type: MediaType, preferredLanguage: String = "de"): String? = coroutineScope {
        if (tmdbId <= 0L) return@coroutineScope null
        // Both sources are asked at once (the hero resolves several titles in parallel); Seerr wins when it has a logo.
        val plex = async { (externalRepository.getPlexOnlineClearLogo(tmdbId, type) as? AppResult.Success)?.data.clean() }
        val seerr = (seerrRepository.getMediaLogo(tmdbId, type, preferredLanguage) as? AppResult.Success)?.data.clean()
        if (seerr != null) {
            plex.cancel()
            seerr
        } else {
            plex.await()
        }
    }

    private fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
}
