package com.plexcinema.playback

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SeekControllerTest {

    @Test
    fun `single seek updates preview immediately and commits once after debounce`() = runTest {
        val previews = mutableListOf<Long?>()
        val commits = mutableListOf<Long>()
        val controller = SeekController(
            scope = this,
            debounceMs = 380L,
            onPreviewChanged = { previews += it },
            onCommitSeek = { commits += it }
        )

        controller.requestSeek(baseDeltaMs = 10_000L, currentPlayerPositionMs = 100_000L, durationMs = 600_000L)
        assertEquals(110_000L, previews.last())
        assertEquals(0, commits.size)

        advanceTimeBy(379L)
        assertEquals(0, commits.size)

        advanceTimeBy(2L)
        assertEquals(listOf(110_000L), commits)
        assertNull(previews.last())
    }

    @Test
    fun `rapid held-button seek series bundles into a single commit with step escalation`() = runTest {
        val commits = mutableListOf<Long>()
        val controller = SeekController(
            scope = this,
            debounceMs = 380L,
            onPreviewChanged = {},
            onCommitSeek = { commits += it }
        )

        // 6 schnelle Wiederholungen im Abstand von 80 ms (4x 10s + 2x 30s = +100s)
        repeat(6) {
            controller.requestSeek(baseDeltaMs = 10_000L, currentPlayerPositionMs = 100_000L, durationMs = 1_000_000L)
            advanceTimeBy(80L)
        }
        assertEquals(0, commits.size)

        advanceTimeBy(400L)
        assertEquals(listOf(200_000L), commits)
    }

    @Test
    fun `flushPendingSeek commits immediately before pause or exit without duplicate later commit`() = runTest {
        val commits = mutableListOf<Long>()
        val controller = SeekController(
            scope = this,
            debounceMs = 380L,
            onPreviewChanged = {},
            onCommitSeek = { commits += it }
        )

        controller.requestSeek(baseDeltaMs = 10_000L, currentPlayerPositionMs = 50_000L, durationMs = 600_000L)
        controller.requestSeek(baseDeltaMs = 10_000L, currentPlayerPositionMs = 50_000L, durationMs = 600_000L)
        val flushed = controller.flushPendingSeek()
        assertEquals(70_000L, flushed)
        assertEquals(listOf(70_000L), commits)

        advanceTimeBy(1_000L)
        assertEquals(listOf(70_000L), commits)
    }

    @Test
    fun `clamps target position within 0 and durationMs`() = runTest {
        val commits = mutableListOf<Long>()
        val controller = SeekController(
            scope = this,
            debounceMs = 200L,
            onPreviewChanged = {},
            onCommitSeek = { commits += it }
        )

        controller.requestSeek(baseDeltaMs = -30_000L, currentPlayerPositionMs = 10_000L, durationMs = 100_000L)
        advanceTimeBy(250L)
        assertEquals(listOf(0L), commits)

        controller.requestSeek(baseDeltaMs = 50_000L, currentPlayerPositionMs = 90_000L, durationMs = 100_000L)
        advanceTimeBy(250L)
        assertEquals(listOf(0L, 100_000L), commits)
    }
}
