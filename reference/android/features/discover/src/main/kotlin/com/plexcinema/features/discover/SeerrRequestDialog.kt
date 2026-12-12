package com.plexcinema.features.discover

import com.plexcinema.core.designsystem.components.focusRing
import com.plexcinema.core.designsystem.components.ExitConfirmationDialog
import com.plexcinema.core.designsystem.components.requestsStatusColor
import com.plexcinema.core.designsystem.components.requestsStatusLabelRes
import com.plexcinema.domain.usecase.RequestsStatusPolicy
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.components.CinemaFocusButton
import com.plexcinema.core.designsystem.navigation.requestFocusSafely
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.SeerrSeasonSelectionPolicy
import com.plexcinema.domain.model.SeerrTvSeason

sealed interface SeerrTvSeasonsUiState {
    data object Idle : SeerrTvSeasonsUiState
    data class Loading(val tmdbId: Long) : SeerrTvSeasonsUiState
    data class Loaded(val tmdbId: Long, val seasons: List<SeerrTvSeason>) : SeerrTvSeasonsUiState
    data class Error(val tmdbId: Long, val message: String) : SeerrTvSeasonsUiState
}

/**
 * Einheitlicher Velvet-Gallery-Anfragedialog für Seerr-Filme und Seerr-Serien (SEARCH-004.1).
 *
 * - Filme: direkte 2-stufige Bestätigung („Film anfragen“ → „Jetzt anfragen“).
 * - Serien: echte Staffelauswahl aus Seerr (`GET /api/v1/tv/{tmdbId}`), Einzel-/Mehrfachauswahl,
 *   „Alle Staffeln“, klare Kennzeichnung bereits angefragter/verfügbarer Staffeln & Specials (Staffel 0).
 * - Vollständig per Fire-TV-Fernbedienung bedienbar (D-Pad, OK, BACK).
 */
