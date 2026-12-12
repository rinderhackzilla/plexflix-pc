package com.plexcinema.core.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.R
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.domain.model.ContextualMenuReleaseGuard
import com.plexcinema.domain.model.DialogConfirmKeyEffect
import com.plexcinema.domain.usecase.ContextualMediaAction
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Velvet-Gallery-Kontextmenü-Overlay (UX-009).
 *
 * Zeigt ausschließlich die durch [ContextualActionMenuPolicy] freigegebenen Aktionen
 * in einem kompakten, zentrierten, transluzenten Glass-Dialog mit vorab erwärmtem
 * Hintergrund-Blur, dezenter Fade-/Scale-Animation, Fokus-Trap und zurückhaltendem Crimson-Fokus.
 */
@Composable
fun VelvetContextualActionDialog(
    visible: Boolean,
    title: String,
    subtitle: String? = null,
    actions: List<ContextualMediaAction>,
    busyAction: ContextualMediaAction? = null,
    errorMessage: String? = null,
    releaseGuard: ContextualMenuReleaseGuard = remember { ContextualMenuReleaseGuard() },
    backdrop: @Composable (Modifier, BackdropCaptureGuard) -> Unit = { _, _ -> },
    onSelectAction: (ContextualMediaAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var mountOverlay by remember { mutableStateOf(visible) }
    var interactive by remember { mutableStateOf(visible) }
    val glassAlpha = remember { Animatable(if (visible) 1f else 0f) }
    val contentAlpha = remember { Animatable(if (visible) 1f else 0f) }
    val (captureGuard, guardedForeground) = rememberBackdropCaptureGuard()

    val actionRequesters = remember(actions) { List(actions.size) { FocusRequester() } }

    DisposableEffect(Unit) {
        onDispose {
            releaseGuard.reset()
        }
    }

    LaunchedEffect(visible, actions.size) {
        if (visible && actions.isNotEmpty()) {
            interactive = false
            mountOverlay = true
            glassAlpha.snapTo(0f)
            contentAlpha.snapTo(0f)
            // Zwei Frames Pre-Warm für BlurView vor dem ersten sichtbaren Frame
            withFrameNanos { }
            withFrameNanos { }
            coroutineScope {
                launch { glassAlpha.animateTo(1f, tween(durationMillis = 160, easing = FastOutSlowInEasing)) }
                launch { contentAlpha.animateTo(1f, tween(durationMillis = 140, easing = FastOutSlowInEasing)) }
            }
            interactive = true
            withFrameNanos { }
            actionRequesters.firstOrNull()?.let { first ->
                runCatching { first.requestFocus() }
            }
        } else {
            interactive = false
            releaseGuard.reset()
            coroutineScope {
                launch { contentAlpha.animateTo(0f, tween(durationMillis = 90, easing = FastOutSlowInEasing)) }
                launch { glassAlpha.animateTo(0f, tween(durationMillis = 120, easing = FastOutSlowInEasing)) }
            }
            mountOverlay = false
        }
    }

    if (!mountOverlay || actions.isEmpty()) return

    val panelShape = RoundedCornerShape(24.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f * glassAlpha.value))
            .onPreviewKeyEvent { event ->
                val isConfirm = event.key == Key.DirectionCenter ||
                    event.key == Key.Enter ||
                    event.key == Key.NumPadEnter
                when {
                    isConfirm && event.type == KeyEventType.KeyDown -> {
                        releaseGuard.onDialogConfirmKeyDown(event.nativeKeyEvent.repeatCount) ==
                            DialogConfirmKeyEffect.CONSUME_ONLY
                    }
                    isConfirm && event.type == KeyEventType.KeyUp -> {
                        releaseGuard.onDialogConfirmKeyUp() == DialogConfirmKeyEffect.CONSUME_ONLY
                    }
                    event.type == KeyEventType.KeyDown && (event.key == Key.Back || event.key == Key.Escape) -> {
                        if (busyAction == null) {
                            releaseGuard.reset()
                            onDismiss()
                        }
                        true
                    }
                    // D-Pad LEFT/RIGHT innerhalb des Dialogs abfangen, damit die Sidebar niemals öffnet
                    event.type == KeyEventType.KeyDown &&
                        (event.key == Key.DirectionLeft || event.key == Key.DirectionRight) -> true
                    else -> false
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 300.dp, max = 360.dp)
                .graphicsLayer {
                    val a = glassAlpha.value
                    alpha = a
                    val scale = 0.96f + 0.04f * a
                    scaleX = scale
                    scaleY = scale
                }
                .shadow(
                    elevation = 24.dp,
                    shape = panelShape,
                    ambientColor = Color.Black.copy(alpha = 0.55f),
                    spotColor = Color.Black.copy(alpha = 0.70f)
                )
                .clip(panelShape)
        ) {
            backdrop(
                Modifier
                    .matchParentSize()
                    .clip(panelShape),
                captureGuard
            )
            // Tint and actions draw into one layer the capture guard hides while the live blur captures the screen.
            Box(modifier = guardedForeground) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xDE27272E), Color(0xE81A1A20), Color(0xEE131318))
                        )
                    )
                    .border(0.6.dp, Color.White.copy(alpha = 0.12f), panelShape)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = contentAlpha.value }
                    .focusProperties { canFocus = interactive }
                    .padding(horizontal = 14.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            color = Color.White.copy(alpha = 0.52f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                actions.forEachIndexed { index, action ->
                    val requester = actionRequesters[index]
                    val upTarget = if (index > 0) actionRequesters[index - 1] else requester
                    val downTarget = if (index < actionRequesters.lastIndex) actionRequesters[index + 1] else requester
                    if (index > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 46.dp, end = 10.dp)
                                .height(0.5.dp)
                                .background(Color.White.copy(alpha = 0.06f))
                        )
                    }
                    ContextualActionRowItem(
                        action = action,
                        isBusy = busyAction == action,
                        enabled = busyAction == null,
                        modifier = Modifier
                            .focusRequester(requester)
                            .focusProperties {
                                up = upTarget
                                down = downTarget
                                left = requester
                                right = requester
                            },
                        onClick = {
                            if (busyAction == null && releaseGuard.canExecuteAction()) {
                                onSelectAction(action)
                            }
                        }
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = errorMessage,
                        color = CinemaColors.MissingCrimson,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun ContextualActionRowItem(
    action: ContextualMediaAction,
    isBusy: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val rowShape = RoundedCornerShape(12.dp)
    val pillBg = DeckButtonColors.Focused
    val pillInk = DeckButtonColors.OnFocused

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .then(
                if (focused) {
                    Modifier.shadow(6.dp, rowShape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.35f))
                } else {
                    Modifier
                }
            )
            .clip(rowShape)
            .background(if (focused) pillBg else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (focused) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.09f)),
            contentAlignment = Alignment.Center
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = if (focused) pillInk else Color.White
                )
            } else {
                Icon(
                    imageVector = action.iconVector(),
                    contentDescription = null,
                    tint = if (focused) pillInk else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Text(
            text = action.localizedLabel(),
            color = if (focused) pillInk else Color.White.copy(alpha = 0.90f),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium, // one weight in every state: Manrope runs wider when bolder, so the label would jump on focus
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ContextualMediaAction.localizedLabel(): String = when (this) {
    ContextualMediaAction.REMOVE_FROM_CONTINUE_WATCHING -> stringResource(R.string.ctx_remove_continue_watching)
    ContextualMediaAction.GO_TO_SERIES -> stringResource(R.string.ctx_go_to_series)
    ContextualMediaAction.GO_TO_SEASON -> stringResource(R.string.ctx_go_to_season)
    ContextualMediaAction.MARK_WATCHED -> stringResource(R.string.ctx_mark_watched)
    ContextualMediaAction.MARK_UNWATCHED -> stringResource(R.string.ctx_mark_unwatched)
}

fun ContextualMediaAction.labelDe(): String = when (this) {
    ContextualMediaAction.REMOVE_FROM_CONTINUE_WATCHING -> "Aus Fortsetzen entfernen"
    ContextualMediaAction.GO_TO_SERIES -> "Zur Serie"
    ContextualMediaAction.GO_TO_SEASON -> "Zur Staffel"
    ContextualMediaAction.MARK_WATCHED -> "Als gesehen markieren"
    ContextualMediaAction.MARK_UNWATCHED -> "Als ungesehen markieren"
}

private fun ContextualMediaAction.iconVector(): ImageVector = when (this) {
    ContextualMediaAction.REMOVE_FROM_CONTINUE_WATCHING -> Icons.Rounded.BookmarkRemove
    ContextualMediaAction.GO_TO_SERIES -> Icons.Rounded.Tv
    ContextualMediaAction.GO_TO_SEASON -> Icons.Rounded.VideoLibrary
    ContextualMediaAction.MARK_WATCHED -> Icons.Rounded.CheckCircleOutline
    ContextualMediaAction.MARK_UNWATCHED -> Icons.Rounded.RadioButtonUnchecked
}
