package com.plexcinema.core.designsystem.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * OE-24 (CD-Spezifikation „Open Ends“ §4): Varianten der gemeinsamen Zustandskomponente.
 *
 * Plex-Verfügbarkeit (`AVAILABILITY_UNKNOWN`) ist eine eigene Achse neben dem Seerr-Status und
 * nutzt bewusst **nicht** das UNKNOWN-Symbol aus `RequestsStatusPolicy` (dort heißt UNKNOWN „anfragbar“).
 */
enum class VelvetStateVariant {
    LOADING,
    EMPTY,
    ERROR,
    OFFLINE,
    REQUESTS_NOT_CONNECTED,
    REQUESTS_UNAVAILABLE,
    AVAILABILITY_UNKNOWN,
    /** PO-01: search without hits; the hint card of DS 12.2 above „Beliebt bei Requests“. */
    NO_RESULTS
}

/** Drei Platzierungen eines Musters (CD §4.2). */
enum class VelvetStatePlacement { ROW, PAGE, STATUS_LINE }

/** Reine, testbare Regeln und Maße der Zustandskomponente (CD §4.1–4.3). */
object VelvetStateNoticeSpec {

    // Hinweiskarte in der Reihe
    val RowPadding: Dp = 16.dp
    val RowIconSize: Dp = 20.dp
    val RowBorderWidth: Dp = 1.dp
    val RowDash: Dp = 4.dp
    val RowGapLength: Dp = 4.dp
    const val ROW_SURFACE_ALPHA = 0.40f
    const val ROW_BORDER_ALPHA = 0.18f
    const val ROW_TEXT_MAX_LINES = 3

    // Volle Seite
    val PageIconSize: Dp = 28.dp
    val PageIconToText: Dp = 12.dp
    val PageTextToAction: Dp = 20.dp
    val PageTextMaxWidth: Dp = 420.dp
    const val PAGE_TEXT_MAX_LINES = 2
    /** Inhalt vertikal bei 40 % der Inhaltshöhe. */
    const val PAGE_VERTICAL_FRACTION = 0.40f

    // Statuszeile
    val StatusIconSize: Dp = 16.dp
    val StatusIconToText: Dp = 8.dp

    // Laden (Skelett)
    const val SKELETON_ALPHA_MIN = 0.06f
    const val SKELETON_ALPHA_MAX = 0.09f
    const val SKELETON_PULSE_MS = 1200

    /** Breite der Hinweiskarte: zwei Karten plus ein Abstand (Poster 122/14 → 258 dp). */
    fun rowCardWidth(cardWidth: Dp, cardGap: Dp): Dp = cardWidth * 2 + cardGap

    /** Ohne Aktion ist die Hinweiskarte nicht fokussierbar; die Reihe wird übersprungen. */
    fun isRowCardFocusable(hasAction: Boolean): Boolean = hasAction

    /** Wo eine Variante erscheinen darf (CD §4.1, Spalte „Platzierungen“). */
    fun placementsOf(variant: VelvetStateVariant): Set<VelvetStatePlacement> = when (variant) {
        VelvetStateVariant.LOADING -> setOf(VelvetStatePlacement.ROW, VelvetStatePlacement.PAGE)
        // Leere Reihen entfallen (DS); „Leer“ nur als Seite.
        VelvetStateVariant.EMPTY -> setOf(VelvetStatePlacement.PAGE)
        VelvetStateVariant.ERROR -> setOf(VelvetStatePlacement.ROW, VelvetStatePlacement.PAGE)
        VelvetStateVariant.OFFLINE -> setOf(VelvetStatePlacement.PAGE, VelvetStatePlacement.STATUS_LINE)
        VelvetStateVariant.REQUESTS_NOT_CONNECTED,
        VelvetStateVariant.REQUESTS_UNAVAILABLE -> setOf(VelvetStatePlacement.ROW, VelvetStatePlacement.STATUS_LINE)
        // OE-02: nur Statuszeile (und Caption 2 der Karten), nie Reihe oder Seite.
        VelvetStateVariant.AVAILABILITY_UNKNOWN -> setOf(VelvetStatePlacement.STATUS_LINE)
        // PO-01: only the hint card in the search; the way out is the row below it, not an action.
        VelvetStateVariant.NO_RESULTS -> setOf(VelvetStatePlacement.ROW)
    }

    fun allows(variant: VelvetStateVariant, placement: VelvetStatePlacement): Boolean =
        placement in placementsOf(variant)

    /** Höchstens eine Aktion; welche Varianten überhaupt eine tragen dürfen. */
    fun mayHaveAction(variant: VelvetStateVariant, placement: VelvetStatePlacement): Boolean =
        placement != VelvetStatePlacement.STATUS_LINE && when (variant) {
            VelvetStateVariant.LOADING, VelvetStateVariant.AVAILABILITY_UNKNOWN, VelvetStateVariant.NO_RESULTS -> false
            else -> true
        }
}
