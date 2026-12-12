package com.plexcinema.features.settings

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import com.plexcinema.core.designsystem.theme.ManropeFontFamily
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.components.DeckButtonColors
import com.plexcinema.core.designsystem.components.glassLabelShadow
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.themeSwatches
import com.plexcinema.domain.model.AppThemePreset

// Fokus (TV OS Deck, 2026-12-07): Listenzeilen in Einstellungen und Profilmenü wie die Sidebar – weiße Pille,
// dunkle Schrift und dunkle Icons (DeckButtonColors).
internal val AppleFocusPillBg: Color
    @Composable @ReadOnlyComposable get() = DeckButtonColors.Focused
internal val AppleFocusPillInk: Color
    @Composable @ReadOnlyComposable get() = DeckButtonColors.OnFocused
internal val AppleFocusPillMuted: Color
    @Composable @ReadOnlyComposable get() = DeckButtonColors.OnFocused.copy(alpha = 0.62f)
private val AppleFocusPillDestructiveInk = Color(0xFFB91C1C)

/**
 * Rahmenloser Listen-Container direkt auf der Rauchglas-Fläche der Sidebar.
 * Keine Kästen in Kästen – nur saubere vertikale Ausrichtung und zarte Hairlines.
 */
@Composable
internal fun AppleSettingsGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content
    )
}

@Composable
internal fun AppleSettingsDivider(startIndent: Boolean = false) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (startIndent) 44.dp else 10.dp, end = 10.dp)
            .height(0.5.dp)
            .background(Color.White.copy(alpha = 0.07f))
    )
}

/**
 * Rahmenlose Navigationszeile im Apple-tvOS-Stil:
 * Unfokussiert transparent ohne Kasten/Rahmen; fokussiert als Pille in der Theme-Akzentfarbe mit dunklem Inhalt, ohne Kontur (wie die Sidebar).
 */
@Composable
internal fun AppleSettingsNavRow(
    title: String,
    value: String = "",
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) AppleFocusPillBg else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            // Same pill as the sidebar: 40 dp for a one-line row (taller only when a value line needs it).
            .heightIn(min = 40.dp)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (focused) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.09f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (focused) AppleFocusPillInk else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Text(
            text = title,
            style = TextStyle(shadow = glassLabelShadow(onPill = focused)),
            color = if (focused) AppleFocusPillInk else Color.White.copy(alpha = 0.90f),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium, // one weight in every state: Manrope runs wider when bolder, so the label would jump on focus
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (value.isNotBlank()) {
            Text(
                text = value,
                color = if (focused) AppleFocusPillMuted else Color.White.copy(alpha = 0.48f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = if (focused) AppleFocusPillMuted else Color.White.copy(alpha = 0.34f),
            modifier = Modifier.size(15.dp)
        )
    }
}

/**
 * Rahmenlose Aktionszeile (z. B. für Seerr Verbinden / Trennen / Testen) ohne umrandete Button-Kästen.
 */
@Composable
internal fun AppleSettingsActionRow(
    title: String,
    destructive: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val textColor = when {
        focused && destructive -> AppleFocusPillDestructiveInk
        focused -> AppleFocusPillInk
        destructive -> Color(0xFFF87171)
        else -> Color.White.copy(alpha = 0.90f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) AppleFocusPillBg else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            // Same pill as the sidebar: 40 dp for a one-line row (taller only when a value line needs it).
            .heightIn(min = 40.dp)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = title,
            style = TextStyle(shadow = glassLabelShadow(onPill = focused)),
            color = textColor,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium, // one weight in every state: Manrope runs wider when bolder, so the label would jump on focus
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Rahmenlose Checkbox-Zeile für unabhängige Ja/Nein-Optionen (Auto-Play, Mediatheken, plex.direct).
 * Kein „Ein“/„Aus“-Text – Zustand über Checkbox-Indikator auch ohne Farbe eindeutig.
 */
@Composable
internal fun AppleSettingsCheckboxRow(
    title: String,
    checked: Boolean,
    subtitle: String = "",
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f)
            .clip(shape)
            .background(if (focused) AppleFocusPillBg else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle
            )
            // Same pill as the sidebar: 40 dp for a one-line row (taller only when a value line needs it).
            .heightIn(min = 40.dp)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = TextStyle(shadow = glassLabelShadow(onPill = focused)),
                color = if (focused) AppleFocusPillInk else Color.White.copy(alpha = 0.90f),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium, // one weight in every state: Manrope runs wider when bolder, so the label would jump on focus
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = if (focused) AppleFocusPillMuted else Color.White.copy(alpha = 0.48f),
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        AppleCheckboxIndicator(checked = checked, onLightPill = focused)
    }
}

/**
 * Rahmenlose Radio-Zeile für exklusive Auswahl (Videoqualität, Audiosprache, App-Sprache).
 */
@Composable
internal fun AppleSettingsRadioRow(
    title: String,
    selected: Boolean,
    subtitle: String = "",
    modifier: Modifier = Modifier,
    onSelect: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) AppleFocusPillBg else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onSelect
            )
            // Same pill as the sidebar: 40 dp for a one-line row (taller only when a value line needs it).
            .heightIn(min = 40.dp)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = TextStyle(shadow = glassLabelShadow(onPill = focused)),
                color = if (focused) AppleFocusPillInk else Color.White.copy(alpha = 0.90f),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium, // one weight in every state: Manrope runs wider when bolder, so the label would jump on focus
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = if (focused) AppleFocusPillMuted else Color.White.copy(alpha = 0.48f),
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        AppleRadioIndicator(selected = selected, onLightPill = focused)
    }
}

