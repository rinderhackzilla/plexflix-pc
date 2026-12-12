package com.plexcinema.core.designsystem.navigation

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.focus.FocusRequester
import com.plexcinema.domain.model.ContextualFocusSnapshot
import com.plexcinema.domain.usecase.ContextualMediaAction
import com.plexcinema.domain.usecase.ContextualMediaTarget
import com.plexcinema.domain.usecase.ContextualMenuScreenContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Anfrage zum Öffnen des zentralen Velvet-Gallery-Kontextmenüs (UX-009 / UX-009.2).
 */
data class ContextualMenuRequest(
    val target: ContextualMediaTarget,
    val screenContext: ContextualMenuScreenContext = ContextualMenuScreenContext(),
    val focusSnapshot: ContextualFocusSnapshot? = null,
    val onBeforeNavigate: () -> Unit = {},
    val onActionCompleted: (ContextualMediaAction) -> Unit = {}
)

/**
 * Hält eine direkte Referenz auf den [FocusRequester] des Elements, das das Kontextmenü per
 * Long-Press geöffnet hat, sowie einen optionalen [ContextualFocusSnapshot] für die
 * deterministische Fokuswiederherstellung nach mutierenden Medienaktionen (UX-009.2).
 */
class ContextualMenuFocusBridge {
    var lastTriggerFocusRequester: FocusRequester? = null
    var openedFromHeldConfirmKey: Boolean = false

    /** Card that has the focus right now; Home gives the focus back to it when the sidebar closes. */
    var focusedItemRequester: FocusRequester? = null
        private set

    fun onItemFocusChanged(requester: FocusRequester, focused: Boolean) {
        if (focused) {
            focusedItemRequester = requester
        } else if (focusedItemRequester === requester) {
            focusedItemRequester = null
        }
    }
    var onOpeningConfirmKeyReleased: (() -> Unit)? = null

    private val _pendingFocusSnapshot = MutableStateFlow<ContextualFocusSnapshot?>(null)
    val pendingFocusSnapshot: StateFlow<ContextualFocusSnapshot?> = _pendingFocusSnapshot.asStateFlow()

    fun setPendingFocusSnapshot(snapshot: ContextualFocusSnapshot?) {
        _pendingFocusSnapshot.value = snapshot
    }

    fun clearPendingFocusSnapshot(originKey: String? = null) {
        if (originKey == null || _pendingFocusSnapshot.value?.originKey == originKey) {
            _pendingFocusSnapshot.value = null
        }
    }

    fun consumeOpenedFromHeldConfirmKey(): Boolean {
        val value = openedFromHeldConfirmKey
        openedFromHeldConfirmKey = false
        return value
    }

    fun notifyConfirmKeyReleased() {
        openedFromHeldConfirmKey = false
        onOpeningConfirmKeyReleased?.invoke()
    }
}

/**
 * Zentraler CompositionLocal-Einstieg für das app-weite Kontextmenü-Overlay.
 */
val LocalContextualMenuLauncher = staticCompositionLocalOf<(ContextualMenuRequest) -> Unit> { {} }

val LocalContextualMenuFocusBridge = staticCompositionLocalOf<ContextualMenuFocusBridge?> { null }
