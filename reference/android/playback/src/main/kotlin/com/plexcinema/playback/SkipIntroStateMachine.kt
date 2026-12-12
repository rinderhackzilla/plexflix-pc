package com.plexcinema.playback

import com.plexcinema.core.common.AppText
import com.plexcinema.domain.model.PlexMarkerType
import com.plexcinema.domain.model.PlexMediaMarker

enum class SkipIntroState { UNAVAILABLE, BEFORE_INTRO, IN_INTRO, SKIPPED, DISMISSED, COMPLETED }

enum class SkipMarkerActionType(private val labelDe: String, private val labelEn: String) {
    INTRO("Intro überspringen", "Skip intro"),
    CREDITS("Abspann überspringen", "Skip credits");

    val label: String get() = AppText.pick(labelDe, labelEn)
}

data class ActiveSkipAction(
    val type: SkipMarkerActionType,
    val label: String,
    val targetMs: Long
)

/**
 * Pure, pass-local skip policy for Intro (PLAY-003) and Credits (PLAY-004).
 * Tracks each marker type independently because live PMS marker IDs are not unique.
 */
class PlaybackSkipStateMachine {
    private enum class TerminalAction { SKIPPED, DISMISSED }

    private var ratingKey: String? = null
    private var introMarker: PlexMediaMarker? = null
    private var creditsMarker: PlexMediaMarker? = null
    private var introTerminal: TerminalAction? = null
    private var creditsTerminal: TerminalAction? = null

    fun reset(newRatingKey: String, durationMs: Long, markers: List<PlexMediaMarker>): ActiveSkipAction? {
        if (ratingKey != newRatingKey) {
            introTerminal = null
            creditsTerminal = null
        }
        ratingKey = newRatingKey
        introMarker = sanitizeMarker(markers, PlexMarkerType.INTRO, durationMs)
        creditsMarker = sanitizeMarker(markers, PlexMarkerType.CREDITS, durationMs)
        return activeActionAt(0L, isScrubbing = false)
    }

    fun activeActionAt(positionMs: Long, isScrubbing: Boolean): ActiveSkipAction? {
        if (isScrubbing) return null
        val activeIntro = introMarker?.takeIf {
            introTerminal == null && positionMs in it.startTimeOffsetMs until it.endTimeOffsetMs
        }
        val activeCredits = creditsMarker?.takeIf {
            creditsTerminal == null && positionMs in it.startTimeOffsetMs until it.endTimeOffsetMs
        }
        val chosen = when {
            activeIntro != null && activeCredits != null -> {
                if (activeCredits.startTimeOffsetMs > activeIntro.startTimeOffsetMs) {
                    SkipMarkerActionType.CREDITS to activeCredits
                } else {
                    SkipMarkerActionType.INTRO to activeIntro
                }
            }
            activeIntro != null -> SkipMarkerActionType.INTRO to activeIntro
            activeCredits != null -> SkipMarkerActionType.CREDITS to activeCredits
            else -> null
        } ?: return null

        return ActiveSkipAction(
            type = chosen.first,
            label = chosen.first.label,
            targetMs = chosen.second.endTimeOffsetMs
        )
    }

    fun skipActive(positionMs: Long, isScrubbing: Boolean): Long? {
        val active = activeActionAt(positionMs, isScrubbing) ?: return null
        when (active.type) {
            SkipMarkerActionType.INTRO -> introTerminal = TerminalAction.SKIPPED
            SkipMarkerActionType.CREDITS -> creditsTerminal = TerminalAction.SKIPPED
        }
        return active.targetMs
    }

    /**
     * PLAY-003/004 auto skip: while playing, jumps over the active marker once, as if the skip button had been
     * pressed. Returns the seek target, or null when switched off, paused, scrubbing or no marker is active.
     * A marker skipped once stays skipped, so seeking back into it plays it normally.
     */
    fun autoSkip(positionMs: Long, isScrubbing: Boolean, isPlaying: Boolean, enabled: Boolean): Long? {
        if (!enabled || !isPlaying) return null
        return skipActive(positionMs, isScrubbing)
    }

