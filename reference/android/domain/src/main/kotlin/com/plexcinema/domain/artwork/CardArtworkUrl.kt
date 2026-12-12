package com.plexcinema.domain.artwork

/**
 * Smaller artwork for the large landscape cards (Discover feature cards, Continue watching), Joe 2026-12-07.
 * The cards are about 620 px wide on the TV, the shared backdrop URL asks for 1280 px. The smaller variant is
 * scaled by the source (PMS photo transcoder, TMDB CDN), never on the Fire TV. Backdrops and heroes keep the
 * full URL. Anything else is returned unchanged.
 */
object CardArtworkUrl {
    const val PLEX_WIDTH = 640
    const val PLEX_HEIGHT = 360
    const val TMDB_SIZE = "w780"

    private val TMDB_LARGE = Regex("""(image\.tmdb\.org/t/p/)(w1280|original)/""")
    private val PLEX_WIDTH_PARAM = Regex("""([?&]width=)(\d+)""")
    private val PLEX_HEIGHT_PARAM = Regex("""([?&]height=)(\d+)""")

    fun forLandscapeCard(url: String?): String? {
        if (url.isNullOrBlank()) return url
        if (TMDB_LARGE.containsMatchIn(url)) return TMDB_LARGE.replace(url, "$1$TMDB_SIZE/")
        if (url.contains("/photo/:/transcode?")) {
            val width = PLEX_WIDTH_PARAM.find(url)?.groupValues?.get(2)?.toIntOrNull() ?: return url
            if (width <= PLEX_WIDTH) return url
            return url
                .replace(PLEX_WIDTH_PARAM) { it.groupValues[1] + PLEX_WIDTH }
                .replace(PLEX_HEIGHT_PARAM) { it.groupValues[1] + PLEX_HEIGHT }
        }
        return url
    }
}
