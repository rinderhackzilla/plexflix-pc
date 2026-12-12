package com.plexcinema.domain.model

import com.plexcinema.core.common.AppText

/**
 * Einzelne Staffel einer Serie aus den Seerr-Metadaten (`GET /api/v1/tv/{tmdbId}`).
 */
data class SeerrTvSeason(
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int = 0,
    val status: AvailabilityStatus = AvailabilityStatus.UNKNOWN,
    val airDate: String? = null
) {
    val isSpecial: Boolean
        get() = seasonNumber == 0

    /**
     * Nur Staffeln ohne aktiven Request und ohne bestehende Verfügbarkeit sind anfragbar.
     * Entfernte Staffeln (7) sind erneut anfragbar, gesperrte (6) nicht.
     */
    val isSelectableForRequest: Boolean
        get() = status.isRequestable
}

/**
 * Zentrale, plattformneutrale Auswahl- und Validierungslogik für Seerr-Serienanfragen (SEARCH-004.1).
 */
object SeerrSeasonSelectionPolicy {

    /**
     * Liefert alle anfragbaren regulären Staffeln (`seasonNumber > 0`) in aufsteigender Reihenfolge.
     * Specials (`Staffel 0`) sind bewusst ausgeschlossen und werden nur explizit per Einzelauswahl gewählt.
     */
    fun selectableRegularSeasonNumbers(seasons: List<SeerrTvSeason>): List<Int> =
        seasons
            .filter { !it.isSpecial && it.isSelectableForRequest }
            .map { it.seasonNumber }
            .distinct()
            .sorted()

    /**
     * Schaltet eine einzelne Staffel um, sofern sie anfragbar ist.
     * Bereits verfügbare, angefragte oder in Bearbeitung befindliche Staffeln bleiben unverändert.
     */
    fun toggleSeason(currentSelected: Set<Int>, season: SeerrTvSeason): Set<Int> {
        if (!season.isSelectableForRequest) return currentSelected
        return if (season.seasonNumber in currentSelected) {
            currentSelected - season.seasonNumber
        } else {
            currentSelected + season.seasonNumber
        }
    }

    /**
     * Wählt alle anfragbaren regulären Staffeln aus („Alle Staffeln“).
     * Falls eine Serie ausschließlich Specials besitzt, werden anfragbare Specials gewählt.
     */
    fun selectAllRegularSelectable(seasons: List<SeerrTvSeason>): Set<Int> {
        val regular = selectableRegularSeasonNumbers(seasons)
        if (regular.isNotEmpty()) return regular.toSet()
        return seasons
            .filter { it.isSelectableForRequest }
            .map { it.seasonNumber }
            .toSet()
    }

    /**
     * Prüft die gewählten Staffeln gegen die realen Seerr-Staffeldaten.
     * Liefert eine sortierte Liste gültiger Staffelnummern oder `null`, falls die Auswahl leer
     * oder ungültig ist (z. B. nur bereits angefragte/verfügbare oder unbekannte Staffeln).
     */
    fun resolveValidSelection(
        seasons: List<SeerrTvSeason>,
        selectedSeasons: Set<Int>
    ): List<Int>? {
        if (selectedSeasons.isEmpty()) return null
        val selectableByNumber = seasons
            .filter { it.isSelectableForRequest }
            .associateBy { it.seasonNumber }
        if (selectedSeasons.any { it !in selectableByNumber }) return null
        return selectedSeasons.sorted()
    }

    /**
     * Aktualisiert den lokalen Status der soeben erfolgreich angefragten Staffeln für die sofortige UI-Anzeige.
     */
    fun applyRequestedStatus(
        seasons: List<SeerrTvSeason>,
        requestedSeasonNumbers: List<Int>,
        newStatus: AvailabilityStatus
    ): List<SeerrTvSeason> {
        val targetSet = requestedSeasonNumbers.toSet()
        return seasons.map { season ->
            if (season.seasonNumber in targetSet) season.copy(status = newStatus) else season
        }
    }

    /**
     * Kompakte deutsche Zusammenfassung der gewählten Staffeln für Bestätigungs- und Erfolgstexte.
     */
    fun formatSelectionSummary(selectedSeasons: Collection<Int>): String {
        val sorted = selectedSeasons.distinct().sorted()
        if (sorted.isEmpty()) return ""
        val hasSpecials = 0 in sorted
        val regular = sorted.filter { it > 0 }
        val parts = mutableListOf<String>()
        if (regular.size == 1) {
            parts += AppText.pick("Staffel ${regular.first()}", "Season ${regular.first()}")
        } else if (regular.size in 2..4) {
            parts += AppText.pick("Staffeln ${regular.joinToString(", ")}", "Seasons ${regular.joinToString(", ")}")
        } else if (regular.size > 4) {
            parts += AppText.pick("${regular.size} Staffeln", "${regular.size} seasons")
        }
        if (hasSpecials) {
            parts += AppText.pick("Specials (Staffel 0)", "Specials (season 0)")
        }
        return parts.joinToString(" + ")
    }
}
