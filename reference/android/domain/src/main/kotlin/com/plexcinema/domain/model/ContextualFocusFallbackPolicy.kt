package com.plexcinema.domain.model

/**
 * Geordnete Liste stabiler Element-IDs einer einzelnen Reihe/Kategorie innerhalb einer Ansicht.
 */
data class FocusableSectionSnapshot(
    val sectionId: String,
    val itemIds: List<String>
)

/**
 * Gesicherte Ausgangsposition des fokussierten Medienelements unmittelbar vor Ausführung
 * einer Kontextaktion (UX-009.2).
 *
 * Alle Kandidaten werden als stabile IDs gespeichert, damit die Fokusentscheidung nach einem
 * asynchronen PMS-Reload nicht von verschobenen oder neu sortierten Indizes abhängt.
 */
data class ContextualFocusSnapshot(
    val originKey: String,
    val itemId: String,
    val sectionId: String,
    val itemIndexInSection: Int,
    val sectionIndex: Int,
    val previousItemId: String? = null,
    val nextItemId: String? = null,
    val previousSectionId: String? = null,
    val previousSectionFirstItemId: String? = null,
    val nextSectionId: String? = null,
    val nextSectionFirstItemId: String? = null,
    val sectionItemIds: Set<String> = emptySet(),
    val capturedProgressVersion: Long = 0L
)

/**
 * Deterministisches Ziel für die Fokuswiederherstellung nach einer Medienaktion.
 */
sealed interface FocusFallbackTarget {
    data class Item(
        val sectionId: String,
        val itemId: String,
        val indexInSection: Int
    ) : FocusFallbackTarget

    /** Gesamte Ansicht enthält keine fokussierbaren Medienelemente mehr → kontrollierter Parent-Fokus. */
    data object ParentContainer : FocusFallbackTarget
}

/**
 * Zentrale, plattformneutrale Fokus-Fallback-Policy für Kontextaktionen (UX-009.2 / UX-009.4).
 *
 * Verbindliche Priorität:
 * 1. **Ursprüngliches Element noch vorhanden:** Fokus bleibt auf diesem Element.
 * 2. **Positionsnachfolger in derselben Reihe (UX-009.4):** Ursprüngliches Element ist verschwunden,
 *    aber ein nachgerücktes Element befindet sich an exakt derselben Position innerhalb derselben
 *    stabilen Reihe (`sectionId`) → Fokus auf dieses Element.
 * 3. **Fall A (Standard-Fallback):** Unmittelbar vorhergehendes Element in derselben Reihe.
 * 4. **Fall B:** War das entfernte Element das erste Element der Reihe und gibt es keinen
 *    Positionsnachfolger → unmittelbar folgendes Element.
 * 5. **Fall C:** Reihe ist leer → erstes Element der unmittelbar vorhergehenden Reihe, sonst
 *    erstes Element der nächsten verfügbaren Reihe.
 * 6. **Fall D:** Gesamte Ansicht leer → [FocusFallbackTarget.ParentContainer].
 */
object ContextualFocusFallbackPolicy {

    fun captureSnapshot(
        originKey: String,
        sectionId: String,
        itemId: String,
        sections: List<FocusableSectionSnapshot>,
        capturedProgressVersion: Long = 0L
    ): ContextualFocusSnapshot? {
        if (originKey.isBlank() || sectionId.isBlank() || itemId.isBlank()) return null
        val sectionIndex = sections.indexOfFirst { it.sectionId == sectionId }
        if (sectionIndex < 0) return null
        val section = sections[sectionIndex]
        val itemIndex = section.itemIds.indexOf(itemId)
        if (itemIndex < 0) return null

        val prevSection = sections.subList(0, sectionIndex).lastOrNull { it.itemIds.isNotEmpty() }
        val nextSection = sections.subList((sectionIndex + 1).coerceAtMost(sections.size), sections.size)
            .firstOrNull { it.itemIds.isNotEmpty() }

        return ContextualFocusSnapshot(
            originKey = originKey,
            itemId = itemId,
            sectionId = sectionId,
            itemIndexInSection = itemIndex,
            sectionIndex = sectionIndex,
            previousItemId = section.itemIds.getOrNull(itemIndex - 1),
            nextItemId = section.itemIds.getOrNull(itemIndex + 1),
            previousSectionId = prevSection?.sectionId,
            previousSectionFirstItemId = prevSection?.itemIds?.firstOrNull(),
            nextSectionId = nextSection?.sectionId,
            nextSectionFirstItemId = nextSection?.itemIds?.firstOrNull(),
            sectionItemIds = section.itemIds.toSet(),
            capturedProgressVersion = capturedProgressVersion
        )
    }

