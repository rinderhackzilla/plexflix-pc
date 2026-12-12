package com.plexcinema.features.browse

import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.text.style.TextOverflow
import com.plexcinema.core.common.AppText
import com.plexcinema.core.designsystem.components.DeckButtonColors
import com.plexcinema.core.designsystem.theme.CinemaTheme
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import com.plexcinema.core.designsystem.components.focusRing
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.plexcinema.core.designsystem.R as DesignR
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.domain.usecase.AlphabetBucket
import com.plexcinema.domain.usecase.LibrarySortMode
import com.plexcinema.domain.usecase.LibraryTypeFilter

/**
 * Control bar of the library browse page (Joe 2026-12-08): Deck pills like every other button row.
 * Genre and sort each open a dropdown menu below their pill (only one at a time); it overlays the grid, holds the
 * focus until a choice (OK) or BACK, and closing returns the focus to its pill. The title count sits at the right.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun LibraryControlsBar(
    showTypeFilters: Boolean,
    typeFilter: LibraryTypeFilter,
    onSelectTypeFilter: (LibraryTypeFilter) -> Unit,
    unwatchedOnly: Boolean,
    onToggleUnwatched: () -> Unit,
    genres: List<String> = emptyList(),
    genre: String? = null,
    onSelectGenre: (String?) -> Unit = {},
    genreExpanded: Boolean = false,
    onToggleGenreExpanded: () -> Unit = {},
    sortMode: LibrarySortMode,
    onSelectSortMode: (LibrarySortMode) -> Unit,
    sortExpanded: Boolean,
    onToggleSortExpanded: () -> Unit,
    totalFilteredCount: Int,
    firstControlFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester? = null,
    downToGridFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    val sortTriggerFocus = remember { FocusRequester() }
    val genreTriggerFocus = remember { FocusRequester() }
    val selectedChoiceFocus = remember { FocusRequester() }
    ReturnFocusOnCollapse(sortExpanded, sortTriggerFocus, selectedChoiceFocus)
    ReturnFocusOnCollapse(genreExpanded, genreTriggerFocus, selectedChoiceFocus)
    val barNav = Modifier.focusProperties {
        if (upFocusRequester != null) up = upFocusRequester
        if (downToGridFocusRequester != null) down = downToGridFocusRequester
    }

    // A plain row (no scrolling container): the dropdowns draw outside it and must not be clipped.
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 6.dp), // room for the focus ring
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showTypeFilters) {
            LibraryTypeFilter.entries.forEach { filter ->
                LibraryCompactPill(
                    label = filter.label,
                    selected = typeFilter == filter,
                    modifier = Modifier
                        .then(if (filter == LibraryTypeFilter.ALL) Modifier.focusRequester(firstControlFocusRequester) else Modifier)
                        .then(barNav),
                    onClick = { onSelectTypeFilter(filter) }
                )
            }
        }
        if (genres.isNotEmpty()) Box {
            LibraryCompactPill(
                label = "Genre: " + (genre ?: AppText.pick("Alle", "All")),
                trailingIcon = if (genreExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                selected = genre != null || genreExpanded,
                modifier = Modifier
                    .then(if (!showTypeFilters) Modifier.focusRequester(firstControlFocusRequester) else Modifier)
                    .focusRequester(genreTriggerFocus)
                    .then(barNav),
                onClick = onToggleGenreExpanded
            )
            if (genreExpanded) {
                LibraryDropdown(
                    options = listOf(AppText.pick("Alle Genres", "All genres")) + genres,
                    selectedIndex = genres.indexOf(genre) + 1,
                    selectedFocus = selectedChoiceFocus,
                    onSelect = { index -> onSelectGenre(if (index == 0) null else genres[index - 1]) }
                )
            }
        }
        LibraryCompactPill(
            label = stringResource(DesignR.string.library_filter_unwatched),
            selected = unwatchedOnly,
            modifier = Modifier
                .then(if (!showTypeFilters && genres.isEmpty()) Modifier.focusRequester(firstControlFocusRequester) else Modifier)
                .then(barNav),
            onClick = onToggleUnwatched
        )
        Box {
            LibraryCompactPill(
                label = AppText.pick("Sortierung: ", "Sort: ") + sortMode.label,
                icon = Icons.AutoMirrored.Rounded.Sort,
                trailingIcon = if (sortExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                selected = sortExpanded,
                // Last control of the bar: RIGHT goes nowhere instead of losing the focus.
                modifier = Modifier.focusRequester(sortTriggerFocus).then(barNav).focusProperties { right = FocusRequester.Cancel },
                onClick = onToggleSortExpanded
            )
            if (sortExpanded) {
                LibraryDropdown(
                    options = LibrarySortMode.entries.map { it.label },
                    selectedIndex = LibrarySortMode.entries.indexOf(sortMode),
                    selectedFocus = selectedChoiceFocus,
                    onSelect = { index -> onSelectSortMode(LibrarySortMode.entries[index]) }
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            // Digit grouping of the app language: „1.419 Titel“, "1,419 titles".
            text = java.text.NumberFormat.getIntegerInstance(if (AppText.english) java.util.Locale.US else java.util.Locale.GERMANY)
                .format(totalFilteredCount).let { AppText.pick("$it Titel", "$it titles") },
            color = CinemaColors.TextMuted,
            style = CinemaTheme.typography.meta
        )
    }
}

/**
 * Dropdown menu under a control pill: a glass panel over the grid, rows with the sidebar's focus pill and a check
 * on the current choice. It is laid out with zero size (the bar keeps its height) and drawn 8 dp below the pill.
 * The focus stays inside (LEFT/RIGHT and the ends do nothing) until OK picks a row or BACK closes it.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun LibraryDropdown(
    options: List<String>,
    selectedIndex: Int,
    selectedFocus: FocusRequester,
    onSelect: (Int) -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .layout { measurable, _ ->
                val panel = measurable.measure(androidx.compose.ui.unit.Constraints())
                layout(0, 0) { panel.place(0, 44.dp.roundToPx()) }
            }
            .width(260.dp)
            .heightIn(max = 340.dp)
            .shadow(24.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(CinemaTheme.colors.surfaceElevated.copy(alpha = .97f))
            .border(1.dp, DeckButtonColors.Hairline, shape)
            .verticalScroll(rememberScrollState())
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        options.forEachIndexed { index, label ->
            LibraryDropdownRow(
                label = label,
                selected = index == selectedIndex,
                modifier = Modifier
                    .then(if (index == selectedIndex.coerceAtLeast(0)) Modifier.focusRequester(selectedFocus) else Modifier)
                    .focusProperties {
                        left = FocusRequester.Cancel
                        right = FocusRequester.Cancel
                        if (index == 0) up = FocusRequester.Cancel
                        if (index == options.lastIndex) down = FocusRequester.Cancel
                    },
                onClick = { onSelect(index) }
            )
        }
    }
}

@Composable
private fun LibraryDropdownRow(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val ink = DeckButtonColors.content(focused)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(shape)
            .background(if (focused) DeckButtonColors.Focused else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            color = if (focused || selected) ink else ink.copy(alpha = .78f),
            style = CinemaTheme.typography.button,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
    }
}

/** Opening a dropdown focuses its current choice; closing it returns the focus to its pill. */
@Composable
private fun ReturnFocusOnCollapse(expanded: Boolean, trigger: FocusRequester, firstChoice: FocusRequester) {
    var wasExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (wasExpanded && !expanded) {
            runCatching { trigger.requestFocus() }
        } else if (!wasExpanded && expanded) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { firstChoice.requestFocus() }
        }
        wasExpanded = expanded
    }
}

