package com.plexcinema.core.designsystem.detail

import com.plexcinema.core.designsystem.components.focusRing
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.components.CinemaArtworkImage
import com.plexcinema.core.designsystem.components.CinemaMediaRow
import com.plexcinema.core.designsystem.components.CinemaPosterGeometry
import com.plexcinema.core.designsystem.navigation.ContextualMenuRequest
import com.plexcinema.core.designsystem.navigation.LocalContextualMenuLauncher
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.domain.model.CastMember
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.usecase.ContextualActionMenuPolicy
import com.plexcinema.domain.usecase.DiscoverItem

// Detail rows (cast, similar titles, row wrapper), moved unchanged from :features:browse (M5 SE2a).

/** One lower row: default horizontal scrolling, UP from the first row always to the primary action. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DetailRow(
    rowBringSpec: BringIntoViewSpec,
    isFirst: Boolean,
    onUp: () -> Unit,
    onEnter: () -> Unit,
    content: @Composable () -> Unit
) {
    var hadFocus by remember { mutableStateOf(false) }
    Box(
        Modifier
            .padding(bottom = 28.dp)
            .onFocusChanged {
                if (it.hasFocus && !hadFocus) onEnter()
                hadFocus = it.hasFocus
            }
            .onPreviewKeyEvent { event ->
                if (isFirst && event.key == Key.DirectionUp && event.type == KeyEventType.KeyDown) {
                    onUp()
                    true
                } else {
                    false
                }
            }
    ) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides rowBringSpec, content = content)
    }
}

@Composable
fun CastPortraitRow(
    castMembers: List<CastMember>,
    onMemberClick: (CastMember) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    restoreIndex: Int? = null,
    restoreFocusRequester: FocusRequester? = null,
    portraitSize: Dp? = null
) {
    if (portraitSize != null) {
        RoundCastRow(castMembers, onMemberClick, listState, restoreIndex, restoreFocusRequester, portraitSize)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(DesignR.string.detail_cast_heading),
            color = CinemaColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp,
            modifier = Modifier.padding(horizontal = MovieDetailGeometry.Margin)
        )
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = MovieDetailGeometry.Margin),
            horizontalArrangement = Arrangement.spacedBy(CinemaTheme.spacing.cardGap)
        ) {
            itemsIndexed(
                items = castMembers,
                key = { _, member -> "${member.name}_${member.character.orEmpty()}" }
            ) { index, member ->
                var focused by remember { mutableStateOf(false) }
                val initials = remember(member.name) {
                    member.name.trim().split(Regex("\\s+"))
                        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                        .take(2)
                        .joinToString("")
                        .ifEmpty { "?" }
                }
                Column(
                    modifier = Modifier
                        .then(if (restoreIndex == index && restoreFocusRequester != null) Modifier.focusRequester(restoreFocusRequester) else Modifier)
                        .width(124.dp)
                        .focusRing(visible = focused, color = CinemaColors.FocusRing, shape = RoundedCornerShape(10.dp))
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (focused) CinemaColors.SurfaceElevated else CinemaColors.SurfaceDark)
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                        .onFocusChanged { focused = it.isFocused }
                        .focusable()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onMemberClick(member) }
                        )
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(144.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CinemaColors.Obsidian),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = initials,
                            color = CinemaColors.TextMuted,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (!member.profileUrl.isNullOrBlank()) {
                            CinemaArtworkImage(
                                url = member.profileUrl,
                                fallbackKey = null,
                                isBackdrop = false,
                                contentDescription = member.name,
                                accentColorHex = 0xFF1C1924,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Text(
                        text = member.name,
                        color = CinemaColors.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!member.character.isNullOrBlank()) {
                        Text(
                            text = member.character.orEmpty(),
                            color = CinemaColors.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** M5 movie detail (design 10.3): round portraits, 104 dp cards, name and role centered in one line. */
