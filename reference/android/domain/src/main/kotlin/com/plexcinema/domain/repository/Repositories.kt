package com.plexcinema.domain.repository

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AdjacentEpisodes
import com.plexcinema.domain.model.AppThemePreset
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.HeroTrendingSource
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.NextEpisodeInfo
import com.plexcinema.domain.model.PlexCollection
import com.plexcinema.domain.model.PlaybackDiagnosticsSnapshot
import com.plexcinema.domain.model.PlaybackMode
import com.plexcinema.domain.model.PreferredAudioLanguage
import com.plexcinema.domain.model.VideoQualityPreference
import com.plexcinema.domain.model.PlexMediaPartInfo
import com.plexcinema.domain.model.PlexPlaybackSessionInfo
import com.plexcinema.domain.model.PlexServerSessionSnapshot
import com.plexcinema.domain.model.SeerrRequest
import com.plexcinema.domain.model.SeerrConnectionSnapshot
import com.plexcinema.domain.model.SeriesDetail
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

private val EMPTY_CONTINUE_WATCHING_KEYS: StateFlow<Set<String>> = MutableStateFlow(emptySet())

interface MediaRepository {
    val progressVersion: StateFlow<Long>
    val continueWatchingKeys: StateFlow<Set<String>> get() = EMPTY_CONTINUE_WATCHING_KEYS
    suspend fun getContinueWatching(): AppResult<List<MediaItem>>
    suspend fun markWatched(ratingKey: String, parentSeriesRatingKey: String? = null): AppResult<Unit> =
        AppResult.Error(com.plexcinema.core.common.AppError.Unknown(AppText.pick("Aktion nicht verfügbar.", "Action not available.")))
    suspend fun markUnwatched(ratingKey: String, parentSeriesRatingKey: String? = null): AppResult<Unit> =
        AppResult.Error(com.plexcinema.core.common.AppError.Unknown(AppText.pick("Aktion nicht verfügbar.", "Action not available.")))
    suspend fun removeFromContinueWatching(ratingKey: String, parentSeriesRatingKey: String? = null): AppResult<Unit> =
        AppResult.Error(com.plexcinema.core.common.AppError.Unknown(AppText.pick("Aktion nicht verfügbar.", "Action not available.")))
    suspend fun getRecentlyAdded(): AppResult<List<MediaItem>>
    suspend fun getRecentlyAddedPage(
        limit: Int = com.plexcinema.domain.usecase.RecentlyAddedPolicy.INITIAL_PAGE_SIZE,
        forceRefresh: Boolean = false
    ): AppResult<com.plexcinema.domain.usecase.RecentlyAddedPage> = when (val res = getRecentlyAdded()) {
        is AppResult.Error -> res
        is AppResult.Success -> AppResult.Success(
            com.plexcinema.domain.usecase.RecentlyAddedPage(
                items = res.data.take(limit.coerceIn(0, com.plexcinema.domain.usecase.RecentlyAddedPolicy.MAX_HOME_ITEMS)),
                hasMore = false,
                reportedTotalSize = res.data.size
            )
        )
    }
    suspend fun getCuratedCollection(): AppResult<List<MediaItem>>
    suspend fun getLibrarySectionItems(sectionId: String): AppResult<List<MediaItem>>
    suspend fun getMovies(): AppResult<List<MediaItem>>
    suspend fun getSeries(): AppResult<List<MediaItem>>
    suspend fun getMovieDetail(id: String): AppResult<MediaItem>
    suspend fun getSeriesDetail(id: String): AppResult<SeriesDetail>
    suspend fun searchLocal(query: String): AppResult<List<MediaItem>>

    /**
     * H5 (A8): ids of the pinned video libraries (same rule as the catalog and Recently Added). Error while the
     * session's library list is not loaded; the default knows no pinned library, so nothing outside the catalog counts.
     */
    suspend fun getPinnedVideoSectionIds(): AppResult<Set<String>> =
        AppResult.Error(com.plexcinema.core.common.AppError.Unknown(AppText.pick("Angeheftete Mediatheken unbekannt.", "Pinned libraries unknown.")))
    suspend fun getSimilarPlexMedia(ratingKey: String, mediaType: MediaType): AppResult<List<MediaItem>> =
        AppResult.Success(emptyList())
    suspend fun getExtras(ratingKey: String): AppResult<List<com.plexcinema.domain.model.PlexExtra>> =
        AppResult.Success(emptyList())
    suspend fun getLibraryCollections(sectionId: String): AppResult<List<PlexCollection>> =
        AppResult.Success(emptyList())
    suspend fun getCollectionItems(collectionId: String): AppResult<List<MediaItem>> =
        AppResult.Success(emptyList())
    suspend fun resolveClearLogo(ratingKey: String, preferredLanguage: String = "de"): AppResult<String?> =
        AppResult.Success(null)
    fun getCachedClearLogo(ratingKey: String, preferredLanguage: String = "de"): String? = null
    /**
     * Returns [com.plexcinema.domain.usecase.TitleLogoState.Available] on warm positive cache hit,
     * [com.plexcinema.domain.usecase.TitleLogoState.Unavailable] on warm negative cache hit,
     * or `null` on cache miss (requiring asynchronous resolution).
     */
    fun getCachedClearLogoState(
        ratingKey: String,
        preferredLanguage: String = "de"
    ): com.plexcinema.domain.usecase.TitleLogoState? =
        getCachedClearLogo(ratingKey, preferredLanguage)?.let {
            com.plexcinema.domain.usecase.TitleLogoState.Available(it)
        }
    fun clearCache() {}
}

