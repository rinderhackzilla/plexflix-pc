package com.plexcinema.features.player

import android.graphics.Color as AndroidColor
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plexcinema.domain.model.SubtitleLift
import com.plexcinema.domain.model.SubtitleSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.components.CinemaPillButton
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.playback.NextEpisodeCountdownState
import com.plexcinema.playback.PlaybackErrorMapper
import com.plexcinema.playback.EpisodeStep
import com.plexcinema.playback.JumpCapsuleState
import com.plexcinema.playback.PlayerBackAction
import com.plexcinema.playback.PlayerFocusZone
import com.plexcinema.playback.PlayerKeyAction
import com.plexcinema.playback.PlayerKeyRouting
import com.plexcinema.playback.PlayerRemoteKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update

@Composable
fun PlexPlayerScreen(
    ratingKey: String,
    fromStart: Boolean = false,
    onExit: () -> Unit,
    viewModel: PlexPlayerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player by viewModel.exoPlayer.collectAsStateWithLifecycle()
    val activeSkipAction by viewModel.activeSkipAction.collectAsStateWithLifecycle()
    val nextEpisodeState by viewModel.nextEpisodeState.collectAsStateWithLifecycle()
    val jumpCapsule by viewModel.jumpCapsule.collectAsStateWithLifecycle()
    val adjacentEpisodes by viewModel.adjacentEpisodes.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    var showHud by remember { mutableStateOf(true) }
    var activePanel by remember { mutableStateOf(TrackPanelType.NONE) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val rootFocus = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }
    val timelineFocus = remember { FocusRequester() }
    val panelFocus = remember { FocusRequester() }
    val errorRetryFocus = remember { FocusRequester() }
    val endedReplayFocus = remember { FocusRequester() }
    val nextEpisodePlayFocus = remember { FocusRequester() }
    val skipIntroFocus = remember { FocusRequester() }
    val osdFocus = remember { PlayerOsdFocus(playPause = playPauseFocus, timeline = timelineFocus) }
    var panelReturn by remember { mutableStateOf(TrackPanelType.NONE) }

    LaunchedEffect(ratingKey) {
        viewModel.loadInitialIfNeeded(ratingKey, fromStart)
    }

    // M6.3 AP3 Lifecycle-Schutz:
    // - ON_PAUSE: sofort pausieren (System-Overlay ohne Komplett-Rebuild)
    // - ON_STOP: ExoPlayer, Hardware-Decoder & PMS-Session sauber freigeben (RAM-Schutz auf 4K Max)
    // - ON_START: nach ON_STOP-Release automatisch pausiert an exakter Position wieder aufbauen
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    viewModel.onBackgroundPause()
                }
                Lifecycle.Event.ON_STOP -> {
                    viewModel.onBackgroundStop()
                }
                Lifecycle.Event.ON_START -> {
                    viewModel.onForegroundStart()
                    showHud = true
                    lastInteractionMs = System.currentTimeMillis()
                }
                Lifecycle.Event.ON_RESUME -> {
                    showHud = true
                    lastInteractionMs = System.currentTimeMillis()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopAndRelease()
        }
    }

    val isSkipActionVisible = activeSkipAction != null &&
        activePanel == TrackPanelType.NONE &&
        state.errorMessage == null &&
        !state.telemetry.isEnded

    val isNextEpisodeVisible = state.telemetry.isEnded &&
        state.errorMessage == null &&
        nextEpisodeState is NextEpisodeCountdownState.Visible
    val isNextCountdownActive = (nextEpisodeState as? NextEpisodeCountdownState.Visible)?.isCountdownActive == true

    // PLAY-007: Das OSD ist sichtbar, solange showHud gilt. Eine Pause öffnet es (siehe unten),
    // Pufferphasen nach einem Sprung öffnen es nicht mehr.
    val isOsdVisible = showHud &&
        activePanel == TrackPanelType.NONE &&
        state.errorMessage == null &&
        !state.telemetry.isEnded
    // Pause bei geschlossenem OSD: nur das Logo bleibt stehen (kein Titeltext, keine Metadaten).
    val isPausedLogoVisible = !isOsdVisible &&
        state.telemetry.isPausedByUser &&
        !state.logoUrl.isNullOrBlank() &&
        state.errorMessage == null &&
        !state.telemetry.isEnded
    var timelineFocused by remember { mutableStateOf(false) }
    var swallowOkKeyUp by remember { mutableStateOf(false) }
    var overlayActionFocused by remember { mutableStateOf(false) }
    val focusZone = when {
        overlayActionFocused && isSkipActionVisible -> PlayerFocusZone.OVERLAY_ACTION
        !isOsdVisible -> PlayerFocusZone.CLOSED
        timelineFocused -> PlayerFocusZone.TIMELINE
        else -> PlayerFocusZone.CONTROL_BAR
    }

    // Vor dem Überspringen/Verwerfen bei offenem OSD den Fokus auf Play/Pause legen, solange die Aktion noch steht.
    fun moveFocusOffOverlayAction() {
        if (isOsdVisible) runCatching { playPauseFocus.requestFocus() }
    }

    BackHandler {
        when (
            PlayerKeyRouting.routeBack(
                zone = focusZone,
                isNextEpisodeCountdownActive = isNextEpisodeVisible && isNextCountdownActive,
                isPanelOpen = activePanel != TrackPanelType.NONE,
                isOverlayActionVisible = isSkipActionVisible
            )
        ) {
            PlayerBackAction.CancelNextEpisodeCountdown -> viewModel.cancelNextEpisodeCountdown()
            PlayerBackAction.ClosePanel -> {
                activePanel = TrackPanelType.NONE
                showHud = true
                lastInteractionMs = System.currentTimeMillis()
            }
            PlayerBackAction.CloseOsd -> showHud = false
            PlayerBackAction.DismissOverlayAction -> {
                moveFocusOffOverlayAction()
                viewModel.dismissActiveSkipAction()
            }
            PlayerBackAction.ExitPlayer -> {
                viewModel.stopAndRelease()
                onExit()
            }
        }
    }

    // Öffnet sich das OSD, übernimmt die Timeline die Anzeige des Sprungziels
    LaunchedEffect(isOsdVisible) {
        if (isOsdVisible) viewModel.hideJumpCapsule()
    }

    // Einzige Ladeanzeige ist der Ring um Play/Pause: beim Laden einer Session ist das OSD daher offen.
    LaunchedEffect(state.isLoadingSession) {
        if (state.isLoadingSession) showHud = true
    }

    // PLAY-007 (13.9): Eine Pause öffnet das OSD – auch per Medientaste oder Systemereignis.
    LaunchedEffect(state.telemetry.isPausedByUser) {
        if (state.telemetry.isPausedByUser) {
            showHud = true
            lastInteractionMs = System.currentTimeMillis()
        }
    }

    // Automatisches Ausblenden: nach 4,5 s beim Abspielen, nach 6 s bei Pause – nicht beim Puffern, offenem Panel
    // oder laufendem Sprung
    LaunchedEffect(
        showHud,
        activePanel,
        state.telemetry.isPausedByUser,
        state.telemetry.isPlaying,
        state.telemetry.isBuffering,
        state.telemetry.isEnded,
        state.telemetry.scrubPreviewPositionMs != null,
        state.errorMessage,
        lastInteractionMs
    ) {
        if (
            showHud &&
            activePanel == TrackPanelType.NONE &&
            (state.telemetry.isPlaying || state.telemetry.isPausedByUser) &&
            !state.telemetry.isBuffering &&
            !state.telemetry.isEnded &&
            state.telemetry.scrubPreviewPositionMs == null &&
            state.errorMessage == null
        ) {
            delay(if (state.telemetry.isPlaying) 4_500L else 6_000L)
            showHud = false
        }
    }

    // Overlay-Aktion erhält den Fokus, sobald sie verfügbar wird – Joe 2026-12-07: auch bei offenem OSD, OK überspringt.
    LaunchedEffect(activeSkipAction?.type) {
        if (isSkipActionVisible) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { skipIntroFocus.requestFocus() }
        }
    }

    // Joe 2026-12-07: verschwindet die fokussierte Aktion (übersprungen, verworfen, Marker vorbei), nimmt sie den
    // Fokus nicht mit ins Leere: OSD offen → Play/Pause, sonst der geschlossene Player (OK = Play/Pause).
    // Geschlossen gibt es außer der Aktion nur den Player selbst als Fokusziel, daher dort immer zurück.
    LaunchedEffect(activeSkipAction == null) {
        if (activeSkipAction != null) return@LaunchedEffect
        val wasOnAction = overlayActionFocused
        overlayActionFocused = false
        if (activePanel != TrackPanelType.NONE || state.errorMessage != null || state.telemetry.isEnded) {
            return@LaunchedEffect
        }
        androidx.compose.runtime.withFrameNanos { }
        when (PlayerKeyRouting.focusAfterOverlayAction(isOsdVisible)) {
            PlayerFocusZone.CONTROL_BAR -> if (wasOnAction) runCatching { playPauseFocus.requestFocus() }
            else -> runCatching { rootFocus.requestFocus() }
        }
    }

    // Vorhersehbare Fokusführung ohne Sackgassen
    LaunchedEffect(
        showHud,
        activePanel,
        state.errorMessage != null,
        state.telemetry.isEnded,
        isNextEpisodeVisible
    ) {
        when {
            state.errorMessage != null -> runCatching { errorRetryFocus.requestFocus() }
            isNextEpisodeVisible -> {
                androidx.compose.runtime.withFrameNanos { }
                runCatching { nextEpisodePlayFocus.requestFocus() }
            }
            state.telemetry.isEnded -> runCatching { endedReplayFocus.requestFocus() }
            activePanel != TrackPanelType.NONE -> runCatching { panelFocus.requestFocus() }
            showHud -> {
                // 13.9: Rückkehr aus einem Panel auf die auslösende Einstellung, sonst die verfügbare
                // Overlay-Aktion (Joe 2026-12-07), sonst Play/Pause
                val zone = PlayerKeyRouting.focusWhenOsdOpens(
                    isOverlayActionVisible = isSkipActionVisible,
                    returningFromPanel = panelReturn != TrackPanelType.NONE
                )
                val target = if (zone == PlayerFocusZone.OVERLAY_ACTION) skipIntroFocus else osdFocus.forPanel(panelReturn)
                panelReturn = TrackPanelType.NONE
                if (zone == PlayerFocusZone.OVERLAY_ACTION) androidx.compose.runtime.withFrameNanos { }
                runCatching { target.requestFocus() }
            }
            isSkipActionVisible -> {
                androidx.compose.runtime.withFrameNanos { }
                runCatching { skipIntroFocus.requestFocus() }
            }
            else -> runCatching { rootFocus.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                // OK bei geschlossenem OSD pausiert beim Drücken und öffnet das OSD; der Fokus liegt danach auf
                // Play/Pause. Das Loslassen derselben Taste darf dort nicht als zweiter Klick ankommen.
                if (event.type == KeyEventType.KeyUp && swallowOkKeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter)
                ) {
                    swallowOkKeyUp = false
                    return@onPreviewKeyEvent true
                }
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // Gehaltenes OK sendet Wiederholungen; ohne diesen Filter pausiert es und startet sofort wieder.
                if (event.nativeKeyEvent.repeatCount > 0 && (event.key == Key.DirectionCenter || event.key == Key.Enter)) {
                    return@onPreviewKeyEvent true
                }
                lastInteractionMs = System.currentTimeMillis()
                if (activePanel != TrackPanelType.NONE || state.errorMessage != null || state.telemetry.isEnded) {
                    return@onPreviewKeyEvent false
                }
                val remoteKey = event.key.toPlayerRemoteKey() ?: return@onPreviewKeyEvent false
                when (val action = PlayerKeyRouting.route(remoteKey, focusZone)) {
                    PlayerKeyAction.PassThrough -> false
                    PlayerKeyAction.Consume -> true
                    is PlayerKeyAction.Jump -> {
                        // E-P-1: Springen öffnet das OSD nicht; geschlossen zeigt nur die Kapsel den Sprung
                        viewModel.seekBy(action.deltaMs, showCapsule = !isOsdVisible)
                        true
                    }
                    PlayerKeyAction.OpenOsd -> {
                        // Joe 2026-12-07: öffnet DOWN das OSD von der Aktion aus, bleibt der Fokus dort; ein
                        // weiteres DOWN (OSD schon offen) führt auf Play/Pause.
                        val keepOnAction = !isOsdVisible && focusZone == PlayerFocusZone.OVERLAY_ACTION
                        showHud = true
                        if (!keepOnAction) runCatching { playPauseFocus.requestFocus() }
                        true
                    }
                    PlayerKeyAction.TogglePlayPause -> {
                        if (remoteKey == PlayerRemoteKey.OK) swallowOkKeyUp = true
                        viewModel.togglePlayPause()
                        true
                    }
                    PlayerKeyAction.Play -> {
                        viewModel.play()
                        true
                    }
                    PlayerKeyAction.Pause -> {
                        viewModel.pause()
                        true
                    }
                }
            }
    ) {
        // Natives Media3 SurfaceView + offizielles Media3 SubtitleView (Text + Bitmap PGS/VobSub/DVB, P1-2)
        // Korrektes Seitenverhältnis (Letterbox / Pillarbox) anhand von Media3 onVideoSizeChanged
        val activePlayer = player
        val videoAspectRatio = state.telemetry.videoAspectRatio?.takeIf { it > 0f } ?: (16f / 9f)
        if (activePlayer != null) {
            key(activePlayer) {
                var boundSurfaceView by remember { mutableStateOf<SurfaceView?>(null) }
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            keepScreenOn = true
                            boundSurfaceView = this
                            activePlayer.setVideoSurfaceView(this)
                        }
                    },
                    update = { sv ->
                        if (boundSurfaceView != sv) {
                            boundSurfaceView = sv
                            activePlayer.setVideoSurfaceView(sv)
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.Center)
                        .aspectRatio(videoAspectRatio)
                )
                DisposableEffect(activePlayer) {
                    onDispose {
                        boundSurfaceView?.let { activePlayer.clearVideoSurfaceView(it) }
                    }
                }
            }
        }

        // Offizielles Media3 SubtitleView: rendert Text-Cues (SRT/WebVTT/ASS) UND Bitmap-Cues (PGS/VobSub)
        if (!state.telemetry.subtitlesDisabled && state.errorMessage == null) {
            val cues = state.telemetry.activeCues
            val subtitleSize by viewModel.subtitleSize.collectAsStateWithLifecycle()
            // Die Größe hängt an der Bildhöhe: das Bild bleibt gleich groß, bei offenem OSD wird es nur nach oben
            // geschoben, bis die Unterkante mit kleinem Abstand über der Timeline steht.
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val pictureHeight = minOf(maxHeight.value, maxWidth.value / videoAspectRatio)
                val lift by animateDpAsState(
                    targetValue = if (isOsdVisible) maxOf(12f, SubtitleLift.forControls(maxHeight.value, pictureHeight)).dp else 12.dp,
                    animationSpec = tween(160),
                    label = "subtitleLift"
                )
                Media3SubtitleOverlay(
                    cues = cues,
                    size = subtitleSize,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .aspectRatio(videoAspectRatio)
                        .offset(y = -lift)
                )
            }
        }

        // Nutzerfreundliche Fehleransicht (keine Stacktraces oder internen Fehlercodes)
        val err = state.errorMessage
        if (err != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 580.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(CinemaColors.SurfaceDark)
                    .border(1.dp, CinemaColors.MissingCrimson.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = stringResource(DesignR.string.player_error_title),
                    color = CinemaColors.MissingCrimson,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                Text(
                    text = err.substringBefore(PlaybackErrorMapper.DETAIL_SEPARATOR),
                    color = CinemaColors.TextPrimary,
                    fontSize = 16.sp,
                    lineHeight = 23.sp,
                    textAlign = TextAlign.Center
                )
                if (err.contains(PlaybackErrorMapper.DETAIL_SEPARATOR)) {
                    Text(
                        text = err.substringAfter(PlaybackErrorMapper.DETAIL_SEPARATOR),
                        color = CinemaColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CinemaPillButton(
                        label = stringResource(DesignR.string.action_retry),
                        primary = true,
                        leadingIcon = Icons.Rounded.Replay,
                        modifier = Modifier.focusRequester(errorRetryFocus),
                        onClick = viewModel::retry
                    )
                    CinemaPillButton(
                        label = stringResource(DesignR.string.action_back),
                        leadingIcon = Icons.AutoMirrored.Rounded.ArrowBack,
                        onClick = {
                            viewModel.stopAndRelease()
                            onExit()
                        }
                    )
                }
            }
        }

        // Sauberes Ende der Wiedergabe: Next-Episode-Screen (PLAY-006) oder generische End-Karte
        val visibleNextState = nextEpisodeState as? NextEpisodeCountdownState.Visible
        if (state.telemetry.isEnded && state.errorMessage == null && visibleNextState != null) {
            NextEpisodeEndOverlay(
                state = visibleNextState,
                playFocusRequester = nextEpisodePlayFocus,
                onPlayNow = { viewModel.playNextEpisodeNow() },
                onCancelCountdown = { viewModel.cancelNextEpisodeCountdown() },
                onReplay = {
                    showHud = true
                    lastInteractionMs = System.currentTimeMillis()
                    viewModel.replayFromStart()
                },
                onExit = {
                    viewModel.stopAndRelease()
                    onExit()
                }
            )
        } else if (state.telemetry.isEnded && state.errorMessage == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xEB100F14))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(DesignR.string.player_ended_title),
                    color = OsdTextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                Text(
                    text = state.title,
                    color = CinemaColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                if (!state.subtitle.isNullOrBlank()) {
                    Text(
                        text = state.subtitle!!,
                        color = OsdTextSecondary,
                        fontSize = 14.sp
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CinemaPillButton(
                        label = stringResource(DesignR.string.player_replay),
                        primary = true,
                        leadingIcon = Icons.Rounded.Replay,
                        modifier = Modifier.focusRequester(endedReplayFocus),
                        onClick = {
                            showHud = true
                            lastInteractionMs = System.currentTimeMillis()
                            viewModel.replayFromStart()
                        }
                    )
                    CinemaPillButton(
                        label = stringResource(DesignR.string.action_back),
                        leadingIcon = Icons.AutoMirrored.Rounded.ArrowBack,
                        onClick = {
                            viewModel.stopAndRelease()
                            onExit()
                        }
                    )
                }
            }
        }

        // Oben (Scrim, Logo, Titel): blendet schnell aus; bei Pause bleibt das Logo stehen.
        AnimatedVisibility(
            visible = isOsdVisible || isPausedLogoVisible,
            enter = fadeIn(tween(durationMillis = 200, easing = LinearOutSlowInEasing)),
            exit = fadeOut(tween(durationMillis = 150, easing = FastOutLinearInEasing)),
            modifier = Modifier.fillMaxSize()
        ) {
            PlayerOsdTop(state = state, logoOnly = !isOsdVisible)
        }

        // PLAY-007.4: Player-OSD 2.0 (Designsystem 13) unten (Timeline, Steuerleiste): Alpha 200 ms ein, beim
        // Schließen schnell nach unten weg.
        AnimatedVisibility(
            visible = isOsdVisible,
            enter = fadeIn(tween(durationMillis = 200, easing = LinearOutSlowInEasing)),
            exit = slideOutVertically(tween(durationMillis = 160, easing = FastOutLinearInEasing)) { it / 2 } +
                fadeOut(tween(durationMillis = 160, easing = FastOutLinearInEasing)),
            modifier = Modifier.fillMaxSize()
        ) {
            PlayerOsdBottom(
                state = state,
                adjacent = adjacentEpisodes,
                focus = osdFocus,
                overlayActionFocus = if (isSkipActionVisible) skipIntroFocus else null,
                onTimelineFocusChanged = { timelineFocused = it },
                onSeekBack = {
                    lastInteractionMs = System.currentTimeMillis()
                    viewModel.seekBy(-PlayerKeyRouting.JUMP_STEP_MS)
                },
                onSeekForward = {
                    lastInteractionMs = System.currentTimeMillis()
                    viewModel.seekBy(PlayerKeyRouting.JUMP_STEP_MS)
                },
                onTogglePlayPause = {
                    lastInteractionMs = System.currentTimeMillis()
                    viewModel.togglePlayPause()
                },
                onOpenPanel = { panel ->
                    lastInteractionMs = System.currentTimeMillis()
                    panelReturn = panel
                    activePanel = panel
                },
                onPlayPrevious = {
                    lastInteractionMs = System.currentTimeMillis()
                    viewModel.playAdjacentEpisodeFromOsd(EpisodeStep.PREVIOUS)
                },
                onPlayNext = {
                    lastInteractionMs = System.currentTimeMillis()
                    viewModel.playAdjacentEpisodeFromOsd(EpisodeStep.NEXT)
                },
                onPreviousChapter = {
                    lastInteractionMs = System.currentTimeMillis()
                    viewModel.seekToChapter(forward = false)
                },
                onNextChapter = {
                    lastInteractionMs = System.currentTimeMillis()
                    viewModel.seekToChapter(forward = true)
                }
            )
        }

        // PLAY-007.2: Sprungkapsel bei geschlossenem OSD (13.8), nicht fokussierbar
        AnimatedVisibility(
            visible = jumpCapsule != null && !isOsdVisible,
            enter = fadeIn(tween(durationMillis = 120)),
            exit = fadeOut(tween(durationMillis = 200)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 458.dp)
        ) {
            var lastCapsule by remember { mutableStateOf<JumpCapsuleState?>(null) }
            jumpCapsule?.let { lastCapsule = it }
            lastCapsule?.let { JumpCapsule(it) }
        }

        // PLAY-003 / PLAY-004: Overlay-Aktion rechts über der Timeline, auch bei geschlossenem OSD (13.10, E-P-4)
        val currentSkipAction = activeSkipAction
        // Geschlossen: unten rechts in der Safe Area; offen: über der Timeline (Unterkante 360 dp).
        val skipBottom by animateDpAsState(if (isOsdVisible) 180.dp else 40.dp, tween(200), label = "skipBottom")
        if (isSkipActionVisible && currentSkipAction != null) {
            OsdOverlayAction(
                label = currentSkipAction.label,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 48.dp, bottom = skipBottom)
                    .focusRequester(skipIntroFocus)
                    .focusProperties { down = playPauseFocus }
                    .onFocusChanged { overlayActionFocused = it.isFocused }
                    .onPreviewKeyEvent { event ->
                        if (
                            event.type == KeyEventType.KeyDown &&
                            (event.key == Key.DirectionCenter || event.key == Key.Enter)
                        ) {
                            lastInteractionMs = System.currentTimeMillis()
                            moveFocusOffOverlayAction()
                            viewModel.skipActiveAction()
                            true
                        } else {
                            false
                        }
                    },
                onClick = {
                    lastInteractionMs = System.currentTimeMillis()
                    moveFocusOffOverlayAction()
                    viewModel.skipActiveAction()
                }
            )
        }

        // Audio- und Untertitel-Auswahlpanel (Velvet Gallery Seitenpanel rechts)
        AnimatedVisibility(
            visible = activePanel != TrackPanelType.NONE && state.errorMessage == null,
            enter = slideInHorizontally(initialOffsetX = { it / 2 }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { it / 2 }) + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            TrackSelectionPanel(
                panelType = activePanel,
                audioTracks = state.telemetry.audioTracks,
                subtitleTracks = state.telemetry.subtitleTracks,
                subtitlesDisabled = state.telemetry.subtitlesDisabled,
                subtitleDelayMs = state.telemetry.subtitleDelayMs,
                onShiftSubtitles = { direction ->
                    lastInteractionMs = System.currentTimeMillis()
                    viewModel.shiftSubtitles(direction)
                },
                requestedQuality = state.requestedQuality,
                effectiveMode = state.mode,
                mediaBadge = state.mediaBadge,
                firstItemFocus = panelFocus,
                onSelectAudio = { track ->
                    lastInteractionMs = System.currentTimeMillis()
                    viewModel.selectAudioTrack(track)
                },
                onSelectSubtitle = { track ->
                    lastInteractionMs = System.currentTimeMillis()
                    viewModel.selectSubtitleTrack(track)
                },
                onSelectQuality = { quality ->
                    lastInteractionMs = System.currentTimeMillis()
                    activePanel = TrackPanelType.NONE
                    showHud = true
                    viewModel.switchVideoQuality(quality)
                },
                onClose = {
                    activePanel = TrackPanelType.NONE
                    showHud = true
                    lastInteractionMs = System.currentTimeMillis()
                }
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun Media3SubtitleOverlay(
    cues: List<androidx.media3.common.text.Cue>,
    size: SubtitleSize,
    modifier: Modifier = Modifier
) {
    AndroidView(
        factory = { ctx ->
            SubtitleView(ctx).apply {
                setApplyEmbeddedStyles(true)
                // The size from Settings applies to every subtitle (embedded sizes would override it).
                setApplyEmbeddedFontSizes(false)
                setStyle(
                    CaptionStyleCompat(
                        AndroidColor.WHITE,
                        AndroidColor.argb(185, 5, 5, 7),
                        AndroidColor.TRANSPARENT,
                        CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                        AndroidColor.BLACK,
                        null
                    )
                )
            }
        },
        update = { view ->
            view.setFractionalTextSize(size.textFraction)
            view.setCues(cues)
        },
        modifier = modifier
    )
}

/** PLAY-007: Compose-Taste → Player-Taste für [PlayerKeyRouting]; `null` = nicht vom Player behandelt. */
private fun Key.toPlayerRemoteKey(): PlayerRemoteKey? = when (this) {
    Key.DirectionLeft -> PlayerRemoteKey.LEFT
    Key.DirectionRight -> PlayerRemoteKey.RIGHT
    Key.DirectionUp -> PlayerRemoteKey.UP
    Key.DirectionDown -> PlayerRemoteKey.DOWN
    Key.DirectionCenter, Key.Enter -> PlayerRemoteKey.OK
    Key.MediaPlayPause -> PlayerRemoteKey.PLAY_PAUSE
    Key.MediaPlay -> PlayerRemoteKey.PLAY
    Key.MediaPause -> PlayerRemoteKey.PAUSE
    Key.MediaRewind -> PlayerRemoteKey.REWIND
    Key.MediaFastForward -> PlayerRemoteKey.FAST_FORWARD
    else -> null
}