/**
 * Rahmenlose Info- oder Wert-Zeile (Audioausgabe, Version, Build, Countdown-Stepper).
 */
@Composable
internal fun AppleSettingsValueRow(
    title: String,
    value: String,
    subtitle: String = "",
    enabled: Boolean = true,
    clickable: Boolean = false,
    modifier: Modifier = Modifier,
    /** Left/right stepper: chevrons beside the value, each dimmed at its end of the range. */
    stepper: Pair<Boolean, Boolean>? = null,
    onClick: () -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f)
            .clip(shape)
            .background(if (focused && clickable) AppleFocusPillBg else Color.Transparent)
            .then(
                if (clickable) {
                    Modifier
                        .onFocusChanged { focused = it.isFocused }
                        .clickable(
                            enabled = enabled,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onClick
                        )
                } else {
                    Modifier
                }
            )
            // Same pill as the sidebar: 40 dp for a one-line row (taller only when a value line needs it).
            .heightIn(min = 40.dp)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = TextStyle(shadow = glassLabelShadow(onPill = focused && clickable)),
                color = if (focused && clickable) AppleFocusPillInk else Color.White.copy(alpha = 0.88f),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium, // one weight in every state: Manrope runs wider when bolder, so the label would jump on focus
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = if (focused && clickable) AppleFocusPillMuted else Color.White.copy(alpha = 0.48f),
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val valueColor = if (focused && clickable) AppleFocusPillInk else Color.White.copy(alpha = 0.50f)
        if (stepper != null) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = null,
                tint = valueColor.copy(alpha = valueColor.alpha * if (stepper.first) 1f else 0.3f),
                modifier = Modifier.size(18.dp)
            )
        }
        if (value.isNotBlank()) {
            Text(
                text = value,
                color = valueColor,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (stepper != null) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = valueColor.copy(alpha = valueColor.alpha * if (stepper.second) 1f else 0.3f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
internal fun AppleCheckboxIndicator(
    checked: Boolean,
    onLightPill: Boolean = false
) {
    val shape = RoundedCornerShape(5.dp)
    val fill = when {
        checked && onLightPill -> AppleFocusPillInk
        checked -> CinemaColors.CrimsonBright
        else -> Color.Transparent
    }
    val stroke = when {
        checked -> fill
        onLightPill -> AppleFocusPillInk.copy(alpha = 0.45f)
        else -> Color.White.copy(alpha = 0.38f)
    }
    Box(
        modifier = Modifier
            .size(19.dp)
            .clip(shape)
            .background(fill)
            .border(1.5.dp, stroke, shape),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                // On the accent fill the check takes the theme's onAccent (dark in the neutral Default).
                tint = if (onLightPill) Color.White else CinemaColors.OnAccent,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

@Composable
internal fun AppleRadioIndicator(
    selected: Boolean,
    onLightPill: Boolean = false
) {
    val accent = if (onLightPill) AppleFocusPillInk else CinemaColors.CrimsonBright
    val stroke = when {
        selected -> accent
        onLightPill -> AppleFocusPillInk.copy(alpha = 0.45f)
        else -> Color.White.copy(alpha = 0.38f)
    }
    Box(
        modifier = Modifier
            .size(19.dp)
            .clip(CircleShape)
            .border(if (selected) 2.dp else 1.5.dp, stroke, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
        }
    }
}

/**
 * One theme per row (THEMES-001, 2026-12-07): name left, the preset's two colours right as squares almost as high as
 * the row (interaction colour, base tone). The active theme shows a check in the icon column and a bold name.
 * Focus like every settings row: interaction colour with a white contour; in the focused row the squares get a light
 * contour so the accent square does not vanish into a pill of the same colour.
 */
@Composable
internal fun AppleThemeRow(
    preset: AppThemePreset,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val (accent, base) = remember(preset) { themeSwatches(preset) }
    val swatchShape = RoundedCornerShape(7.dp)
    val swatchBorder = if (focused) AppleFocusPillInk.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.22f)
    val swatchBorderWidth = if (focused) 1.5.dp else 0.75.dp

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(shape)
            .background(if (focused) AppleFocusPillBg else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(start = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(modifier = Modifier.size(26.dp), contentAlignment = Alignment.Center) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = if (focused) AppleFocusPillInk else Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Text(
            text = preset.displayName,
            style = TextStyle(shadow = glassLabelShadow(onPill = focused)),
            color = if (focused) AppleFocusPillInk else Color.White.copy(alpha = if (selected) 1f else 0.94f),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium, // one weight in every state: Manrope runs wider when bolder, so the label would jump on focus
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(accent, base).forEach { colour ->
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(swatchShape)
                        .background(colour)
                        .border(swatchBorderWidth, swatchBorder, swatchShape)
                )
            }
        }
    }
}

/**
 * Text entry as a settings row (tvOS style): label left, value right in the quiet value colour, the focus pill
 * like every other row. OK starts typing (system keyboard), BACK ends it; no instruction text in the row.
 */
@Composable
internal fun AppleSettingsTextFieldRow(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(12.dp)
    val titleInk = if (focused) AppleFocusPillInk else Color.White.copy(alpha = 0.88f)
    val valueInk = if (focused) AppleFocusPillInk else Color.White.copy(alpha = 0.50f)

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        readOnly = !editing,
        singleLine = true,
        textStyle = TextStyle(
            color = valueInk,
            fontFamily = ManropeFontFamily,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End
        ),
        cursorBrush = SolidColor(if (editing) AppleFocusPillInk else Color.Transparent),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused && editing) {
                    editing = false
                    keyboard?.hide()
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter -> if (!editing) {
                        editing = true
                        keyboard?.show()
                        true
                    } else false
                    Key.Back, Key.Escape -> if (editing) {
                        editing = false
                        keyboard?.hide()
                        true
                    } else false
                    else -> false
                }
            },
        decorationBox = { field ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(if (focused) AppleFocusPillBg else Color.Transparent)
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = title,
                    style = TextStyle(shadow = glassLabelShadow(onPill = focused)),
                    color = titleInk,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = valueInk.copy(alpha = valueInk.alpha * 0.6f),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                    field()
                }
            }
        }
    )
}

