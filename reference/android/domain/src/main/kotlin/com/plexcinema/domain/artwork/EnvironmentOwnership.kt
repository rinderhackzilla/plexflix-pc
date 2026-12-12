package com.plexcinema.domain.artwork

/**
 * Who may change the visible room (M5 AP2). One owner per navigation back stack entry.
 *
 * - Only the [active] owner changes the visible room. Results of other owners are stored, never shown.
 * - Every owner keeps its last room palette, so [activate] can restore it at once on a route change.
 * - [retainOnly] forgets owners that left the back stack; their late results are ignored afterwards.
 *   Full stage scenes are kept only for the top [SCENE_DEPTH] owners, palettes for all retained ones.
 */
class EnvironmentOwnership {
    var active: String? = null
        private set

    private val palettes = LinkedHashMap<String, ArtworkPalette>()
    private val retired = HashSet<String>()

    fun paletteOf(owner: String): ArtworkPalette? = palettes[owner]

    /** Records the room of [owner]. Returns true when it may change the visible room now. */
    fun report(owner: String, palette: ArtworkPalette): Boolean {
        if (owner in retired) return false
        palettes[owner] = palette
        return owner == active
    }

    /** Makes [owner] the visible page. Returns its stored palette, null when none is known yet. */
    fun activate(owner: String): ArtworkPalette? {
        retired.remove(owner)
        active = owner
        return palettes[owner]
    }

    /**
     * Keeps the owners in [backStack] (bottom to top). Returns the owners whose full scene may be
     * released: every forgotten owner and every retained owner below the top [SCENE_DEPTH] known ones.
     */
    fun retainOnly(backStack: List<String>): Set<String> {
        val keep = backStack.toSet()
        val forgotten = palettes.keys.filter { it !in keep }
        forgotten.forEach { palettes.remove(it) }
        retired += forgotten
        val withScene = backStack.filter { it in palettes || it == active }.takeLast(SCENE_DEPTH).toSet()
        return (forgotten + backStack.filter { it in palettes && it !in withScene }).toSet()
    }

    companion object {
        /** The visible page and the one BACK returns to. */
        const val SCENE_DEPTH = 2
    }
}
