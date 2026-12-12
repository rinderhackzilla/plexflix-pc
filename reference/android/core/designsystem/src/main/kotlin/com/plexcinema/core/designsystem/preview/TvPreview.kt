package com.plexcinema.core.designsystem.preview

import androidx.compose.ui.tooling.preview.Preview
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.Episode
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaRef
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.Season
import com.plexcinema.domain.model.SeerrRequest
import com.plexcinema.domain.model.SeriesDetail

/**
 * Verbindliche 1920×1080 TV-Preview-Annotation (320 dpi = 960dp × 540dp logisch, identisch zum 4K Max).
 */
@Preview(
    name = "TV 1080p (Velvet Gallery)",
    device = "spec:width=1920px,height=1080px,dpi=320",
    showBackground = true,
    backgroundColor = 0xFF050507
)
annotation class TvPreview

/**
 * Zentrale Beispiel-Daten für zustandslose Compose Previews ohne Hilt / Repository-Abhängigkeit.
 */
object TvPreviewSampleData {
    private const val SERVER_ID = "preview-pms"

    val dune = MediaItem(
        id = "m1",
        title = "Dune: Part Two",
        year = 2024,
        type = MediaType.MOVIE,
        overview = "Paul Atreides verbündet sich mit Chani und den Fremen auf einem Rachefeldzug durch die endlose Wüste von Arrakis.",
        runtimeMinutes = 166,
        progressPercent = 72,
        badges = listOf("4K HDR10", "Dolby Atmos"),
        cast = listOf("Timothée Chalamet", "Zendaya", "Rebecca Ferguson", "Javier Bardem"),
        collectionTag = "Kuratiert · Sci-Fi",
        plexRef = MediaRef(SERVER_ID, "1001"),
        externalIds = ExternalIds(tmdbId = 693134L),
        availability = AvailabilityStatus.AVAILABLE,
        accentColorHex = 0xFF9A3412,
        genre = "Sci-Fi",
        resumeSubtitle = "Noch 42 Min",
        backdropKey = "hero_dune",
        posterKey = "poster_dune"
    )

    val jackal = MediaItem(
        id = "s3",
        title = "Der Schakal",
        year = 2024,
        type = MediaType.SERIES,
        overview = "Ein unerbittlicher, schwer fassbarer Auftragskiller gerät nach einem riskanten Coup ins Visier einer britischen Ermittlerin.",
        runtimeMinutes = 54,
        progressPercent = 45,
        badges = listOf("4K HDR10", "DD+ Atmos"),
        cast = listOf("Eddie Redmayne", "Lashana Lynch", "Úrsula Corberó"),
        collectionTag = "Heimkino-Favoriten",
        plexRef = MediaRef(SERVER_ID, "2003"),
        externalIds = ExternalIds(tmdbId = 222766L),
        availability = AvailabilityStatus.AVAILABLE,
        accentColorHex = 0xFF991B1B,
        genre = "Thriller",
        resumeSubtitle = "S1 E3 · Noch 54 Min",
        backdropKey = "hero_jackal",
        posterKey = "poster_jackal"
    )

    val bladeRunner = MediaItem(
        id = "m2",
        title = "Blade Runner 2049",
        year = 2017,
        type = MediaType.MOVIE,
        overview = "Ein neuer Blade Runner deckt ein tief vergrabenes Geheimnis auf, das die Gesellschaft ins Chaos stürzen könnte.",
        runtimeMinutes = 164,
        progressPercent = 76,
        badges = listOf("4K HDR10", "DD+ Atmos"),
        cast = listOf("Ryan Gosling", "Harrison Ford", "Ana de Armas"),
        collectionTag = "Sci-Fi & Neo-Noir",
        plexRef = MediaRef(SERVER_ID, "1002"),
        externalIds = ExternalIds(tmdbId = 335984L),
        availability = AvailabilityStatus.AVAILABLE,
        accentColorHex = 0xFFBE123C,
        genre = "Neo-Noir",
        resumeSubtitle = "Noch 38 Min",
        backdropKey = "cw_bladerunner",
        posterKey = "poster_noir"
    )

    val oppenheimer = MediaItem(
        id = "m3",
        title = "Oppenheimer",
        year = 2023,
        type = MediaType.MOVIE,
        overview = "Die Geschichte von J. Robert Oppenheimer und der Entwicklung der ersten Atombombe im Manhattan-Projekt.",
        runtimeMinutes = 180,
        progressPercent = 88,
        badges = listOf("4K HDR10", "5.1"),
        cast = listOf("Cillian Murphy", "Emily Blunt", "Matt Damon"),
        collectionTag = "Heimkino-Favoriten",
        plexRef = MediaRef(SERVER_ID, "1003"),
        externalIds = ExternalIds(tmdbId = 872585L),
        availability = AvailabilityStatus.AVAILABLE,
        accentColorHex = 0xFF991B1B,
        genre = "Drama",
        resumeSubtitle = "Noch 21 Min",
        backdropKey = "cw_oppenheimer",
        posterKey = "poster_thriller"
    )