/**
 * Protocol picker as a tvOS menu row: „Protokoll  https://“; OK opens the two choices in place, picking one closes
 * them and returns the focus to the row.
 */
@Composable
internal fun AppleSchemePickerRow(
    title: String,
    scheme: UrlScheme,
    onSelect: (UrlScheme) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    var wasExpanded by remember { mutableStateOf(false) }
    val rowFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val optionFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(expanded) {
        if (expanded) {
            wasExpanded = true
            com.plexcinema.core.designsystem.navigation.requestFocusSafely(optionFocus)
        } else if (wasExpanded) {
            com.plexcinema.core.designsystem.navigation.requestFocusSafely(rowFocus)
        }
    }
    Column(modifier) {
        AppleSettingsValueRow(
            title = title,
            value = scheme.prefix,
            clickable = true,
            modifier = Modifier.focusRequester(rowFocus),
            onClick = { expanded = !expanded }
        )
        if (expanded) {
            UrlScheme.entries.forEach { option ->
                AppleSettingsRadioRow(
                    title = option.prefix,
                    selected = option == scheme,
                    modifier = Modifier.padding(start = 16.dp)
                        .then(if (option == scheme) Modifier.focusRequester(optionFocus) else Modifier),
                    onSelect = {
                        onSelect(option)
                        expanded = false
                    }
                )
            }
        }
    }
}
