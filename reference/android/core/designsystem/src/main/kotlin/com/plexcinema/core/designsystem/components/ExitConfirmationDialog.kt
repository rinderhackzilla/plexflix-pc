package com.plexcinema.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.R

/**
 * Apple-tvOS-Rauchglas-Bestätigungsdialog vor dem Beenden der App (NAV-001).
 * Fokussiert standardmäßig „Abbrechen“; BACK entspricht „Abbrechen“ (BACK behandelt der Aufrufer).
 *
 * M5 SE2e: dieselbe Komponente bestätigt die Seerr-Anfrage. Ohne die optionalen Texte bleibt sie der
 * Beenden-Dialog. [confirmEnabled] = false macht die Bestätigung wirkungslos (laufende Anfrage).
 */
@Composable
fun ExitConfirmationDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    onConfirmExit: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    message: String? = null,
    cancelLabel: String? = null,
    confirmLabel: String? = null,
    destructiveConfirm: Boolean = true,
    confirmEnabled: Boolean = true,
) {
    if (!visible) return

    val cancelFocus = remember { FocusRequester() }
    val exitFocus = remember { FocusRequester() }
    val panelShape = RoundedCornerShape(24.dp)

    LaunchedEffect(visible) {
        if (visible) {
            withFrameNanos { }
            runCatching { cancelFocus.requestFocus() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.52f))
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.DirectionUp || event.key == Key.DirectionDown)
                ) {
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 390.dp)
                .shadow(
                    elevation = 24.dp,
                    shape = panelShape,
                    ambientColor = Color.Black.copy(alpha = 0.55f),
                    spotColor = Color.Black.copy(alpha = 0.70f)
                )
                .clip(panelShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xE827272E), Color(0xF01A1A20), Color(0xF5131318))
                    )
                )
                .border(0.6.dp, Color.White.copy(alpha = 0.12f), panelShape)
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title ?: stringResource(R.string.exit_dialog_title),
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Text(
                text = message ?: stringResource(R.string.exit_dialog_message),
                color = Color.White.copy(alpha = 0.58f),
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExitDialogPillAction(
                    label = cancelLabel ?: stringResource(R.string.exit_dialog_cancel),
                    destructive = false,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(cancelFocus)
                        .focusProperties {
                            left = cancelFocus
                            right = exitFocus
                            up = cancelFocus
                            down = cancelFocus
                        },
                    onClick = onDismiss
                )
                ExitDialogPillAction(
                    label = confirmLabel ?: stringResource(R.string.exit_dialog_confirm),
                    destructive = destructiveConfirm,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(exitFocus)
                        .focusProperties {
                            left = cancelFocus
                            right = exitFocus
                            up = exitFocus
                            down = exitFocus
                        },
                    onClick = { if (confirmEnabled) onConfirmExit() }
                )
            }
        }
    }
}

@Composable
private fun ExitDialogPillAction(
    label: String,
    destructive: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val bg = when {
        // Destructive stays on white so its red reads; every other focus takes the theme accent.
        focused && destructive -> Color(0xF5F5F7FA)
        focused -> DeckButtonColors.Focused
        else -> Color.White.copy(alpha = 0.08f)
    }
    val ink = when {
        focused && destructive -> Color(0xFFB91C1C)
        focused -> DeckButtonColors.OnFocused
        destructive -> Color(0xFFF87171)
        else -> Color.White.copy(alpha = 0.90f)
    }
    Box(
        modifier = modifier
            .height(40.dp)
            .then(
                if (focused) {
                    Modifier.shadow(6.dp, shape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.35f))
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .background(bg)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = ink,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium // one weight in every state: Manrope runs wider when bolder, so the label would jump on focus
        )
    }
}
