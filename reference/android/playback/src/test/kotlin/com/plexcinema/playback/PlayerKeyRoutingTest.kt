package com.plexcinema.playback

import com.plexcinema.playback.PlayerFocusZone.CLOSED
import com.plexcinema.playback.PlayerFocusZone.CONTROL_BAR
import com.plexcinema.playback.PlayerFocusZone.OVERLAY_ACTION
import com.plexcinema.playback.PlayerFocusZone.TIMELINE
import com.plexcinema.playback.PlayerKeyRouting.route
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerKeyRoutingTest {

    private val back = PlayerKeyAction.Jump(-10_000L)
    private val fwd = PlayerKeyAction.Jump(10_000L)

    @Test
    fun `closed osd - left and right jump without opening the osd`() {
        assertEquals(back, route(PlayerRemoteKey.LEFT, CLOSED))
        assertEquals(fwd, route(PlayerRemoteKey.RIGHT, CLOSED))
    }

    @Test
    fun `closed osd - up and down open the osd, ok toggles play pause`() {
        assertEquals(PlayerKeyAction.OpenOsd, route(PlayerRemoteKey.UP, CLOSED))
        assertEquals(PlayerKeyAction.OpenOsd, route(PlayerRemoteKey.DOWN, CLOSED))
        assertEquals(PlayerKeyAction.TogglePlayPause, route(PlayerRemoteKey.OK, CLOSED))
    }

    @Test
    fun `control bar and timeline leave directional keys and ok to focus system and components`() {
        for (zone in listOf(CONTROL_BAR, TIMELINE)) {
            for (key in listOf(PlayerRemoteKey.LEFT, PlayerRemoteKey.RIGHT, PlayerRemoteKey.UP, PlayerRemoteKey.DOWN, PlayerRemoteKey.OK)) {
                assertEquals("$zone/$key", PlayerKeyAction.PassThrough, route(key, zone))
            }
        }
    }

    @Test
    fun `focused overlay action - left and right jump and keep focus, down opens osd, up does nothing`() {
        assertEquals(back, route(PlayerRemoteKey.LEFT, OVERLAY_ACTION))
        assertEquals(fwd, route(PlayerRemoteKey.RIGHT, OVERLAY_ACTION))
        assertEquals(PlayerKeyAction.OpenOsd, route(PlayerRemoteKey.DOWN, OVERLAY_ACTION))
        assertEquals(PlayerKeyAction.Consume, route(PlayerRemoteKey.UP, OVERLAY_ACTION))
        assertEquals(PlayerKeyAction.PassThrough, route(PlayerRemoteKey.OK, OVERLAY_ACTION))
    }

    @Test
    fun `media keys act the same in every zone`() {
        for (zone in PlayerFocusZone.entries) {
            assertEquals(PlayerKeyAction.TogglePlayPause, route(PlayerRemoteKey.PLAY_PAUSE, zone))
            assertEquals(PlayerKeyAction.Play, route(PlayerRemoteKey.PLAY, zone))
            assertEquals(PlayerKeyAction.Pause, route(PlayerRemoteKey.PAUSE, zone))
            assertEquals(back, route(PlayerRemoteKey.REWIND, zone))
            assertEquals(fwd, route(PlayerRemoteKey.FAST_FORWARD, zone))
        }
    }

    @Test
    fun `opening the osd keeps the focus on an available skip action, except when returning from a panel`() {
        assertEquals(OVERLAY_ACTION, PlayerKeyRouting.focusWhenOsdOpens(isOverlayActionVisible = true, returningFromPanel = false))
        assertEquals(CONTROL_BAR, PlayerKeyRouting.focusWhenOsdOpens(isOverlayActionVisible = false, returningFromPanel = false))
        assertEquals(CONTROL_BAR, PlayerKeyRouting.focusWhenOsdOpens(isOverlayActionVisible = true, returningFromPanel = true))
    }

    @Test
    fun `focus after the skip action goes to play pause or back to the closed player`() {
        assertEquals(CONTROL_BAR, PlayerKeyRouting.focusAfterOverlayAction(isOsdVisible = true))
        assertEquals(CLOSED, PlayerKeyRouting.focusAfterOverlayAction(isOsdVisible = false))
    }

    @Test
    fun `back - countdown first, then panel, then osd, then overlay action, then exit`() {
        fun b(zone: PlayerFocusZone, countdown: Boolean = false, panel: Boolean = false, overlay: Boolean = false) =
            PlayerKeyRouting.routeBack(zone, countdown, panel, overlay)

        assertEquals(PlayerBackAction.CancelNextEpisodeCountdown, b(CLOSED, countdown = true, panel = true))
        assertEquals(PlayerBackAction.ClosePanel, b(CONTROL_BAR, panel = true))
        assertEquals(PlayerBackAction.CloseOsd, b(CONTROL_BAR, overlay = true))
        assertEquals(PlayerBackAction.CloseOsd, b(TIMELINE))
        assertEquals(PlayerBackAction.DismissOverlayAction, b(OVERLAY_ACTION, overlay = true))
        assertEquals(PlayerBackAction.ExitPlayer, b(CLOSED))
    }
}
