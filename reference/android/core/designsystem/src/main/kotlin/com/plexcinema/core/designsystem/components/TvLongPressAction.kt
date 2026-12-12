package com.plexcinema.core.designsystem.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import com.plexcinema.core.designsystem.navigation.LocalContextualMenuFocusBridge
import com.plexcinema.domain.model.TvLongPressEventEffect
import com.plexcinema.domain.model.TvLongPressStateMachine
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Zentraler TV-Interaktions-Modifier für kurzen OK/CENTER-Klick und Long-Press (~500 ms) (UX-009).
 *
 * - Kein doppeltes `.clickable(...)`: bei aktivem [onLongPress] wird ausschließlich ein einziger
 *   Key-/Pointer-Pfad verwendet, sodass Long-Press niemals eine zweite Click-Aktion auslöst.
 * - Ist [onLongPress] `null`, verhält sich der Modifier exakt wie ein reguläres `.clickable(...)`.
 * - D-Pad-Richtungstasten, BACK und Fokusverlust brechen einen laufenden Long-Press-Timer sofort ab.
 */
fun Modifier.tvLongPressAction(
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    enabled: Boolean = true,
    onFocusStateChanged: ((Boolean) -> Unit)? = null
): Modifier = composed {
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnFocusChanged by rememberUpdatedState(onFocusStateChanged)

    if (onLongPress == null) {
        return@composed this
            .then(
                if (onFocusStateChanged != null) {
                    Modifier.onFocusChanged { currentOnFocusChanged?.invoke(it.isFocused) }
                } else {
                    Modifier
                }
            )
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { currentOnClick() }
            )
    }

    val scope = rememberCoroutineScope()
    val viewConfig = LocalViewConfiguration.current
    val timeoutMs = remember(viewConfig) {
        viewConfig.longPressTimeoutMillis.coerceIn(400L, 650L)
    }
    val stateMachine = remember { TvLongPressStateMachine() }
    val timerHolder = remember { object { var job: Job? = null } }
    val selfFocusRequester = remember { FocusRequester() }
    val focusBridge = LocalContextualMenuFocusBridge.current

    fun triggerLongPressWithFocusSave(openedFromHeldKey: Boolean) {
        focusBridge?.lastTriggerFocusRequester = selfFocusRequester
        focusBridge?.openedFromHeldConfirmKey = openedFromHeldKey
        currentOnLongPress?.invoke()
    }

    fun cancelTimer() {
        timerHolder.job?.cancel()
        timerHolder.job = null
    }

    DisposableEffect(Unit) {
        onDispose {
            cancelTimer()
            stateMachine.onFocusLost()
        }
    }

    this
        .focusRequester(selfFocusRequester)
        .onFocusChanged { state ->
            if (!state.isFocused) {
                cancelTimer()
                stateMachine.onFocusLost()
            }
            focusBridge?.onItemFocusChanged(selfFocusRequester, state.isFocused)
            currentOnFocusChanged?.invoke(state.isFocused)
        }
        .focusable(enabled = enabled)
        .onPreviewKeyEvent { event ->
            if (!enabled) return@onPreviewKeyEvent false
            val key = event.key
            val isConfirm = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter
            val isDirectionalOrBack = key == Key.DirectionLeft ||
                key == Key.DirectionRight ||
                key == Key.DirectionUp ||
                key == Key.DirectionDown ||
                key == Key.Back ||
                key == Key.Escape

            when {
                isConfirm && event.type == KeyEventType.KeyDown -> {
                    val native = event.nativeKeyEvent
                    val effect = stateMachine.onConfirmKeyDown(
                        repeatCount = native.repeatCount,
                        isNativeLongPress = native.isLongPress
                    )
                    when (effect) {
                        TvLongPressEventEffect.START_TIMER -> {
                            cancelTimer()
                            timerHolder.job = scope.launch {
                                delay(timeoutMs)
                                if (stateMachine.onTimerElapsed()) {
                                    triggerLongPressWithFocusSave(openedFromHeldKey = true)
                                }
                            }
                            true
                        }
                        TvLongPressEventEffect.TRIGGER_LONG_PRESS -> {
                            cancelTimer()
                            triggerLongPressWithFocusSave(openedFromHeldKey = true)
                            true
                        }
                        TvLongPressEventEffect.CONSUME_ONLY -> true
                        else -> false
                    }
                }
                isConfirm && event.type == KeyEventType.KeyUp -> {
                    cancelTimer()
                    when (stateMachine.onConfirmKeyUp()) {
                        TvLongPressEventEffect.TRIGGER_SHORT_CLICK -> {
                            currentOnClick()
                            true
                        }
                        TvLongPressEventEffect.CONSUME_ONLY -> {
                            focusBridge?.notifyConfirmKeyReleased()
                            true
                        }
                        else -> false
                    }
                }
                isDirectionalOrBack && event.type == KeyEventType.KeyDown -> {
                    if (stateMachine.onDirectionalOrBackKeyDown() == TvLongPressEventEffect.CANCEL_AND_PASS_THROUGH) {
                        cancelTimer()
                    }
                    false
                }
                else -> false
            }
        }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            detectTapGestures(
                onTap = { currentOnClick() },
                onLongPress = { triggerLongPressWithFocusSave(openedFromHeldKey = false) }
            )
        }
}