@Composable
internal fun VerticalAlphabetRail(
    buckets: List<AlphabetBucket>,
    activeLetter: String?,
    onJumpToBucket: (AlphabetBucket) -> Unit,
    railFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester? = null,
    leftFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    if (buckets.isEmpty()) return

    val listState = rememberLazyListState()
    val activeIdx = remember(buckets, activeLetter) {
        buckets.indexOfFirst { it.letter == activeLetter }.coerceAtLeast(0)
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx in buckets.indices) {
            listState.animateScrollToItem((activeIdx - 4).coerceAtLeast(0))
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .width(34.dp)
            .fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        itemsIndexed(buckets, key = { _, b -> "alpha_${b.letter}" }) { index, bucket ->
            val isCurrent = activeLetter == bucket.letter
            val attachFocus = index == activeIdx
            AlphabetRailLetter(
                letter = bucket.letter,
                isCurrent = isCurrent,
                modifier = Modifier
                    .then(if (attachFocus) Modifier.focusRequester(railFocusRequester) else Modifier)
                    .focusProperties {
                        // LEFT is a plain focus move into the grid (no jump to the letter's first title).
                        if (index == 0 && upFocusRequester != null) up = upFocusRequester
                        if (leftFocusRequester != null) left = leftFocusRequester
                    },
                // Joe 2026-12-08: moving through the letters does not scroll the titles; only OK jumps.
                onClick = { onJumpToBucket(bucket) }
            )
        }
    }
}

/**
 * Deck pill of the library controls: graphite at rest, the theme's focus fill with the focus ring in focus,
 * a lighter glass when its filter is active (like the selected season pill). Same type as every button.
 */
@Composable
private fun LibraryCompactPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    val bg = when {
        focused -> DeckButtonColors.Focused
        selected -> Color.White.copy(alpha = 0.17f)
        else -> DeckButtonColors.Rest
    }
    val ink = DeckButtonColors.content(focused)

    Row(
        modifier = modifier
            .height(36.dp)
            .focusRing(visible = focused, color = CinemaColors.FocusRing, shape = shape)
            .clip(shape)
            .background(bg)
            .border(BorderStroke(1.dp, if (focused) Color.Transparent else DeckButtonColors.Hairline), shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(start = if (icon != null) 14.dp else 16.dp, end = if (trailingIcon != null) 12.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
        Text(text = label, color = ink, style = CinemaTheme.typography.button, maxLines = 1)
        if (trailingIcon != null) Icon(trailingIcon, contentDescription = null, tint = ink.copy(alpha = ink.alpha * .7f), modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun AlphabetRailLetter(
    letter: String,
    isCurrent: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val textColor = when {
        focused -> Color.White
        isCurrent -> CinemaColors.Crimson
        else -> CinemaColors.TextMuted.copy(alpha = 0.65f)
    }

    Box(
        modifier = modifier
            .width(30.dp)
            .height(22.dp)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = letter,
            color = textColor,
            fontSize = when {
                focused -> 15.sp
                isCurrent -> 13.sp
                else -> 11.5.sp
            },
            fontWeight = when {
                focused -> FontWeight.ExtraBold
                isCurrent -> FontWeight.Bold
                else -> FontWeight.Medium
            }
        )
    }
}
