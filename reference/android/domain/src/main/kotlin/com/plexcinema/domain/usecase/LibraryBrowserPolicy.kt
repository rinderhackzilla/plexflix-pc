package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppText
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import java.text.Normalizer

enum class LibrarySortMode(
    val id: String,
    private val labelDe: String,
    private val labelEn: String
) {
    TITLE_ASC("title_asc", "Titel A–Z", "Title A–Z"),
    TITLE_DESC("title_desc", "Titel Z–A", "Title Z–A"),
    RECENTLY_ADDED("added_desc", "Zuletzt hinzugefügt", "Recently added"),
    RECENTLY_UPDATED("updated_desc", "Zuletzt aktualisiert", "Recently updated"),
    YEAR_DESC("year_desc", "Jahr (neu → alt)", "Year (new → old)"),
    YEAR_ASC("year_asc", "Jahr (alt → neu)", "Year (old → new)");

    val label: String get() = AppText.pick(labelDe, labelEn)

    fun next(): LibrarySortMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

enum class LibraryTypeFilter(
    val id: String,
    private val labelDe: String,
    private val labelEn: String
) {
    ALL("all", "Alle", "All"),
    MOVIES("movies", "Filme", "Movies"),
    SERIES("series", "Serien", "Shows");

    val label: String get() = AppText.pick(labelDe, labelEn)
}

data class AlphabetBucket(
    val letter: String,
    val firstItemIndex: Int,
    val count: Int
)

data class LibraryBrowserResult(
    val items: List<MediaItem> = emptyList(),
    val alphabetBuckets: List<AlphabetBucket> = emptyList()
)

/**
 * Deterministische Sortier-, Filter- und Alphabet-Index-Logik für LIBRARY-003.
 *
 * - Mutiert niemals die Eingabeliste.
 * - Behandelt fehlende Metadaten (`year`, `addedAtEpochSec`, `updatedAtEpochSec`, leere Titel) sicher.
 * - Normiert deutsche Umlaute (`ä→a`, `ö→o`, `ü→u`, `ß→ss`) und trennt Zahlen/Sonderzeichen in `#`.
 */
object LibraryBrowserPolicy {

    fun apply(
        items: List<MediaItem>,
        typeFilter: LibraryTypeFilter = LibraryTypeFilter.ALL,
        unwatchedOnly: Boolean = false,
        sortMode: LibrarySortMode = LibrarySortMode.TITLE_ASC,
        genre: String? = null
    ): LibraryBrowserResult {
        val filtered = filterItems(items, typeFilter, unwatchedOnly, genre)
        val sorted = sortItems(filtered, sortMode)
        val buckets = buildAlphabetIndex(sorted, sortMode)
        return LibraryBrowserResult(items = sorted, alphabetBuckets = buckets)
    }

    fun filterItems(
        items: List<MediaItem>,
        typeFilter: LibraryTypeFilter,
        unwatchedOnly: Boolean = false,
        genre: String? = null
    ): List<MediaItem> {
        return items.filter { item ->
            val typeOk = when (typeFilter) {
                LibraryTypeFilter.ALL -> true
                LibraryTypeFilter.MOVIES -> item.type == MediaType.MOVIE
                LibraryTypeFilter.SERIES -> item.type == MediaType.SERIES
            }
            val watchedOk = !unwatchedOnly || (item.viewCount == 0 && item.progressPercent == 0)
            typeOk && watchedOk && (genre == null || genre in item.browseGenres())
        }
    }

    /** Genres of the library for the genre filter: most common first (fewest D-pad steps), ties by name. */
    fun genresOf(items: List<MediaItem>): List<String> =
        items.flatMap { it.browseGenres() }.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }

    private fun MediaItem.browseGenres(): List<String> = genres.ifEmpty { listOfNotNull(genre) }.filter { it.isNotBlank() }

    fun sortItems(
        items: List<MediaItem>,
        sortMode: LibrarySortMode
    ): List<MediaItem> {
        if (items.size <= 1) return items.toList()
        val comparator: Comparator<MediaItem> = when (sortMode) {
            LibrarySortMode.TITLE_ASC -> compareBy<MediaItem> { normalizeForSort(effectiveSortTitle(it)) }
                .thenBy { it.year ?: Int.MAX_VALUE }
                .thenBy { it.id }

            LibrarySortMode.TITLE_DESC -> compareByDescending<MediaItem> { normalizeForSort(effectiveSortTitle(it)) }
                .thenByDescending { it.year ?: Int.MIN_VALUE }
                .thenBy { it.id }

            LibrarySortMode.RECENTLY_ADDED -> compareBy<MediaItem> { it.addedAtEpochSec == null }
                .thenByDescending { it.addedAtEpochSec ?: Long.MIN_VALUE }
                .thenBy { normalizeForSort(effectiveSortTitle(it)) }
                .thenBy { it.id }

            LibrarySortMode.RECENTLY_UPDATED -> compareBy<MediaItem> { it.updatedAtEpochSec == null }
                .thenByDescending { it.updatedAtEpochSec ?: Long.MIN_VALUE }
                .thenBy { normalizeForSort(effectiveSortTitle(it)) }
                .thenBy { it.id }

            LibrarySortMode.YEAR_DESC -> compareBy<MediaItem> { it.year == null }
                .thenByDescending { it.year ?: Int.MIN_VALUE }
                .thenBy { normalizeForSort(effectiveSortTitle(it)) }
                .thenBy { it.id }

            LibrarySortMode.YEAR_ASC -> compareBy<MediaItem> { it.year == null }
                .thenBy { it.year ?: Int.MAX_VALUE }
                .thenBy { normalizeForSort(effectiveSortTitle(it)) }
                .thenBy { it.id }
        }
        return items.sortedWith(comparator)
    }

    fun buildAlphabetIndex(
        sortedItems: List<MediaItem>,
        sortMode: LibrarySortMode = LibrarySortMode.TITLE_ASC
    ): List<AlphabetBucket> {
        if (sortedItems.isEmpty()) return emptyList()
        val firstIdxByLetter = linkedMapOf<String, Int>()
        val countsByLetter = mutableMapOf<String, Int>()

        sortedItems.forEachIndexed { index, item ->
            val letter = letterBucketFor(item)
            if (!firstIdxByLetter.containsKey(letter)) {
                firstIdxByLetter[letter] = index
            }
            countsByLetter[letter] = (countsByLetter[letter] ?: 0) + 1
        }

        val orderedLetters = if (sortMode == LibrarySortMode.TITLE_DESC) {
            firstIdxByLetter.keys.toList()
        } else {
            firstIdxByLetter.keys.sortedWith(
                compareBy<String> { it != "#" }.thenBy { it }
            )
        }

        return orderedLetters.map { letter ->
            AlphabetBucket(
                letter = letter,
                firstItemIndex = firstIdxByLetter.getValue(letter),
                count = countsByLetter.getValue(letter)
            )
        }
    }

    fun effectiveSortTitle(item: MediaItem): String {
        val explicit = item.sortTitle?.trim()?.takeIf { it.isNotEmpty() }
        return explicit ?: stripLeadingArticle(item.title)
    }

    fun letterBucketFor(item: MediaItem): String = letterBucketFor(effectiveSortTitle(item))

    fun letterBucketFor(title: String): String {
        val trimmed = stripLeadingArticle(title)
        if (trimmed.isEmpty()) return "#"
        val firstChar = trimmed.first()
        val normalizedFirst = normalizeGermanChar(firstChar)
        return if (normalizedFirst in 'a'..'z') {
            normalizedFirst.uppercaseChar().toString()
        } else {
            "#"
        }
    }

    private fun stripLeadingArticle(title: String): String {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        return if (lower.startsWith("the ") && trimmed.length > 4) {
            trimmed.substring(4).trimStart().ifEmpty { trimmed }
        } else {
            trimmed
        }
    }

    fun normalizeForSort(title: String): String {
        val trimmed = title.trim().lowercase()
        if (trimmed.isEmpty()) return ""
        val sb = StringBuilder(trimmed.length)
        for (ch in trimmed) {
            when (ch) {
                'ä' -> sb.append('a')
                'ö' -> sb.append('o')
                'ü' -> sb.append('u')
                'ß' -> sb.append("ss")
                else -> sb.append(ch)
            }
        }
        val decomposed = Normalizer.normalize(sb.toString(), Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(decomposed, "")
    }

    private fun normalizeGermanChar(ch: Char): Char {
        val lower = ch.lowercaseChar()
        return when (lower) {
            'ä' -> 'a'
            'ö' -> 'o'
            'ü' -> 'u'
            'ß' -> 's'
            else -> {
                val decomposed = Normalizer.normalize(lower.toString(), Normalizer.Form.NFD)
                DIACRITICS_REGEX.replace(decomposed, "").firstOrNull() ?: lower
            }
        }
    }

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
}