interface SeerrRepository {
    val connection: StateFlow<SeerrConnectionSnapshot>
    /** Status of every title requested since app start, so lists loaded earlier can show it. */
    val sentRequests: StateFlow<Map<Pair<MediaType, Long>, AvailabilityStatus>>
        get() = kotlinx.coroutines.flow.MutableStateFlow(emptyMap())
    suspend fun configureEndpoint(endpoint: String?): AppResult<SeerrConnectionSnapshot>
    suspend fun testConnection(): AppResult<SeerrConnectionSnapshot>
    /** Tests [endpoint] without saving it or touching the session (Settings „Verbindung testen“). */
    suspend fun testEndpoint(endpoint: String): AppResult<com.plexcinema.domain.model.SeerrTestResult> =
        AppResult.Error(com.plexcinema.core.common.AppError.Unknown("Not supported."))
    suspend fun connectWithPlex(): AppResult<SeerrConnectionSnapshot>
    suspend fun disconnect(): AppResult<Unit>
    suspend fun onActiveUserChanged(isSignedIn: Boolean) {}
    suspend fun getDiscoverTrending(): AppResult<List<MediaItem>>
    suspend fun getDiscoverPopularMovies(): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
    suspend fun getDiscoverPopularSeries(): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
    suspend fun getRequests(): AppResult<List<SeerrRequest>>
    suspend fun getSimilarMedia(tmdbId: Long, mediaType: MediaType): AppResult<List<MediaItem>> =
        AppResult.Success(emptyList())
    suspend fun getMediaCast(tmdbId: Long, mediaType: MediaType): AppResult<List<com.plexcinema.domain.model.CastMember>> =
        AppResult.Success(emptyList())
    suspend fun getPersonDetail(
        tmdbPersonId: Long,
        language: String = "de"
    ): AppResult<com.plexcinema.domain.model.ActorProfile> =
        AppResult.Error(com.plexcinema.core.common.AppError.NotFound(AppText.pick("Keine Personendaten.", "No person data.")))
    suspend fun getPersonCredits(tmdbPersonId: Long): AppResult<List<MediaItem>> =
        AppResult.Success(emptyList())
    suspend fun getMediaLogo(
        tmdbId: Long,
        mediaType: MediaType,
        preferredLanguage: String = "de"
    ): AppResult<String?> = AppResult.Success(null)
    fun getCachedMediaLogo(tmdbId: Long, mediaType: MediaType): String? = null
    suspend fun searchDiscovery(query: String): AppResult<List<MediaItem>>
    suspend fun getTvSeasons(tmdbId: Long): AppResult<List<com.plexcinema.domain.model.SeerrTvSeason>> =
        AppResult.Success(emptyList())
    /** One shared detail request per title and page (M5 SE1); seasons, cast and logos reuse it. */
    suspend fun getMediaDetail(tmdbId: Long, mediaType: MediaType): AppResult<com.plexcinema.domain.model.SeerrMediaDetail> =
        AppResult.Error(com.plexcinema.core.common.AppError.NotFound(AppText.pick("Seerr-Details nicht verfügbar.", "Seerr details not available.")))
    suspend fun requestMedia(
        tmdbId: Long,
        mediaType: MediaType,
        is4k: Boolean = false
    ): AppResult<AvailabilityStatus>
    suspend fun requestTvSeasons(
        tmdbId: Long,
        seasons: List<Int>,
        is4k: Boolean = false
    ): AppResult<AvailabilityStatus> = requestMedia(tmdbId, MediaType.SERIES, is4k)
}

interface ExternalTrendingRepository {
    suspend fun getPlexDiscoverTrending(): AppResult<List<MediaItem>>
    suspend fun getTraktTrending(clientId: String): AppResult<List<MediaItem>>

    /**
     * Plex Clear Logo of a title that is not in the library (REQ-001), from Plex's online metadata matched by TMDB id.
     * Read-only; `null` when Plex has no logo or no exact TMDB match.
     */
    suspend fun getPlexOnlineClearLogo(tmdbId: Long, type: MediaType): AppResult<String?> = AppResult.Success(null)
}

