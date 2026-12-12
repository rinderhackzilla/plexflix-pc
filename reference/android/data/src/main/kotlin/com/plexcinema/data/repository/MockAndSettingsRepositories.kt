package com.plexcinema.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AppThemePreset
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.Episode
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.HeroTrendingSource
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaRef
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PreferredAudioLanguage
import com.plexcinema.domain.model.VideoQualityPreference
import com.plexcinema.domain.model.Season
import com.plexcinema.domain.model.SeerrRequest
import com.plexcinema.domain.model.SeriesDetail
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import com.plexcinema.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore by preferencesDataStore(name = "plex_cinema_settings")

@Singleton
class MockMediaRepository @Inject constructor(
    private val logger: AppLogger
) : MediaRepository {

    override val progressVersion: StateFlow<Long> = MutableStateFlow(0L).asStateFlow()

    private val serverId = "mock-homelab-pms-01"

    private val movies = listOf(
        MediaItem(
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
            plexRef = MediaRef(serverId, "1001"),
            externalIds = ExternalIds(tmdbId = 693134L),
            availability = AvailabilityStatus.AVAILABLE,
            accentColorHex = 0xFF9A3412,
            genre = "Sci-Fi",
            resumeSubtitle = "Noch 42 Min",
            backdropKey = "hero_dune",
            posterKey = "poster_dune"
        ),
        MediaItem(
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
            plexRef = MediaRef(serverId, "1002"),
            externalIds = ExternalIds(tmdbId = 335984L),
            availability = AvailabilityStatus.AVAILABLE,
            accentColorHex = 0xFFBE123C,
            genre = "Neo-Noir",
            resumeSubtitle = "Noch 38 Min",
            backdropKey = "cw_bladerunner",
            posterKey = "poster_noir"
        ),
        MediaItem(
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
            plexRef = MediaRef(serverId, "1003"),
            externalIds = ExternalIds(tmdbId = 872585L),
            availability = AvailabilityStatus.AVAILABLE,
            accentColorHex = 0xFF991B1B,
            genre = "Drama",
            resumeSubtitle = "Noch 21 Min",
            backdropKey = "cw_oppenheimer",
            posterKey = "poster_thriller"
        ),
        MediaItem(
            id = "m4",
            title = "Interstellar",
            year = 2014,
            type = MediaType.MOVIE,
            overview = "Eine Expedition durch ein neu entdecktes Wurmloch sucht eine neue Heimat für die Menschheit.",
            runtimeMinutes = 169,
            progressPercent = 0,
            badges = listOf("4K HDR10", "5.1"),
            cast = listOf("Matthew McConaughey", "Anne Hathaway", "Jessica Chastain"),
            collectionTag = "Kuratiert · Sci-Fi",
            plexRef = MediaRef(serverId, "1004"),
            externalIds = ExternalIds(tmdbId = 157336L),
            availability = AvailabilityStatus.AVAILABLE,
            accentColorHex = 0xFF1D4ED8,
            genre = "Sci-Fi",
            backdropKey = "hero_dune",
            posterKey = "poster_space"
        ),
        MediaItem(
            id = "m5",
            title = "The Batman",
            year = 2022,
            type = MediaType.MOVIE,
            overview = "In seinem zweiten Jahr als Verbrechensbekämpfer deckt Bruce Wayne Korruption tief im Herzen von Gotham auf.",
            runtimeMinutes = 176,
            progressPercent = 0,
            badges = listOf("4K HDR10", "Dolby Atmos"),
            cast = listOf("Robert Pattinson", "Zoë Kravitz", "Paul Dano"),
            collectionTag = "Heimkino-Favoriten",
            plexRef = MediaRef(serverId, "1005"),
            externalIds = ExternalIds(tmdbId = 414906L),
            availability = AvailabilityStatus.AVAILABLE,
            accentColorHex = 0xFF881337,
            genre = "Thriller",
            backdropKey = "cw_bladerunner",
            posterKey = "poster_gothic"
        ),
        MediaItem(
            id = "m6",
            title = "Arrival",
            year = 2016,
            type = MediaType.MOVIE,
            overview = "Als zwölf mysteriöse Raumschiffe auf der Erde landen, versucht eine Linguistin, ihre Sprache zu entschlüsseln.",
            runtimeMinutes = 116,
            progressPercent = 0,
            badges = listOf("4K HDR10", "5.1"),
            cast = listOf("Amy Adams", "Jeremy Renner", "Forest Whitaker"),
            collectionTag = "Kuratiert",
            plexRef = MediaRef(serverId, "1006"),
            externalIds = ExternalIds(tmdbId = 329865L),
            availability = AvailabilityStatus.AVAILABLE,
            accentColorHex = 0xFF0F766E,
            genre = "Sci-Fi",
            backdropKey = "hero_dune",
            posterKey = "poster_space"
        )
    )

    private val series = listOf(
        MediaItem(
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
            plexRef = MediaRef(serverId, "2003"),
            externalIds = ExternalIds(tmdbId = 222766L),
            availability = AvailabilityStatus.AVAILABLE,
            accentColorHex = 0xFF991B1B,
            genre = "Thriller",
            resumeSubtitle = "S1 E3 · Noch 54 Min",
            backdropKey = "hero_jackal",
            posterKey = "poster_jackal"
        ),
        MediaItem(
            id = "s1",
            title = "Severance",
            year = 2022,
            type = MediaType.SERIES,
            overview = "Mitarbeiter von Lumon Industries trennen durch einen chirurgischen Eingriff Arbeits- und Privaterinnerungen.",
            runtimeMinutes = 52,
            progressPercent = 38,
            badges = listOf("4K HDR10", "DD+ 5.1"),
            cast = listOf("Adam Scott", "Britt Lower", "Zach Cherry", "John Turturro"),
            plexRef = MediaRef(serverId, "2001"),
            externalIds = ExternalIds(tmdbId = 95396L),
            availability = AvailabilityStatus.PARTIALLY_AVAILABLE,
            accentColorHex = 0xFF0F766E,
            genre = "Mystery",
            resumeSubtitle = "S1 E3 · Noch 31 Min",
            backdropKey = "hero_jackal",
            posterKey = "poster_thriller"
        ),
        MediaItem(
            id = "s2",
            title = "Andor",
            year = 2022,
            type = MediaType.SERIES,
            overview = "Vorgeschichte zu Rogue One über die gefährliche Entstehung der Rebellion gegen das Imperium.",
            runtimeMinutes = 45,
            progressPercent = 0,
            badges = listOf("4K HDR10", "DD+ Atmos"),
            cast = listOf("Diego Luna", "Stellan Skarsgård", "Genevieve O'Reilly"),
            collectionTag = "Sci-Fi & Neo-Noir",
            plexRef = MediaRef(serverId, "2002"),
            externalIds = ExternalIds(tmdbId = 83867L),
            availability = AvailabilityStatus.AVAILABLE,
            accentColorHex = 0xFF0369A1,
            genre = "Sci-Fi",
            backdropKey = "hero_dune",
            posterKey = "poster_noir"
        )
    )

    override suspend fun getContinueWatching(): AppResult<List<MediaItem>> {
        logger.d("MOCK_PLEX", "Lade Weiterschauen (Mock)")
        return AppResult.Success(listOf(movies[0], series[0], movies[1], movies[2]))
    }

    override suspend fun getRecentlyAdded(): AppResult<List<MediaItem>> =
        AppResult.Success(listOf(movies[3], movies[4], movies[1], movies[2], movies[0], series[0]))

    override suspend fun getCuratedCollection(): AppResult<List<MediaItem>> =
        AppResult.Success(listOf(movies[0], series[0], movies[3], movies[1], movies[4], series[2]))

    override suspend fun getMovies(): AppResult<List<MediaItem>> = AppResult.Success(movies)

    override suspend fun getSeries(): AppResult<List<MediaItem>> = AppResult.Success(series)

    override suspend fun getMovieDetail(id: String): AppResult<MediaItem> =
        AppResult.Success(movies.firstOrNull { it.id == id } ?: movies.first())

    override suspend fun getSeriesDetail(id: String): AppResult<SeriesDetail> {
        val base = series.firstOrNull { it.id == id } ?: series.first()
        val seasons = if (base.id == "s3") {
            listOf(
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1 (In Plex)",
                    episodes = listOf(
                        Episode(1, "Folge 1 · München", 58, watched = true, availableInPlex = true),
                        Episode(2, "Folge 2 · London", 55, watched = true, availableInPlex = true),
                        Episode(3, "Folge 3 · Die Spur", 54, watched = false, availableInPlex = true),
                        Episode(4, "Folge 4 · Zuflucht", 51, watched = false, availableInPlex = true)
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
        } else {
            listOf(
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1 (In Plex)",
                    episodes = listOf(
                        Episode(1, "Good News About Hell", 57, watched = true, availableInPlex = true),
                        Episode(2, "Half Loop", 55, watched = true, availableInPlex = true),
                        Episode(3, "In Perpetuity", 53, watched = false, availableInPlex = true)
                    )
                ),
                Season(
                    seasonNumber = 2,
                    title = "Staffel 2 (Seerr-Abgleich)",
                    episodes = listOf(
                        Episode(1, "Hello, Ms. Cobel", 52, watched = false, availableInPlex = false)
                    )
                )
            )
        }
        return AppResult.Success(SeriesDetail(item = base, seasons = seasons))
    }

    override suspend fun getLibrarySectionItems(sectionId: String): AppResult<List<MediaItem>> =
        AppResult.Success(movies + series)

    override suspend fun searchLocal(query: String): AppResult<List<MediaItem>> {
        val q = query.trim().lowercase()
        val all = movies + series
        val hits = if (q.isEmpty()) all else all.filter { it.title.lowercase().contains(q) }
        return AppResult.Success(hits)
    }
}

@Singleton
class MockSeerrRepository @Inject constructor(
    private val logger: AppLogger
) : SeerrRepository {

    private val _connection = kotlinx.coroutines.flow.MutableStateFlow(com.plexcinema.domain.model.SeerrConnectionSnapshot())
    override val connection = _connection.asStateFlow()

    override suspend fun configureEndpoint(endpoint: String?): AppResult<com.plexcinema.domain.model.SeerrConnectionSnapshot> = AppResult.Success(_connection.value)
    override suspend fun testConnection(): AppResult<com.plexcinema.domain.model.SeerrConnectionSnapshot> = AppResult.Success(_connection.value)
    override suspend fun connectWithPlex(): AppResult<com.plexcinema.domain.model.SeerrConnectionSnapshot> = AppResult.Success(_connection.value)
    override suspend fun disconnect(): AppResult<Unit> = AppResult.Success(Unit)

    private val items = mutableListOf(
        MediaItem(
            id = "d1",
            title = "Mickey 17",
            year = 2025,
            type = MediaType.MOVIE,
            overview = "Sci-Fi-Komödie von Bong Joon-ho. (Mock-Discovery)",
            runtimeMinutes = 137,
            badges = listOf("Seerr", "4K Wunsch"),
            cast = listOf("Robert Pattinson", "Naomi Ackie", "Mark Ruffalo"),
            externalIds = ExternalIds(tmdbId = 696506L),
            availability = AvailabilityStatus.UNKNOWN,
            accentColorHex = 0xFF4338CA,
            genre = "Sci-Fi",
            backdropKey = "hero_dune",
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
            cast = listOf("Bill Skarsgård", "Lily-Rose Depp", "Willem Dafoe"),
            externalIds = ExternalIds(tmdbId = 426063L),
            availability = AvailabilityStatus.PROCESSING,
            accentColorHex = 0xFF881337,
            genre = "Mystery",
            backdropKey = "cw_bladerunner",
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
            cast = listOf("Ralph Fiennes", "Stanley Tucci"),
            externalIds = ExternalIds(tmdbId = 974576L),
            availability = AvailabilityStatus.PENDING,
            accentColorHex = 0xFF7F1D1D,
            genre = "Drama",
            backdropKey = "cw_oppenheimer",
            posterKey = "poster_thriller"
        )
    )

    override suspend fun getDiscoverTrending(): AppResult<List<MediaItem>> = AppResult.Success(items.toList())

    override suspend fun getRequests(): AppResult<List<SeerrRequest>> = AppResult.Success(
        listOf(
            SeerrRequest(101L, "Nosferatu", MediaType.MOVIE, AvailabilityStatus.PROCESSING, is4k = true, requestedBy = "Plex-SSO"),
            SeerrRequest(102L, "Conclave", MediaType.MOVIE, AvailabilityStatus.PENDING, is4k = false, requestedBy = "Plex-SSO")
        )
    )

    override suspend fun searchDiscovery(query: String): AppResult<List<MediaItem>> {
        val q = query.trim().lowercase()
        val hits = if (q.isEmpty()) items.toList() else items.filter { it.title.lowercase().contains(q) }
        return AppResult.Success(hits)
    }

    override suspend fun requestMedia(
        tmdbId: Long,
        mediaType: MediaType,
        is4k: Boolean
    ): AppResult<AvailabilityStatus> {
        logger.i("MOCK_SEERR", "Simulierter Plex-SSO Request für tmdbId=$tmdbId (is4k=$is4k)")
        val idx = items.indexOfFirst { it.externalIds.tmdbId == tmdbId }
        if (idx >= 0) {
            items[idx] = items[idx].copy(availability = AvailabilityStatus.PENDING)
        }
        return AppResult.Success(AvailabilityStatus.PENDING)
    }
}

@Singleton
class SettingsRepositoryImpl internal constructor(
    private val dataStore: DataStore<Preferences>
) : SettingsRepository {

    @Inject
    constructor(@ApplicationContext context: Context) : this(context.settingsDataStore)

    private val keyUnpinnedLibraries = stringSetPreferencesKey("unpinned_library_ids")
    private val keyThemePreset = stringPreferencesKey("selected_theme_preset")
    private val keyHeroTrendingSource = stringPreferencesKey("hero_trending_source")
    private val keyTraktClientId = stringPreferencesKey("trakt_client_id")
    private val keyPreferredAudioLanguage = stringPreferencesKey("preferred_audio_language")
    private val keyPreferredVideoQuality = stringPreferencesKey("preferred_video_quality")
    private val keyAutoPlayNextEpisode = booleanPreferencesKey("autoplay_next_episode_enabled")
    private val keyAutoPlayCountdownSeconds = intPreferencesKey("autoplay_countdown_seconds")
    private val keyAutoSkipMarkers = booleanPreferencesKey("auto_skip_markers_enabled")
    private val keyAppLanguage = stringPreferencesKey("app_language")
    private val keySubtitleSize = stringPreferencesKey("subtitle_size")
    private val keyOnboardingCompleted = booleanPreferencesKey("onboarding_completed")
    private val keyOnboardingWelcomePassed = booleanPreferencesKey("onboarding_welcome_passed")
    private val keyOnboardingSeerrDecided = booleanPreferencesKey("onboarding_seerr_decided")
    private val keySeerrEnabled = booleanPreferencesKey("seerr_enabled")

    override val onboardingFlags: Flow<com.plexcinema.domain.model.OnboardingFlags> =
        dataStore.data.map { prefs ->
            com.plexcinema.domain.model.OnboardingFlags(
                completed = prefs[keyOnboardingCompleted],
                welcomePassed = prefs[keyOnboardingWelcomePassed] ?: false,
                seerrDecided = prefs[keyOnboardingSeerrDecided] ?: false
            )
        }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { prefs -> prefs[keyOnboardingCompleted] = completed }
    }

    override suspend fun setOnboardingWelcomePassed(passed: Boolean) {
        dataStore.edit { prefs -> prefs[keyOnboardingWelcomePassed] = passed }
    }

    override suspend fun setOnboardingSeerrDecided(decided: Boolean) {
        dataStore.edit { prefs -> prefs[keyOnboardingSeerrDecided] = decided }
    }

    override suspend fun resetOnboarding() {
        dataStore.edit { prefs ->
            prefs[keyOnboardingCompleted] = false
            prefs[keyOnboardingWelcomePassed] = false
            prefs[keyOnboardingSeerrDecided] = false
        }
    }

    override val seerrEnabled: Flow<Boolean> = dataStore.data.map { prefs -> prefs[keySeerrEnabled] ?: true }

    override suspend fun setSeerrEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[keySeerrEnabled] = enabled }
    }

    override val unpinnedLibraryIds: Flow<Set<String>> =
        dataStore.data.map { prefs -> prefs[keyUnpinnedLibraries].orEmpty() }

    override val selectedThemePreset: Flow<AppThemePreset> =
        dataStore.data.map { prefs -> AppThemePreset.fromId(prefs[keyThemePreset]) }

    // Hero-Trending-Quelle ist dauerhaft auf AUTO festgelegt (Settings Redesign 2.0);
    // bestehende DataStore-Keys bleiben für Rückwärtskompatibilität unberührt.
    override val heroTrendingSource: Flow<HeroTrendingSource> =
        kotlinx.coroutines.flow.flowOf(HeroTrendingSource.AUTO)

    override val traktClientId: Flow<String> =
        dataStore.data.map { prefs -> prefs[keyTraktClientId].orEmpty() }

    override val preferredAudioLanguage: Flow<PreferredAudioLanguage> =
        dataStore.data.map { prefs ->
            PreferredAudioLanguage.fromId(prefs[keyPreferredAudioLanguage])
        }

    override val preferredVideoQuality: Flow<VideoQualityPreference> =
        dataStore.data.map { prefs ->
            VideoQualityPreference.fromId(prefs[keyPreferredVideoQuality])
        }

    override val autoPlayNextEpisodeEnabled: Flow<Boolean> =
        dataStore.data.map { prefs ->
            prefs[keyAutoPlayNextEpisode] ?: true
        }

    override val autoSkipMarkersEnabled: Flow<Boolean> =
        dataStore.data.map { prefs -> prefs[keyAutoSkipMarkers] ?: false }

    override val autoPlayCountdownSeconds: Flow<Int> =
        dataStore.data.map { prefs ->
            (prefs[keyAutoPlayCountdownSeconds] ?: 3).coerceIn(1, 10)
        }

    override val appLanguage: Flow<com.plexcinema.domain.model.AppLanguage> =
        dataStore.data.map { prefs ->
            com.plexcinema.domain.model.AppLanguage.fromId(prefs[keyAppLanguage])
        }

    override val subtitleSize: Flow<com.plexcinema.domain.model.SubtitleSize> =
        dataStore.data.map { prefs -> com.plexcinema.domain.model.SubtitleSize.fromId(prefs[keySubtitleSize]) }

    override suspend fun setSubtitleSize(size: com.plexcinema.domain.model.SubtitleSize) {
        dataStore.edit { prefs -> prefs[keySubtitleSize] = size.id }
    }

    override suspend fun setLibraryPinned(sectionId: String, pinned: Boolean) {
        if (sectionId.isBlank()) return
        dataStore.edit { prefs ->
            val current = prefs[keyUnpinnedLibraries].orEmpty().toMutableSet()
            if (pinned) {
                current.remove(sectionId)
            } else {
                current.add(sectionId)
            }
            prefs[keyUnpinnedLibraries] = current
        }
    }

    override suspend fun setThemePreset(preset: AppThemePreset) {
        dataStore.edit { prefs -> prefs[keyThemePreset] = preset.id }
    }

    override suspend fun setHeroTrendingSource(source: HeroTrendingSource) {
        dataStore.edit { prefs -> prefs[keyHeroTrendingSource] = source.id }
    }

    override suspend fun setTraktClientId(clientId: String) {
        dataStore.edit { prefs -> prefs[keyTraktClientId] = clientId.trim() }
    }

    override suspend fun setPreferredAudioLanguage(language: PreferredAudioLanguage) {
        dataStore.edit { prefs -> prefs[keyPreferredAudioLanguage] = language.id }
    }

    override suspend fun setPreferredVideoQuality(quality: VideoQualityPreference) {
        dataStore.edit { prefs -> prefs[keyPreferredVideoQuality] = quality.id }
    }

    override suspend fun setAutoPlayNextEpisodeEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[keyAutoPlayNextEpisode] = enabled }
    }

    override suspend fun setAutoSkipMarkersEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[keyAutoSkipMarkers] = enabled }
    }

    override suspend fun setAutoPlayCountdownSeconds(seconds: Int) {
        dataStore.edit { prefs ->
            prefs[keyAutoPlayCountdownSeconds] = seconds.coerceIn(1, 10)
        }
    }

    override suspend fun setAppLanguage(language: com.plexcinema.domain.model.AppLanguage) {
        dataStore.edit { prefs ->
            prefs[keyAppLanguage] = language.id
        }
    }
}
