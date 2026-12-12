package com.plexcinema.playback

import com.plexcinema.core.common.AppText
import android.content.Context
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as Media3MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.PlaybackDiagnosticsSnapshot
import com.plexcinema.domain.model.PlaybackMode
import com.plexcinema.domain.model.PlexPlaybackSessionInfo
import com.plexcinema.domain.model.PlexServerSessionSnapshot
import com.plexcinema.domain.model.PreferredAudioLanguage
import com.plexcinema.domain.repository.PlaybackBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.atomic.AtomicBoolean

data class PlaybackTelemetry(
    val isBuffering: Boolean = true,
    val isPlaying: Boolean = false,
    /** PLAY-007: Wiedergabe absichtlich pausiert (`playWhenReady == false`), unabhängig von Pufferphasen. */
    val isPausedByUser: Boolean = false,
    val isEnded: Boolean = false,
    val positionMs: Long = 0L,
    val scrubPreviewPositionMs: Long? = null,
    val durationMs: Long = 0L,
    /** PLAY-007.4: gepufferte Position für die Pufferspur der Timeline. */
    val bufferedPositionMs: Long = 0L,
    val videoDecoderName: String? = null,
    val audioDecoderName: String? = null,
    val videoFormatSummary: String? = null,
    val audioFormatSummary: String? = null,
    val videoAspectRatio: Float? = null,
    val droppedFrames: Int = 0,
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val subtitleTracks: List<SubtitleTrackOption> = emptyList(),
    val subtitlesDisabled: Boolean = true,
    val activeCues: List<Cue> = emptyList(),
    val subtitleDelayMs: Long = 0L,
    val serverSession: PlexServerSessionSnapshot? = null,
    val serverVerificationNote: String = "ausstehend",
    val errorMessage: String? = null
)

/**
 * Verwaltet eine reale Plex-Wiedergabesitzung direkt über Upstream Media3 ExoPlayer (ADR-002 / ADR-003).
 * Keine eigene Player-Abstraktionsschicht – `exoPlayer` wird direkt für SurfaceView & Steuerung genutzt.
 * Gibt niemals Tokens oder Session-IDs in Logs aus.
 */
