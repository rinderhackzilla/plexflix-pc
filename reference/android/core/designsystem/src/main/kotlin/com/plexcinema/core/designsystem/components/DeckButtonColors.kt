package com.plexcinema.core.designsystem.components

import com.plexcinema.core.designsystem.theme.LocalCinemaPalette
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow

/**
 * TV OS Deck (2026-12-07): the look of every pill button. At rest a graphite pill with a white hairline; in focus a
 * pill in the theme accent with dark text and icon (Default: white) plus the theme focus ring with air outside.
 * The rest colours stay neutral, so the theme shows exactly where the focus is.
 */
object DeckButtonColors {
    /** Secondary pill at rest: graphite at 92 %, enough to sit on bright artwork. */
    val Rest = Color(0xEB26292E)

    /** Primary pill at rest: one step lighter than [Rest], so the main action stands out without colour. */
    val PrimaryRest = Color(0xF23A3E45)

    /** Every focused pill, menu row and button: the theme accent (Default off-white, else a light theme tint). */
    val Focused: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.crimson

    /** Text and icon on [Focused]: the theme's dark onAccent. */
    val OnFocused: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.onAccent

    /** Text and icon on [Rest] and [PrimaryRest]. */
    val OnRest = Color(0xFFEEF0F2)

    /** Hairline around a pill at rest. */
    val Hairline = Color(0x1AFFFFFF)

    @Composable @ReadOnlyComposable
    fun fill(focused: Boolean, primary: Boolean, enabled: Boolean = true): Color = when {
        focused && enabled -> Focused
        primary && enabled -> PrimaryRest
        else -> Rest
    }

    @Composable @ReadOnlyComposable
    fun content(focused: Boolean, enabled: Boolean = true): Color = if (focused && enabled) OnFocused else OnRest

    /**
     * Hairline of the pill itself. In focus the pill also gets the theme focus ring with air outside
     * ([focusRing]); a disabled pill keeps its grey fill and hairline, so only the ring shows where the focus is.
     */
    fun border(focused: Boolean, enabled: Boolean = true): Color =
        if (focused && enabled) Color.Transparent else Hairline
}

/**
 * Labels on transparent glass (sidebar, its submenus): a soft neutral shadow keeps white text readable when bright
 * artwork lies behind the glass. On dark artwork it is invisible. Never on a white focus pill ([onPill] = true).
 */
fun glassLabelShadow(onPill: Boolean): Shadow? = if (onPill) null else GlassLabelShadow

private val GlassLabelShadow = Shadow(color = Color(0x99000000), offset = Offset(0f, 1f), blurRadius = 8f)
