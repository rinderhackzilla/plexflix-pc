package com.plexcinema.features.player

import com.plexcinema.core.common.AppText
import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.type
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.ExoPlayer
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AdjacentEpisodes
import com.plexcinema.domain.model.NextEpisodeInfo
import com.plexcinema.domain.model.PlaybackMode
import com.plexcinema.domain.model.PlaybackPlan
import com.plexcinema.domain.model.PreferredAudioLanguage
import com.plexcinema.domain.model.VideoQualityPreference
import com.plexcinema.domain.repository.PlaybackBackend
import com.plexcinema.domain.repository.SettingsRepository
import com.plexcinema.playback.AudioTrackOption
import com.plexcinema.playback.DeviceCapabilityProbe
import com.plexcinema.playback.SubtitleDelay
import com.plexcinema.playback.NextEpisodeCountdownState
import com.plexcinema.playback.NextEpisodeCountdownStateMachine
import com.plexcinema.playback.PlaybackErrorMapper
import com.plexcinema.playback.PlaybackFallbackPolicy
import com.plexcinema.playback.PlaybackLoadCoordinator
import com.plexcinema.playback.PlaybackPlanner
import com.plexcinema.playback.PlaybackTelemetry
import com.plexcinema.playback.EpisodeNavigationSlot
import com.plexcinema.playback.EpisodeStep
import com.plexcinema.playback.PlayerMetaLine
import com.plexcinema.playback.JumpCapsuleAggregator
import com.plexcinema.playback.JumpCapsuleState
import com.plexcinema.playback.PlexPlaybackSession
import com.plexcinema.playback.ResumePolicy
import com.plexcinema.playback.ActiveSkipAction
import com.plexcinema.playback.PlaybackSkipStateMachine
import com.plexcinema.playback.SubtitleTrackOption
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import javax.inject.Inject

enum class TrackPanelType {
    NONE,
    AUDIO,
    SUBTITLES,
    QUALITY
}

data class PlexPlayerUiState(
    val isLoadingSession: Boolean = true,
    val title: String = "",
    val subtitle: String? = null,
    val logoUrl: String? = null,
    val episodeDisplayLine: String? = null,
    /** PLAY-007.4: Metazeile – Serie `S1 · E3` + Episodentitel, Film `2012 · 12 Min · Genre`. */
    val episodeMeta: PlayerMetaLine.Episode? = null,
    val movieMeta: String? = null,
    val mediaBadge: String = "",
    val mode: PlaybackMode = PlaybackMode.DIRECT_PLAY,
    val requestedQuality: VideoQualityPreference = VideoQualityPreference.ORIGINAL,
    val telemetry: PlaybackTelemetry = PlaybackTelemetry(),
    val errorMessage: String? = null,
    /** PLAY-008: Kapitel für die Kapitel-Buttons; leer bei Episoden oder ohne (mindestens zwei) Kapitelmarken. */
    val chapters: List<com.plexcinema.domain.model.PlexChapter> = emptyList()
)