interface SettingsRepository {
    val unpinnedLibraryIds: Flow<Set<String>>
    val selectedThemePreset: Flow<AppThemePreset>
    val heroTrendingSource: Flow<HeroTrendingSource>
    val traktClientId: Flow<String>
    val preferredAudioLanguage: Flow<PreferredAudioLanguage>
    val preferredVideoQuality: Flow<VideoQualityPreference> get() = flowOf(VideoQualityPreference.ORIGINAL)
    val autoPlayNextEpisodeEnabled: Flow<Boolean> get() = flowOf(true)
    val autoPlayCountdownSeconds: Flow<Int> get() = flowOf(3)
    /** PLAY-003/004: skip intro and credits markers without pressing the button. Off by default. */
    val autoSkipMarkersEnabled: Flow<Boolean> get() = flowOf(false)
    val appLanguage: Flow<com.plexcinema.domain.model.AppLanguage> get() = flowOf(com.plexcinema.domain.model.AppLanguage.DE)
    val subtitleSize: Flow<com.plexcinema.domain.model.SubtitleSize> get() = flowOf(com.plexcinema.domain.model.SubtitleSize.MEDIUM)
    suspend fun setLibraryPinned(sectionId: String, pinned: Boolean)
    suspend fun setThemePreset(preset: AppThemePreset)
    suspend fun setHeroTrendingSource(source: HeroTrendingSource)
    suspend fun setTraktClientId(clientId: String)
    suspend fun setPreferredAudioLanguage(language: PreferredAudioLanguage)
    suspend fun setPreferredVideoQuality(quality: VideoQualityPreference) {}
    suspend fun setAutoPlayNextEpisodeEnabled(enabled: Boolean) {}
    suspend fun setAutoPlayCountdownSeconds(seconds: Int) {}
    suspend fun setAutoSkipMarkersEnabled(enabled: Boolean) {}
    suspend fun setAppLanguage(language: com.plexcinema.domain.model.AppLanguage) {}
    suspend fun setSubtitleSize(size: com.plexcinema.domain.model.SubtitleSize) {}
    /** First-run progress (spec 07 §6.3); fakes default to a finished setup. */
    val onboardingFlags: Flow<com.plexcinema.domain.model.OnboardingFlags>
        get() = flowOf(com.plexcinema.domain.model.OnboardingFlags(completed = true, welcomePassed = true, seerrDecided = true))
    suspend fun setOnboardingCompleted(completed: Boolean) {}
    suspend fun setOnboardingWelcomePassed(passed: Boolean) {}
    suspend fun setOnboardingSeerrDecided(decided: Boolean) {}
    /** Dev reset: forgets the three first-run flags only; sign-ins and seerrEnabled stay. */
    suspend fun resetOnboarding() {}
    /** Seerr on/off (spec 07 §6.5). Off: no Seerr requests, Discover hidden. */
    val seerrEnabled: Flow<Boolean> get() = flowOf(true)
    suspend fun setSeerrEnabled(enabled: Boolean) {}
}

/**
 * Port-Interface für Playback-Anbindung (ADR-003), damit :playback nicht von :integrations:plex abhängt.
 */
interface PlaybackBackend {
    val latestDiagnostics: StateFlow<PlaybackDiagnosticsSnapshot?>

    fun updateDiagnostics(snapshot: PlaybackDiagnosticsSnapshot)

    suspend fun inspectPlayableMedia(ratingKey: String): AppResult<PlexMediaPartInfo>
    suspend fun createPlaybackSession(
        ratingKey: String,
        partInfo: PlexMediaPartInfo,
        mode: PlaybackMode,
        startPositionMs: Long = partInfo.viewOffsetMs,
        qualityPreference: VideoQualityPreference = VideoQualityPreference.ORIGINAL
    ): AppResult<PlexPlaybackSessionInfo>
    suspend fun reportTimeline(
        serverId: String,
        ratingKey: String,
        sessionId: String,
        state: String,
        positionMs: Long,
        durationMs: Long
    ): AppResult<Unit>
    suspend fun scrobble(
        serverId: String,
        ratingKey: String
    ): AppResult<Unit>
    suspend fun inspectActiveServerSession(
        ratingKey: String
    ): AppResult<PlexServerSessionSnapshot?>
    suspend fun pingTranscodeSession(serverId: String, sessionId: String)
    suspend fun stopTranscodeSession(serverId: String, sessionId: String)
    suspend fun resolveNextEpisode(
        seriesRatingKey: String,
        currentEpisodeRatingKey: String
    ): AppResult<NextEpisodeInfo?> = AppResult.Success(null)

    /** PLAY-007: vorherige und nächste Folge mit einem Abruf der Seriendetails. */
    suspend fun resolveAdjacentEpisodes(
        seriesRatingKey: String,
        currentEpisodeRatingKey: String
    ): AppResult<AdjacentEpisodes> = when (val next = resolveNextEpisode(seriesRatingKey, currentEpisodeRatingKey)) {
        is AppResult.Success -> AppResult.Success(AdjacentEpisodes(next = next.data))
        is AppResult.Error -> next
    }
}
