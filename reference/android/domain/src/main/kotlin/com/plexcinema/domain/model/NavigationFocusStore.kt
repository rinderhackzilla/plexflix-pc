package com.plexcinema.domain.model

/**
 * Captures the navigation and focus context of a screen immediately before a forward
 * navigation transition so BACK can restore the exact element, scroll offsets, and
 * filter/sort state (NAV-002).
 */
data class NavigationFocusContext(
    val originKey: String,
    val itemId: String,
    val containerId: String? = null,
    val verticalIndex: Int = 0,
    val verticalOffset: Int = 0,
    val horizontalIndex: Int = 0,
    val horizontalOffset: Int = 0,
    val sortKey: String? = null,
    val filterKey: String? = null,
    val extraState: String? = null
)

/**
 * Central, lifecycle-independent store for per-route LIFO focus restoration contexts (NAV-002).
 *
 * Design guarantees:
 * - Keyed by stable route/screen identity (`originKey`) with a LIFO stack per key to support
 *   nested and recursive navigation (e.g. Home -> Movie A -> Actor -> Movie B -> BACK -> BACK).
 * - Contexts are only restored after an explicit back transition (`markBackReturn`), never on
 *   fresh forward navigation or sidebar top-level switches.
 * - Each context is consumed at most once (`consumeRestore`) to prevent infinite focus loops.
 * - Stable ID lookup (`resolveTargetIndex`) always takes priority over raw indices, with
 *   deterministic nearest-neighbor fallback when an item was removed or filtered out.
 */
class NavigationFocusStore {

    private val lock = Any()
    private val stacks = LinkedHashMap<String, ArrayDeque<NavigationFocusContext>>()
    private var backReturnGeneration: Long = 0L
    private var lastConsumedGenerationByOrigin = HashMap<String, Long>()

    fun save(context: NavigationFocusContext) {
        if (context.originKey.isBlank() || context.itemId.isBlank()) return
        synchronized(lock) {
            val deque = stacks.getOrPut(context.originKey) { ArrayDeque() }
            if (deque.size >= MAX_DEPTH_PER_ORIGIN) {
                deque.removeFirst()
            }
            deque.addLast(context)
        }
    }

    /**
     * Marks that the next active route re-entry is caused by a BACK navigation.
     */
    fun markBackReturn(): Long = synchronized(lock) {
        backReturnGeneration += 1L
        backReturnGeneration
    }

    fun currentBackGeneration(): Long = synchronized(lock) { backReturnGeneration }

    /**
     * Peeks the most recent saved context for [originKey] if a BACK transition is pending
     * and has not yet been consumed for this origin. Does NOT pop the context so screens
     * awaiting async data can wait until their items arrive before consuming.
     */
    fun peekPendingRestore(originKey: String): NavigationFocusContext? = synchronized(lock) {
        if (backReturnGeneration <= 0L) return null
        val consumedGen = lastConsumedGenerationByOrigin[originKey] ?: 0L
        if (consumedGen >= backReturnGeneration) return null
        stacks[originKey]?.lastOrNull()
    }

    fun hasPendingRestore(originKey: String): Boolean = peekPendingRestore(originKey) != null

    /**
     * Atomically consumes the pending restore context for [originKey] for the current
     * back generation, ensuring focus restoration runs at most once per BACK return.
     */
    fun consumeRestore(originKey: String): NavigationFocusContext? = synchronized(lock) {
        if (backReturnGeneration <= 0L) return null
        val consumedGen = lastConsumedGenerationByOrigin[originKey] ?: 0L
        if (consumedGen >= backReturnGeneration) return null
        val deque = stacks[originKey] ?: return null
        val ctx = deque.removeLastOrNull() ?: return null
        if (deque.isEmpty()) {
            stacks.remove(originKey)
        }
        lastConsumedGenerationByOrigin[originKey] = backReturnGeneration
        ctx
    }

    fun clearOrigin(originKey: String) = synchronized(lock) {
        stacks.remove(originKey)
        lastConsumedGenerationByOrigin.remove(originKey)
    }

    fun clearAll() = synchronized(lock) {
        stacks.clear()
        lastConsumedGenerationByOrigin.clear()
    }

    companion object {
        private const val MAX_DEPTH_PER_ORIGIN = 16

        /**
         * Resolves the target focus index by stable [savedItemId] first.
         * If the item is no longer present (removed or filtered out), falls back to
         * the nearest valid index around [fallbackIndex]. Returns `null` if [currentItemIds]
         * is empty so the screen can apply its defined fallback focus target.
         */
        fun resolveTargetIndex(
            savedItemId: String,
            currentItemIds: List<String>,
            fallbackIndex: Int = 0
        ): Int? {
            if (currentItemIds.isEmpty()) return null
            val exact = currentItemIds.indexOf(savedItemId)
            if (exact >= 0) return exact
            return fallbackIndex.coerceIn(0, currentItemIds.lastIndex)
        }

        fun homeKey(): String = "home"
        fun libraryHomeKey(sectionId: String): String = "library:$sectionId:home"
        fun libraryBrowseKey(sectionId: String): String = "library:$sectionId:browse"
        fun libraryCollectionsKey(sectionId: String): String = "library:$sectionId:collections"
        fun collectionDetailKey(sectionId: String, collectionId: String): String = "collection:$sectionId:$collectionId"
        fun movieDetailKey(movieId: String): String = "movie:$movieId"
        fun seriesDetailKey(seriesId: String): String = "series:$seriesId"
        fun seerrMovieDetailKey(tmdbId: Long): String = "seerr-movie:$tmdbId"
        fun seerrSeriesDetailKey(tmdbId: Long): String = "seerr-series:$tmdbId"
        fun actorDetailKey(actorName: String, tmdbPersonId: Long?): String =
            "actor:${actorName.trim().lowercase()}:${tmdbPersonId ?: ""}"
        fun discoverKey(): String = "discover"
        fun searchKey(): String = "search"
    }
}
