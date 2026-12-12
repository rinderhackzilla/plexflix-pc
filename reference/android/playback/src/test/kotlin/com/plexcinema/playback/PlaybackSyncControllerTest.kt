package com.plexcinema.playback

import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.PlaybackDiagnosticsSnapshot
import com.plexcinema.domain.model.PlaybackMode
import com.plexcinema.domain.model.PlexMediaPartInfo
import com.plexcinema.domain.model.PlexPlaybackSessionInfo
import com.plexcinema.domain.model.PlexServerSessionSnapshot
import com.plexcinema.domain.repository.PlaybackBackend
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSyncControllerTest {

    private class FakePlaybackBackend : PlaybackBackend {
        val timelineEvents = mutableListOf<Triple<String, Long, Long>>()
        val scrobbles = mutableListOf<String>()
        var pingCount = 0
        var stopTranscodeCount = 0

        override val latestDiagnostics: StateFlow<PlaybackDiagnosticsSnapshot?> = MutableStateFlow(null)
        override fun updateDiagnostics(snapshot: PlaybackDiagnosticsSnapshot) = Unit
        override suspend fun inspectPlayableMedia(ratingKey: String): AppResult<PlexMediaPartInfo> = error("unused")
        override suspend fun createPlaybackSession(
            ratingKey: String,
            partInfo: PlexMediaPartInfo,
            mode: PlaybackMode,
            startPositionMs: Long,
            qualityPreference: com.plexcinema.domain.model.VideoQualityPreference
        ): AppResult<PlexPlaybackSessionInfo> = error("unused")

        override suspend fun reportTimeline(
            serverId: String,
            ratingKey: String,
            sessionId: String,
            state: String,
            positionMs: Long,
            durationMs: Long
        ): AppResult<Unit> {
            timelineEvents += Triple(state, positionMs, durationMs)
            return AppResult.Success(Unit)
        }

        override suspend fun scrobble(serverId: String, ratingKey: String): AppResult<Unit> {
            scrobbles += ratingKey
            return AppResult.Success(Unit)
        }

        override suspend fun inspectActiveServerSession(ratingKey: String): AppResult<PlexServerSessionSnapshot?> =
            AppResult.Success(null)

        override suspend fun pingTranscodeSession(serverId: String, sessionId: String) {
            pingCount++
        }

        override suspend fun stopTranscodeSession(serverId: String, sessionId: String) {
            stopTranscodeCount++
        }
    }

    @Test
    fun `deduplicates nearby progress calls and prevents orphan calls after finishSession`() = runTest {
        val backend = FakePlaybackBackend()
        val controller = PlaybackSyncController("srv", "42", "sess-1", PlaybackMode.DIRECT_PLAY, backend)

        assertTrue(controller.reportProgress("playing", 10_000L, 100_000L))
        assertFalse(controller.reportProgress("playing", 10_800L, 100_000L))
        assertTrue(controller.reportProgress("paused", 10_800L, 100_000L, force = true))

        controller.finishSession(finalPositionMs = 40_000L, finalDurationMs = 100_000L, playbackEnded = false)
        // Doppelter Release und spätere Meldungen werden ignoriert
        controller.finishSession(finalPositionMs = 40_000L, finalDurationMs = 100_000L, playbackEnded = false)
        assertFalse(controller.reportProgress("playing", 45_000L, 100_000L, force = true))

        assertEquals(listOf("playing", "paused", "stopped"), backend.timelineEvents.map { it.first })
        assertTrue(backend.scrobbles.isEmpty())
        assertEquals(0, backend.stopTranscodeCount)
    }

    @Test
    fun `scrobbles exactly once when playback ends or crosses 90 percent`() = runTest {
        val backend = FakePlaybackBackend()
        val controller = PlaybackSyncController("srv", "99", "sess-2", PlaybackMode.DIRECT_PLAY, backend)

        controller.onPlaybackEnded(durationMs = 100_000L)
        controller.finishSession(finalPositionMs = 100_000L, finalDurationMs = 100_000L, playbackEnded = true)

        assertEquals(listOf("99"), backend.scrobbles)
        assertTrue(backend.timelineEvents.any { it.first == "stopped" && it.second == 100_000L })
    }

    @Test
    fun `PLAY-007_3 switching to the next episode at 50 percent stops at the real position without scrobble`() = runTest {
        val backend = FakePlaybackBackend()
        val controller = PlaybackSyncController("srv", "ep-13", "sess-3", PlaybackMode.DIRECT_PLAY, backend)

        // OSD-Wechsel = Release der laufenden Sitzung, kein Wiedergabeende
        controller.finishSession(finalPositionMs = 50_000L, finalDurationMs = 100_000L, playbackEnded = false)

        assertTrue(backend.scrobbles.isEmpty())
        assertEquals(listOf(Triple("stopped", 50_000L, 100_000L)), backend.timelineEvents)
    }

    @Test
    fun `PLAY-007_3 switching to the next episode at 95 percent marks the episode watched once`() = runTest {
        val backend = FakePlaybackBackend()
        val controller = PlaybackSyncController("srv", "ep-13", "sess-4", PlaybackMode.DIRECT_PLAY, backend)

        controller.finishSession(finalPositionMs = 95_000L, finalDurationMs = 100_000L, playbackEnded = false)
        controller.finishSession(finalPositionMs = 95_000L, finalDurationMs = 100_000L, playbackEnded = false)

        assertEquals(listOf("ep-13"), backend.scrobbles)
        assertEquals(listOf(Triple("stopped", 95_000L, 100_000L)), backend.timelineEvents)
    }

    @Test
    fun `pings and stops transcode session for DIRECT_STREAM mode`() = runTest {
        val backend = FakePlaybackBackend()
        val controller = PlaybackSyncController("srv", "77", "sess-3", PlaybackMode.DIRECT_STREAM, backend)

        controller.pingIfTranscoding()
        controller.finishSession(finalPositionMs = 95_000L, finalDurationMs = 100_000L, playbackEnded = false)

        assertEquals(1, backend.pingCount)
        assertEquals(1, backend.stopTranscodeCount)
        assertEquals(listOf("77"), backend.scrobbles)
    }

    @Test
    fun `progress sync works normally after a fromStart start at 0`() = runTest {
        val backend = FakePlaybackBackend()
        val duration = 5_400_000L
        val start = ResumePolicy.resolveStartPositionMs(duration, viewOffsetMs = 2_100_000L, fromStart = true)
        val controller = PlaybackSyncController("srv", "55", "sess-4", PlaybackMode.DIRECT_PLAY, backend)

        assertTrue(controller.reportProgress("playing", start, duration, force = true))
        assertTrue(controller.reportProgress("playing", 15_000L, duration))
        controller.finishSession(finalPositionMs = 60_000L, finalDurationMs = duration, playbackEnded = false)

        assertEquals(listOf(0L, 15_000L, 60_000L), backend.timelineEvents.map { it.second })
        assertEquals("stopped", backend.timelineEvents.last().first)
        assertTrue(backend.scrobbles.isEmpty())
    }
}
