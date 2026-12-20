package com.lumio.tv.resume

import com.lumio.tv.data.PlaybackPositionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPositionsTest {

    private fun movie(id: Long, pos: Long, finished: Boolean = false, at: Long = id) =
        PlaybackPositions.movieTemplate(id, "Film $id", null, "c", "Cat", "mp4", null)
            .copy(positionMs = pos, durationMs = 6_000_000, finished = finished, updatedAt = at)

    private fun episode(id: Long, series: Long, pos: Long, finished: Boolean = false, at: Long) =
        PlaybackPositions.episodeTemplate(id, "S · E$id", null, "c", "mkv", null, series, "S", 1)
            .copy(positionMs = pos, durationMs = 2_400_000, finished = finished, updatedAt = at)

    @Test
    fun finishedAboveNinetyFivePercent() {
        assertFalse(isFinished(5_699_000, 6_000_000, ended = false))
        assertTrue(isFinished(5_700_000, 6_000_000, ended = false))
        assertTrue(isFinished(10, 6_000_000, ended = true))
    }

    @Test
    fun continueKeepsStartedUnfinishedItems() {
        val recent = listOf(movie(1, 600_000, at = 30), movie(2, 5_000, at = 20), movie(3, 5_800_000, finished = true, at = 10))
        assertEquals(listOf("movie:1"), continueItems(recent).map { it.key })
    }

    @Test
    fun continueShowsOnlyTheLatestEpisodeOfASeries() {
        val recent = listOf(
            episode(12, series = 7, pos = 300_000, at = 50),
            episode(11, series = 7, pos = 2_400_000, finished = true, at = 40),
            episode(21, series = 8, pos = 2_300_000, finished = true, at = 30),
            episode(20, series = 8, pos = 900_000, at = 20),
        )
        // Série 7 : l'épisode 12 est en cours. Série 8 : le plus récent est terminé, elle n'apparaît pas.
        assertEquals(listOf("episode:12"), continueItems(recent).map { it.key })
    }

    @Test
    fun formatsPositions() {
        assertEquals("40:12", formatPosition(2_412_000))
        assertEquals("1:05:09", formatPosition(3_909_000))
    }
}
