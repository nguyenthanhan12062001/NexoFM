package com.nexo.filemanager.core.flow

import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch

private val UNSET = Any()

/**
 * Rate-limits upstream emissions to at most once every [periodMillis], emitting the
 * first item immediately and always flushing the latest trailing item after quiet periods
 * or upstream completion.
 */
fun <T> Flow<T>.sampleWithTrailing(periodMillis: Long = 250L): Flow<T> = channelFlow {
    require(periodMillis > 0L) { "periodMillis must be positive" }
    var lastSentAt = 0L
    var latestValue: Any? = UNSET
    var hasPendingTrailing = false
    var trailingJob: Job? = null
    val lock = Any()

    collect { value ->
        val now = System.currentTimeMillis()
        val sendNow: Boolean
        val delayMs: Long
        synchronized(lock) {
            latestValue = value
            val elapsed = now - lastSentAt
            if (lastSentAt == 0L || elapsed >= periodMillis) {
                sendNow = true
                hasPendingTrailing = false
                lastSentAt = now
                delayMs = 0L
            } else {
                sendNow = false
                hasPendingTrailing = true
                delayMs = (periodMillis - elapsed).coerceAtLeast(1L)
            }
        }
        if (sendNow) {
            trailingJob?.cancel()
            trailingJob = null
            send(value)
        } else if (trailingJob?.isActive != true) {
            trailingJob = launch {
                delay(delayMs)
                val toSend: Any?
                synchronized(lock) {
                    if (!hasPendingTrailing || latestValue === UNSET) return@launch
                    toSend = latestValue
                    hasPendingTrailing = false
                    lastSentAt = System.currentTimeMillis()
                }
                @Suppress("UNCHECKED_CAST")
                send(toSend as T)
            }
        }
    }

    trailingJob?.cancel()
    val finalValue: Any?
    synchronized(lock) {
        finalValue = if (hasPendingTrailing && latestValue !== UNSET) {
            hasPendingTrailing = false
            latestValue
        } else {
            UNSET
        }
    }
    if (finalValue !== UNSET) {
        @Suppress("UNCHECKED_CAST")
        send(finalValue as T)
    }
}