    fun resolveTarget(
        snapshot: ContextualFocusSnapshot,
        currentSections: List<FocusableSectionSnapshot>
    ): FocusFallbackTarget {
        val currentSection = currentSections.firstOrNull { it.sectionId == snapshot.sectionId }

        if (currentSection != null && currentSection.itemIds.isNotEmpty()) {
            // 1. Ursprüngliches Element bleibt vorhanden
            val sameIdx = currentSection.itemIds.indexOf(snapshot.itemId)
            if (sameIdx >= 0) {
                return FocusFallbackTarget.Item(currentSection.sectionId, snapshot.itemId, sameIdx)
            }

            // 2. Positionsnachfolger in derselben Reihe (UX-009.4):
            // Greift, wenn das ursprüngliche Element verschwunden ist und ein neues/nachgerücktes
            // Element exakt seine Position in derselben stabilen Sektion übernimmt.
            val candidateAtSamePosition = currentSection.itemIds.getOrNull(snapshot.itemIndexInSection)
            val hasPositionReplacement = candidateAtSamePosition != null &&
                snapshot.sectionItemIds.isNotEmpty() && (
                    candidateAtSamePosition !in snapshot.sectionItemIds ||
                        (currentSection.itemIds.size >= snapshot.sectionItemIds.size &&
                            currentSection.itemIds.any { it !in snapshot.sectionItemIds })
                    )
            if (hasPositionReplacement) {
                return FocusFallbackTarget.Item(
                    sectionId = currentSection.sectionId,
                    itemId = candidateAtSamePosition!!,
                    indexInSection = snapshot.itemIndexInSection
                )
            }

            // Fall A: Vorhergehendes Element in derselben Reihe (bevorzugter Standardfall)
            if (!snapshot.previousItemId.isNullOrBlank()) {
                val prevIdx = currentSection.itemIds.indexOf(snapshot.previousItemId)
                if (prevIdx >= 0) {
                    return FocusFallbackTarget.Item(currentSection.sectionId, snapshot.previousItemId, prevIdx)
                }
            }
            if (snapshot.itemIndexInSection > 0) {
                val fallbackPrevIdx = (snapshot.itemIndexInSection - 1).coerceIn(0, currentSection.itemIds.lastIndex)
                return FocusFallbackTarget.Item(
                    sectionId = currentSection.sectionId,
                    itemId = currentSection.itemIds[fallbackPrevIdx],
                    indexInSection = fallbackPrevIdx
                )
            }

            // Fall B: Entferntes Element war das erste Element der Reihe → Nachfolger
            if (!snapshot.nextItemId.isNullOrBlank()) {
                val nextIdx = currentSection.itemIds.indexOf(snapshot.nextItemId)
                if (nextIdx >= 0) {
                    return FocusFallbackTarget.Item(currentSection.sectionId, snapshot.nextItemId, nextIdx)
                }
            }
            return FocusFallbackTarget.Item(
                sectionId = currentSection.sectionId,
                itemId = currentSection.itemIds.first(),
                indexInSection = 0
            )
        }

        // Fall C: Entferntes Element war das letzte verbleibende Element seiner Reihe
        // C1: Erstes Element der unmittelbar vorhergehenden Reihe
        if (!snapshot.previousSectionId.isNullOrBlank()) {
            val prevSec = currentSections.firstOrNull { it.sectionId == snapshot.previousSectionId && it.itemIds.isNotEmpty() }
            if (prevSec != null) {
                return firstOrPreferredItem(prevSec, snapshot.previousSectionFirstItemId)
            }
        }
        val nearestPreceding = currentSections
            .take(snapshot.sectionIndex.coerceIn(0, currentSections.size))
            .lastOrNull { it.itemIds.isNotEmpty() }
        if (nearestPreceding != null) {
            return FocusFallbackTarget.Item(nearestPreceding.sectionId, nearestPreceding.itemIds.first(), 0)
        }

        // C2: Keine vorhergehende Reihe mit Elementen → erstes Element der nächsten verfügbaren Reihe
        if (!snapshot.nextSectionId.isNullOrBlank()) {
            val nextSec = currentSections.firstOrNull { it.sectionId == snapshot.nextSectionId && it.itemIds.isNotEmpty() }
            if (nextSec != null) {
                return firstOrPreferredItem(nextSec, snapshot.nextSectionFirstItemId)
            }
        }
        val firstAvailable = currentSections.firstOrNull { it.itemIds.isNotEmpty() }
        if (firstAvailable != null) {
            return FocusFallbackTarget.Item(firstAvailable.sectionId, firstAvailable.itemIds.first(), 0)
        }

        // Fall D: Gesamte Ansicht ist leer
        return FocusFallbackTarget.ParentContainer
    }

    private fun firstOrPreferredItem(
        section: FocusableSectionSnapshot,
        preferredFirstId: String?
    ): FocusFallbackTarget.Item {
        if (!preferredFirstId.isNullOrBlank()) {
            val idx = section.itemIds.indexOf(preferredFirstId)
            if (idx >= 0) {
                return FocusFallbackTarget.Item(section.sectionId, preferredFirstId, idx)
            }
        }
        return FocusFallbackTarget.Item(section.sectionId, section.itemIds.first(), 0)
    }

    /**
     * Bestimmt, ob ein Container überhaupt gescrollt werden muss, um [targetIndex] sichtbar zu machen
     * (UX-009.3). Liegt [targetIndex] bereits vollständig im sichtbaren Bereich `[visibleStart..visibleEnd]`,
     * wird kein Scroll ausgelöst.
     */
    fun shouldScrollToMakeVisible(
        targetIndex: Int,
        fullyVisibleIndices: Set<Int>
    ): Boolean = targetIndex >= 0 && targetIndex !in fullyVisibleIndices
}
