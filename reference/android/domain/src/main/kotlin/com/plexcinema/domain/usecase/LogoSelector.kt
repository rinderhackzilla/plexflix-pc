package com.plexcinema.domain.usecase

/**
 * Explicit loading state for original title logos (UX-008) to prevent premature
 * text-to-logo flicker while asynchronous resolution or image decoding is in flight.
 */
sealed interface TitleLogoState {
    data object Loading : TitleLogoState
    data class Available(val url: String) : TitleLogoState
    data object Unavailable : TitleLogoState
}

data class LogoCandidate(
    val url: String,
    val language: String? = null,
    val selected: Boolean = false,
    val provider: String? = null,
    val isOriginalLanguage: Boolean = false,
    val isTransparentPng: Boolean = true,
    val isPreviewThumb: Boolean = false,
    val aspectRatio: Float? = null,
    val width: Int? = null,
    val height: Int? = null,
    val titleMatches: Boolean = true
)

/**
 * Deterministic selection of original title logos (DETAIL-005 / DETAIL-005.2):
 * 1. Explicit PMS selection (`selected = true`)
 * 2. Language priority: preferred app language -> English ("en") -> language-neutral/unknown (null) -> original language -> other
 * 3. Transparent PNG/WebP format and valid aspect ratio (0.8..12.0 when known)
 * 4. Resolution and full-size image quality over preview thumbnails
 * 5. Deterministic tie-breaker by URL
 */
object LogoSelector {

    fun selectBest(
        candidates: List<LogoCandidate>,
        preferredLanguage: String = "de"
    ): String? {
        val pref = preferredLanguage.trim().lowercase().ifBlank { "de" }
        return candidates
            .asSequence()
            .filter { it.titleMatches }
            .filter { it.url.isNotBlank() }
            .filter { it.aspectRatio == null || (it.aspectRatio in 0.8f..12.0f) }
            .sortedWith(
                compareByDescending<LogoCandidate> { it.selected }
                    .thenByDescending { languagePriority(it, pref) }
                    .thenByDescending { it.isTransparentPng }
                    .thenByDescending { !it.isPreviewThumb }
                    .thenByDescending { (it.width ?: 0).toLong() * (it.height ?: 0).toLong() }
                    .thenBy { it.url }
            )
            .firstOrNull()
            ?.url
    }

    private fun languagePriority(candidate: LogoCandidate, preferredLanguage: String): Int {
        val lang = candidate.language?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "null" }
        return when {
            lang == preferredLanguage -> 4
            lang == "en" -> 3
            lang == null -> 2
            candidate.isOriginalLanguage -> 1
            else -> 0
        }
    }
}
