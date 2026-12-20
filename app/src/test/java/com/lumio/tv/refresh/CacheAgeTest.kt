package com.lumio.tv.refresh

import com.lumio.tv.data.SyncStateEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CacheAgeTest {

    private val hour = 60L * 60 * 1000
    private val now = 100 * hour

    private fun state(id: Int, startedAt: Long, success: Boolean = true) = SyncStateEntity(
        id = id, startedAt = startedAt, durationMs = 1000, success = success, message = null,
        categoryCount = 1, channelCount = 1, languages = "FR",
    )

    @Test
    fun neverSyncedHasNoAge() {
        assertNull(cacheAgeMs(listOf(null, null, null), now))
    }

    @Test
    fun oldestSyncGivesTheAge() {
        val age = cacheAgeMs(listOf(state(0, now - 2 * hour), state(1, now - 25 * hour), null), now)
        assertEquals(25 * hour, age)
        assertTrue(age!! >= STALE_AFTER_MS)
    }

    @Test
    fun freshCacheIsNotStale() {
        val age = cacheAgeMs(listOf(state(0, now - hour), state(1, now - 3 * hour), state(2, now - 3 * hour)), now)
        assertTrue(age!! < STALE_AFTER_MS)
    }

    @Test
    fun failedSyncIsRetried() {
        assertEquals(Long.MAX_VALUE, cacheAgeMs(listOf(state(0, now - hour, success = false), state(1, now - hour)), now))
    }
}