@HiltViewModel
class PlexPlayerViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val sharedOkHttpClient: OkHttpClient,
    private val playbackBackend: PlaybackBackend,
    private val settingsRepository: SettingsRepository,
    private val logger: AppLogger
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlexPlayerUiState())
    val uiState: StateFlow<PlexPlayerUiState> = _uiState.asStateFlow()

    private val _exoPlayer = MutableStateFlow<ExoPlayer?>(null)
    val exoPlayer: StateFlow<ExoPlayer?> = _exoPlayer.asStateFlow()
    private val skipMachine = PlaybackSkipStateMachine()
    /** PLAY-003/004: read once per load from the settings; off by default. */
    private var autoSkipMarkers = false
    private val _activeSkipAction = MutableStateFlow<ActiveSkipAction?>(null)
    val activeSkipAction: StateFlow<ActiveSkipAction?> = _activeSkipAction.asStateFlow()
    private val nextEpisodeMachine = NextEpisodeCountdownStateMachine()
    private val _nextEpisodeState = MutableStateFlow<NextEpisodeCountdownState>(NextEpisodeCountdownState.Hidden)
    val nextEpisodeState: StateFlow<NextEpisodeCountdownState> = _nextEpisodeState.asStateFlow()
    private val jumpCapsuleAggregator = JumpCapsuleAggregator()
    private val _jumpCapsule = MutableStateFlow<JumpCapsuleState?>(null)
    val jumpCapsule: StateFlow<JumpCapsuleState?> = _jumpCapsule.asStateFlow()
    private var jumpCapsuleJob: Job? = null

    private var telemetryJob: Job? = null
    private var countdownJob: Job? = null
    private var prefetchJob: Job? = null
    private var currentRatingKey: String? = null
    private var currentSeriesRatingKey: String? = null
    private val episodeSlot = EpisodeNavigationSlot()
    /** PLAY-007: vorgeladene Nachbarfolgen der laufenden Episode für ⏮ / ⏭; null = kein Button. */
    val adjacentEpisodes: StateFlow<AdjacentEpisodes> = episodeSlot.adjacent
    private val attemptedModes = mutableSetOf<PlaybackMode>()
    private var releasedForBackground: Boolean = false
    private var isBackgrounded: Boolean = false
    private var isStoppedOrExited: Boolean = false
    private var isSwitchingQuality: Boolean = false
    private var sessionQualityOverride: VideoQualityPreference? = null
    val subtitleSize: StateFlow<com.plexcinema.domain.model.SubtitleSize> = settingsRepository.subtitleSize
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.plexcinema.domain.model.SubtitleSize.MEDIUM)
    private var savedBackgroundPositionMs: Long = 0L
    private var preferredAudioLanguage: String? = null
    private var preferredAudioTitle: String? = null
    private var preferredSubtitleLanguage: String? = null
    private var preferredSubtitleTitle: String? = null
    private var preferredSubtitlesDisabled: Boolean? = null
    private var pendingTrackRestore: Boolean = false
    // Kept across quality switches and fallbacks of the same title.
    private var subtitleDelayMs: Long = 0L

    private val loadCoordinator = PlaybackLoadCoordinator<PlexPlaybackSession>(
        scope = viewModelScope,
        releaseSession = { session ->
            telemetryJob?.cancel()
            telemetryJob = null
            if (_exoPlayer.value === session.exoPlayer) {
                _exoPlayer.value = null
            }
            session.release()
        }
    )

    fun loadInitialIfNeeded(ratingKey: String, fromStart: Boolean = false) {
        if (currentRatingKey == null && !loadCoordinator.isLoading) {
            loadAndPlay(ratingKey, fromStart = fromStart)
        }
    }

    fun loadAndPlay(
        ratingKey: String,
        forceReload: Boolean = false,
        overrideMode: PlaybackMode? = null,
        overrideStartPositionMs: Long? = null,
        overridePlanReason: String? = null,
        autoPlay: Boolean = true,
        overrideQuality: VideoQualityPreference? = null,
        fromStart: Boolean = false
    ) {
        if (overrideMode == null) {
            attemptedModes.clear()
        }
        if (overrideQuality != null) {
            sessionQualityOverride = overrideQuality
        }
        releasedForBackground = false
        isBackgrounded = false
        isStoppedOrExited = false
        hideJumpCapsule()
        countdownJob?.cancel()
        countdownJob = null
        prefetchJob?.cancel()
        prefetchJob = null
        episodeSlot.resetForEpisode(ratingKey)
        currentSeriesRatingKey = null
        if (ratingKey != currentRatingKey) subtitleDelayMs = 0L
        currentRatingKey = ratingKey
        _nextEpisodeState.value = nextEpisodeMachine.resetForEpisode(ratingKey)
        var resolvedMediaBadge = ""

        loadCoordinator.load(
            ratingKey = ratingKey,
            forceReload = forceReload,
            onLoadStart = {
                telemetryJob?.cancel()
                telemetryJob = null
                _exoPlayer.value = null
                _uiState.value = PlexPlayerUiState(isLoadingSession = true, title = AppText.pick("Verbinde mit Plex …", "Connecting to Plex …"))
            },
            createSession = {
                val partRes = playbackBackend.inspectPlayableMedia(ratingKey)
                val partInfo = when (partRes) {
                    is AppResult.Success -> partRes.data
                    is AppResult.Error -> {
                        logger.e("PLEX_PLAYBACK", "Metadaten-Fehler: ${partRes.error.message}")
                        _uiState.update {
                            it.copy(
                                isLoadingSession = false,
                                errorMessage = PlaybackErrorMapper.toUserMessage(partRes.error)
                            )
                        }
                        return@load null
                    }
                }
                _activeSkipAction.value = skipMachine.reset(ratingKey, partInfo.durationMs, partInfo.markers)
                currentSeriesRatingKey = partInfo.parentSeriesRatingKey
                autoSkipMarkers = runCatching { settingsRepository.autoSkipMarkersEnabled.first() }.getOrDefault(false)

                val caps = withContext(Dispatchers.Default) {
                    DeviceCapabilityProbe(appContext).probe()
                }
                val resolvedQuality = overrideQuality ?: sessionQualityOverride ?: runCatching {
                    settingsRepository.preferredVideoQuality.first()
                }.getOrDefault(VideoQualityPreference.ORIGINAL)
                val plan: PlaybackPlan = PlaybackPlanner.plan(partInfo, caps, resolvedQuality)
                val effectiveMode = overrideMode ?: plan.mode
                val effectiveReason = overridePlanReason ?: plan.reason
                attemptedModes += effectiveMode
                val resolvedStartMs = overrideStartPositionMs ?: ResumePolicy.resolveStartPositionMs(
                    durationMs = partInfo.durationMs,
                    viewOffsetMs = partInfo.viewOffsetMs,
                    fromStart = fromStart
                )

                val sessionRes = playbackBackend.createPlaybackSession(
                    ratingKey = ratingKey,
                    partInfo = partInfo,
                    mode = effectiveMode,
                    startPositionMs = resolvedStartMs,
                    qualityPreference = resolvedQuality
                )
                val sessionInfo = when (sessionRes) {
                    is AppResult.Success -> sessionRes.data
                    is AppResult.Error -> {
                        if (isSwitchingQuality) {
                            sessionQualityOverride = null
                            isSwitchingQuality = false
                        }
                        logger.e("PLEX_PLAYBACK", "Session-Fehler: ${sessionRes.error.message}")
                        _uiState.update {
                            it.copy(
                                isLoadingSession = false,
                                errorMessage = PlaybackErrorMapper.toUserMessage(sessionRes.error)
                            )
                        }
                        return@load null
                    }
                }

                val streamSummary = listOfNotNull(
                    partInfo.videoResolution?.uppercase(),
                    partInfo.videoCodec?.uppercase(),
                    partInfo.audioCodec?.uppercase(),
                    partInfo.container?.uppercase()
                ).joinToString(" · ")

                resolvedMediaBadge = buildList {
                    partInfo.videoResolution?.let { res ->
                        add(if (res.equals("4k", ignoreCase = true)) "4K UHD" else "${res}p")
                    }
                    if (partInfo.hasDolbyVision) add("Dolby Vision")
                    else if (partInfo.hasHdr10) add("HDR10")
                    if (sessionInfo.mode == PlaybackMode.DIRECT_STREAM) {
                        add(AppText.pick("Audio angepasst (PMS)", "Audio adapted (PMS)"))
                    } else {
                        when (partInfo.audioCodec?.lowercase()) {
                            "eac3" -> add("Dolby Digital Plus")
                            "ac3" -> add("Dolby Digital")
                            "aac" -> add("AAC")
                            "dts", "dca" -> add("DTS")
                            "truehd" -> add("TrueHD")
                            else -> partInfo.audioCodec?.uppercase()?.let { add(it) }
                        }
                    }
                }.joinToString(" · ")

                val resolvedPreferredLanguage = runCatching {
                    settingsRepository.preferredAudioLanguage.first()
                }.getOrDefault(PreferredAudioLanguage.PLEX_DEFAULT)

                PlexPlaybackSession(
                    context = appContext,
                    initialSubtitleDelayMs = subtitleDelayMs,
                    sharedOkHttpClient = sharedOkHttpClient,
                    sessionInfo = sessionInfo,
                    planReason = effectiveReason,
                    streamSummary = streamSummary,
                    playbackBackend = playbackBackend,
                    logger = logger,
                    preferredAudioLanguage = resolvedPreferredLanguage,
                    onFallbackRequested = { errorCode, resumePosMs, techError ->
                        val decision = PlaybackFallbackPolicy.decide(
                            currentMode = sessionInfo.mode,
                            errorCode = errorCode,
                            attemptedModes = attemptedModes.toSet()
                        )
                        if (decision != null) {
                            logger.w(
                                "PLEX_PLAYBACK",
                                "Fallback ${sessionInfo.mode} → ${decision.nextMode} ab ${resumePosMs}ms (${decision.reason})"
                            )
                            loadAndPlay(
                                ratingKey = ratingKey,
                                forceReload = true,
                                overrideMode = decision.nextMode,
                                overrideStartPositionMs = resumePosMs,
                                overridePlanReason = "${decision.reason} ($techError)"
                            )
                            true
                        } else {
                            false
                        }
                    }
                )
            },
            onSessionReady = { session ->
                isSwitchingQuality = false
                _exoPlayer.value = session.exoPlayer
                _uiState.value = PlexPlayerUiState(
                    isLoadingSession = false,
                    title = session.sessionInfo.title,
                    subtitle = session.sessionInfo.subtitle,
                    logoUrl = session.sessionInfo.logoUrl,
                    episodeDisplayLine = session.sessionInfo.episodeDisplayLine,
                    episodeMeta = session.sessionInfo.partInfo.let { part ->
                        PlayerMetaLine.episode(part.isEpisode, part.seasonNumber, part.episodeNumber, part.title)
                    },
                    movieMeta = session.sessionInfo.partInfo.let { part ->
                        if (!part.isEpisode) {
                            PlayerMetaLine.movie(part.year, part.durationMs, part.genres)
                        } else {
                            null
                        }
                    },
                    chapters = session.sessionInfo.partInfo.chapters.takeIf {
                        com.plexcinema.playback.ChapterNavigation.hasChapterControls(
                            it,
                            isEpisode = session.sessionInfo.partInfo.parentSeriesRatingKey != null
                        )
                    } ?: emptyList(),
                    mediaBadge = resolvedMediaBadge,
                    mode = session.sessionInfo.mode,
                    requestedQuality = session.sessionInfo.requestedQuality,
                    telemetry = session.telemetry.value
                )

                telemetryJob?.cancel()
                telemetryJob = viewModelScope.launch {
                    session.telemetry.collect { tele ->
                        if (pendingTrackRestore && (tele.audioTracks.isNotEmpty() || tele.subtitleTracks.isNotEmpty())) {
                            restoreSavedTracks(session, tele)
                            pendingTrackRestore = false
                        }
                        _uiState.update { state ->
                            state.copy(
                                telemetry = tele,
                                errorMessage = tele.errorMessage ?: state.errorMessage
                            )
                        }
                        val nextAction = skipMachine.activeActionAt(
                            tele.positionMs,
                            isScrubbing = tele.scrubPreviewPositionMs != null
                        )
                        val autoSkipTarget = if (nextAction != null && !isSwitchingQuality) {
                            skipMachine.autoSkip(
                                tele.positionMs,
                                isScrubbing = tele.scrubPreviewPositionMs != null,
                                isPlaying = tele.isPlaying,
                                enabled = autoSkipMarkers
                            )
                        } else {
                            null
                        }
                        if (autoSkipTarget != null) {
                            logger.i("PLAYER", "auto_skip type=${nextAction?.type} target_ms=$autoSkipTarget")
                            loadCoordinator.currentSession?.seekTo(autoSkipTarget)
                            _activeSkipAction.value = null
                        } else if (_activeSkipAction.value != nextAction) {
                            _activeSkipAction.value = nextAction
                        }
                        if (!isSwitchingQuality && tele.isEnded && tele.errorMessage == null && !isBackgrounded && !isStoppedOrExited) {
                            handlePlaybackEnded(ratingKey)
                        }
                    }
                }
                prefetchNextEpisodeMetadata(ratingKey)
                session.start(autoPlay = autoPlay)
            }
        )
    }

    private fun restoreSavedTracks(session: PlexPlaybackSession, tele: PlaybackTelemetry) {
        val targetAudioTitle = preferredAudioTitle
        val targetAudioLang = preferredAudioLanguage
        if (targetAudioTitle != null || targetAudioLang != null) {
            val match = tele.audioTracks.firstOrNull { it.isSupported && it.displayTitle == targetAudioTitle }
                ?: tele.audioTracks.firstOrNull { it.isSupported && !targetAudioLang.isNullOrBlank() && it.languageLabel.equals(targetAudioLang, ignoreCase = true) }
            if (match != null && !match.isSelected) {
                session.selectAudioTrack(match)
            }
        }
        when (preferredSubtitlesDisabled) {
            true -> if (!tele.subtitlesDisabled) session.selectSubtitleTrack(null)
            false -> {
                val targetSubTitle = preferredSubtitleTitle
                val targetSubLang = preferredSubtitleLanguage
                val match = tele.subtitleTracks.firstOrNull { it.isSupported && it.displayTitle == targetSubTitle }
                    ?: tele.subtitleTracks.firstOrNull { it.isSupported && !targetSubLang.isNullOrBlank() && it.languageLabel.equals(targetSubLang, ignoreCase = true) }
                if (match != null && !match.isSelected) {
                    session.selectSubtitleTrack(match)
                }
            }
            null -> Unit
        }
    }

    fun togglePlayPause() {
        loadCoordinator.currentSession?.togglePlayPause()
    }

    fun play() {
        loadCoordinator.currentSession?.play()
    }

    fun pause() {
        loadCoordinator.currentSession?.pause()
    }

    fun onBackgroundPause() {
        isBackgrounded = true
        countdownJob?.cancel()
        countdownJob = null
        val rk = currentRatingKey
        if (rk != null && _nextEpisodeState.value is NextEpisodeCountdownState.Visible) {
            _nextEpisodeState.value = nextEpisodeMachine.cancelCountdown(rk)
        }
        loadCoordinator.currentSession?.pauseForBackground()
    }

    /**
     * M6.3 AP3: Gibt bei ON_STOP (App im Hintergrund / Home-Taste) ExoPlayer, Hardware-Decoder
     * und PMS-Session sauber frei und merkt Position sowie Track-Präferenz für den ON_START-Rebuild.
     */
    fun onBackgroundStop() {
        isBackgrounded = true
        countdownJob?.cancel()
        countdownJob = null
        val rk = currentRatingKey ?: return
        val state = _uiState.value
        val activeSession = loadCoordinator.currentSession
        if (state.telemetry.isEnded || state.errorMessage != null) {
            if (_nextEpisodeState.value is NextEpisodeCountdownState.Visible) {
                _nextEpisodeState.value = nextEpisodeMachine.cancelCountdown(rk)
            }
            telemetryJob?.cancel()
            telemetryJob = null
            loadCoordinator.stopAndRelease()
            _exoPlayer.value = null
            return
        }

        val currentPos = maxOf(
            state.telemetry.positionMs,
            activeSession?.sessionInfo?.startPositionMs ?: 0L
        )
        savedBackgroundPositionMs = currentPos

        // Aktuelle Track-Auswahl sichern, falls noch nicht explizit durch Nutzer gesetzt
        if (preferredAudioTitle == null && preferredAudioLanguage == null) {
            state.telemetry.audioTracks.firstOrNull { it.isSelected }?.let {
                preferredAudioTitle = it.displayTitle
                preferredAudioLanguage = it.languageLabel
            }
        }
        if (preferredSubtitlesDisabled == null) {
            preferredSubtitlesDisabled = state.telemetry.subtitlesDisabled
            if (!state.telemetry.subtitlesDisabled) {
                state.telemetry.subtitleTracks.firstOrNull { it.isSelected }?.let {
                    preferredSubtitleTitle = it.displayTitle
                    preferredSubtitleLanguage = it.languageLabel
                }
            }
        }

        releasedForBackground = true
        pendingTrackRestore = true
        telemetryJob?.cancel()
        telemetryJob = null
        loadCoordinator.stopAndRelease()
        _exoPlayer.value = null
        logger.i("PLEX_PLAYBACK", "ON_STOP-Release abgeschlossen (ratingKey=$rk, pos=${savedBackgroundPositionMs}ms)")
        Log.i("PLEX_PLAYBACK", "ON_STOP_RELEASE ratingKey=$rk savedPosMs=$savedBackgroundPositionMs")
    }

    /**
     * M6.3 AP3: Baut den Player nach einem ON_STOP-Release bei Rückkehr (ON_START) an der
     * gespeicherten Position im pausierten Zustand wieder auf (kein unerwartetes Losspielen).
     */
    fun onForegroundStart() {
        isBackgrounded = false
        if (!releasedForBackground) return
        val rk = currentRatingKey ?: return
        releasedForBackground = false
        logger.i("PLEX_PLAYBACK", "ON_START-Rebuild gestartet (ratingKey=$rk, pos=${savedBackgroundPositionMs}ms, paused)")
        Log.i("PLEX_PLAYBACK", "ON_START_REBUILD ratingKey=$rk resumePosMs=$savedBackgroundPositionMs autoPlay=false")
        loadAndPlay(
            ratingKey = rk,
            forceReload = true,
            overrideStartPositionMs = savedBackgroundPositionMs,
            autoPlay = false
        )
    }

    /**
     * Relativer Sprung. Mit [showCapsule] (OSD geschlossen) wird der Schritt in der Sprungkapsel
     * summiert; bei offenem OSD zeigt die Timeline das Ziel, die Kapsel wird verworfen.
     */
    fun seekBy(deltaMs: Long, showCapsule: Boolean = false) {
        val step = loadCoordinator.currentSession?.seekBy(deltaMs) ?: return
        if (!showCapsule) {
            hideJumpCapsule()
            return
        }
        _jumpCapsule.value = jumpCapsuleAggregator.onStep(step, android.os.SystemClock.elapsedRealtime())
        jumpCapsuleJob?.cancel()
        jumpCapsuleJob = viewModelScope.launch {
            delay(JumpCapsuleAggregator.DEFAULT_TIMEOUT_MS)
            _jumpCapsule.value = jumpCapsuleAggregator.current(android.os.SystemClock.elapsedRealtime())
        }
    }

    fun hideJumpCapsule() {
        jumpCapsuleJob?.cancel()
        jumpCapsuleJob = null
        jumpCapsuleAggregator.reset()
        _jumpCapsule.value = null
    }

    /** PLAY-008: Sprung zum vorherigen bzw. nächsten Kapitel über die vorhandene Seek-Funktion der Session. */
    fun seekToChapter(forward: Boolean) {
        val state = _uiState.value
        val position = state.telemetry.positionMs
        val target = if (forward) {
            com.plexcinema.playback.ChapterNavigation.nextTarget(state.chapters, position)
        } else {
            com.plexcinema.playback.ChapterNavigation.previousTarget(state.chapters, position)
        } ?: return
        hideJumpCapsule()
        loadCoordinator.currentSession?.seekTo(target)
    }

    fun skipActiveAction() {
        val tele = _uiState.value.telemetry
        skipMachine.skipActive(tele.positionMs, tele.scrubPreviewPositionMs != null)?.let { target ->
            loadCoordinator.currentSession?.seekTo(target)
            _activeSkipAction.value = null
        }
    }

    fun dismissActiveSkipAction() {
        val tele = _uiState.value.telemetry
        _activeSkipAction.value = skipMachine.dismissActive(tele.positionMs, tele.scrubPreviewPositionMs != null)
    }

    fun replayFromStart() {
        countdownJob?.cancel()
        countdownJob = null
        currentRatingKey?.let { rk ->
            _nextEpisodeState.value = nextEpisodeMachine.onReplayFromStart(rk)
        }
        loadCoordinator.currentSession?.replayFromStart()
    }

    fun playNextEpisodeNow() {
        val rk = currentRatingKey ?: return
        countdownJob?.cancel()
        countdownJob = null
        val next = nextEpisodeMachine.triggerImmediateStart(rk) ?: return
        startNextEpisode(next)
    }

    /**
     * PLAY-007: ⏮ / ⏭ im OSD starten die Nachbarfolge direkt (E-P-6), über denselben Weg wie PLAY-006.
     * Die alte Sitzung wird beim Laden freigegeben (Timeline `stopped` an der echten Position bzw. am
     * laufenden Sprungziel, gesehen erst ab 90 %); Ton- und Untertitelwahl werden übernommen.
     * Kein Wechsel, solange eine Sitzung lädt oder das Endoverlay aktiv ist; ein zweites OK ist wirkungslos.
     */
    fun playAdjacentEpisodeFromOsd(step: EpisodeStep) {
        if (currentRatingKey == null || isBackgrounded || isStoppedOrExited) return
        val target = episodeSlot.claim(
            step = step,
            isSessionLoading = loadCoordinator.isLoading,
            isEndOverlayActive = _nextEpisodeState.value is NextEpisodeCountdownState.Visible
        ) ?: return
        startNextEpisode(target)
    }

    fun cancelNextEpisodeCountdown() {
        val rk = currentRatingKey ?: return
        countdownJob?.cancel()
        countdownJob = null
        _nextEpisodeState.value = nextEpisodeMachine.cancelCountdown(rk)
    }

    private fun prefetchNextEpisodeMetadata(episodeRatingKey: String) {
        val seriesRk = currentSeriesRatingKey ?: return
        if (episodeSlot.hasResultFor(episodeRatingKey)) return
        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch {
            val res = playbackBackend.resolveAdjacentEpisodes(seriesRk, episodeRatingKey)
            if (currentRatingKey == episodeRatingKey && res is AppResult.Success) {
                episodeSlot.onPrefetched(episodeRatingKey, res.data)
            }
        }
    }

    private fun handlePlaybackEnded(endedRatingKey: String) {
        if (endedRatingKey != currentRatingKey || isBackgrounded || isStoppedOrExited) return
        if (nextEpisodeMachine.currentState !is NextEpisodeCountdownState.Hidden) return

        val seriesRk = currentSeriesRatingKey
        if (seriesRk.isNullOrBlank()) {
            _nextEpisodeState.value = NextEpisodeCountdownState.Hidden
            return
        }

        viewModelScope.launch {
            if (endedRatingKey != currentRatingKey || isBackgrounded || isStoppedOrExited) return@launch
            val nextEpisode = if (episodeSlot.hasResultFor(endedRatingKey)) {
                episodeSlot.peekNext(endedRatingKey)
            } else {
                (playbackBackend.resolveNextEpisode(seriesRk, endedRatingKey) as? AppResult.Success)?.data
            }
            if (endedRatingKey != currentRatingKey || isBackgrounded || isStoppedOrExited) return@launch

            val autoPlayEnabled = runCatching {
                settingsRepository.autoPlayNextEpisodeEnabled.first()
            }.getOrDefault(true)
            val countdownSeconds = runCatching {
                settingsRepository.autoPlayCountdownSeconds.first()
            }.getOrDefault(3)

            val nextState = nextEpisodeMachine.onPlaybackEnded(
                episodeRatingKey = endedRatingKey,
                nextEpisode = nextEpisode,
                autoPlayEnabled = autoPlayEnabled,
                countdownSeconds = countdownSeconds
            )
            _nextEpisodeState.value = nextState
            if (nextState is NextEpisodeCountdownState.Visible && nextState.isCountdownActive) {
                startCountdownLoop(endedRatingKey)
            }
        }
    }

    private fun startCountdownLoop(episodeKey: String) {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            while (true) {
                delay(1_000L)
                if (isBackgrounded || isStoppedOrExited || currentRatingKey != episodeKey) break
                val (nextState, triggered) = nextEpisodeMachine.tickSecond(episodeKey)
                _nextEpisodeState.value = nextState
                if (triggered != null) {
                    startNextEpisode(triggered)
                    break
                }
                if (nextState !is NextEpisodeCountdownState.Visible || !nextState.isCountdownActive) {
                    break
                }
            }
        }
    }

    private fun startNextEpisode(next: NextEpisodeInfo) {
        if (isBackgrounded || isStoppedOrExited) return
        countdownJob?.cancel()
        countdownJob = null
        if (preferredAudioTitle != null || preferredSubtitlesDisabled != null) {
            pendingTrackRestore = true
        }
        loadAndPlay(
            ratingKey = next.ratingKey,
            forceReload = true,
            autoPlay = true
        )
    }

    fun switchVideoQuality(targetQuality: VideoQualityPreference) {
        val rk = currentRatingKey ?: return
        if (loadCoordinator.isLoading) return
        val currentState = _uiState.value
        if (targetQuality == currentState.requestedQuality && attemptedModes.size <= 1) {
            return
        }

        val tele = currentState.telemetry
        val resumePosMs = maxOf(tele.scrubPreviewPositionMs ?: tele.positionMs, 0L)
        val wasPlaying = tele.isPlaying

        // Capture current in-session audio/subtitle selection before releasing old session
        if (preferredAudioTitle == null && preferredAudioLanguage == null) {
            tele.audioTracks.firstOrNull { it.isSelected }?.let {
                preferredAudioTitle = it.displayTitle
                preferredAudioLanguage = it.languageLabel
            }
        }
        if (preferredSubtitlesDisabled == null) {
            preferredSubtitlesDisabled = tele.subtitlesDisabled
            if (!tele.subtitlesDisabled) {
                tele.subtitleTracks.firstOrNull { it.isSelected }?.let {
                    preferredSubtitleTitle = it.displayTitle
                    preferredSubtitleLanguage = it.languageLabel
                }
            }
        }
        pendingTrackRestore = true
        isSwitchingQuality = true
        countdownJob?.cancel()
        countdownJob = null

        loadAndPlay(
            ratingKey = rk,
            forceReload = true,
            overrideStartPositionMs = resumePosMs,
            autoPlay = wasPlaying,
            overrideQuality = targetQuality
        )
    }

    fun selectAudioTrack(option: AudioTrackOption) {
        preferredAudioLanguage = option.languageLabel
        preferredAudioTitle = option.displayTitle
        loadCoordinator.currentSession?.selectAudioTrack(option)
    }

    fun shiftSubtitles(direction: Int) {
        subtitleDelayMs = if (direction == 0) 0L else SubtitleDelay.step(subtitleDelayMs, direction)
        loadCoordinator.currentSession?.setSubtitleDelay(subtitleDelayMs)
    }

    fun selectSubtitleTrack(option: SubtitleTrackOption?) {
        if (option == null) {
            preferredSubtitlesDisabled = true
            preferredSubtitleLanguage = null
            preferredSubtitleTitle = null
        } else {
            preferredSubtitlesDisabled = false
            preferredSubtitleLanguage = option.languageLabel
            preferredSubtitleTitle = option.displayTitle
        }
        loadCoordinator.currentSession?.selectSubtitleTrack(option)
    }

    fun retry() {
        val rk = currentRatingKey ?: return
        loadAndPlay(rk, forceReload = true)
    }

    fun stopAndRelease() {
        isStoppedOrExited = true
        hideJumpCapsule()
        countdownJob?.cancel()
        countdownJob = null
        prefetchJob?.cancel()
        prefetchJob = null
        telemetryJob?.cancel()
        telemetryJob = null
        loadCoordinator.stopAndRelease()
        _exoPlayer.value = null
        currentRatingKey = null
        currentSeriesRatingKey = null
        isSwitchingQuality = false
        sessionQualityOverride = null
        episodeSlot.clear()
        attemptedModes.clear()
        releasedForBackground = false
        savedBackgroundPositionMs = 0L
        pendingTrackRestore = false
        skipMachine.clear()
        _activeSkipAction.value = null
        _nextEpisodeState.value = nextEpisodeMachine.clearOnLifecycleStopOrExit()
    }

    override fun onCleared() {
        stopAndRelease()
        super.onCleared()
    }
}
