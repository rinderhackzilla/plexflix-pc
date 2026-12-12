package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppText
import com.plexcinema.domain.model.MediaItem
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap

/**
 * Title logos for wide cards (Home and library rows), resolved per visible card from the item's own source:
 * Plex Clear Logo for Plex titles (cached by the media repository), Seerr/TMDB for Requests titles (cached here).
 * A few lookups run at once, so a freshly opened row does not flood the server.
 */
class CardTitleLogos(
    private val enrichment: DetailEnrichmentUseCase,
    private val requestsLogos: RequestsTitleLogoResolver,
) {
    private val requestsCache = ConcurrentHashMap<String, TitleLogoState>()
    private val gate = Semaphore(MAX_PARALLEL)

    private fun language() = if (AppText.english) "en" else "de"
    private fun cacheKey(item: MediaItem) = "${item.id}:${language()}"
    private fun tmdbId(item: MediaItem) = item.externalIds.tmdbId?.takeIf { it > 0 }
    private fun isPlex(item: MediaItem) = enrichment.plexRatingKeyOf(item) != null

    /** What is known right now without a request; [TitleLogoState.Loading] means [resolve] has to ask. */
    fun peek(item: MediaItem): TitleLogoState = when {
        isPlex(item) || !item.logoUrl.isNullOrBlank() -> enrichment.peekLogoState(item, language())
        tmdbId(item) == null -> TitleLogoState.Unavailable
        else -> requestsCache[cacheKey(item)] ?: TitleLogoState.Loading
    }

    suspend fun resolve(item: MediaItem): TitleLogoState {
        val known = peek(item)
        if (known !is TitleLogoState.Loading) return known
        return gate.withPermit {
            if (isPlex(item)) {
                enrichment.resolveLogoState(item, language())
            } else {
                // null = timed out: not cached, so the next visit asks again.
                val answer = withTimeoutOrNull(REQUESTS_TIMEOUT_MS) {
                    Optional.ofNullable(requestsLogos.resolve(tmdbId(item)!!, item.type, language()))
                } ?: return@withPermit TitleLogoState.Unavailable
                val state = answer.map<TitleLogoState> { TitleLogoState.Available(it) }.orElse(TitleLogoState.Unavailable)
                requestsCache[cacheKey(item)] = state
                state
            }
        }
    }

    private companion object {
        const val MAX_PARALLEL = 3
        const val REQUESTS_TIMEOUT_MS = 8_000L
    }
}
