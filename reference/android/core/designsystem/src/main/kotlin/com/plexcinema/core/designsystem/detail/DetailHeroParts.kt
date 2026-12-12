package com.plexcinema.core.designsystem.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.components.CinemaArtworkImage
import com.plexcinema.core.designsystem.components.PlexTitleLogoOrText
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.domain.artwork.ArtworkPalette
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.Synopsis
import com.plexcinema.domain.usecase.TitleLogoState

// Stateless parts of the detail hero, moved unchanged from :features:browse (M5 SE2a) so Discover can share them.

/** Movie detail geometry (design 10.2/10.6), in dp at 960 x 540. */
object MovieDetailGeometry {
    val Stage = 480.dp
    val Hero = 448.dp
    val ActionsBottom = 412.dp
    val Margin = 44.dp
    val AnchorBand = 84.dp
    val RowTop = 82.dp
    val CastPortrait = 84.dp
    val SimilarPoster = 122.dp
}

/** Titles longer than this start in `hero-title` instead of `detail-title` (two lines max either way). */
private const val LONG_TITLE_CHARS = 28

/** Level 3 (design 10.9): only a poster. It colors the room but is shown as a poster, never stretched. */
@Composable
fun BoxScope.PosterOnlyArtwork(item: MediaItem) {
    if (!item.backdropUrl.isNullOrBlank() || item.posterUrl.isNullOrBlank()) return
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .padding(top = 52.dp, end = MovieDetailGeometry.Margin)
            .size(width = 212.dp, height = 318.dp)
            .shadow(24.dp, RoundedCornerShape(12.dp), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(12.dp))
    ) {
        CinemaArtworkImage(
            url = item.posterUrl,
            fallbackKey = null,
            isBackdrop = false,
            contentDescription = item.title,
            accentColorHex = item.accentColorHex,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** `detail-title` (Manrope 40/46, 600, TV OS Deck), long titles 34/40; two lines max either way. */
@Composable
fun detailTitleStyle(title: String): TextStyle {
    val long = title.length > LONG_TITLE_CHARS
    return CinemaTheme.typography.heroTitle.copy(
        color = CinemaColors.TextPrimary,
        fontSize = if (long) 34.sp else 40.sp,
        lineHeight = if (long) 40.sp else 46.sp,
        fontWeight = FontWeight.SemiBold
    )
}

val TITLE_MAX_WIDTH = 370.dp
private val SYNOPSIS_MAX_WIDTH = 380.dp

/**
 * Synopsis directly above the actions (design version 3, section 11): Inter 15/23, up to 380 dp,
 * 3 lines (2 under a two-line text title), longer texts end with „…“. Not focusable, no scrolling;
 * without a synopsis it drops out and the actions stay at 412 dp.
 */
@Composable
fun SynopsisText(item: MediaItem, titleIsLogo: Boolean, titleStyle: TextStyle) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = CinemaTheme.typography.body.copy(
        color = CinemaColors.TextPrimary.copy(alpha = .78f),
        fontSize = 15.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.Normal
    )
    val synopsis = remember(item.overview, item.title, titleIsLogo, titleStyle, density) {
        val titleLines = if (titleIsLogo) 1 else measurer.measure(
            item.title, titleStyle, constraints = Constraints(maxWidth = with(density) { TITLE_MAX_WIDTH.roundToPx() })
        ).lineCount
        val maxLines = Synopsis.maxLines(titleIsLogo, titleLines)
        val width = with(density) { SYNOPSIS_MAX_WIDTH.roundToPx() }
        Synopsis.fit(item.overview) { candidate ->
            measurer.measure(candidate, style, constraints = Constraints(maxWidth = width)).lineCount <= maxLines
        }?.let { it to maxLines }
    } ?: return
    Text(
        text = synopsis.first,
        style = style,
        maxLines = synopsis.second,
        overflow = TextOverflow.Clip,
        modifier = Modifier.widthIn(max = SYNOPSIS_MAX_WIDTH)
    )
}

@Composable
fun MetaLine(techChips: List<String>, facts: List<String>, rating: String?) {
    if (techChips.isEmpty() && facts.isEmpty() && rating == null) return
    Row(
        modifier = Modifier.widthIn(max = 540.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (facts.isNotEmpty()) {
            Text(
                text = facts.joinToString(" · "),
                color = CinemaColors.TextPrimary.copy(alpha = .86f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        rating?.let { rating ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Star, contentDescription = null, tint = CinemaColors.TextMuted, modifier = Modifier.size(14.dp))
                Text(
                    text = rating,
                    color = CinemaColors.TextPrimary.copy(alpha = .86f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }
        // Joe 2026-12-07: Reihenfolge Jahr · Laufzeit · Genres · Rating, danach Auflösung und Ton als Pillen.
        techChips.forEach { chip ->
            Text(
                text = chip,
                color = CinemaColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier
                    .border(1.dp, Color.White.copy(alpha = .32f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            )
        }
    }
}

/** Title anchor (design 10.2): appears once the actions left the screen; never focusable. */
@Composable
fun MovieTitleAnchor(item: MediaItem, logoState: TitleLogoState, facts: List<String>, room: ArtworkPalette?) {
    val base = room?.let { Color(it.base) } ?: CinemaColors.Obsidian
    Box(
        Modifier
            .fillMaxWidth()
            .height(MovieDetailGeometry.AnchorBand)
            .background(base.copy(alpha = .94f))
    ) {
        Row(
            modifier = Modifier.padding(start = MovieDetailGeometry.Margin, top = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlexTitleLogoOrText(
                title = item.title,
                logoUrl = item.logoUrl,
                logoState = logoState,
                maxWidth = 220.dp,
                minHeight = 30.dp,
                maxHeight = 30.dp,
                fallbackStyle = CinemaTheme.typography.sectionTitle.copy(color = CinemaColors.TextPrimary, fontSize = 18.sp, lineHeight = 24.sp)
            )
            val short = facts.take(2).joinToString(" · ")
            if (short.isNotEmpty()) {
                Text(text = short, color = CinemaColors.TextPrimary.copy(alpha = .78f), fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}
