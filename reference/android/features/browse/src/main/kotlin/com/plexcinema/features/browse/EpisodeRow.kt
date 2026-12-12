package com.plexcinema.features.browse

import com.plexcinema.core.designsystem.components.focusRing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.components.CinemaArtworkImage
import com.plexcinema.core.designsystem.components.tvLongPressAction
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.domain.artwork.ArtworkPalette
import com.plexcinema.domain.model.Episode
import com.plexcinema.domain.model.EpisodeState
import com.plexcinema.domain.model.codeLine
import com.plexcinema.domain.model.detailState
import com.plexcinema.domain.model.durationLabel

/** Episode row geometry (design 10.6). */
internal object EpisodeRowGeometry {
    val Height = 123.5.dp
    val Gap = 4.dp
    val Padding = 10.dp
    val ImageWidth = 184.dp
    val ImageHeight = 103.5.dp
}

/**
 * Episode row (design 10.4/10.5): no surface at rest; focused, the whole row gets `env-accent` 80 %,
 * radius 14, a 2 dp `focus` contour and 1 dp `env-velvet` inside. The image comes only from the episode's
 * own still; without one a velvet surface shows the episode number, never the series poster or backdrop.
 */
@Composable
internal fun EpisodeRowCard(
    episode: Episode,
    seasonNumber: Int,
    room: ArtworkPalette?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: (() -> Unit)? = null,
    onFocused: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val accent = room?.let { Color(it.accent) } ?: CinemaColors.SurfaceElevated
    val velvet = room?.let { Color(it.velvet) } ?: CinemaColors.Obsidian
    val shape = RoundedCornerShape(14.dp)
    val state = episode.detailState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(EpisodeRowGeometry.Height)
            .focusRing(visible = focused, color = CinemaColors.FocusRing, shape = shape)
            .clip(shape)
            .then(
                if (focused) {
                    Modifier
                        .background(accent.copy(alpha = .80f))
                        .border(1.dp, velvet, shape)
                        .padding(EpisodeRowGeometry.Padding)
                } else {
                    Modifier.padding(EpisodeRowGeometry.Padding)
                }
            )
            .tvLongPressAction(
                onClick = onClick,
                onLongPress = onLongPress,
                onFocusStateChanged = {
                    focused = it
                    if (it) onFocused()
                }
            ),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        EpisodeImage(episode, state, velvet)
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = "${episode.number}. ${episode.title}",
                    color = CinemaColors.TextPrimary,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                episode.durationLabel()?.let {
                    Text(text = it, color = CinemaColors.TextPrimary.copy(alpha = .70f), fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 12.dp))
                }
            }
            Text(
                text = episode.codeLine(seasonNumber),
                color = CinemaColors.TextPrimary.copy(alpha = .70f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            episode.overview?.let {
                Text(
                    text = it,
                    color = CinemaColors.TextPrimary.copy(alpha = .78f),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 560.dp)
                )
            }
        }
    }
}

@Composable
private fun EpisodeImage(episode: Episode, state: EpisodeState, velvet: Color) {
    Box(
        Modifier
            .size(width = EpisodeRowGeometry.ImageWidth, height = EpisodeRowGeometry.ImageHeight)
            .clip(RoundedCornerShape(10.dp))
            .alpha(if (episode.availableInPlex) 1f else .45f)
    ) {
        val still = episode.artworkUrl?.takeIf { it.isNotBlank() }
        if (still != null) {
            // fallbackKey = null: no local placeholder art, so nothing but the episode's own still appears.
            CinemaArtworkImage(
                url = still,
                fallbackKey = null,
                isBackdrop = true,
                contentDescription = episode.title,
                // A still that fails to load leaves the velvet surface, never other artwork.
                accentColorHex = velvet.toArgb().toLong() and 0xFFFFFFFFL,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(Modifier.fillMaxSize().background(velvet), contentAlignment = Alignment.Center) {
                Text(
                    text = episode.number.toString(),
                    style = CinemaTheme.typography.heroTitle.copy(fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
                    color = CinemaColors.TextPrimary.copy(alpha = .72f)
                )
            }
        }
        if (state == EpisodeState.WATCHED) {
            // UX-010 watched indicator: 20 dp square, radius 5, env-velvet 86 %, check in `available`.
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(velvet.copy(alpha = .86f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = CinemaColors.AvailableGreen, modifier = Modifier.size(14.dp))
            }
        }
        if (state == EpisodeState.STARTED) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = .30f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(episode.progressPercent / 100f).background(CinemaColors.FocusRing))
            }
        }
    }
}
