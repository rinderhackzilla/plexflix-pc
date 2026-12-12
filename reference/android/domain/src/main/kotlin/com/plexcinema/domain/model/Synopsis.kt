package com.plexcinema.domain.model

/**
 * Synopsis of the detail hero: fills the available lines and, if text is left over, ends at a whole word with „…“.
 * The caller decides what fits (rendered width and line count).
 */
object Synopsis {
    private val WHITESPACE = Regex("\\s+")

    /** The whole text if it [fits], else the longest run of whole words plus „…“. Null when there is nothing to show. */
    fun fit(text: String?, fits: (String) -> Boolean): String? {
        val words = text.orEmpty().trim().split(WHITESPACE).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        val full = words.joinToString(" ")
        if (fits(full)) return full
        // Binary search: every measurement lays out the text, and summaries run to a few hundred words.
        var best: String? = null
        var low = 1
        var high = words.size - 1
        while (low <= high) {
            val mid = (low + high) / 2
            val candidate = words.take(mid).joinToString(" ").trimEnd('.', ',', ';', ':', '-', '–', ' ') + "…"
            if (fits(candidate)) {
                best = candidate
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return best
    }

    /** Lines available for the synopsis: 3, or 2 under a text title that wraps to two lines. A logo keeps 3. */
    fun maxLines(titleIsLogo: Boolean, titleLines: Int): Int = if (!titleIsLogo && titleLines >= 2) 2 else 3
}
