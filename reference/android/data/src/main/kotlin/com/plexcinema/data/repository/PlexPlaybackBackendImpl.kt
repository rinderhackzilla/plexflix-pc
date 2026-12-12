package com.plexcinema.data.repository

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AdjacentEpisodes
import com.plexcinema.domain.model.NextEpisodeInfo
import com.plexcinema.domain.model.PlaybackDiagnosticsSnapshot
import com.plexcinema.domain.model.PlaybackMode
import com.plexcinema.domain.model.PlexMediaPartInfo
import com.plexcinema.domain.model.PlexPlaybackSessionInfo
import com.plexcinema.domain.model.PlexServerSessionSnapshot
import com.plexcinema.domain.model.VideoQualityPreference
import com.plexcinema.domain.repository.PlaybackBackend
import com.plexcinema.domain.repository.PlexAuthRepository
import com.plexcinema.domain.repository.SecretStorage
import com.plexcinema.domain.usecase.ResolveNextEpisodeUseCase
import com.plexcinema.domain.usecase.TitleLogoState
import com.plexcinema.integrations.plex.PlexPlaybackApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlexPlaybackBackendImpl @Inject constructor(
    private val playbackApi: PlexPlaybackApi,
    private val authRepository: PlexAuthRepository,
    private val secretStorage: SecretStorage,
    private val metadataStore: PlexMetadataStore,
    private val mediaRepository: PlexMediaRepositoryImpl,
    private val logger: AppLogger
) : PlaybackBackend {

    private val _latestDiagnostics = MutableStateFlow<PlaybackDiagnosticsSnapshot?>(null)
    override val latestDiagnostics: StateFlow<PlaybackDiagnosticsSnapshot?> = _latestDiagnostics.asStateFlow()

    override fun updateDiagnostics(snapshot: PlaybackDiagnosticsSnapshot) {
        _latestDiagnostics.value = snapshot
    }

    private data class Conn(
        val baseUrl: String,
        val serverId: String,
        val clientId: String,
        val token: String
    )

    private suspend fun resolveConnection(): AppResult<Conn> {
        val server = authRepository.sessionState.value.activeServer
            ?: return AppResult.Error(AppError.Auth(AppText.pick("Kein aktiver Plex Media Server verbunden.", "No active Plex Media Server connected.")))
        val accountToken = secretStorage.getSecret(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN)
            ?: return AppResult.Error(AppError.Auth(AppText.pick("Nicht bei Plex angemeldet.", "Not signed in to Plex.")))
        val activeUserToken = secretStorage.getSecret(PlexAuthRepositoryImpl.SECRET_ACTIVE_USER_TOKEN)
        val serverToken = secretStorage.getSecret(PlexAuthRepositoryImpl.activeUserServerTokenKey(server.machineIdentifier))
            ?: activeUserToken
            ?: secretStorage.getSecret(PlexAuthRepositoryImpl.serverTokenKey(server.machineIdentifier))
            ?: accountToken
        val clientId = metadataStore.getString("plex_client_identifier").orEmpty().ifBlank { "plexflix-tv" }
        return AppResult.Success(Conn(server.activeBaseUrl, server.machineIdentifier, clientId, serverToken))
    }

    override suspend fun inspectPlayableMedia(ratingKey: String): AppResult<PlexMediaPartInfo> {
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        val partRes = playbackApi.fetchPlayableMediaPart(
            serverBaseUrl = conn.baseUrl,
            ratingKey = ratingKey,
            clientIdentifier = conn.clientId,
            serverToken = conn.token
        )
        val partInfo = (partRes as? AppResult.Success)?.data ?: return partRes

        val lang = preferredLogoLanguage()
        val resolvedLogoUrl = when {
            !partInfo.parentSeriesRatingKey.isNullOrBlank() -> {
                val seriesKey = partInfo.parentSeriesRatingKey!!
                val seriesItem = (mediaRepository.getSeriesDetail(seriesKey) as? AppResult.Success)
                    ?.data?.item
                seriesItem?.logoUrl?.takeIf { it.isNotBlank() }
                    ?: resolveLogoNonBlocking(seriesKey, lang)
            }
            !partInfo.logoUrl.isNullOrBlank() -> partInfo.logoUrl
            else -> resolveLogoNonBlocking(ratingKey, lang)
        }
        return AppResult.Success(partInfo.copy(logoUrl = resolvedLogoUrl))
    }

    private fun preferredLogoLanguage(): String =
        Locale.getDefault().language.lowercase().takeIf { it in setOf("de", "en") } ?: "de"

    private suspend fun resolveLogoNonBlocking(ratingKey: String, preferredLanguage: String): String? {
        when (val cached = mediaRepository.getCachedClearLogoState(ratingKey, preferredLanguage)) {
            is TitleLogoState.Available -> return cached.url
            TitleLogoState.Unavailable -> return null
            TitleLogoState.Loading, null -> Unit
        }
        return withTimeoutOrNull(PLAYER_LOGO_TIMEOUT_MS) {
            (mediaRepository.resolveClearLogo(ratingKey, preferredLanguage) as? AppResult.Success)
                ?.data
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        }
    }

    override suspend fun createPlaybackSession(
        ratingKey: String,
        partInfo: PlexMediaPartInfo,
        mode: PlaybackMode,
        startPositionMs: Long,
        qualityPreference: VideoQualityPreference
    ): AppResult<PlexPlaybackSessionInfo> {
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        val sessionId = "plexflix-sess-${UUID.randomUUID().toString().take(12)}"

        val decisionRes = playbackApi.requestPlaybackDecision(
            serverBaseUrl = conn.baseUrl,
            ratingKey = ratingKey,
            sessionId = sessionId,
            clientIdentifier = conn.clientId,
            serverToken = conn.token,
            mode = mode,
            qualityPreference = qualityPreference
        )
        val decision = when (decisionRes) {
            is AppResult.Success -> decisionRes.data
            is AppResult.Error -> {
                if (mode != PlaybackMode.DIRECT_PLAY) {
                    // Niemals stillschweigend eine stumme Direct-Play-Wiedergabe starten, wenn Direct Stream/Transcode nötig ist!
                    logger.e("PLEX_PLAYBACK", "Audio-/Video-Anpassung ($mode) vom PMS nicht bestätigt: ${decisionRes.error.message}")
                    return AppResult.Error(decisionRes.error)
                }
                logger.w("PLEX_PLAYBACK", "Decision-Abruf lieferte Warnung, fahre mit Direct-Play-Part fort: ${decisionRes.error.message}")
                null
            }
        }

        if (mode != PlaybackMode.DIRECT_PLAY) {
            val transcodeCode = decision?.transcodeDecisionCode ?: decision?.generalDecisionCode
            if (transcodeCode != null && transcodeCode >= 2000) {
                val reason = decision?.transcodeDecisionText ?: decision?.generalDecisionText ?: "Code $transcodeCode"
                logger.e("PLEX_PLAYBACK", "PMS lehnte $mode ab ($reason)")
                return AppResult.Error(
                    AppError.Unknown(AppText.pick("Der Plex Media Server konnte die erforderliche Audio-/Videoanpassung nicht starten ($reason).", "The Plex Media Server could not start the required audio/video conversion ($reason)."))
                )
            }
        }

        val session = if (mode == PlaybackMode.DIRECT_PLAY) {
            playbackApi.buildDirectPlaySession(
                serverBaseUrl = conn.baseUrl,
                serverId = conn.serverId,
                sessionId = sessionId,
                clientIdentifier = conn.clientId,
                serverToken = conn.token,
                partInfo = partInfo,
                decision = decision,
                startPositionMs = startPositionMs,
                qualityPreference = qualityPreference
            )
        } else {
            playbackApi.buildTranscodeOrDirectStreamSession(
                serverBaseUrl = conn.baseUrl,
                serverId = conn.serverId,
                sessionId = sessionId,
                clientIdentifier = conn.clientId,
                serverToken = conn.token,
                partInfo = partInfo,
                mode = mode,
                decision = decision,
                startPositionMs = startPositionMs,
                qualityPreference = qualityPreference
            )
        }
        return AppResult.Success(session)
    }

    override suspend fun reportTimeline(
        serverId: String,
        ratingKey: String,
        sessionId: String,
        state: String,
        positionMs: Long,
        durationMs: Long
    ): AppResult<Unit> {
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        val res = playbackApi.reportTimeline(
            serverBaseUrl = conn.baseUrl,
            ratingKey = ratingKey,
            sessionId = sessionId,
            state = state,
            positionMs = positionMs,
            durationMs = durationMs,
            clientIdentifier = conn.clientId,
            serverToken = conn.token
        )
        if (res is AppResult.Success && state == "stopped") {
            mediaRepository.invalidateProgressCaches(ratingKey)
        }
        return res
    }

    override suspend fun scrobble(
        serverId: String,
        ratingKey: String
    ): AppResult<Unit> {
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        val res = playbackApi.scrobble(
            serverBaseUrl = conn.baseUrl,
            ratingKey = ratingKey,
            clientIdentifier = conn.clientId,
            serverToken = conn.token
        )
        if (res is AppResult.Success) {
            mediaRepository.invalidateProgressCaches(ratingKey)
        }
        return res
    }

    override suspend fun inspectActiveServerSession(
        ratingKey: String
    ): AppResult<PlexServerSessionSnapshot?> {
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        return playbackApi.fetchActiveServerSession(
            serverBaseUrl = conn.baseUrl,
            ratingKey = ratingKey,
            clientIdentifier = conn.clientId,
            serverToken = conn.token
        )
    }

    override suspend fun pingTranscodeSession(serverId: String, sessionId: String) {
        val conn = (resolveConnection() as? AppResult.Success)?.data ?: return
        playbackApi.pingSession(conn.baseUrl, sessionId, conn.clientId, conn.token)
    }

    override suspend fun stopTranscodeSession(serverId: String, sessionId: String) {
        val conn = (resolveConnection() as? AppResult.Success)?.data ?: return
        playbackApi.stopSession(conn.baseUrl, sessionId, conn.clientId, conn.token)
    }

    override suspend fun resolveNextEpisode(
        seriesRatingKey: String,
        currentEpisodeRatingKey: String
    ): AppResult<NextEpisodeInfo?> {
        if (seriesRatingKey.isBlank() || currentEpisodeRatingKey.isBlank()) {
            return AppResult.Success(null)
        }
        return when (val detailRes = mediaRepository.getSeriesDetail(seriesRatingKey)) {
            is AppResult.Success -> {
                val resolved = ResolveNextEpisodeUseCase.resolve(detailRes.data, currentEpisodeRatingKey)
                val finalLogo = resolved?.logoUrl?.takeIf { it.isNotBlank() }
                    ?: resolveLogoNonBlocking(seriesRatingKey, preferredLogoLanguage())
                AppResult.Success(resolved?.copy(logoUrl = finalLogo))
            }
            is AppResult.Error -> detailRes
        }
    }

    override suspend fun resolveAdjacentEpisodes(
        seriesRatingKey: String,
        currentEpisodeRatingKey: String
    ): AppResult<AdjacentEpisodes> {
        if (seriesRatingKey.isBlank() || currentEpisodeRatingKey.isBlank()) {
            return AppResult.Success(AdjacentEpisodes())
        }
        return when (val detailRes = mediaRepository.getSeriesDetail(seriesRatingKey)) {
            is AppResult.Success -> AppResult.Success(
                AdjacentEpisodes(
                    previous = ResolveNextEpisodeUseCase.resolvePrevious(detailRes.data, currentEpisodeRatingKey),
                    next = ResolveNextEpisodeUseCase.resolve(detailRes.data, currentEpisodeRatingKey)
                )
            )
            is AppResult.Error -> detailRes
        }
    }

    companion object {
        internal const val PLAYER_LOGO_TIMEOUT_MS = 1_500L
    }
}
