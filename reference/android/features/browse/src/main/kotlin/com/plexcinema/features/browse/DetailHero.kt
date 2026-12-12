package com.plexcinema.features.browse

import com.plexcinema.core.common.AppText
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.res.stringResource
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.components.VelvetSeenIndicatorOverlay
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.core.designsystem.components.CinemaArtworkImage
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.components.PlexflixBrandMark
import com.plexcinema.core.designsystem.components.CinemaPillButton
import com.plexcinema.core.designsystem.components.PlexTitleLogoOrText
import com.plexcinema.core.designsystem.components.resolveBackdropRes
import com.plexcinema.core.designsystem.components.resolvePosterRes
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.PlexTrailer
import com.plexcinema.domain.usecase.TitleLogoState
import kotlinx.coroutines.coroutineScope

@Composable
internal fun DetailHeroSection(
    item: MediaItem,
    kicker: String,
    primaryCta: String,
    onPlayPreview: () -> Unit,
    onPrimaryLongPress: (() -> Unit)? = null,
    logoState: TitleLogoState = if (!item.logoUrl.isNullOrBlank()) TitleLogoState.Available(item.logoUrl!!) else TitleLogoState.Unavailable,
    trailer: PlexTrailer? = null,
    trailerLoading: Boolean = false,
    trailerUnavailable: Boolean = false,
    trailerError: String? = null,
    onPlayTrailer: (PlexTrailer) -> Unit = {},
    onBack: () -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState? = null
) {
    val backdropRes = remember(item.backdropKey) { resolveBackdropRes(item.backdropKey) }
    val posterRes = remember(item.posterKey) { resolvePosterRes(item.posterKey) }
    val metadata = remember(item.id) {
        buildList {
            item.year?.let { add(it.toString()) }
            item.runtimeMinutes?.let { add(AppText.pick("$it Min", "$it min")) }
            item.genre?.let { add(it) }
            addAll(item.badges)
        }.joinToString(" · ")
    }

    val obsidian = CinemaColors.Obsidian
    val coroutineScope = rememberCoroutineScope()
    val heroHeight = LocalConfiguration.current.screenHeightDp.dp * 0.85f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
            .background(obsidian)
    ) {
        CinemaArtworkImage(
            url = item.backdropUrl ?: item.posterUrl,
            fallbackKey = item.backdropKey,
            isBackdrop = true,
            contentDescription = item.title,
            accentColorHex = item.accentColorHex,
            alignment = Alignment.CenterEnd,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val leftScrim = Brush.horizontalGradient(
                        0.0f to obsidian.copy(alpha = 0.97f),
                        0.36f to obsidian.copy(alpha = 0.86f),
                        0.66f to obsidian.copy(alpha = 0.42f),
                        0.95f to obsidian.copy(alpha = 0.25f)
                    )
                    val verticalScrim = Brush.verticalGradient(
                        0.0f to obsidian.copy(alpha = 0.36f),
                        0.60f to obsidian.copy(alpha = 0.55f),
                        1.0f to obsidian
                    )
                    onDrawBehind {
                        drawRect(leftScrim)
                        drawRect(verticalScrim)
                    }
                }
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 36.dp, vertical = 22.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 28.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlexflixBrandMark(modifier = Modifier.height(13.dp))
                    Text(
                        text = kicker,
                        color = CinemaColors.TextSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                PlexTitleLogoOrText(
                    title = item.title,
                    logoUrl = item.logoUrl,
                    logoState = logoState,
                    maxWidth = 420.dp,
                    minHeight = 36.dp,
                    maxHeight = 84.dp,
                    fallbackStyle = CinemaTheme.typography.heroTitle.copy(
                        color = CinemaColors.TextPrimary,
                        fontSize = 32.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                )
                if (metadata.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = metadata,
                        color = CinemaColors.TextPrimary.copy(alpha = 0.88f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = item.overview,
                    color = CinemaColors.TextMuted,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(16.dp))
                val ctaFocusRequester = remember(item.id) { FocusRequester() }
                LaunchedEffect(item.id) {
                    runCatching { ctaFocusRequester.requestFocus() }
                    listState?.scrollToItem(0)
                }
                var detailTopFocusTick by remember(item.id) { mutableIntStateOf(0) }
                LaunchedEffect(detailTopFocusTick) {
                    if (detailTopFocusTick > 0 && listState != null &&
                        (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
                    ) {
                        listState.animateScrollToItem(0, 0)
                    }
                }
                val detailTopFocusModifier = Modifier.onFocusChanged { focusState ->
                    if (focusState.hasFocus) {
                        detailTopFocusTick++
                    }
                }
                @OptIn(ExperimentalFoundationApi::class)
                val zeroBringIntoViewSpec = remember {
                    object : BringIntoViewSpec {
                        override fun calculateScrollDistance(
                            offset: Float,
                            size: Float,
                            containerSize: Float
                        ): Float = 0f
                    }
                }
                @OptIn(ExperimentalFoundationApi::class)
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalBringIntoViewSpec provides zeroBringIntoViewSpec
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CinemaPillButton(
                            label = primaryCta,
                            primary = true,
                            leadingIcon = Icons.Rounded.PlayArrow,
                            onClick = onPlayPreview,
                            onLongPress = onPrimaryLongPress,
                            modifier = detailTopFocusModifier.focusRequester(ctaFocusRequester)
                        )
                        if (trailer != null) {
                            CinemaPillButton(
                                label = stringResource(DesignR.string.action_watch_trailer),
                                primary = false,
                                leadingIcon = Icons.Rounded.PlayArrow,
                                modifier = detailTopFocusModifier,
                                onClick = { onPlayTrailer(trailer) }
                            )
                        }
                    }
                }
                if (!trailerError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = trailerError,
                        color = Color(0xFFFCA5A5),
                        fontSize = 12.sp
                    )
                }
            }

            if (!item.posterUrl.isNullOrBlank() || posterRes != null) {
                Box(
                    modifier = Modifier
                        .width(156.dp)
                        .height(232.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                ) {
                    CinemaArtworkImage(
                        url = item.posterUrl,
                        fallbackKey = item.posterKey,
                        isBackdrop = false,
                        contentDescription = item.title,
                        accentColorHex = item.accentColorHex,
                        modifier = Modifier.fillMaxSize()
                    )
                    VelvetSeenIndicatorOverlay(item = item)
                }
            }
        }
    }
}
