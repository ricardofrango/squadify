package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.data.database.PoolSettings
import kotlin.test.Test
import kotlin.test.assertEquals

/** The database pool's size from the service's environment (TECHNICAL_DECISIONS §94). */
class PoolSettingsTest {

    private fun env(vararg pairs: Pair<String, String>): (String) -> String? = mapOf(*pairs)::get

    @Test
    fun deployedDefaultsToFiveConnectionsWithOneKeptOpen() {
        assertEquals(PoolSettings(5, 1, PoolSettings.IDLE_TIMEOUT_MS), PoolSettings.from(deployed = true, env = env()))
    }

    @Test
    fun locallyDefaultsToThree() {
        assertEquals(3, PoolSettings.from(deployed = false, env = env()).maxSize)
    }

    // Staging: no connection stays open while idle, so Railway can put the service to sleep.
    @Test
    fun theServiceSetsItsOwnSizeAndIdleCount() {
        val pool = PoolSettings.from(deployed = true, env = env("DB_POOL_SIZE" to " 8 ", "DB_MIN_IDLE" to "0"))
        assertEquals(8, pool.maxSize)
        assertEquals(0, pool.minIdle)
    }

    @Test
    fun invalidValuesFallBackToTheDefaults() {
        val pool = PoolSettings.from(deployed = true, env = env("DB_POOL_SIZE" to "0", "DB_MIN_IDLE" to "-1"))
        assertEquals(PoolSettings(5, 1, PoolSettings.IDLE_TIMEOUT_MS), pool)
    }

    @Test
    fun theIdleCountNeverExceedsThePoolSize() {
        assertEquals(2, PoolSettings.from(deployed = true, env = env("DB_POOL_SIZE" to "2", "DB_MIN_IDLE" to "9")).minIdle)
    }
}
