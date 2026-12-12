package com.plexcinema.core.designsystem.navigation

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import com.plexcinema.domain.model.ContextualFocusFallbackPolicy
import com.plexcinema.domain.model.NavigationFocusStore

/**
 * Provides the single shared [NavigationFocusStore] across all NavHost destinations (NAV-002).
 */
val LocalNavigationFocusStore = staticCompositionLocalOf { NavigationFocusStore() }

/**
 * Safely requests focus on a [FocusRequester] after layout/composition settles, without
 * crashing on detached nodes or entering infinite retry loops.
 *
 * V2: returns `true` only when the target really holds focus afterwards. In Compose 1.7 `requestFocus()` returns
 * nothing and silently drops a request whose target is not composed or cannot take focus; the old "no exception =
 * success" check reported such requests as done, so callers skipped their fallbacks. Each attempt waits one frame,
 * so a target that is composed a frame later is still reached; after [maxFrames] attempts it gives up.
 */
suspend fun requestFocusSafely(requester: FocusRequester, maxFrames: Int = 5): Boolean {
    repeat(maxFrames.coerceAtLeast(1)) {
        withFrameNanos { }
        val requested = runCatching { requester.requestFocus() }.isSuccess
        if (requested && requester.holdsFocus()) return true
    }
    return false
}

/**
 * Whether the focus target behind this requester is the focused element. `captureFocus()` succeeds only on the target
 * that currently has focus; it is released again right away, so focus and key handling stay unchanged.
 * Requesters must sit on the focusable element itself (not on a container), which is the case for all callers.
 */
fun FocusRequester.holdsFocus(): Boolean = runCatching {
    if (captureFocus()) {
        freeFocus()
        true
    } else {
        false
    }
}.getOrDefault(false)

/**
 * Scrollt eine [LazyListState] nur dann minimal, wenn [targetIndex] aktuell nicht vollständig im
 * Viewport sichtbar ist (UX-009.3). Vermeidet sichtbare Seitensprünge bei Fokuswiederherstellung.
 */
suspend fun LazyListState.scrollMinimalIfNeeded(targetIndex: Int) {
    if (targetIndex < 0) return
    val info = layoutInfo
    val start = info.viewportStartOffset
    val end = info.viewportEndOffset
    val fullyVisible = info.visibleItemsInfo
        .filter { it.offset >= start && (it.offset + it.size) <= end }
        .mapTo(HashSet()) { it.index }
    if (!ContextualFocusFallbackPolicy.shouldScrollToMakeVisible(targetIndex, fullyVisible)) {
        return
    }
    val visibleItem = info.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (visibleItem != null) {
        val delta = when {
            visibleItem.offset < start -> (visibleItem.offset - start).toFloat()
            visibleItem.offset + visibleItem.size > end -> (visibleItem.offset + visibleItem.size - end).toFloat()
            else -> 0f
        }
        if (delta != 0f) scrollBy(delta)
        return
    }
    val firstVisible = info.visibleItemsInfo.firstOrNull()?.index ?: 0
    if (targetIndex < firstVisible) {
        scrollToItem(targetIndex)
    } else {
        scrollToItem(targetIndex)
    }
}

/**
 * Scrollt eine [LazyGridState] nur dann minimal, wenn [targetIndex] aktuell nicht vollständig im
 * Viewport sichtbar ist (UX-009.3).
 */
suspend fun LazyGridState.scrollMinimalIfNeeded(targetIndex: Int) {
    if (targetIndex < 0) return
    val info = layoutInfo
    val start = info.viewportStartOffset
    val end = info.viewportEndOffset
    val fullyVisible = info.visibleItemsInfo
        .filter { it.offset.y >= start && (it.offset.y + it.size.height) <= end }
        .mapTo(HashSet()) { it.index }
    if (!ContextualFocusFallbackPolicy.shouldScrollToMakeVisible(targetIndex, fullyVisible)) {
        return
    }
    val visibleItem = info.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (visibleItem != null) {
        val delta = when {
            visibleItem.offset.y < start -> (visibleItem.offset.y - start).toFloat()
            visibleItem.offset.y + visibleItem.size.height > end -> (visibleItem.offset.y + visibleItem.size.height - end).toFloat()
            else -> 0f
        }
        if (delta != 0f) scrollBy(delta)
        return
    }
    scrollToItem(targetIndex)
}
