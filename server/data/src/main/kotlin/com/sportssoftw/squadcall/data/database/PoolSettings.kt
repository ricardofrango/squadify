package com.sportssoftw.squadcall.data.database

/**
 * How many database connections a server keeps (TECHNICAL_DECISIONS §94). Railway bills a running
 * service for its memory and CPU all the time, and an open connection counts as traffic, which keeps a
 * service set to sleep (Railway's "Serverless") awake. So the pool is small and its size comes from the
 * service's environment:
 *
 * - `DB_POOL_SIZE`: the most connections at once. Deployed 5, locally 3.
 * - `DB_MIN_IDLE`: how many stay open while nothing happens. Default 1; 0 on a service that may sleep
 *   (staging), so the last one closes [idleTimeoutMs] after the last request.
 *
 * Invalid or missing values fall back to the defaults; the idle count never exceeds the pool size.
 */
data class PoolSettings(val maxSize: Int, val minIdle: Int, val idleTimeoutMs: Long) {
    companion object {
        /** Hikari's lowest allowed idle timeout is 10 s; a minute keeps a busy minute on warm connections. */
        const val IDLE_TIMEOUT_MS: Long = 60_000

        fun from(deployed: Boolean, env: (String) -> String? = System::getenv): PoolSettings {
            val maxSize = env("DB_POOL_SIZE")?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: if (deployed) 5 else 3
            val minIdle = env("DB_MIN_IDLE")?.trim()?.toIntOrNull()?.takeIf { it >= 0 } ?: 1
            return PoolSettings(maxSize = maxSize, minIdle = minIdle.coerceAtMost(maxSize), idleTimeoutMs = IDLE_TIMEOUT_MS)
        }
    }
}
