package com.plexcinema.core.designsystem.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.plexcinema.core.designsystem.R
import com.plexcinema.core.designsystem.environment.LocalEnvironmentHost
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.CinemaTheme

/** `env-velvet` ohne Environment (CD §5: Kein Environment → velvet `#100F14`). */
private val FallbackVelvet = Color(0xFF100F14)

/** Material-Rounded-Symbol je Variante (CD §4.1); Laden hat keins. */
fun VelvetStateVariant.icon(): ImageVector? = when (this) {
    VelvetStateVariant.LOADING -> null
    VelvetStateVariant.EMPTY -> Icons.Rounded.Inbox
    VelvetStateVariant.ERROR -> Icons.Rounded.ErrorOutline
    VelvetStateVariant.OFFLINE -> Icons.Rounded.WifiOff
    VelvetStateVariant.REQUESTS_NOT_CONNECTED -> Icons.Rounded.LinkOff
    VelvetStateVariant.REQUESTS_UNAVAILABLE -> Icons.Rounded.CloudOff
    VelvetStateVariant.AVAILABILITY_UNKNOWN -> Icons.AutoMirrored.Rounded.HelpOutline
    VelvetStateVariant.NO_RESULTS -> Icons.Rounded.SearchOff
}

/** Standardtext je Variante; Aufrufer übergeben kontextbezogene Texte über `message`. */
@Composable
fun VelvetStateVariant.defaultMessage(): String = when (this) {
    VelvetStateVariant.LOADING -> ""
    VelvetStateVariant.EMPTY -> stringResource(R.string.state_empty_generic)
    VelvetStateVariant.ERROR -> stringResource(R.string.state_error_generic)
    VelvetStateVariant.OFFLINE -> stringResource(R.string.state_offline_plex)
    VelvetStateVariant.REQUESTS_NOT_CONNECTED -> stringResource(R.string.state_requests_not_connected)
    VelvetStateVariant.REQUESTS_UNAVAILABLE -> stringResource(R.string.search_status_requests_unavailable)
    VelvetStateVariant.AVAILABILITY_UNKNOWN -> stringResource(R.string.state_availability_unknown)
    VelvetStateVariant.NO_RESULTS -> stringResource(R.string.search_status_empty)
}

/** Eine Aktion: Beschriftung und Handler. */
data class VelvetStateAction(val label: String, val onClick: () -> Unit)

@Composable
private fun currentVelvet(): Color =
    LocalEnvironmentHost.current?.roomTarget?.let { Color(it.velvet) } ?: FallbackVelvet

/**
 * Platzierung „Reihe“: Hinweiskarte an der Stelle der ersten Karte, 2 Karten + 1 Abstand breit,
 * Bildhöhe des Kartentyps, gestrichelte Kontur. Mit Aktion fokussiert die Pill, sonst ist die Karte
 * nicht fokussierbar.
 */
@Composable
fun VelvetStateNoticeCard(
    variant: VelvetStateVariant,
    cardWidth: Dp,
    imageHeight: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    cardGap: Dp = CinemaTheme.spacing.cardGap,
    message: String? = null,
    action: VelvetStateAction? = null,
    actionFocusRequester: FocusRequester? = null
) {
    require(VelvetStateNoticeSpec.allows(variant, VelvetStatePlacement.ROW)) { "$variant is not a row state" }
    if (variant == VelvetStateVariant.LOADING) {
        VelvetSkeletonCard(
            width = VelvetStateNoticeSpec.rowCardWidth(cardWidth, cardGap),
            height = imageHeight,
            cornerRadius = cornerRadius,
            modifier = modifier
        )
        return
    }
    val shape = RoundedCornerShape(cornerRadius)
    val velvet = currentVelvet()
    Column(
        modifier = modifier
            .width(VelvetStateNoticeSpec.rowCardWidth(cardWidth, cardGap))
            .height(imageHeight)
            .clip(shape)
            .background(velvet.copy(alpha = VelvetStateNoticeSpec.ROW_SURFACE_ALPHA))
            .drawBehind {
                val stroke = VelvetStateNoticeSpec.RowBorderWidth.toPx()
                val inset = stroke / 2f
                drawRoundRect(
                    color = Color.White.copy(alpha = VelvetStateNoticeSpec.ROW_BORDER_ALPHA),
                    topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(cornerRadius.toPx() - inset),
                    style = Stroke(
                        width = stroke,
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(VelvetStateNoticeSpec.RowDash.toPx(), VelvetStateNoticeSpec.RowGapLength.toPx())
                        )
                    )
                )
            }
            .padding(VelvetStateNoticeSpec.RowPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        variant.icon()?.let {
            Icon(
                imageVector = it,
                contentDescription = null,
                tint = CinemaColors.TextSecondary,
                modifier = Modifier.size(VelvetStateNoticeSpec.RowIconSize)
            )
        }
        Text(
            text = message ?: variant.defaultMessage(),
            style = CinemaTheme.typography.meta,
            color = CinemaColors.TextSecondary,
            maxLines = VelvetStateNoticeSpec.ROW_TEXT_MAX_LINES,
            overflow = TextOverflow.Ellipsis
        )
        if (action != null && VelvetStateNoticeSpec.mayHaveAction(variant, VelvetStatePlacement.ROW)) {
            CinemaPillButton(
                label = action.label,
                onClick = action.onClick,
                primary = false,
                modifier = if (actionFocusRequester != null) Modifier.focusRequester(actionFocusRequester) else Modifier
            )
        }
    }
}