@OptIn(UnstableApi::class)
class PlexPlaybackSession(
    context: Context,
    initialSubtitleDelayMs: Long = 0L,
    sharedOkHttpClient: OkHttpClient,
    val sessionInfo: PlexPlaybackSessionInfo,
    private val planReason: String,
    private val streamSummary: String,
    private val playbackBackend: PlaybackBackend,
    private val logger: AppLogger,
    private val onFallbackRequested: ((errorCode: Int, resumePositionMs: Long, techErrorName: String) -> Boolean)? = null,
    private val preferredAudioLanguage: PreferredAudioLanguage = PreferredAudioLanguage.PLEX_DEFAULT
) {
    private var initialPreferredAudioApplied = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickerJob: Job? = null
    private var timelineJob: Job? = null
    private var serverCheckJob: Job? = null
    private val released = AtomicBoolean(false)
    @Volatile
    private var serverVerified = false

    private val syncController = PlaybackSyncController(
        serverId = sessionInfo.mediaRef.serverId,
        ratingKey = sessionInfo.mediaRef.ratingKey,
        sessionId = sessionInfo.sessionId,
        mode = sessionInfo.mode,
        playbackBackend = playbackBackend
    )

    private val seekController = SeekController(
        scope = scope,
        onPreviewChanged = { previewMs ->
            _telemetry.update { it.copy(scrubPreviewPositionMs = previewMs) }
        },
        onCommitSeek = { targetMs ->
            commitSeekToPlayer(targetMs)
        }
    )

    /** Read on the playback thread: positive shows subtitles later, negative earlier. */
    @Volatile
    private var subtitleDelayMs = initialSubtitleDelayMs

    private val _telemetry = MutableStateFlow(
        PlaybackTelemetry(
            subtitleDelayMs = initialSubtitleDelayMs,
            isBuffering = true,
            positionMs = sessionInfo.startPositionMs,
            durationMs = sessionInfo.durationMs
        )
    )
    val telemetry: StateFlow<PlaybackTelemetry> = _telemetry.asStateFlow()

    val exoPlayer: ExoPlayer

    init {
        val dataSourceFactory = OkHttpDataSource.Factory(sharedOkHttpClient)
            .setDefaultRequestProperties(sessionInfo.requestHeaders)

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        // Media3 has no subtitle offset: the text renderer simply gets a shifted clock.
        val renderersFactory = object : DefaultRenderersFactory(context.applicationContext) {
            override fun buildTextRenderers(
                context: Context,
                output: TextOutput,
                outputLooper: Looper,
                extensionRendererMode: Int,
                out: ArrayList<Renderer>
            ) {
                val first = out.size
                super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
                for (i in first until out.size) {
                    out[i] = object : ForwardingRenderer(out[i]) {
                        override fun render(positionUs: Long, elapsedRealtimeUs: Long) =
                            super.render(positionUs - subtitleDelayMs * 1000L, elapsedRealtimeUs)
                    }
                }
            }
        }

        exoPlayer = ExoPlayer.Builder(context.applicationContext, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .build()

        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val dur = exoPlayer.duration.takeIf { it > 0L } ?: sessionInfo.durationMs
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                _telemetry.update {
                    it.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        isEnded = playbackState == Player.STATE_ENDED,
                        durationMs = dur,
                        positionMs = pos
                    )
                }
                when (playbackState) {
                    Player.STATE_READY -> {
                        val st = if (exoPlayer.isPlaying) "playing" else "paused"
                        reportTimelineAsync(st, pos, dur, force = true)
                        scheduleServerSessionCheck()
                        Log.i("PLEX_PLAYBACK", "STATE_READY mode=${sessionInfo.mode} pos=${pos}ms dur=${dur}ms")
                    }
                    Player.STATE_ENDED -> {
                        scope.launch(Dispatchers.IO) {
                            syncController.onPlaybackEnded(dur)
                            publishDiagnostics()
                        }
                        Log.i("PLEX_PLAYBACK", "STATE_ENDED ratingKey=${sessionInfo.mediaRef.ratingKey}")
                    }
                }
                publishDiagnostics()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val dur = exoPlayer.duration.takeIf { it > 0L } ?: sessionInfo.durationMs
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                _telemetry.update { it.copy(isPlaying = isPlaying, positionMs = pos, durationMs = dur) }
                if (!released.get() && exoPlayer.playbackState == Player.STATE_READY) {
                    reportTimelineAsync(if (isPlaying) "playing" else "paused", pos, dur, force = true)
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                _telemetry.update { it.copy(isPausedByUser = !playWhenReady) }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val ratio = (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
                    if (ratio > 0f) {
                        _telemetry.update { it.copy(videoAspectRatio = ratio) }
                        Log.i(
                            "PLEX_PLAYBACK",
                            "VIDEO_SIZE ${videoSize.width}x${videoSize.height} par=${videoSize.pixelWidthHeightRatio} aspect=${"%.3f".format(ratio)}"
                        )
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val audio = PlaybackTrackMapper.extractAudioTracks(tracks, sessionInfo.partInfo.audioStreams)
                val subs = PlaybackTrackMapper.extractSubtitleTracks(tracks)
                val subsDisabled = exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) ||
                    subs.none { it.isSelected }
                _telemetry.update {
                    it.copy(
                        audioTracks = audio,
                        subtitleTracks = subs,
                        subtitlesDisabled = subsDisabled,
                        activeCues = if (subsDisabled) emptyList() else it.activeCues
                    )
                }
                if (!initialPreferredAudioApplied && audio.isNotEmpty() && sessionInfo.mode == PlaybackMode.DIRECT_PLAY) {
                    initialPreferredAudioApplied = true
                    val preferred = AudioTrackSelectionPolicy.selectPreferredTrack(
                        tracks = audio,
                        preferredLanguage = preferredAudioLanguage,
                        originalLanguageCode = sessionInfo.partInfo.originalLanguageCode
                    )
                    if (preferred != null && !preferred.isSelected) {
                        selectAudioTrack(preferred)
                    }
                }
                Log.i("PLEX_PLAYBACK", "TRACKS audio=${audio.size} subtitles=${subs.size} subsDisabled=$subsDisabled")
            }

            override fun onCues(cueGroup: CueGroup) {
                // Bewahrt Text- UND Bitmap-Cues (PGS/VobSub/DVB) inklusive Media3-Layout-Metadaten (P1-2)
                _telemetry.update { it.copy(activeCues = cueGroup.cues) }
            }

            override fun onPlayerError(error: PlaybackException) {
                val techMsg = "PlaybackException(${error.errorCodeName})"
                val resumePos = maxOf(exoPlayer.currentPosition.coerceAtLeast(0L), sessionInfo.startPositionMs)
                val fallbackHandled = !released.get() &&
                    (onFallbackRequested?.invoke(error.errorCode, resumePos, techMsg) == true)
                if (fallbackHandled) {
                    logger.w("PLEX_PLAYBACK", "Automatischer Fallback angefordert nach $techMsg (pos=${resumePos}ms)")
                    Log.w("PLEX_PLAYBACK", "FALLBACK_TRIGGERED mode=${sessionInfo.mode} error=${error.errorCodeName} resumePosMs=$resumePos")
                    publishDiagnostics(lastError = AppText.pick("$techMsg → automatischer Fallback", "$techMsg → automatic fallback"))
                    return
                }
                val userMsg = PlaybackErrorMapper.toUserMessage(error)
                logger.e("PLEX_PLAYBACK", techMsg)
                Log.e("PLEX_PLAYBACK", techMsg)
                _telemetry.update { it.copy(isBuffering = false, isPlaying = false, errorMessage = userMsg) }
                publishDiagnostics(lastError = techMsg)
            }
        })

        exoPlayer.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                Log.i("PLEX_PLAYBACK", "VIDEO_DECODER=$decoderName")
                logger.i("PLEX_PLAYBACK", "Video-Decoder: $decoderName")
                _telemetry.update { it.copy(videoDecoderName = decoderName) }
                publishDiagnostics()
            }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                Log.i("PLEX_PLAYBACK", "AUDIO_DECODER=$decoderName")
                logger.i("PLEX_PLAYBACK", "Audio-Decoder: $decoderName")
                _telemetry.update { it.copy(audioDecoderName = decoderName) }
                publishDiagnostics()
            }

            override fun onVideoInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: androidx.media3.common.Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
            ) {
                val summary = "${format.width}x${format.height} · ${format.sampleMimeType ?: format.codecs ?: "?"}"
                Log.i("PLEX_PLAYBACK", "VIDEO_FORMAT=$summary")
                _telemetry.update { it.copy(videoFormatSummary = summary) }
                publishDiagnostics()
            }

            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: androidx.media3.common.Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
            ) {
                val summary = "${format.channelCount}ch · ${format.sampleMimeType ?: format.codecs ?: "?"}"
                Log.i("PLEX_PLAYBACK", "AUDIO_FORMAT=$summary")
                _telemetry.update { it.copy(audioFormatSummary = summary) }
                publishDiagnostics()
            }

            override fun onAudioTrackInitialized(
                eventTime: AnalyticsListener.EventTime,
                audioTrackConfig: androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig
            ) {
                Log.i(
                    "PLEX_PLAYBACK",
                    "AUDIO_TRACK encoding=${audioTrackConfig.encoding} sampleRate=${audioTrackConfig.sampleRate} chConfig=${audioTrackConfig.channelConfig}"
                )
            }

            override fun onDroppedVideoFrames(
                eventTime: AnalyticsListener.EventTime,
                droppedFrames: Int,
                elapsedMs: Long
            ) {
                _telemetry.update { it.copy(droppedFrames = it.droppedFrames + droppedFrames) }
                publishDiagnostics()
            }
        })
    }

    fun start(autoPlay: Boolean = true) {
        val sidecars = SidecarSubtitleMapper.toSubtitleConfigurations(sessionInfo)
        val mediaItem = Media3MediaItem.Builder()
            .setUri(sessionInfo.streamUrl)
            .apply {
                if (sidecars.isNotEmpty()) {
                    setSubtitleConfigurations(sidecars)
                }
            }
            .build()
        exoPlayer.setMediaItem(mediaItem, sessionInfo.startPositionMs)
        exoPlayer.playWhenReady = autoPlay
        _telemetry.update { it.copy(isPausedByUser = !autoPlay) }
        exoPlayer.prepare()
        startLoops()
        publishDiagnostics()
        logger.i(
            "PLEX_PLAYBACK",
            "Playback gestartet: ratingKey=${sessionInfo.mediaRef.ratingKey}, mode=${sessionInfo.mode}, start=${sessionInfo.startPositionMs}ms, autoPlay=$autoPlay, sidecars=${sidecars.size}"
        )
        Log.i(
            "PLEX_PLAYBACK",
            "START ratingKey=${sessionInfo.mediaRef.ratingKey} title=${sessionInfo.title} mode=${sessionInfo.mode} codec=${sessionInfo.partInfo.videoCodec}(profile=${sessionInfo.partInfo.videoProfile ?: "?"},bit=${sessionInfo.partInfo.videoBitDepth ?: "?"},chroma=${sessionInfo.partInfo.videoChromaSubsampling ?: "?"})/${sessionInfo.partInfo.audioCodec}/${sessionInfo.partInfo.container} startMs=${sessionInfo.startPositionMs} autoPlay=$autoPlay sidecars=${sidecars.size}"
        )
    }

    fun togglePlayPause() {
        if (released.get()) return
        seekController.flushPendingSeek()
        if (exoPlayer.playbackState == Player.STATE_ENDED) {
            replayFromStart()
            return
        }
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            exoPlayer.play()
        }
    }

    /** PLAY-007: diskrete Medientaste „Play“ – startet nur, schaltet nie um. */
    fun play() {
        if (released.get()) return
        seekController.flushPendingSeek()
        if (exoPlayer.playbackState == Player.STATE_ENDED) return
        if (!exoPlayer.playWhenReady) exoPlayer.play()
    }

    /** PLAY-007: diskrete Medientaste „Pause“ – pausiert nur, schaltet nie um. */
    fun pause() {
        if (released.get()) return
        seekController.flushPendingSeek()
        if (exoPlayer.playWhenReady) exoPlayer.pause()
    }

    fun pauseForBackground() {
        if (released.get()) return
        seekController.flushPendingSeek()
        if (exoPlayer.isPlaying || exoPlayer.playWhenReady) {
            exoPlayer.pause()
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.takeIf { it > 0L } ?: sessionInfo.durationMs
            reportTimelineAsync("paused", pos, dur, force = true)
            Log.i("PLEX_PLAYBACK", "BACKGROUND_PAUSE posMs=$pos")
        }
    }

    fun replayFromStart() {
        if (released.get()) return
        seekController.cancel()
        exoPlayer.seekTo(0L)
        exoPlayer.playWhenReady = true
        exoPlayer.play()
        _telemetry.update { it.copy(isEnded = false, positionMs = 0L, scrubPreviewPositionMs = null, errorMessage = null) }
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: sessionInfo.durationMs
        reportTimelineAsync("playing", 0L, dur, force = true)
    }

    /** PLAY-007.2: liefert den tatsächlich ausgeführten Schritt (Anker, Ziel inkl. Beschleunigung und Begrenzung). */
    fun seekBy(deltaMs: Long): SeekStep? {
        if (released.get()) return null
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: sessionInfo.durationMs
        val currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
        return seekController.requestStep(deltaMs, currentPos, dur)
    }

    fun seekTo(targetMs: Long) {
        if (released.get()) return
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: sessionInfo.durationMs
        seekController.requestDirectSeek(targetMs, dur)
    }

    private fun commitSeekToPlayer(targetMs: Long) {
        if (released.get()) return
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: sessionInfo.durationMs
        val clamped = targetMs.coerceIn(0L, dur.coerceAtLeast(0L))
        exoPlayer.seekTo(clamped)
        _telemetry.update { it.copy(positionMs = clamped, scrubPreviewPositionMs = null, isEnded = false) }
        reportTimelineAsync(if (exoPlayer.isPlaying) "playing" else "paused", clamped, dur, force = true)
        Log.i("PLEX_PLAYBACK", "SEEK targetMs=$clamped")
    }

    fun selectAudioTrack(option: AudioTrackOption) {
        if (released.get()) return
        val group = exoPlayer.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        if (group.type != C.TRACK_TYPE_AUDIO) return
        val params = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
        exoPlayer.trackSelectionParameters = params
        logger.i("PLEX_PLAYBACK", "Audio-Spur gewechselt: ${option.displayTitle} (${option.displayDetails})")
        Log.i("PLEX_PLAYBACK", "AUDIO_SELECT ${option.displayTitle} ${option.displayDetails}")
    }

    fun setSubtitleDelay(delayMs: Long) {
        if (released.get()) return
        subtitleDelayMs = delayMs
        _telemetry.update { it.copy(subtitleDelayMs = delayMs, activeCues = emptyList()) }
        // Seeking to the same spot makes the renderer pick its cues again.
        exoPlayer.seekTo(exoPlayer.currentPosition)
    }

    fun selectSubtitleTrack(option: SubtitleTrackOption?) {
        if (released.get()) return
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (option == null) {
            builder
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            _telemetry.update { it.copy(subtitlesDisabled = true, activeCues = emptyList()) }
            logger.i("PLEX_PLAYBACK", "Untertitel deaktiviert")
            Log.i("PLEX_PLAYBACK", "SUBTITLE_SELECT OFF")
        } else {
            val group = exoPlayer.currentTracks.groups.getOrNull(option.groupIndex) ?: return
            if (group.type != C.TRACK_TYPE_TEXT) return
            builder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            _telemetry.update { it.copy(subtitlesDisabled = false) }
            logger.i("PLEX_PLAYBACK", "Untertitel gewechselt: ${option.displayTitle}")
            Log.i("PLEX_PLAYBACK", "SUBTITLE_SELECT ${option.displayTitle}")
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        // Falls eine Seek-Serie unmittelbar vor dem Verlassen lief, letzte Zielposition übernehmen
        val pendingTarget = seekController.currentPendingTargetMs
        seekController.cancel()
        val finalPos = (pendingTarget ?: exoPlayer.currentPosition).coerceAtLeast(0L)
        val finalDur = exoPlayer.duration.takeIf { it > 0L } ?: sessionInfo.durationMs
        val wasEnded = exoPlayer.playbackState == Player.STATE_ENDED && pendingTarget == null
        tickerJob?.cancel()
        timelineJob?.cancel()
        serverCheckJob?.cancel()
        exoPlayer.stop()
        exoPlayer.release()

        // Sauberes Session-Ende unabhängig vom beendeten UI-Scope
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            syncController.finishSession(finalPos, finalDur, playbackEnded = wasEnded)
            publishDiagnostics()
            Log.i("PLEX_PLAYBACK", "STOP_CLEANUP ratingKey=${sessionInfo.mediaRef.ratingKey} finalPosMs=$finalPos ended=$wasEnded")
        }
        scope.cancel()
    }

    private fun startLoops() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration.takeIf { it > 0L } ?: sessionInfo.durationMs
                val buffered = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                _telemetry.update { it.copy(positionMs = pos, durationMs = dur, bufferedPositionMs = buffered) }
                delay(500L)
            }
        }
        timelineJob?.cancel()
        timelineJob = scope.launch {
            while (isActive) {
                delay(10_000L)
                if (exoPlayer.playbackState == Player.STATE_READY) {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.takeIf { it > 0L } ?: sessionInfo.durationMs
                    val state = if (exoPlayer.isPlaying) "playing" else "paused"
                    reportTimelineAsync(state, pos, dur, force = false)
                    launch(Dispatchers.IO) { syncController.pingIfTranscoding() }
                }
            }
        }
    }

    private fun scheduleServerSessionCheck() {
        if (serverVerified || serverCheckJob != null) return
        serverCheckJob = scope.launch(Dispatchers.IO) {
            // Kurz warten, bis PMS die aktive Session nach dem ersten /:/timeline registriert hat
            delay(1_800L)
            if (released.get()) return@launch
            when (val res = playbackBackend.inspectActiveServerSession(sessionInfo.mediaRef.ratingKey)) {
                is AppResult.Success -> {
                    val snap = res.data
                    serverVerified = snap != null
                    val note = if (snap != null) {
                        val modeStr = snap.verifiedMode?.name ?: "UNBEKANNT"
                        val tcStr = if (snap.isTranscoding) AppText.pick("Transcoding aktiv", "Transcoding active") else AppText.pick("Kein Transcoding", "No transcoding")
                        AppText.pick("PMS verifiziert: $modeStr · $tcStr (Video: ${snap.videoDecision ?: "?"}/${snap.videoCodec ?: "?"}, Audio: ${snap.audioDecision ?: "?"}/${snap.audioCodec ?: "?"})", "PMS verified: $modeStr · $tcStr (video: ${snap.videoDecision ?: "?"}/${snap.videoCodec ?: "?"}, audio: ${snap.audioDecision ?: "?"}/${snap.audioCodec ?: "?"})")
                    } else {
                        AppText.pick("Keine aktive PMS-Session unter /status/sessions gefunden", "No active PMS session found under /status/sessions")
                    }
                    _telemetry.update { it.copy(serverSession = snap, serverVerificationNote = note) }
                    logger.i("PLEX_PLAYBACK", note)
                    Log.i("PLEX_PLAYBACK", "PMS_SESSION_CHECK $note")
                    publishDiagnostics()
                }
                is AppResult.Error -> {
                    val note = AppText.pick("PMS-Session-Prüfung nicht möglich: ${res.error.message}", "PMS session check not possible: ${res.error.message}")
                    _telemetry.update { it.copy(serverVerificationNote = note) }
                    logger.w("PLEX_PLAYBACK", note)
                    publishDiagnostics()
                }
            }
        }
    }

    private fun reportTimelineAsync(state: String, positionMs: Long, durationMs: Long, force: Boolean) {
        scope.launch(Dispatchers.IO) {
            syncController.reportProgress(state, positionMs, durationMs, force = force)
            publishDiagnostics()
        }
    }

    private fun publishDiagnostics(lastError: String? = null) {
        val tele = _telemetry.value
        playbackBackend.updateDiagnostics(
            PlaybackDiagnosticsSnapshot(
                title = sessionInfo.title,
                ratingKey = sessionInfo.mediaRef.ratingKey,
                plannedMode = sessionInfo.mode,
                planReason = planReason,
                decisionDetail = sessionInfo.decisionDetail,
                streamSummary = streamSummary,
                startPositionMs = sessionInfo.startPositionMs,
                videoDecoderName = tele.videoDecoderName,
                audioDecoderName = tele.audioDecoderName,
                videoFormatSummary = tele.videoFormatSummary,
                audioFormatSummary = tele.audioFormatSummary,
                droppedFrames = tele.droppedFrames,
                serverSession = tele.serverSession,
                serverVerificationNote = tele.serverVerificationNote,
                lastSyncEvent = syncController.lastSyncLabel,
                lastErrorSummary = lastError
            )
        )
    }
}
