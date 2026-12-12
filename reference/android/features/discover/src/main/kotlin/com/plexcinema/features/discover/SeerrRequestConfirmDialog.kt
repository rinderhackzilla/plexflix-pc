package com.plexcinema.features.discover

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import com.plexcinema.core.designsystem.components.ExitConfirmationDialog
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.core.designsystem.R as DesignR

/**
 * Compact request confirmation (Quick Action Requests): the exit dialog component with the title,
 * „Film anfragen?“ / „Serie anfragen?“ and Abbrechen / Ja. Only „Ja“ calls [onConfirm]; it does nothing while
 * this title is being sent. Success closes the dialog via [onDismiss]; an error replaces the question.
 * BACK is handled by the caller.
 */
@Composable
internal fun SeerrRequestConfirmDialog(
    item: MediaItem?,
    requestFeedback: SeerrRequestFeedback,
    /** Series pages pass the request text with the selection summary; null = the short question. */
    message: String? = null,
    onConfirm: (MediaItem) -> Unit,
    onDismiss: () -> Unit,
) {
    if (item == null) return
    val sending = requestFeedback is SeerrRequestFeedback.Submitting && requestFeedback.itemTitle == item.title
    val error = (requestFeedback as? SeerrRequestFeedback.Error)?.takeIf { it.itemTitle == item.title }?.message
    LaunchedEffect(requestFeedback) {
        if (requestFeedback is SeerrRequestFeedback.Success && requestFeedback.itemTitle == item.title) onDismiss()
    }
    ExitConfirmationDialog(
        visible = true,
        title = item.title,
        message = error ?: message ?: stringResource(requestConfirmQuestion(item.type)),
        cancelLabel = stringResource(DesignR.string.action_cancel),
        confirmLabel = stringResource(DesignR.string.action_yes),
        destructiveConfirm = false,
        confirmEnabled = !sending,
        onDismiss = onDismiss,
        onConfirmExit = { onConfirm(item) },
    )
}

internal fun requestConfirmQuestion(type: MediaType): Int = when (type) {
    MediaType.SERIES -> DesignR.string.seerr_request_confirm_series
    MediaType.MOVIE -> DesignR.string.seerr_request_confirm_movie
}

/** Movies: only when „Ja“ could request them; other Seerr movie cards stay inert (status is on the cover). */
internal fun canConfirmRequest(item: MediaItem, availableInPlex: Boolean): Boolean =
    validateSeerrRequest(item, availableInPlex, emptySet()) == null

/**
 * Whether OK on a Seerr card opens a request dialog. Series outside Plex always open the season selection
 * (as before), which shows per season what can still be requested; movies only when requestable.
 */
internal fun opensRequestDialog(item: MediaItem, availableInPlex: Boolean): Boolean =
    if (item.type == MediaType.SERIES) !availableInPlex && item.plexRef == null else canConfirmRequest(item, availableInPlex)
