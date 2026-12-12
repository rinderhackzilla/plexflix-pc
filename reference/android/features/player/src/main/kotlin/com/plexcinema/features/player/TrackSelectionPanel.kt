package com.plexcinema.features.player

import com.plexcinema.core.designsystem.components.DeckButtonColors
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import com.plexcinema.playback.AudioTrackLabel
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.preview.TvPreview
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.PlexCinemaTheme
import com.plexcinema.domain.model.PlaybackMode
import com.plexcinema.domain.model.VideoQualityPreference
import com.plexcinema.playback.AudioTrackOption
import com.plexcinema.playback.SubtitleTrackOption

@Composable
fun TrackSelectionPanel(
    panelType: TrackPanelType,
    audioTracks: List<AudioTrackOption>,
    subtitleTracks: List<SubtitleTrackOption>,
    subtitlesDisabled: Boolean,
    requestedQuality: VideoQualityPreference = VideoQualityPreference.ORIGINAL,
    effectiveMode: PlaybackMode = PlaybackMode.DIRECT_PLAY,
    mediaBadge: String = "",
    firstItemFocus: FocusRequester = remember { FocusRequester() },
    onSelectAudio: (AudioTrackOption) -> Unit,
    onSelectSubtitle: (SubtitleTrackOption?) -> Unit,
    onSelectQuality: (VideoQualityPreference) -> Unit = {},
    subtitleDelayMs: Long = 0L,
    onShiftSubtitles: (Int) -> Unit = {},
    onClose: () -> Unit
) {
    val panelShape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .padding(end = 20.dp, top = 20.dp, bottom = 20.dp)
            .width(360.dp)
            .clip(panelShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xE827272E), Color(0xF01A1A20), Color(0xF5131318))
                )
            )
            .border(0.6.dp, Color.White.copy(alpha = 0.12f), panelShape)
            .padding(horizontal = 14.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            Text(
                text = when (panelType) {
                    TrackPanelType.AUDIO -> stringResource(DesignR.string.player_audio_select)
                    TrackPanelType.SUBTITLES -> stringResource(DesignR.string.player_subtitles_select)
                    TrackPanelType.QUALITY -> stringResource(DesignR.string.player_quality_select)
                    TrackPanelType.NONE -> ""
                },
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp
            )
        }

        if (panelType == TrackPanelType.QUALITY) {
            // Begriffe nach TERMINOLOGY.md; „Audio angepasst (PMS)“ steht bei Direct Stream bereits im Stream.
            val modeLabel = when (effectiveMode) {
                PlaybackMode.DIRECT_PLAY -> "Direct Play"
                PlaybackMode.DIRECT_STREAM -> "Direct Stream"
                PlaybackMode.TRANSCODE -> "Transcoding"
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StreamInfoRow(stringResource(DesignR.string.player_quality_info_requested), requestedQuality.displayName)
                StreamInfoRow(stringResource(DesignR.string.player_quality_info_mode), modeLabel)
                if (mediaBadge.isNotBlank()) {
                    StreamInfoRow(stringResource(DesignR.string.player_quality_info_stream), mediaBadge)
                }
            }
        }

        val listState = rememberLazyListState()
        Column(modifier = Modifier.weight(1f)) {
        // Zentrierte Chevrons zeigen, dass die Liste oben bzw. unten weitergeht.
        ScrollChevron(Icons.Rounded.KeyboardArrowUp, visible = listState.canScrollBackward)
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (panelType == TrackPanelType.AUDIO) {
                if (audioTracks.isEmpty()) {
                    item(key = "audio_empty") {
                        TrackOptionRow(
                            title = stringResource(DesignR.string.player_audio_none_title),
                            subtitle = stringResource(DesignR.string.player_audio_none_subtitle),
                            selected = true,
                            supported = true,
                            modifier = Modifier.focusRequester(firstItemFocus),
                            onClick = onClose
                        )
                    }
                } else {
                    itemsIndexed(audioTracks, key = { _, item -> item.id }) { idx, track ->
                        val details = track.displayDetails
                            .removeSuffix(" · Standard")
                            .removeSuffix(" · Default")
                            .removeSuffix("Standard")
                            .removeSuffix("Default")
                            .trim()
                        TrackOptionRow(
                            title = AudioTrackLabel.title(track),
                            subtitle = buildString {
                                append(details.ifBlank { stringResource(DesignR.string.player_audio_track) })
                                if (!track.isSupported) append(stringResource(DesignR.string.player_not_directly_supported))
                            },
                            selected = track.isSelected,
                            supported = track.isSupported,
                            badgeLabel = if (track.isDefault && !track.isSelected) stringResource(DesignR.string.player_default_badge) else null,
                            modifier = if (idx == 0) Modifier.focusRequester(firstItemFocus) else Modifier,
                            onClick = { onSelectAudio(track) }
                        )
                    }
                }
            } else if (panelType == TrackPanelType.QUALITY) {
                itemsIndexed(VideoQualityPreference.entries, key = { _, item -> item.id }) { idx, quality ->
                    TrackOptionRow(
                        title = quality.displayName,
                        subtitle = "",
                        selected = quality == requestedQuality,
                        supported = true,
                        badgeLabel = if (quality == VideoQualityPreference.ORIGINAL && quality != requestedQuality) stringResource(DesignR.string.player_default_badge) else null,
                        modifier = if (idx == 0) Modifier.focusRequester(firstItemFocus) else Modifier,
                        onClick = { onSelectQuality(quality) }
                    )
                }
            } else {
                item(key = "sub_off") {
                    TrackOptionRow(
                        title = stringResource(DesignR.string.player_subtitles_off),
                        subtitle = "",
                        selected = subtitlesDisabled,
                        supported = true,
                        modifier = Modifier.focusRequester(firstItemFocus),
                        onClick = { onSelectSubtitle(null) }
                    )
                }
                if (subtitleTracks.isEmpty()) {
                    item(key = "sub_empty") {
                        Text(
                            text = stringResource(DesignR.string.player_subtitles_none),
                            color = OsdTextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                        )
                    }
                } else {
                    itemsIndexed(subtitleTracks, key = { _, item -> item.id }) { _, track ->
                        TrackOptionRow(
                            title = track.displayTitle,
                            subtitle = "",
                            selected = !subtitlesDisabled && track.isSelected,
                            supported = track.isSupported,
                            onClick = { onSelectSubtitle(track) }
                        )
                    }
                }
            }
        }
        ScrollChevron(Icons.Rounded.KeyboardArrowDown, visible = listState.canScrollForward)
        }

        if (panelType == TrackPanelType.SUBTITLES && !subtitlesDisabled) {
            SubtitleDelayRow(delayMs = subtitleDelayMs, onShift = onShiftSubtitles)
        }
    }
}

