package com.plexcinema.playback

/**
 * PLAY-007 (Designsystem v7, 13.9): Tastenmatrix des Players als reine, testbare Funktion.
 *
 * Der Player-Screen übersetzt Compose-Tasten in [PlayerRemoteKey] und bestimmt die [PlayerFocusZone].
 * Endoverlay, offenes Panel und Fehleransicht werden vorher abgefangen und nicht hierüber geroutet.
 */
enum class PlayerRemoteKey {
    LEFT,
    RIGHT,
    UP,
    DOWN,
    OK,
    PLAY_PAUSE,
    PLAY,
    PAUSE,
    REWIND,
    FAST_FORWARD
}

enum class PlayerFocusZone {
    /** OSD geschlossen, keine Overlay-Aktion fokussiert. */
    CLOSED,

    /** OSD offen, Fokus in der Steuerleiste. */
    CONTROL_BAR,

    /** OSD offen, Fokus auf der Timeline. */
    TIMELINE,

    /** Overlay-Aktion (z. B. „Intro überspringen“) fokussiert – mit offenem oder geschlossenem OSD. */
    OVERLAY_ACTION
}

sealed interface PlayerKeyAction {
    /** Taste nicht abfangen: Fokussystem bzw. fokussierte Komponente entscheidet. */
    data object PassThrough : PlayerKeyAction

    /** Taste abfangen, ohne Wirkung. */
    data object Consume : PlayerKeyAction

    /** Relativer Sprung; das OSD bleibt in seinem Zustand, der Fokus bleibt. */
    data class Jump(val deltaMs: Long) : PlayerKeyAction

    /** OSD öffnen und Play/Pause fokussieren. */
    data object OpenOsd : PlayerKeyAction

    data object TogglePlayPause : PlayerKeyAction
    data object Play : PlayerKeyAction
    data object Pause : PlayerKeyAction
}

sealed interface PlayerBackAction {
    data object CancelNextEpisodeCountdown : PlayerBackAction
    data object ClosePanel : PlayerBackAction
    data object DismissOverlayAction : PlayerBackAction
    data object CloseOsd : PlayerBackAction
    data object ExitPlayer : PlayerBackAction
}

object PlayerKeyRouting {
    const val JUMP_STEP_MS: Long = 10_000L

    fun route(key: PlayerRemoteKey, zone: PlayerFocusZone): PlayerKeyAction {
        when (key) {
            PlayerRemoteKey.PLAY_PAUSE -> return PlayerKeyAction.TogglePlayPause
            PlayerRemoteKey.PLAY -> return PlayerKeyAction.Play
            PlayerRemoteKey.PAUSE -> return PlayerKeyAction.Pause
            // E-P-3: physische Spultasten wie LEFT/RIGHT; in jeder Zone ±10 s, Fokus bleibt
            PlayerRemoteKey.REWIND -> return PlayerKeyAction.Jump(-JUMP_STEP_MS)
            PlayerRemoteKey.FAST_FORWARD -> return PlayerKeyAction.Jump(JUMP_STEP_MS)
            else -> Unit
        }
        return when (zone) {
            PlayerFocusZone.CLOSED -> when (key) {
                PlayerRemoteKey.LEFT -> PlayerKeyAction.Jump(-JUMP_STEP_MS)
                PlayerRemoteKey.RIGHT -> PlayerKeyAction.Jump(JUMP_STEP_MS)
                PlayerRemoteKey.UP, PlayerRemoteKey.DOWN -> PlayerKeyAction.OpenOsd
                PlayerRemoteKey.OK -> PlayerKeyAction.TogglePlayPause
                else -> PlayerKeyAction.PassThrough
            }
            // Steuerleiste: Fokus wandert, OK löst die fokussierte Aktion aus.
            // Timeline: eigener Handler verschiebt das Ziel (bestehende Beschleunigung), OK = Play/Pause.
            PlayerFocusZone.CONTROL_BAR, PlayerFocusZone.TIMELINE -> PlayerKeyAction.PassThrough
            PlayerFocusZone.OVERLAY_ACTION -> when (key) {
                PlayerRemoteKey.LEFT -> PlayerKeyAction.Jump(-JUMP_STEP_MS)
                PlayerRemoteKey.RIGHT -> PlayerKeyAction.Jump(JUMP_STEP_MS)
                PlayerRemoteKey.UP -> PlayerKeyAction.Consume
                PlayerRemoteKey.DOWN -> PlayerKeyAction.OpenOsd
                // OK löst die Overlay-Aktion selbst aus
                else -> PlayerKeyAction.PassThrough
            }
        }
    }

    /**
     * Joe 2026-12-07: a skip action has the focus as soon as it is available, with the OSD open or closed,
     * so OK always skips. Opening the OSD keeps it there; only the return from a panel goes back to the
     * setting that opened it. From the action, DOWN leads to Play/Pause.
     */
    fun focusWhenOsdOpens(isOverlayActionVisible: Boolean, returningFromPanel: Boolean): PlayerFocusZone = when {
        returningFromPanel -> PlayerFocusZone.CONTROL_BAR
        isOverlayActionVisible -> PlayerFocusZone.OVERLAY_ACTION
        else -> PlayerFocusZone.CONTROL_BAR
    }

    /** Where the focus goes when the focused skip action disappears (skipped, dismissed or marker over). */
    fun focusAfterOverlayAction(isOsdVisible: Boolean): PlayerFocusZone =
        if (isOsdVisible) PlayerFocusZone.CONTROL_BAR else PlayerFocusZone.CLOSED

    fun routeBack(
        zone: PlayerFocusZone,
        isNextEpisodeCountdownActive: Boolean,
        isPanelOpen: Boolean,
        isOverlayActionVisible: Boolean
    ): PlayerBackAction = when {
        isNextEpisodeCountdownActive -> PlayerBackAction.CancelNextEpisodeCountdown
        isPanelOpen -> PlayerBackAction.ClosePanel
        zone == PlayerFocusZone.CONTROL_BAR || zone == PlayerFocusZone.TIMELINE -> PlayerBackAction.CloseOsd
        isOverlayActionVisible -> PlayerBackAction.DismissOverlayAction
        else -> PlayerBackAction.ExitPlayer
    }
}
