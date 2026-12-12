package com.plexcinema.domain.model

import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.core.common.IncompleteListException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** B1: library list state – an error is never an empty library, stale items are not shown, reloads do not duplicate. */
class LibraryLoadPolicyTest {

    private val network = AppResult.Error(AppError.Network("GET /library/sections/1/all fehlgeschlagen (HTTP 500)."))
    private val incomplete = AppResult.Error(AppError.Unknown("unvollständig", IncompleteListException(10_000, 12_000)))

    @Test
    fun `an error is an error state, not an empty library`() {
        val state = LibraryLoadPolicy.apply(LibraryListState<String>(), "1", network)
        assertFalse(state.isLoaded("1"))
        assertNull(state.items["1"])
        assertEquals(LibraryLoadError.FAILED, state.errors["1"])
    }

    @Test
    fun `a really empty library is loaded, without error`() {
        val state = LibraryLoadPolicy.apply(LibraryListState<String>(), "1", AppResult.Success(emptyList()))
        assertTrue(state.isLoaded("1"))
        assertEquals(emptyList<String>(), state.items["1"])
        assertNull(state.errors["1"])
    }

    @Test
    fun `incomplete pagination is its own error kind`() {
        assertEquals(LibraryLoadError.INCOMPLETE, LibraryLoadPolicy.apply(LibraryListState<String>(), "1", incomplete).errors["1"])
        assertEquals(LibraryLoadError.FAILED, LibraryLoadPolicy.errorFor(AppError.Unknown("Antwortfehler")))
        assertEquals(LibraryLoadError.FAILED, LibraryLoadPolicy.errorFor(AppError.Auth("abgelehnt")))
    }

    @Test
    fun `a failed reload drops the earlier items of that key only`() {
        var state = LibraryListState<String>()
        state = LibraryLoadPolicy.apply(state, "1", AppResult.Success(listOf("a", "b")))
        state = LibraryLoadPolicy.apply(state, "2", AppResult.Success(listOf("x")))
        state = LibraryLoadPolicy.apply(state, "1", network)
        assertNull("outdated items are not shown as current", state.items["1"])
        assertEquals(LibraryLoadError.FAILED, state.errors["1"])
        assertEquals(listOf("x"), state.items["2"])
        assertNull(state.errors["2"])
    }

    @Test
    fun `a successful retry after an error clears the error, repeated loads never duplicate`() {
        var state = LibraryLoadPolicy.apply(LibraryListState<String>(), "1", network)
        state = LibraryLoadPolicy.apply(state, "1", AppResult.Success(listOf("a", "b")))
        assertEquals(listOf("a", "b"), state.items["1"])
        assertNull(state.errors["1"])
        repeat(3) { state = LibraryLoadPolicy.apply(state, "1", AppResult.Success(listOf("a", "b"))) }
        assertEquals(listOf("a", "b"), state.items["1"])
    }
}