/** Left/right moves the subtitles against the sound, OK resets. */
@Composable
private fun SubtitleDelayRow(delayMs: Long, onShift: (Int) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) DeckButtonColors.OnFocused else Color.White
    val seconds = String.format(java.util.Locale.getDefault(), "%.2f", kotlin.math.abs(delayMs) / 1000.0)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(DesignR.string.player_subtitle_delay_heading),
            color = OsdTextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (focused) DeckButtonColors.Focused else Color.White.copy(alpha = 0.06f))
                .onPreviewKeyEvent { event ->
                    val direction = when (event.key) {
                        Key.DirectionLeft -> -1
                        Key.DirectionRight -> 1
                        else -> return@onPreviewKeyEvent false
                    }
                    if (event.type == KeyEventType.KeyDown) onShift(direction)
                    true
                }
                .onFocusChanged { focused = it.isFocused }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onShift(0) }
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = when {
                    delayMs > 0L -> stringResource(DesignR.string.player_subtitle_delay_later, seconds)
                    delayMs < 0L -> stringResource(DesignR.string.player_subtitle_delay_earlier, seconds)
                    else -> stringResource(DesignR.string.player_subtitle_delay_none)
                },
                color = ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
            Text(
                text = stringResource(DesignR.string.player_subtitle_delay_hint),
                color = ink.copy(alpha = 0.7f),
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun ScrollChevron(icon: androidx.compose.ui.graphics.vector.ImageVector, visible: Boolean) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(150), label = "panelChevron")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(18.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = OsdTextSecondary,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer { this.alpha = alpha }
        )
    }
}

/** Eine Zeile im Stream-Block des Qualitäts-Panels: Bezeichnung links (feste Spalte), Wert rechts. */
@Composable
private fun StreamInfoRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            text = label,
            color = OsdTextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.width(88.dp)
        )
        Text(
            text = value,
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun TrackOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    supported: Boolean,
    badgeLabel: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    // PLAY-007.4 / TV OS Deck (2026-12-07): Fokus wie jede Pille – weiße Fläche, dunkle Schrift
    val pillBg = DeckButtonColors.Focused
    val pillInk = DeckButtonColors.OnFocused

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) pillBg else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                enabled = supported,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = when {
                    focused -> pillInk
                    supported -> Color.White.copy(alpha = 0.90f)
                    else -> Color.White.copy(alpha = 0.42f)
                },
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = when {
                        focused -> pillInk.copy(alpha = 0.82f)
                        supported -> OsdTextSecondary
                        else -> OsdTextSecondary.copy(alpha = 0.6f)
                    },
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val radioAccent = if (focused) pillInk else CinemaColors.CrimsonBright
        val radioStroke = when {
            selected -> radioAccent
            focused -> pillInk.copy(alpha = 0.62f)
            else -> Color.White.copy(alpha = 0.36f)
        }
        Box(
            modifier = Modifier
                .size(19.dp)
                .clip(CircleShape)
                .border(if (selected) 2.dp else 1.5.dp, radioStroke, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(radioAccent)
                )
            }
        }
    }
}

@TvPreview
@Composable
private fun TrackSelectionPanelPreview() {
    PlexCinemaTheme {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A090F))) {
            Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                TrackSelectionPanel(
                    panelType = TrackPanelType.AUDIO,
                    audioTracks = listOf(
                        AudioTrackOption("a1", 0, 0, "Deutsch", "Dolby Digital Plus", "5.1", null, isSelected = true, isSupported = true),
                        AudioTrackOption("a2", 0, 1, "Englisch", "Dolby Atmos (DD+)", "5.1", "Original", isSelected = false, isSupported = true),
                        AudioTrackOption("a3", 0, 2, "Englisch", "DTS", "5.1", null, isSelected = false, isSupported = false)
                    ),
                    subtitleTracks = emptyList(),
                    subtitlesDisabled = true,
                    onSelectAudio = {},
                    onSelectSubtitle = {},
                    onClose = {}
                )
            }
        }
    }
}
