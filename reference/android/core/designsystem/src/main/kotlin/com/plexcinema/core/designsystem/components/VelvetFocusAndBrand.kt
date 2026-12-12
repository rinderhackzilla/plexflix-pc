package com.plexcinema.core.designsystem.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalContext
import coil.request.ImageRequest
import com.plexcinema.domain.usecase.TitleLogoState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.SubcomposeAsyncImage
import com.plexcinema.core.designsystem.R
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.core.designsystem.theme.ManropeFontFamily

/**
 * Zentraler TV-Fokus-Container nach Velvet-Gallery-2.0-Spezifikation (Stitch-Referenz):
 * - Fokus (2026-12-07): 2-dp-Ring mit 3 dp Luft außen um die Karte, in der Theme-Fokusfarbe (Default: weiß).
 *   Die 1-dp-Haarlinie innen bleibt in jedem Zustand neutral.
 * - Dezente Skalierung (~1,02x) via graphicsLayer ohne Layout-Verschiebung
 * - Kein großflächiger Glow, kein matschiger Schatten
 */
@Composable
fun TvFocusContainer(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CinemaTheme.shapes.card,
    selected: Boolean = false,
    idleBorderColor: Color = CinemaTheme.colors.borderSubtle,
    focusedBorderColor: Color = CinemaTheme.colors.focusRing,
    scaleOnFocus: Float = CinemaTheme.focus.scaleFocused,
    onFocusedChanged: (Boolean) -> Unit = {},
    onLongPress: (() -> Unit)? = null,
    content: @Composable BoxScope.(focused: Boolean) -> Unit
) {
    val focusTokens = CinemaTheme.focus
    var focused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (focused) scaleOnFocus else 1f,
        animationSpec = tween(durationMillis = focusTokens.animDurationMs, easing = focusTokens.easing),
        label = "tvFocusScale"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) CinemaTheme.colors.crimson.copy(alpha = 0.55f) else idleBorderColor,
        animationSpec = tween(durationMillis = focusTokens.animDurationMs),
        label = "tvFocusBorder"
    )
    val ringColor by animateColorAsState(
        targetValue = if (focused) focusedBorderColor else focusedBorderColor.copy(alpha = 0f),
        animationSpec = tween(durationMillis = focusTokens.animDurationMs),
        label = "tvFocusRing"
    )

    Box(
        modifier = modifier
            .zIndex(if (focused) 2f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .focusRing(visible = true, color = ringColor, shape = shape, width = focusTokens.borderFocused)
            .clip(shape)
            .border(BorderStroke(width = focusTokens.borderIdle, color = borderColor), shape)
            .tvLongPressAction(
                onClick = onClick,
                onLongPress = onLongPress,
                onFocusStateChanged = { isFocused ->
                    if (focused != isFocused) {
                        focused = isFocused
                        onFocusedChanged(isFocused)
                    }
                }
            )
    ) {
        content(focused)
    }
}

/**
 * Zentrale Branding-Komponente für die Navigation:
 * Verwendet das originale Plexflix-Wortmarken-Asset (`logo_plexflix_wordmark.png`)
 * und bleibt zentral austauschbar für spätere finale Branding-Updates.
 */
@Composable
fun PlexflixBrandPlaceholder(
    modifier: Modifier = Modifier
) {
    PlexflixWordmarkLogo(
        modifier = modifier.height(22.dp),
        contentDescription = stringResource(R.string.nav_brand_name)
    )
}

/**
 * Bevorzugt ein von Plex geliefertes Titel-Logo (`clearLogo`) unter Erhalt des Seitenverhältnisses.
 * Verhindert Text-zu-Logo-Flackern (UX-008): während [TitleLogoState.Loading] oder während Coil
 * ein verfügbares Bild dekodiert, bleibt der Logo-Bereich stabil reserviert; der Manrope-Text-Fallback
 * wird erst bei [TitleLogoState.Unavailable] oder einem Bildladefehler angezeigt.
 */