/**
 * Platzierung „Volle Seite“: linksbündig an der 44-dp-Kante, vertikal bei 40 % der Inhaltshöhe.
 * Raum und Topbar zeichnet der Aufrufer weiter. Die Aktion ist die einzige der Seite (Primär-Pill)
 * und erhält bei [requestInitialFocus] den Startfokus.
 */
@Composable
fun VelvetStateNoticePage(
    variant: VelvetStateVariant,
    modifier: Modifier = Modifier,
    message: String? = null,
    action: VelvetStateAction? = null,
    actionFocusRequester: FocusRequester? = null,
    requestInitialFocus: Boolean = true
) {
    require(VelvetStateNoticeSpec.allows(variant, VelvetStatePlacement.PAGE)) { "$variant is not a page state" }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        if (variant == VelvetStateVariant.LOADING) return@BoxWithConstraints
        val focusRequester = actionFocusRequester ?: FocusRequester()
        val showAction = action != null && VelvetStateNoticeSpec.mayHaveAction(variant, VelvetStatePlacement.PAGE)
        Column(
            modifier = Modifier
                .padding(start = CinemaTheme.spacing.screenHorizontal, end = CinemaTheme.spacing.screenHorizontal)
                .padding(top = maxHeight * VelvetStateNoticeSpec.PAGE_VERTICAL_FRACTION)
                .widthIn(max = VelvetStateNoticeSpec.PageTextMaxWidth),
            horizontalAlignment = Alignment.Start
        ) {
            variant.icon()?.let {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = CinemaColors.TextSecondary,
                    modifier = Modifier.size(VelvetStateNoticeSpec.PageIconSize)
                )
                Spacer(Modifier.height(VelvetStateNoticeSpec.PageIconToText))
            }
            Text(
                text = message ?: variant.defaultMessage(),
                style = CinemaTheme.typography.body,
                color = CinemaColors.TextSecondary,
                maxLines = VelvetStateNoticeSpec.PAGE_TEXT_MAX_LINES,
                overflow = TextOverflow.Ellipsis
            )
            if (showAction) {
                Spacer(Modifier.height(VelvetStateNoticeSpec.PageTextToAction))
                CinemaPillButton(
                    label = action!!.label,
                    onClick = action.onClick,
                    primary = true,
                    modifier = Modifier.focusRequester(focusRequester)
                )
                if (requestInitialFocus) {
                    LaunchedEffect(variant) { runCatching { focusRequester.requestFocus() } }
                }
            }
        }
    }
}

/**
 * Platzierung „Statuszeile“ (Detail, Suche links, Fokuspanel): 16-dp-Symbol + `meta`, eine Zeile,
 * keine Aktion. [tint] nur für Requests-Zustände aus `RequestsStatusPolicy`; sonst `text-secondary`.
 */
@Composable
fun VelvetStateStatusLine(
    variant: VelvetStateVariant,
    modifier: Modifier = Modifier,
    message: String? = null,
    tint: Color = CinemaColors.TextSecondary
) {
    require(VelvetStateNoticeSpec.allows(variant, VelvetStatePlacement.STATUS_LINE)) { "$variant is not a status-line state" }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(VelvetStateNoticeSpec.StatusIconToText),
        verticalAlignment = Alignment.CenterVertically
    ) {
        variant.icon()?.let {
            Icon(
                imageVector = it,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(VelvetStateNoticeSpec.StatusIconSize)
            )
        }
        Text(
            text = message ?: variant.defaultMessage(),
            style = CinemaTheme.typography.meta,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Skelettkarte (Laden): exakte Kartengröße, Weiß 6 → 9 % pulsierend über 1200 ms, Radius wie die Karte. */
@Composable
fun VelvetSkeletonCard(
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp
) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = VelvetStateNoticeSpec.SKELETON_ALPHA_MIN,
        targetValue = VelvetStateNoticeSpec.SKELETON_ALPHA_MAX,
        animationSpec = infiniteRepeatable(tween(VelvetStateNoticeSpec.SKELETON_PULSE_MS), RepeatMode.Reverse),
        label = "skeletonAlpha"
    )
    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(cornerRadius))
            .drawBehind { drawRect(Color.White.copy(alpha = alpha)) }
    )
}