@Composable
internal fun SeerrRequestDialog(
    item: MediaItem,
    availableInPlex: Boolean,
    statusEyebrow: String,
    tvSeasonsState: SeerrTvSeasonsUiState,
    requestFeedback: SeerrRequestFeedback,
    onLoadTvSeasons: (Long) -> Unit,
    onRequestMovie: (MediaItem) -> Unit,
    onRequestTvSeasons: (MediaItem, List<Int>) -> Unit,
    onDismiss: () -> Unit
) {
    val isSeries = item.type == MediaType.SERIES
    val tmdbId = item.externalIds.tmdbId
    var selectedSeasons by remember(item.id) { mutableStateOf<Set<Int>>(emptySet()) }
    var awaitingConfirmation by remember(item.id) { mutableStateOf(false) }
    // Set once the series confirmation was closed; keeps the focus rule on „Anfragen (n)“ instead of
    // falling back to the initial rule (first season), which made OK uncheck a season.
    var returnToRequestAction by remember(item.id) { mutableStateOf(false) }
    var validationHint by remember(item.id) { mutableStateOf<String?>(null) }

    val primaryActionFocus = remember { FocusRequester() }
    val confirmActionFocus = remember { FocusRequester() }
    val firstSeasonFocus = remember { FocusRequester() }
    val retrySeasonsFocus = remember { FocusRequester() }
    val closeActionFocus = remember { FocusRequester() }

    val seasonsForItem = remember(tvSeasonsState, tmdbId) {
        (tvSeasonsState as? SeerrTvSeasonsUiState.Loaded)?.takeIf { it.tmdbId == tmdbId }?.seasons.orEmpty()
    }
    val selectableRegular = remember(seasonsForItem) {
        SeerrSeasonSelectionPolicy.selectableRegularSeasonNumbers(seasonsForItem)
    }
    val firstSelectableSeasonIndex = remember(seasonsForItem) {
        seasonsForItem.indexOfFirst { it.isSelectableForRequest }
    }
    val hasAnySelectableSeason = firstSelectableSeasonIndex >= 0
    val isSeasonsError = isSeries &&
        !availableInPlex &&
        item.plexRef == null &&
        tvSeasonsState is SeerrTvSeasonsUiState.Error &&
        tmdbId != null
    val isSubmitting = requestFeedback is SeerrRequestFeedback.Submitting &&
        requestFeedback.itemTitle == item.title
    val isSuccessForItem = requestFeedback is SeerrRequestFeedback.Success &&
        requestFeedback.itemTitle == item.title
    val errorForItem = (requestFeedback as? SeerrRequestFeedback.Error)
        ?.takeIf { it.itemTitle == item.title }
        ?.message

    val canRequestMovie = !isSeries &&
        !availableInPlex &&
        item.plexRef == null &&
        (tmdbId ?: 0L) > 0L &&
        item.availability.isRequestable

    // Bei Serien automatisch die verfügbaren Staffeln von Seerr laden
    LaunchedEffect(item.id, isSeries, tmdbId) {
        if (isSeries && tmdbId != null && tmdbId > 0L && !availableInPlex) {
            onLoadTvSeasons(tmdbId)
        }
    }

    // Nach erfolgreichem Serien-Request gewählte Staffeln bereinigen
    LaunchedEffect(seasonsForItem) {
        val stillSelectable = seasonsForItem.filter { it.isSelectableForRequest }.map { it.seasonNumber }.toSet()
        selectedSeasons = selectedSeasons.intersect(stillSelectable)
    }

    // Deterministischer Dialog-Fokus-Lifecycle (Phase 2):
    // Reagiert gezielt auf Zustandswechsel (Öffnen, Staffeln geladen, Bestätigung, Erfolg, Fehler),
    // aber NICHT auf einzelne Checkbox-Toggles (selectedSeasons), damit der Fokus stabil bleibt.
    val dialogFocusTarget = DiscoverFocusPolicy.resolveDialogActionFocus(
        isSeries = isSeries,
        canRequestMovie = canRequestMovie,
        hasAnySelectableSeason = hasAnySelectableSeason,
        isSeasonsError = isSeasonsError,
        awaitingConfirmation = awaitingConfirmation,
        isSubmitting = isSubmitting,
        isSuccess = isSuccessForItem,
        isError = !errorForItem.isNullOrBlank(),
        returnToRequestAction = returnToRequestAction
    )
    // BACK and „Abbrechen“ close the confirmation the same way; the selection stays.
    val closeConfirmation: () -> Unit = {
        awaitingConfirmation = false
        validationHint = null
        returnToRequestAction = true
    }
    // DOWN from the last season goes to „Anfragen (n)“ (geometrically „Schließen“ is nearer the row centre).
    val requestActionShown = isSeries && hasAnySelectableSeason && !isSubmitting && !isSuccessForItem &&
        !(isSeasonsError && tmdbId != null)
    LaunchedEffect(item.id, dialogFocusTarget, firstSelectableSeasonIndex, seasonsForItem.size) {
        // Series: the compact confirmation on top focuses itself („Abbrechen“).
        if (isSeries && awaitingConfirmation) return@LaunchedEffect
        val targetRequester = when (dialogFocusTarget) {
            SeerrDialogFocusTarget.CONFIRM_ACTION -> confirmActionFocus
            SeerrDialogFocusTarget.FIRST_SELECTABLE_SEASON -> firstSeasonFocus
            SeerrDialogFocusTarget.RETRY_SEASONS -> retrySeasonsFocus
            SeerrDialogFocusTarget.PRIMARY_ACTION -> primaryActionFocus
            SeerrDialogFocusTarget.CLOSE_ACTION -> closeActionFocus
        }
        val focused = requestFocusSafely(targetRequester)
        if (!focused && targetRequester !== closeActionFocus) {
            requestFocusSafely(closeActionFocus)
        }
    }

    val focusManager = LocalFocusManager.current
    BackHandler(enabled = true) {
        if (awaitingConfirmation) {
            closeConfirmation()
        } else {
            onDismiss()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.76f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.62f)
                .clip(RoundedCornerShape(14.dp))
                .background(CinemaColors.SurfaceElevated)
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                .padding(24.dp)
                // F3: the panel is one focus group; D-pad moves cannot leave it (e.g. UP to the search field
                // behind the overlay). Focus requests (Enter/Exit) still pass, e.g. to the series confirmation.
                // The panel moves focus itself and consumes the key, also at its edge, so that the app's LEFT
                // handler (MainActivity: LEFT without a focus move opens the sidebar) does not see it.
                .onKeyEvent { event ->
                    val direction = requestDialogDpadDirection(event.key) ?: return@onKeyEvent false
                    if (event.type == KeyEventType.KeyDown) focusManager.moveFocus(direction)
                    true
                }
                .focusProperties {
                    @OptIn(ExperimentalComposeUiApi::class)
                    exit = { direction -> if (requestDialogKeepsFocus(direction)) FocusRequester.Cancel else FocusRequester.Default }
                }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = buildString {
                    append(
                        stringResource(
                            if (isSeries) DesignR.string.media_type_series else DesignR.string.media_type_movie
                        )
                    )
                    append(" · ")
                    // E5 (OE-07): status word as delivered, never uppercased.
                    append(statusEyebrow)
                },
                style = com.plexcinema.core.designsystem.theme.CinemaTheme.typography.meta,
                color = CinemaColors.TextSecondary
            )
            Text(
                text = buildString {
                    append(item.title)
                    item.year?.let { append(" ($it)") }
                },
                color = CinemaColors.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (item.overview.isNotBlank() && !isSeries) {
                Text(
                    text = item.overview,
                    color = CinemaColors.TextMuted,
                    fontSize = 13.5.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Serien-Staffelauswahl
            if (isSeries && !availableInPlex && item.plexRef == null) {
                when (tvSeasonsState) {
                    is SeerrTvSeasonsUiState.Loading -> {
                        Text(
                            text = stringResource(DesignR.string.seerr_seasons_loading),
                            color = CinemaColors.TextMuted,
                            fontSize = 13.sp
                        )
                    }
                    is SeerrTvSeasonsUiState.Error -> {
                        Text(
                            text = tvSeasonsState.message,
                            color = CinemaColors.MissingCrimson,
                            fontSize = 13.sp
                        )
                    }
                    is SeerrTvSeasonsUiState.Loaded -> {
                        if (seasonsForItem.isEmpty()) {
                            Text(
                                text = stringResource(DesignR.string.seerr_seasons_empty),
                                color = CinemaColors.TextMuted,
                                fontSize = 13.sp
                            )
                        } else {
                            Text(
                                text = stringResource(DesignR.string.seerr_seasons_prompt),
                                color = CinemaColors.TextMuted,
                                fontSize = 12.5.sp
                            )
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 210.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                itemsIndexed(
                                    items = seasonsForItem,
                                    key = { _, s -> "season_${s.seasonNumber}" }
                                ) { idx, season ->
                                    val isSelected = season.seasonNumber in selectedSeasons
                                    SeerrSeasonRowItem(
                                        season = season,
                                        selected = isSelected,
                                        enabled = season.isSelectableForRequest && !awaitingConfirmation && !isSubmitting,
                                        modifier = if (idx == firstSelectableSeasonIndex) {
                                            Modifier.focusRequester(firstSeasonFocus)
                                        } else {
                                            Modifier
                                        },
                                        downTarget = primaryActionFocus.takeIf {
                                            seasonRowLeadsToRequestAction(idx, seasonsForItem.lastIndex, requestActionShown)
                                        },
                                        onToggle = {
                                            validationHint = null
                                            selectedSeasons = SeerrSeasonSelectionPolicy.toggleSeason(selectedSeasons, season)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    SeerrTvSeasonsUiState.Idle -> Unit
                }
            }

            // Status- & Validierungsrückmeldungen
            if (isSubmitting) {
                Text(
                    text = stringResource(DesignR.string.seerr_request_submitting),
                    color = CinemaColors.TextSecondary,
                    fontSize = 13.sp
                )
            } else if (isSuccessForItem) {
                Text(
                    text = stringResource(DesignR.string.seerr_request_success),
                    color = CinemaColors.AvailableGreen,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            } else if (!errorForItem.isNullOrBlank()) {
                Text(
                    text = errorForItem,
                    color = CinemaColors.MissingCrimson,
                    fontSize = 13.sp
                )
            } else if (!validationHint.isNullOrBlank()) {
                Text(
                    text = validationHint.orEmpty(),
                    color = CinemaColors.TextSecondary,
                    fontSize = 13.sp
                )
            }

            // Explizite Bestätigungszeile vor dem Absenden (Filme; Serien bestätigen im kompakten Dialog)
            if (awaitingConfirmation && !isSeries) {
                val summaryText = if (isSeries) {
                    val summary = SeerrSeasonSelectionPolicy.formatSelectionSummary(selectedSeasons)
                    stringResource(DesignR.string.seerr_confirm_series, item.title, summary)
                } else {
                    stringResource(DesignR.string.seerr_confirm_movie, item.title)
                }
                Text(
                    text = summaryText,
                    color = CinemaColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            val selectSeasonMsg = stringResource(DesignR.string.seerr_validation_select_season)
            val selectOrAllMsg = stringResource(DesignR.string.seerr_validation_select_or_all)

            // Aktionsleiste
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    awaitingConfirmation && !isSubmitting && !isSeries -> {
                        CinemaFocusButton(
                            label = stringResource(DesignR.string.seerr_action_request_now),
                            primary = true,
                            modifier = Modifier.focusRequester(confirmActionFocus),
                            onClick = {
                                awaitingConfirmation = false
                                if (isSeries) {
                                    val valid = SeerrSeasonSelectionPolicy.resolveValidSelection(seasonsForItem, selectedSeasons)
                                    if (valid != null) {
                                        onRequestTvSeasons(item, valid)
                                    } else {
                                        validationHint = selectSeasonMsg
                                    }
                                } else {
                                    onRequestMovie(item)
                                }
                            }
                        )
                        CinemaFocusButton(
                            label = stringResource(DesignR.string.action_cancel),
                            onClick = {
                                awaitingConfirmation = false
                                validationHint = null
                            }
                        )
                    }
                    isSeasonsError && tmdbId != null -> {
                        CinemaFocusButton(
                            label = stringResource(DesignR.string.action_reload),
                            primary = true,
                            modifier = Modifier.focusRequester(retrySeasonsFocus),
                            onClick = { onLoadTvSeasons(tmdbId) }
                        )
                        CinemaFocusButton(
                            label = stringResource(DesignR.string.action_close),
                            modifier = Modifier.focusRequester(closeActionFocus),
                            onClick = onDismiss
                        )
                    }
                    isSeries && hasAnySelectableSeason && !isSubmitting && !isSuccessForItem -> {
                        val allRegularSelected = selectableRegular.isNotEmpty() &&
                            selectableRegular.all { it in selectedSeasons }
                        CinemaFocusButton(
                            label = stringResource(
                                if (allRegularSelected) DesignR.string.seerr_action_clear_selection
                                else DesignR.string.seerr_action_all_seasons
                            ),
                            primary = false,
                            onClick = {
                                validationHint = null
                                selectedSeasons = if (allRegularSelected) {
                                    emptySet()
                                } else {
                                    SeerrSeasonSelectionPolicy.selectAllRegularSelectable(seasonsForItem)
                                }
                            }
                        )
                        CinemaFocusButton(
                            label = if (selectedSeasons.isEmpty()) {
                                stringResource(DesignR.string.seerr_action_request_selection)
                            } else {
                                stringResource(DesignR.string.seerr_action_request_count, selectedSeasons.size)
                            },
                            primary = true,
                            modifier = Modifier.focusRequester(primaryActionFocus),
                            onClick = {
                                val valid = SeerrSeasonSelectionPolicy.resolveValidSelection(seasonsForItem, selectedSeasons)
                                if (valid == null) {
                                    validationHint = selectOrAllMsg
                                } else {
                                    validationHint = null
                                    awaitingConfirmation = true
                                }
                            }
                        )
                        CinemaFocusButton(
                            label = stringResource(DesignR.string.action_close),
                            modifier = Modifier.focusRequester(closeActionFocus),
                            onClick = onDismiss
                        )
                    }
                    canRequestMovie && !isSubmitting && !isSuccessForItem -> {
                        CinemaFocusButton(
                            label = stringResource(DesignR.string.seerr_action_request_movie),
                            primary = true,
                            modifier = Modifier.focusRequester(primaryActionFocus),
                            onClick = {
                                validationHint = null
                                awaitingConfirmation = true
                            }
                        )
                        CinemaFocusButton(
                            label = stringResource(DesignR.string.action_close),
                            modifier = Modifier.focusRequester(closeActionFocus),
                            onClick = onDismiss
                        )
                    }
                    else -> {
                        CinemaFocusButton(
                            label = stringResource(DesignR.string.action_close),
                            primary = true,
                            modifier = Modifier.focusRequester(closeActionFocus),
                            onClick = onDismiss
                        )
                    }
                }
            }
        }

        // Series confirmation: compact dialog (exit dialog component) with the series title and „Serie anfragen?“.
        // „Ja“ passes only the confirmed seasons on; „Abbrechen“ and BACK return to the season selection.
        val noSeasonMsg = stringResource(DesignR.string.seerr_validation_select_season)
        ExitConfirmationDialog(
            visible = isSeries && awaitingConfirmation && !isSubmitting,
            title = item.title,
            message = stringResource(DesignR.string.seerr_request_confirm_series),
            cancelLabel = stringResource(DesignR.string.action_cancel),
            confirmLabel = stringResource(DesignR.string.action_yes),
            destructiveConfirm = false,
            onDismiss = closeConfirmation,
            onConfirmExit = {
                awaitingConfirmation = false
                val valid = SeerrSeasonSelectionPolicy.resolveValidSelection(seasonsForItem, selectedSeasons)
                if (valid != null) onRequestTvSeasons(item, valid) else validationHint = noSeasonMsg
            },
        )
    }
}

@Composable
private fun SeerrSeasonRowItem(
    season: SeerrTvSeason,
    selected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    /** DOWN target (last row → „Anfragen (n)“). */
    downTarget: FocusRequester? = null
) {
    var focused by remember { mutableStateOf(false) }
    // Focus is the ring with air outside (theme focus colour); the hairline inside only shows the selection.
    val borderColor = if (selected) CinemaColors.CrimsonBright.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.10f)
    val bgColor = when {
        focused -> CinemaColors.SurfaceDark
        selected -> CinemaColors.CrimsonBright.copy(alpha = 0.14f)
        else -> CinemaColors.SurfaceDark.copy(alpha = 0.65f)
    }
    val seasonPrefix = stringResource(DesignR.string.detail_season_label, season.seasonNumber)
    val titleLabel = if (season.isSpecial) {
        stringResource(DesignR.string.detail_specials_label)
    } else if (season.name.equals("Season ${season.seasonNumber}", ignoreCase = true) ||
        season.name.equals("Staffel ${season.seasonNumber}", ignoreCase = true)
    ) {
        seasonPrefix
    } else {
        "$seasonPrefix · ${season.name}"
    }
    // Requestable seasons show their selection state; all others the word and colour of the central
    // Requests status policy (M5 S4), the same as on covers and the detail page.
    val statusKind = RequestsStatusPolicy.kindOf(season.status)
    val statusText = if (season.isSelectableForRequest) {
        stringResource(if (selected) DesignR.string.seerr_season_selected else DesignR.string.seerr_season_requestable)
    } else {
        stringResource(requestsStatusLabelRes(statusKind))
    }
    val statusColor = when {
        !season.isSelectableForRequest -> requestsStatusColor(statusKind.tone)
        selected -> Color.White
        else -> CinemaColors.TextMuted
    }

    val downProperties = if (downTarget != null) Modifier.focusProperties { down = downTarget } else Modifier
    Row(
        modifier = modifier
            .fillMaxWidth()
            .focusRing(visible = focused, color = CinemaColors.FocusRing, shape = RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(8.dp))
            // Exactly one focus target per row (the one inside clickable): the focus border, the DOWN target and
            // OK all refer to it. clickable stays enabled so that non-selectable rows remain reachable by D-pad;
            // OK on them does nothing.
            .onFocusChanged { focused = it.isFocused }
            .then(downProperties)
            .clickable(onClick = { if (enabled) onToggle() })
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        when {
                            !season.isSelectableForRequest -> Color.White.copy(alpha = 0.10f)
                            selected -> CinemaColors.CrimsonBright
                            else -> Color.Transparent
                        }
                    )
                    .border(
                        width = 1.5.dp,
                        color = when {
                            !season.isSelectableForRequest -> Color.White.copy(alpha = 0.18f)
                            selected -> CinemaColors.CrimsonBright
                            else -> Color.White.copy(alpha = 0.45f)
                        },
                        shape = RoundedCornerShape(4.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (selected || season.status == AvailabilityStatus.AVAILABLE) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = if (selected) CinemaColors.OnAccent else Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            Column {
                Text(
                    text = titleLabel,
                    color = if (season.isSelectableForRequest) CinemaColors.TextPrimary else CinemaColors.TextMuted,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (season.episodeCount > 0) {
                    Text(
                        text = stringResource(DesignR.string.detail_episodes_count, season.episodeCount),
                        color = CinemaColors.TextMuted,
                        fontSize = 11.5.sp
                    )
                }
            }
        }
        Text(
            text = statusText,
            color = statusColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** D-pad moves that must not leave the request dialog; programmatic focus requests (Enter/Exit) may. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun requestDialogKeepsFocus(direction: FocusDirection): Boolean =
    direction != FocusDirection.Enter && direction != FocusDirection.Exit

/** D-pad key → focus direction inside the request dialog; other keys (OK, BACK) are not handled there. */
internal fun requestDialogDpadDirection(key: Key): FocusDirection? = when (key) {
    Key.DirectionUp -> FocusDirection.Up
    Key.DirectionDown -> FocusDirection.Down
    Key.DirectionLeft -> FocusDirection.Left
    Key.DirectionRight -> FocusDirection.Right
    else -> null
}

/** DOWN from the last season row goes to „Anfragen (n)“ while that button is shown (one or more seasons). */
internal fun seasonRowLeadsToRequestAction(index: Int, lastIndex: Int, requestActionShown: Boolean): Boolean =
    requestActionShown && index == lastIndex
