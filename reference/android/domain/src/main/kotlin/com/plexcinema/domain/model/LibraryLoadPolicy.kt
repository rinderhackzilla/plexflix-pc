package com.plexcinema.domain.model

import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.core.common.isIncompleteList

/** B1: why a Plex list (library, collections, collection items) is not shown. */
enum class LibraryLoadError {
    /** Request failed (network, server, auth …); retrying can help. */
    FAILED,

    /** Plex delivered the list only partially or it exceeds the page bound (S1); nothing partial is shown. */
    INCOMPLETE
}

/**
 * B1: per-key list state (key = section or collection id). A key has either items (a complete success, possibly
 * empty) or an error, never both: a failed reload drops the earlier items, so possibly outdated content is not shown
 * as the current, complete library. A reload replaces the entry, so retrying never duplicates items.
 */
data class LibraryListState<T>(
    val items: Map<String, List<T>> = emptyMap(),
    val errors: Map<String, LibraryLoadError> = emptyMap()
) {
    /** Loaded successfully (also when empty). */
    fun isLoaded(key: String): Boolean = key in items
}

object LibraryLoadPolicy {

    fun errorFor(error: AppError): LibraryLoadError =
        if (error.isIncompleteList) LibraryLoadError.INCOMPLETE else LibraryLoadError.FAILED

    fun <T> apply(state: LibraryListState<T>, key: String, result: AppResult<List<T>>): LibraryListState<T> =
        when (result) {
            is AppResult.Success -> state.copy(items = state.items + (key to result.data), errors = state.errors - key)
            is AppResult.Error -> state.copy(items = state.items - key, errors = state.errors + (key to errorFor(result.error)))
        }
}