    val interstellar = MediaItem(
        id = "m4",
        title = "Interstellar",
        year = 2014,
        type = MediaType.MOVIE,
        overview = "Eine Expedition durch ein neu entdecktes Wurmloch sucht eine neue Heimat für die Menschheit.",
        runtimeMinutes = 169,
        badges = listOf("4K HDR10", "5.1"),
        cast = listOf("Matthew McConaughey", "Anne Hathaway", "Jessica Chastain"),
        collectionTag = "Kuratiert · Sci-Fi",
        plexRef = MediaRef(SERVER_ID, "1004"),
        externalIds = ExternalIds(tmdbId = 157336L),
        availability = AvailabilityStatus.AVAILABLE,
        accentColorHex = 0xFF1D4ED8,
        genre = "Sci-Fi",
        backdropKey = "hero_dune",
        posterKey = "poster_space"
    )

    val theBatman = MediaItem(
        id = "m5",
        title = "The Batman",
        year = 2022,
        type = MediaType.MOVIE,
        overview = "In seinem zweiten Jahr als Verbrechensbekämpfer deckt Bruce Wayne Korruption tief im Herzen von Gotham auf.",
        runtimeMinutes = 176,
        badges = listOf("4K HDR10", "Dolby Atmos"),
        cast = listOf("Robert Pattinson", "Zoë Kravitz", "Paul Dano"),
        collectionTag = "Heimkino-Favoriten",
        plexRef = MediaRef(SERVER_ID, "1005"),
        externalIds = ExternalIds(tmdbId = 414906L),
        availability = AvailabilityStatus.AVAILABLE,
        accentColorHex = 0xFF881337,
        genre = "Thriller",
        backdropKey = "cw_bladerunner",
        posterKey = "poster_gothic"
    )

    val continueWatching = listOf(dune, jackal, bladeRunner, oppenheimer)
    val recentlyAdded = listOf(interstellar, theBatman, bladeRunner, oppenheimer, dune, jackal)
    val movies = listOf(dune, bladeRunner, oppenheimer, interstellar, theBatman)
    val series = listOf(jackal)

    val discoverItems = listOf(
        MediaItem(
            id = "d1",
            title = "Mickey 17",
            year = 2025,
            type = MediaType.MOVIE,
            overview = "Sci-Fi-Komödie von Bong Joon-ho.",
            runtimeMinutes = 137,
            badges = listOf("Seerr", "4K Wunsch"),
            availability = AvailabilityStatus.UNKNOWN,
            genre = "Sci-Fi",
            posterKey = "poster_space"
        ),
        MediaItem(
            id = "d2",
            title = "Nosferatu",
            year = 2024,
            type = MediaType.MOVIE,
            overview = "Gotische Schauergeschichte über Besessenheit.",
            runtimeMinutes = 132,
            badges = listOf("Seerr", "Radarr 68%"),
            availability = AvailabilityStatus.PROCESSING,
            genre = "Mystery",
            posterKey = "poster_gothic"
        ),
        MediaItem(
            id = "d3",
            title = "Conclave",
            year = 2024,
            type = MediaType.MOVIE,
            overview = "Hinter den verschlossenen Türen des Vatikans.",
            runtimeMinutes = 120,
            badges = listOf("Seerr"),
            availability = AvailabilityStatus.PENDING,
            genre = "Drama",
            posterKey = "poster_thriller"
        )
    )

    val requests = listOf(
        SeerrRequest(101L, "Nosferatu", MediaType.MOVIE, AvailabilityStatus.PROCESSING, is4k = true, requestedBy = "Plex-SSO"),
        SeerrRequest(102L, "Conclave", MediaType.MOVIE, AvailabilityStatus.PENDING, is4k = false, requestedBy = "Plex-SSO")
    )

    val sampleSeriesDetail = SeriesDetail(
        item = jackal,
        seasons = listOf(
            Season(
                seasonNumber = 1,
                title = "Staffel 1 (In Plex)",
                episodes = listOf(
                    Episode(1, "Folge 1 · München", 58, watched = true, availableInPlex = true),
                    Episode(2, "Folge 2 · London", 55, watched = true, availableInPlex = true),
                    Episode(3, "Folge 3 · Die Spur", 54, watched = false, availableInPlex = true)
                )
            ),
            Season(
                seasonNumber = 2,
                title = "Staffel 2 (Seerr-Abgleich)",
                episodes = listOf(
                    Episode(1, "Angekündigt", 50, watched = false, availableInPlex = false)
                )
            )
        )
    )
}
