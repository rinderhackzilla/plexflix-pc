package com.plexcinema.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.usecase.CoverBadge
import com.plexcinema.domain.usecase.RequestsStatusPolicy
import com.plexcinema.domain.usecase.SeenIndicatorPolicy

/**
 * Status mark in the top right of a cover. At most one per cover (M5 S4, [RequestsStatusPolicy.resolveCoverBadge]):
 *
 * - Plex title, seen: the square UX-010 field, proportional size as before.
 * - Requests title: the round [RequestsStatusBadge] in size S/M/L from the rendered artwork width,
 *   inside the artwork with the inset of its size. The focus ring of the card stays outside.
 *
 * Neither changes the cover size, the focus frame or the layout.
 */
@Composable
fun BoxScope.VelvetSeenIndicatorOverlay(
    item: MediaItem,
    modifier: Modifier = Modifier
) {
    val badge = RequestsStatusPolicy.resolveCoverBadge(item)
    if (badge == CoverBadge.None) return

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopEnd
    ) {
        val shortSideDp = minOf(maxWidth.value, maxHeight.value)
        val boxSizeDp = SeenIndicatorPolicy.resolveOverlayBoxSizeDp(shortSideDp) ?: return@BoxWithConstraints
        when (badge) {
            CoverBadge.PlexSeen -> {
                val cornerRadius = (boxSizeDp * 0.20f).coerceIn(2.5f, 6.5f).dp
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(boxSizeDp.dp)
                        .clip(RoundedCornerShape(bottomStart = cornerRadius))
                        .background(Color(0xFF0A0A0E).copy(alpha = 0.80f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size((boxSizeDp * 0.62f).dp)
                    )
                }
            }
            is CoverBadge.Requests -> {
                val size = RequestsStatusPolicy.badgeSizeFor(maxWidth.value)
                RequestsStatusBadge(
                    kind = badge.kind,
                    size = size,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = size.insetDp.dp, end = size.insetDp.dp)
                )
            }
            CoverBadge.None -> Unit
        }
    }
}
