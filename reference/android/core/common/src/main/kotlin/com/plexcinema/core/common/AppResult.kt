package com.plexcinema.core.common

import com.plexcinema.core.common.AppText

/**
 * Einheitlicher Ergebnis-Typ für Use Cases und Repositories.
 */
sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Error(val error: AppError) : AppResult<Nothing>
}

sealed interface AppError {
    val message: String

    data class Network(override val message: String, val cause: Throwable? = null) : AppError
    data class CleartextBlocked(val host: String) : AppError {
        override val message: String
            get() = AppText.pick(
                "Unverschlüsselter HTTP-Verkehr zu '$host' durch Policy blockiert.",
                "Unencrypted HTTP traffic to '$host' blocked by policy."
            )
    }
    data class Auth(override val message: String) : AppError
    data class NotFound(override val message: String) : AppError
    data class Unknown(override val message: String, val cause: Throwable? = null) : AppError
}

/**
 * Cause of an [AppError.Unknown] for a list that could not be loaded completely (S1): a page failed to arrive
 * consistently or the list exceeds the page bound. [reportedTotal] is the server's total count, if it sent one.
 * Lets the UI tell "too large / incomplete" from other failures without a new [AppError] type.
 */
class IncompleteListException(val loaded: Int, val reportedTotal: Int?) :
    RuntimeException("Liste unvollständig: $loaded von ${reportedTotal ?: "?"} Einträgen")

/**
 * Cause of an [AppError.Unknown] for a source that is not set up or has no session (R2, Bericht 10 §9.1):
 * no error of the source itself, but no result either. Deliberately not [AppError.Auth], which means
 * „session invalid, disconnect“ (F-02).
 */
class SourceNotConnectedException(source: String) : RuntimeException("$source nicht verbunden")

/** Whether this error stands for a source that is not connected ([SourceNotConnectedException]). */
val AppError.isNotConnected: Boolean
    get() = this is AppError.Unknown && cause is SourceNotConnectedException

/** Whether this error stands for an incomplete list ([IncompleteListException]). */
val AppError.isIncompleteList: Boolean
    get() = this is AppError.Unknown && cause is IncompleteListException
