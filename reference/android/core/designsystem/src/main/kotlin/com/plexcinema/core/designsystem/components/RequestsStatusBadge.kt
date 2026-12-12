package com.plexcinema.core.designsystem.components

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.plexcinema.core.designsystem.R
import com.plexcinema.core.designsystem.theme.CinemaColorPalette
import com.plexcinema.core.designsystem.theme.LocalCinemaPalette
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.PlexAvailability
import com.plexcinema.domain.usecase.CoverBadge
import com.plexcinema.domain.usecase.RequestsBadgeSize
import com.plexcinema.domain.usecase.RequestsStatusPolicy
import com.plexcinema.domain.usecase.RequestsStatusKind
import com.plexcinema.domain.usecase.RequestsStatusSymbol
import com.plexcinema.domain.usecase.RequestsStatusTone

/** Badge surface (12.6): `rgba(10,10,14,.84)` with a 1 dp inner contour white 16 %. */
val RequestsBadgeSurface: Color = Color(0xFF0A0A0E).copy(alpha = 0.84f)
val RequestsBadgeContour: Color = Color.White.copy(alpha = 0.16f)

/** Grey of the blocked state (12.6). */
val RequestsBlockedGrey: Color = Color(0xFFA9A7B3)

/** Colour of a status tone in [palette]; the only place where Requests status colours are defined. */
fun requestsStatusColor(tone: RequestsStatusTone, palette: CinemaColorPalette): Color = when (tone) {
    RequestsStatusTone.NEUTRAL -> Color.White.copy(alpha = 0.96f)
    RequestsStatusTone.AMBER -> palette.amber
    RequestsStatusTone.AVAILABLE -> palette.availableGreen
    RequestsStatusTone.BLOCKED -> RequestsBlockedGrey
}

/** Colour of a status tone in the current theme. */
@Composable
@ReadOnlyComposable
fun requestsStatusColor(tone: RequestsStatusTone): Color = requestsStatusColor(tone, LocalCinemaPalette.current)

/** Status word (12.6 „Wort unter dem Cover“); also the badge's content description. */
@StringRes
fun requestsStatusLabelRes(kind: RequestsStatusKind): Int = when (kind) {
    RequestsStatusKind.REQUESTABLE -> R.string.status_requestable
    RequestsStatusKind.REMOVED -> R.string.status_deleted
    RequestsStatusKind.REQUESTED -> R.string.status_pending
    RequestsStatusKind.PROCESSING -> R.string.status_processing
    RequestsStatusKind.PARTIAL -> R.string.status_partially_available
    RequestsStatusKind.AVAILABLE -> R.string.status_available
    RequestsStatusKind.BLOCKED -> R.string.status_blocklisted
}

/**
 * Caption line under a poster card (M5 P4). Null = no line (title without year and genre, as before).
 * A Requests title always keeps its line, possibly empty, so that focus on size S does not move the layout.
 */
@Composable
fun posterCaptionText(item: MediaItem, cardWidth: Dp, focused: Boolean): String? {
    val badge = RequestsStatusPolicy.resolveCoverBadge(item)
    val word = when {
        // A6 (CD 3.3): a Requests title whose Plex availability is unknown names that state instead of a Seerr word.
        item.plexRef == null && item.plexAvailability == PlexAvailability.UNKNOWN -> stringResource(R.string.state_availability_unknown)
        else -> (badge as? CoverBadge.Requests)?.let { stringResource(requestsStatusLabelRes(it.kind)) }
    }
    val caption = RequestsStatusPolicy.posterCaption(
        year = item.year,
        genre = item.genre,
        statusWord = word,
        size = RequestsStatusPolicy.badgeSizeFor(cardWidth.value),
        focused = focused,
    )
    return if (word == null && caption.isEmpty()) null else caption
}

/** Card status word (M5 P4): the Requests status word, or „In deiner Mediathek“ for a Plex title (null). */
@StringRes
fun cardStatusLabelRes(kind: RequestsStatusKind?): Int = kind?.let(::requestsStatusLabelRes) ?: R.string.status_in_library

/**
 * Round Requests status badge (M5 S4), sizes S/M/L. Round = Requests, the square UX-010 field = Plex seen.
 * Drawn only here; the caller places it inside the artwork (top right, [RequestsBadgeSize.insetDp]).
 */
@Composable
fun RequestsStatusBadge(
    kind: RequestsStatusKind,
    size: RequestsBadgeSize,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(requestsStatusLabelRes(kind))
    Box(
        modifier = modifier
            .size(size.circleDp.dp)
            .clip(CircleShape)
            .background(RequestsBadgeSurface)
            .border(1.dp, RequestsBadgeContour, CircleShape)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        RequestsStatusSymbolIcon(
            symbol = kind.symbol,
            tint = requestsStatusColor(kind.tone),
            modifier = Modifier.size(size.symbolDp.dp),
        )
    }
}

/**
 * Lucide line symbols on the 24-unit grid (stroke 2, round caps and joins), drawn without an icon dependency.
 * Also used by status lines (detail page, season dialog) so that every place shows the same symbol.
 */
@Composable
fun RequestsStatusSymbolIcon(
    symbol: RequestsStatusSymbol,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val unit = size.minDimension / 24f
        val stroke = Stroke(width = (2f * unit).coerceAtLeast(1.2f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(x: Float, y: Float) = Offset(x * unit, y * unit)
        fun polyline(points: List<Offset>) {
            for (i in 0 until points.size - 1) {
                drawLine(tint, points[i], points[i + 1], strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
        }
        fun line(a: Offset, b: Offset, c: Offset? = null) = polyline(listOfNotNull(a, b, c))
        val center = p(12f, 12f)
        val radius = 10f * unit
        fun DrawScope.ring() = drawCircle(tint, radius = radius, center = center, style = stroke)
        when (symbol) {
            RequestsStatusSymbol.CIRCLE_DASHED -> {
                val arcSize = Size(radius * 2f, radius * 2f)
                val topLeft = Offset(center.x - radius, center.y - radius)
                for (i in 0 until 8) {
                    drawArc(tint, startAngle = i * 45f - 90f + 6f, sweepAngle = 22f, useCenter = false,
                        topLeft = topLeft, size = arcSize, style = stroke)
                }
            }
            RequestsStatusSymbol.CLOCK -> {
                ring(); line(p(12f, 6f), center, p(16f, 14f))
            }
            RequestsStatusSymbol.CIRCLE_ARROW_DOWN -> {
                ring(); line(p(12f, 8f), p(12f, 16f)); line(p(8f, 12f), p(12f, 16f), p(16f, 12f))
            }
            RequestsStatusSymbol.CIRCLE_HALF_FILLED -> {
                ring()
                drawArc(tint, startAngle = 90f, sweepAngle = 180f, useCenter = true,
                    topLeft = Offset(center.x - radius, center.y - radius), size = Size(radius * 2f, radius * 2f))
            }
            RequestsStatusSymbol.CIRCLE_CHECK -> {
                ring(); line(p(9f, 12f), p(11f, 14f), p(15f, 10f))
            }
            RequestsStatusSymbol.BAN -> {
                ring(); line(p(4.9f, 4.9f), p(19.1f, 19.1f))
            }
        }
    }
}