@Composable
fun PlexTitleLogoOrText(
    title: String,
    logoUrl: String?,
    modifier: Modifier = Modifier,
    logoState: TitleLogoState = if (!logoUrl.isNullOrBlank()) {
        TitleLogoState.Available(logoUrl)
    } else {
        TitleLogoState.Unavailable
    },
    maxWidth: androidx.compose.ui.unit.Dp = 360.dp,
    minHeight: androidx.compose.ui.unit.Dp = 32.dp,
    maxHeight: androidx.compose.ui.unit.Dp = 66.dp,
    fallbackStyle: androidx.compose.ui.text.TextStyle = CinemaTheme.typography.heroTitle
) {
    val context = LocalContext.current
    // maxHeight is the logo box. The typographic fallback is bounded by its own two lines (§2: höchstens 2 Zeilen),
    // so a two-line Manrope title is never cut to one line by the logo box (Manrope metrics exceed 2 × lineHeight).
    val density = androidx.compose.ui.platform.LocalDensity.current
    val textMaxHeight = with(density) { (fallbackStyle.lineHeight.takeIf { it.isSp }?.toDp() ?: 0.dp) * 2 + 16.dp }
    val boxMaxHeight = if (logoState is TitleLogoState.Available) maxHeight else maxOf(maxHeight, textMaxHeight)
    Box(
        modifier = modifier
            .widthIn(max = maxWidth)
            .heightIn(min = minHeight, max = boxMaxHeight),
        contentAlignment = Alignment.CenterStart
    ) {
        when (logoState) {
            TitleLogoState.Loading -> {
                Spacer(modifier = Modifier.height(minHeight))
            }
            is TitleLogoState.Available -> {
                // The title shows only once it is clear there is no logo: a failed first load is retried once
                // (and stays empty meanwhile) before the typographic fallback appears.
                var attempt by remember(logoState.url) { mutableStateOf(0) }
                val request = remember(logoState.url, attempt) {
                    ImageRequest.Builder(context)
                        .data(logoState.url)
                        .setParameter("attempt", attempt, memoryCacheKey = null)
                        .crossfade(180)
                        // The pixels are read back for the contrast check.
                        .allowHardware(false)
                        .build()
                }
                var drawWhite by remember(logoState.url) { mutableStateOf(false) }
                SubcomposeAsyncImage(
                    model = request,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    colorFilter = if (drawWhite) ColorFilter.tint(Color.White) else null,
                    onSuccess = { drawWhite = isTooDark(it.result.drawable) },
                    modifier = Modifier
                        .widthIn(max = maxWidth)
                        .heightIn(min = minHeight, max = maxHeight),
                    loading = {
                        Spacer(modifier = Modifier.height(minHeight))
                    },
                    error = {
                        if (attempt == 0) {
                            androidx.compose.runtime.LaunchedEffect(Unit) { attempt = 1 }
                            Spacer(modifier = Modifier.height(minHeight))
                        } else {
                            HeroFallbackTitleText(title = title, style = fallbackStyle)
                        }
                    }
                )
            }
            TitleLogoState.Unavailable -> {
                HeroFallbackTitleText(title = title, style = fallbackStyle)
            }
        }
    }
}

private fun isTooDark(drawable: android.graphics.drawable.Drawable): Boolean {
    val bitmap = (drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return false
    // A 64 x 32 sample is enough to judge the colours and cheap on the main thread.
    val sample = android.graphics.Bitmap.createScaledBitmap(bitmap, 64, 32, true)
    val pixels = IntArray(64 * 32)
    sample.getPixels(pixels, 0, 64, 0, 0, 64, 32)
    return com.plexcinema.domain.artwork.LogoContrast.needsWhite(pixels)
}

@Composable
private fun HeroFallbackTitleText(
    title: String,
    style: androidx.compose.ui.text.TextStyle = CinemaTheme.typography.heroTitle,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        style = style,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/**
 * Einheitliche Abschnitts-Überschrift in Manrope Bold.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        style = CinemaTheme.typography.sectionTitle,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(bottom = 10.dp)
    )
}
