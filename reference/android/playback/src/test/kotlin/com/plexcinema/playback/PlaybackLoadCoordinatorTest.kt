package com.plexcinema.playback

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackLoadCoordinatorTest {

    private class FakeSession(val id: Int) {
        var releasedCount = 0
    }

    @Test
    fun `double play on same ratingKey while loading is idempotent and creates only one session`() = runTest {
        val created = mutableListOf<FakeSession>()
        val gate = CompletableDeferred<Unit>()
        val coordinator = PlaybackLoadCoordinator<FakeSession>(
            scope = this,
            releaseSession = { it.releasedCount++ }
        )

        var readyCount = 0
        coordinator.load(
            ratingKey = "180815",
            createSession = {
                gate.await()
                FakeSession(created.size + 1).also { created += it }
            },
            onSessionReady = { readyCount++ }
        )
        // Zweiter sofortiger Play-Aufruf für dasselbe Medium
        coordinator.load(
            ratingKey = "180815",
            createSession = {
                FakeSession(99).also { created += it }
            },
            onSessionReady = { readyCount++ }
        )

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, created.size)
        assertEquals(1, readyCount)
        assertEquals(0, created.first().releasedCount)
        assertSame(created.first(), coordinator.currentSession)
    }

    @Test
    fun `multiple rapid retries cancel previous loads and never leak a second session`() = runTest {
        val created = mutableListOf<FakeSession>()
        val gate1 = CompletableDeferred<Unit>()
        val gate2 = CompletableDeferred<Unit>()
        val coordinator = PlaybackLoadCoordinator<FakeSession>(
            scope = this,
            releaseSession = { it.releasedCount++ }
        )

        coordinator.load(
            ratingKey = "180815",
            forceReload = true,
            createSession = {
                gate1.await()
                FakeSession(1).also { created += it }
            },
            onSessionReady = {}
        )
        // Retry #2 bevor #1 fertig ist
        coordinator.load(
            ratingKey = "180815",
            forceReload = true,
            createSession = {
                gate2.await()
                FakeSession(2).also { created += it }
            },
            onSessionReady = {}
        )

        gate1.complete(Unit)
        gate2.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, created.size)
        assertEquals(2, coordinator.currentSession?.id)
        assertEquals(0, coordinator.currentSession?.releasedCount)
    }

    @Test
    fun `stopAndRelease during active load cancels creation and leaves zero active sessions`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val created = mutableListOf<FakeSession>()
        val coordinator = PlaybackLoadCoordinator<FakeSession>(
            scope = this,
            releaseSession = { it.releasedCount++ }
        )

        var readyCalled = false
        coordinator.load(
            ratingKey = "180815",
            createSession = {
                gate.await()
                FakeSession(1).also { created += it }
            },
            onSessionReady = { readyCalled = true }
        )

        // Schnelles Verlassen während des Ladens
        coordinator.stopAndRelease()
        gate.complete(Unit)
        advanceUntilIdle()

        assertNull(coordinator.currentSession)
        assertEquals(false, readyCalled)
        assertEquals(0, created.size)
    }

    @Test
    fun `repeated start and stop cycles release every previous session exactly once`() = runTest {
        val created = mutableListOf<FakeSession>()
        val coordinator = PlaybackLoadCoordinator<FakeSession>(
            scope = this,
            releaseSession = { it.releasedCount++ }
        )

        repeat(3) { idx ->
            coordinator.load(
                ratingKey = "rk-$idx",
                createSession = { FakeSession(idx + 1).also { created += it } },
                onSessionReady = {}
            )
            advanceUntilIdle()
            coordinator.stopAndRelease()
        }

        assertEquals(3, created.size)
        assertEquals(listOf(1, 1, 1), created.map { it.releasedCount })
        assertNull(coordinator.currentSession)
    }

    @Test
    fun `ON_STOP release during active load followed by immediate ON_START rebuild leaks zero sessions and keeps rebuilt session`() = runTest {
        val created = mutableListOf<Pair<FakeSession, Long>>()
        val initialGate = CompletableDeferred<Unit>()
        val rebuildGate = CompletableDeferred<Unit>()
        val coordinator = PlaybackLoadCoordinator<FakeSession>(
            scope = this,
            releaseSession = { it.releasedCount++ }
        )

        // 1. Initial load in progress
        coordinator.load(
            ratingKey = "180815",
            createSession = {
                initialGate.await()
                FakeSession(1).also { created += it to 0L }
            },
            onSessionReady = {}
        )

        // 2. ON_STOP releases while initial load is still in flight
        coordinator.stopAndRelease()

        // 3. Immediate ON_START rebuild with saved resume position
        var rebuiltSessionId: Int? = null
        coordinator.load(
            ratingKey = "180815",
            forceReload = true,
            createSession = {
                rebuildGate.await()
                FakeSession(2).also { created += it to 188_321L }
            },
            onSessionReady = { rebuiltSessionId = it.id }
        )

        initialGate.complete(Unit)
        rebuildGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, created.size)
        assertEquals(2, rebuiltSessionId)
        assertEquals(188_321L, created.single().second)
        assertEquals(0, created.single().first.releasedCount)
        assertSame(created.single().first, coordinator.currentSession)
    }
}