@Composable
private fun RoundCastRow(
    castMembers: List<CastMember>,
    onMemberClick: (CastMember) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
    restoreIndex: Int?,
    restoreFocusRequester: FocusRequester?,
    portraitSize: Dp
) {
    Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Text(
            text = stringResource(DesignR.string.detail_cast_title),
            style = CinemaTheme.typography.sectionTitle,
            modifier = Modifier.padding(horizontal = 44.dp)
        )
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 44.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(
                items = castMembers,
                key = { _, member -> "${member.name}_${member.character.orEmpty()}" }
            ) { index, member ->
                var focused by remember { mutableStateOf(false) }
                val initials = remember(member.name) {
                    member.name.trim().split(Regex("\\s+"))
                        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                        .take(2)
                        .joinToString("")
                        .ifEmpty { "?" }
                }
                Column(
                    modifier = Modifier
                        .then(if (restoreIndex == index && restoreFocusRequester != null) Modifier.focusRequester(restoreFocusRequester) else Modifier)
                        .width(104.dp)
                        .onFocusChanged { focused = it.isFocused }
                        .focusable()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onMemberClick(member) }
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(portraitSize)
                            .graphicsLayer {
                                val scale = if (focused) 1.04f else 1f
                                scaleX = scale
                                scaleY = scale
                            }
                            .focusRing(visible = focused, color = CinemaColors.FocusRing, shape = CircleShape)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = initials, color = CinemaColors.TextMuted, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        if (!member.profileUrl.isNullOrBlank()) {
                            CinemaArtworkImage(
                                url = member.profileUrl,
                                fallbackKey = null,
                                isBackdrop = false,
                                contentDescription = member.name,
                                accentColorHex = 0xFF1C1924,
                                modifier = Modifier.fillMaxSize().clip(CircleShape)
                            )
                        }
                    }
                    Text(
                        text = member.name,
                        color = CinemaColors.TextPrimary,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    if (!member.character.isNullOrBlank()) {
                        Text(
                            text = member.character.orEmpty(),
                            color = CinemaColors.TextMuted,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SimilarContentRow(
    title: String,
    items: List<DiscoverItem>,
    loading: Boolean,
    onOpenPlexItem: (MediaItem) -> Unit,
    /**
     * Titles outside Plex. Null until the Seerr detail route exists (SE2): then OK on such a card does
     * nothing instead of opening a dialog without function (M5 AP4, section 4).
     */
    onOpenRemoteInfo: ((DiscoverItem) -> Unit)?,
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    restoreIndex: Int? = null,
    restoreFocusRequester: FocusRequester? = null,
    startPadding: Dp = MovieDetailGeometry.Margin,
    posterWidth: Dp = CinemaPosterGeometry.POSTER_CARD_WIDTH
) {
    if (items.isEmpty()) {
        if (loading) {
            Text(
                text = stringResource(DesignR.string.detail_similar_loading),
                color = CinemaColors.TextMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = MovieDetailGeometry.Margin, vertical = 6.dp)
            )
        }
        return
    }
    val byId = remember(items) { items.associateBy { it.item.id } }
    val contextMenuLauncher = LocalContextualMenuLauncher.current
    CinemaMediaRow(
        title = title,
        items = items.map { it.item },
        showAvailability = true,
        listState = listState,
        restoreItemIndex = restoreIndex,
        restoreItemFocusRequester = restoreFocusRequester,
        startPadding = startPadding,
        cardWidth = posterWidth,
        onItemClick = { clicked ->
            val match = byId[clicked.id] ?: return@CinemaMediaRow
            if (match.availableInPlex) {
                onOpenPlexItem(match.item)
            } else {
                onOpenRemoteInfo?.invoke(match)
            }
        },
        onItemLongPress = { pressed ->
            val match = byId[pressed.id] ?: return@CinemaMediaRow
            if (match.availableInPlex) {
                contextMenuLauncher(
                    ContextualMenuRequest(
                        target = ContextualActionMenuPolicy.targetFromMediaItem(match.item, availableInPlex = true)
                    )
                )
            }
        }
    )
}

