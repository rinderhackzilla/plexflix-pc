package com.plexcinema.playback

import com.plexcinema.domain.model.NextEpisodeInfo

sealed interface NextEpisodeCountdownState {
    data object Hidden : NextEpisodeCountdownState

    data class Visible(
        val episodeRatingKey: String,
        val nextEpisode: NextEpisodeInfo,
        val autoPlayEnabled: Boolean,
        val totalSeconds: Int,
        val remainingSeconds: Int,
        val isCancelled: Boolean = false,
        val hasTriggered: Boolean = false
    ) : NextEpisodeCountdownState {
        val isCountdownActive: Boolean
            get() = autoPlayEnabled && !isCancelled && !hasTriggered && remainingSeconds > 0
    }
}

/**
 * Pure Kotlin state machine for PLAY-006 Auto-Play Next Episode countdown.
 *
 * Guarantees:
 * - Duplicate STATE_ENDED events for the same episode run are idempotent.
 * - Stale callbacks from an earlier ratingKey are ignored.
 * - Cancellation stops the countdown while keeping the end screen visible.
 * - Auto-play disabled shows the screen without starting a countdown.
 * - Countdown ticks never cause duplicate auto-play triggers.
 */
class NextEpisodeCountdownStateMachine {

    private var activeEpisodeKey: String? = null
    private var endedForCurrentEpisode: Boolean = false
    private var state: NextEpisodeCountdownState = NextEpisodeCountdownState.Hidden

    val currentState: NextEpisodeCountdownState
        get() = state

    fun resetForEpisode(episodeRatingKey: String?): NextEpisodeCountdownState {
        activeEpisodeKey = episodeRatingKey?.takeIf { it.isNotBlank() }
        endedForCurrentEpisode = false
        state = NextEpisodeCountdownState.Hidden
        return state
    }

    fun onPlaybackEnded(
        episodeRatingKey: String,
        nextEpisode: NextEpisodeInfo?,
        autoPlayEnabled: Boolean,
        countdownSeconds: Int
    ): NextEpisodeCountdownState {
        if (episodeRatingKey.isBlank() || episodeRatingKey != activeEpisodeKey) {
            return state
        }
        if (endedForCurrentEpisode) {
            return state
        }
        endedForCurrentEpisode = true

        if (nextEpisode == null) {
            state = NextEpisodeCountdownState.Hidden
            return state
        }

        val clampedTotal = countdownSeconds.coerceIn(1, 10)
        state = NextEpisodeCountdownState.Visible(
            episodeRatingKey = episodeRatingKey,
            nextEpisode = nextEpisode,
            autoPlayEnabled = autoPlayEnabled,
            totalSeconds = clampedTotal,
            remainingSeconds = if (autoPlayEnabled) clampedTotal else 0,
            isCancelled = !autoPlayEnabled,
            hasTriggered = false
        )
        return state
    }

    /**
     * Advances the countdown by 1 second. Returns the [NextEpisodeInfo] to start
     * ONLY on the exact transition to 0; returns null on all other ticks or if stale/cancelled.
     */
    fun tickSecond(episodeRatingKey: String): Pair<NextEpisodeCountdownState, NextEpisodeInfo?> {
        val current = state as? NextEpisodeCountdownState.Visible ?: return state to null
        if (episodeRatingKey != activeEpisodeKey || current.episodeRatingKey != episodeRatingKey) {
            return state to null
        }
        if (!current.isCountdownActive) {
            return state to null
        }
        val nextRemaining = (current.remainingSeconds - 1).coerceAtLeast(0)
        return if (nextRemaining == 0) {
            val updated = current.copy(remainingSeconds = 0, hasTriggered = true)
            state = updated
            updated to updated.nextEpisode
        } else {
            val updated = current.copy(remainingSeconds = nextRemaining)
            state = updated
            updated to null
        }
    }

    fun cancelCountdown(episodeRatingKey: String): NextEpisodeCountdownState {
        val current = state as? NextEpisodeCountdownState.Visible ?: return state
        if (episodeRatingKey != activeEpisodeKey || current.episodeRatingKey != episodeRatingKey) {
            return state
        }
        if (current.hasTriggered) return state
        state = current.copy(isCancelled = true, remainingSeconds = 0)
        return state
    }

    fun triggerImmediateStart(episodeRatingKey: String): NextEpisodeInfo? {
        val current = state as? NextEpisodeCountdownState.Visible ?: return null
        if (episodeRatingKey != activeEpisodeKey || current.episodeRatingKey != episodeRatingKey) {
            return null
        }
        if (current.hasTriggered) return null
        state = current.copy(remainingSeconds = 0, hasTriggered = true)
        return current.nextEpisode
    }

    fun onReplayFromStart(episodeRatingKey: String): NextEpisodeCountdownState {
        if (episodeRatingKey != activeEpisodeKey) return state
        endedForCurrentEpisode = false
        state = NextEpisodeCountdownState.Hidden
        return state
    }

    fun clearOnLifecycleStopOrExit(): NextEpisodeCountdownState {
        activeEpisodeKey = null
        endedForCurrentEpisode = false
        state = NextEpisodeCountdownState.Hidden
        return state
    }
}