    fun dismissActive(positionMs: Long, isScrubbing: Boolean): ActiveSkipAction? {
        val active = activeActionAt(positionMs, isScrubbing) ?: return null
        when (active.type) {
            SkipMarkerActionType.INTRO -> introTerminal = TerminalAction.DISMISSED
            SkipMarkerActionType.CREDITS -> creditsTerminal = TerminalAction.DISMISSED
        }
        return activeActionAt(positionMs, isScrubbing)
    }

    fun clear() {
        ratingKey = null
        introMarker = null
        creditsMarker = null
        introTerminal = null
        creditsTerminal = null
    }

    private fun sanitizeMarker(
        markers: List<PlexMediaMarker>,
        type: PlexMarkerType,
        durationMs: Long
    ): PlexMediaMarker? {
        return markers.firstOrNull {
            it.type == type &&
                it.startTimeOffsetMs >= 0L &&
                it.endTimeOffsetMs > it.startTimeOffsetMs &&
                (durationMs <= 0L || it.startTimeOffsetMs < durationMs)
        }?.let { marker ->
            val clampedEnd = if (durationMs > 0L) marker.endTimeOffsetMs.coerceAtMost(durationMs) else marker.endTimeOffsetMs
            marker.copy(endTimeOffsetMs = clampedEnd)
        }?.takeIf { it.endTimeOffsetMs > it.startTimeOffsetMs }
    }
}

/** Pure, pass-local intro policy. It consumes the existing player telemetry; it never polls. */
class SkipIntroStateMachine {
    private var ratingKey: String? = null
    private var intro: PlexMediaMarker? = null
    private var terminal: SkipIntroState? = null

    fun reset(newRatingKey: String, durationMs: Long, markers: List<PlexMediaMarker>): SkipIntroState {
        // A foreground reload of the same item is still the same playback pass. Retain a
        // deliberate skip/dismiss, but never carry it across episode changes.
        if (ratingKey != newRatingKey) terminal = null
        ratingKey = newRatingKey
        intro = markers.firstOrNull {
            it.type == PlexMarkerType.INTRO && it.startTimeOffsetMs >= 0L &&
                it.endTimeOffsetMs > it.startTimeOffsetMs && (durationMs <= 0L || it.startTimeOffsetMs < durationMs)
        }?.let { it.copy(endTimeOffsetMs = if (durationMs > 0) it.endTimeOffsetMs.coerceAtMost(durationMs) else it.endTimeOffsetMs) }
            ?.takeIf { it.endTimeOffsetMs > it.startTimeOffsetMs }
        return stateAt(0L, isScrubbing = false)
    }

    fun stateAt(positionMs: Long, isScrubbing: Boolean): SkipIntroState {
        terminal?.let { return it }
        val marker = intro ?: return SkipIntroState.UNAVAILABLE
        if (positionMs >= marker.endTimeOffsetMs) return SkipIntroState.COMPLETED
        if (isScrubbing) return if (positionMs < marker.startTimeOffsetMs) SkipIntroState.BEFORE_INTRO else SkipIntroState.UNAVAILABLE
        return if (positionMs in marker.startTimeOffsetMs until marker.endTimeOffsetMs) SkipIntroState.IN_INTRO else SkipIntroState.BEFORE_INTRO
    }

    fun skipTargetMs(): Long? {
        if (terminal != null) return null
        return intro?.endTimeOffsetMs?.also { terminal = SkipIntroState.SKIPPED }
    }
    fun dismiss(): SkipIntroState { terminal = SkipIntroState.DISMISSED; return SkipIntroState.DISMISSED }
    fun clear() { ratingKey = null; intro = null; terminal = null }
}
