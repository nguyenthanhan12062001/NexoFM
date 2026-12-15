package com.nexo.filemanager.core.result

import kotlinx.coroutines.CancellationException

sealed interface NexoError {
    val message: String

    data class PermissionDenied(
        val target: String,
        override val message: String = "Permission denied: $target",
    ) : NexoError

    data class NotFound(
        val target: String,
        override val message: String = "Not found: $target",
    ) : NexoError

    data class AlreadyExists(
        val target: String,
        override val message: String = "Already exists: $target",
    ) : NexoError

    data class InsufficientStorage(
        val requiredBytes: Long,
        val availableBytes: Long,
        override val message: String = "Insufficient storage space",
    ) : NexoError

    data class NetworkFailure(
        val host: String = "",
        val causeMessage: String? = null,
        override val message: String = causeMessage ?: "Network error",
    ) : NexoError

    data class AuthFailed(
        override val message: String = "Authentication failed",
    ) : NexoError

    data class ArchiveEncrypted(
        val archivePath: String,
        override val message: String = "Archive requires password",
    ) : NexoError

    data class InvalidInput(
        override val message: String,
    ) : NexoError

    data class Cancelled(
        override val message: String = "Operation cancelled",
    ) : NexoError

    data class Unknown(
        val causeName: String = "",
        override val message: String = "Unexpected error",
    ) : NexoError
}

sealed interface NexoOutcome<out T> {
    data class Success<out T>(val value: T) : NexoOutcome<T>
    data class Failure(val error: NexoError) : NexoOutcome<Nothing>

    fun getOrNull(): T? = when (this) {
        is Success -> value
        is Failure -> null
    }

    fun errorOrNull(): NexoError? = when (this) {
        is Success -> null
        is Failure -> error
    }

}

inline fun <T, R> NexoOutcome<T>.map(transform: (T) -> R): NexoOutcome<R> = when (this) {
    is NexoOutcome.Success -> NexoOutcome.Success(transform(value))
    is NexoOutcome.Failure -> this
}

/**
 * Wraps suspending calls without swallowing [CancellationException], mapping
 * thrown [Throwable] instances into typed [NexoError] values.
 */
inline fun <T> runSuspendCatching(
    mapError: (Throwable) -> NexoError = { t ->
        NexoError.Unknown(
            causeName = t::class.simpleName.orEmpty(),
            message = t.message ?: "Unexpected error",
        )
    },
    block: () -> T,
): NexoOutcome<T> {
    return try {
        NexoOutcome.Success(block())
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        NexoOutcome.Failure(mapError(t))
    }
}
