package com.example.vpn

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min
import kotlin.math.pow

/**
 * Enforces single active VPN tunnel instance across concurrent UI/intent triggers.
 */
class SingleInstanceGuard {
    private val active = AtomicBoolean(false)

    fun tryAcquire(): Boolean = active.compareAndSet(false, true)

    fun release() {
        active.set(false)
    }

    val isAcquired: Boolean
        get() = active.get()
}

/**
 * Bounded exponential backoff policy for recoverable network/engine restarts.
 */
class BackoffPolicy(
    private val baseDelayMs: Long = 1000L,
    private val maxDelayMs: Long = 30_000L,
    private val maxAttempts: Int = 4
) {
    fun delayForAttempt(attempt: Int): Long {
        val safeAttempt = attempt.coerceAtLeast(1)
        val factor = 2.0.pow((safeAttempt - 1).toDouble())
        return min((baseDelayMs * factor).toLong(), maxDelayMs)
    }

    fun shouldRetry(attempt: Int): Boolean = attempt in 1..maxAttempts
}
