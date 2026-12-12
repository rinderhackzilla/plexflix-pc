package com.plexcinema.core.designsystem.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import com.plexcinema.core.designsystem.R
import com.plexcinema.core.designsystem.theme.CinemaColors

/**
 * Ordnet plattformunabhängige Artwork-Schlüssel aus `:domain` den skalierten
 * TV-Drawables in `:core:designsystem` zu (für `@TvPreview` & Offline-Fallback).
 */
@DrawableRes
fun resolveBackdropRes(key: String?): Int? = when (key) {
    "hero_dune" -> R.drawable.art_hero_dune
    "hero_jackal" -> R.drawable.art_hero_jackal
    "cw_bladerunner" -> R.drawable.art_cw_bladerunner
    "cw_oppenheimer" -> R.drawable.art_cw_oppenheimer
    else -> null
}

@DrawableRes
fun resolvePosterRes(key: String?): Int? = when (key) {
    "poster_space" -> R.drawable.art_poster_space
    "poster_gothic" -> R.drawable.art_poster_gothic
    "poster_noir" -> R.drawable.art_poster_noir
    "poster_thriller" -> R.drawable.art_poster_thriller
    "poster_dune" -> R.drawable.art_poster_dune
    "poster_jackal" -> R.drawable.art_poster_jackal
    else -> null
}

/**
 * Einheitliches Artwork-Composable: lädt reale Plex-HTTPS-Bilder über Coil (inkl. Header-Auth),
 * fällt für Previews auf lokale Drawables und ansonsten auf einen OLED-Akzentverlauf zurück.
 */
@Composable
fun CinemaArtworkImage(
    url: String?,
    fallbackKey: String?,
    isBackdrop: Boolean,
    contentDescription: String?,
    accentColorHex: Long,
    modifier: Modifier = Modifier,
    alignment: Alignment = if (isBackdrop) Alignment.Center else Alignment.TopCenter
) {
    val obsidian = CinemaColors.Obsidian
    val localRes = remember(fallbackKey, isBackdrop) {
        if (isBackdrop) resolveBackdropRes(fallbackKey) else resolvePosterRes(fallbackKey)
    }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawWithCache {
                    val grad = Brush.linearGradient(
                        listOf(Color(accentColorHex), obsidian)
                    )
                    onDrawBehind { drawRect(grad) }
                }
        )
        when {
            !url.isNullOrBlank() -> {
                AsyncImage(
                    model = url,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    alignment = alignment,
                    modifier = Modifier.matchParentSize()
                )
            }
            localRes != null -> {
                Image(
                    painter = painterResource(id = localRes),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    alignment = alignment,
                    modifier = Modifier.matchParentSize()
                )
            }
        }
    }
}
