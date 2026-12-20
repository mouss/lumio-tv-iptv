package com.lumio.tv.m3u

import com.lumio.tv.language.LanguageDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Titres et groupes réels du M3U du fournisseur (constatés à l'étape 12). */
class M3uEpisodesTest {

    @Test
    fun readsRealEpisodeTitles() {
        assertEquals(EpisodeRef("FR ★ Esprits criminels", 7, 24), M3uEpisodes.parse("FR ★ Esprits criminels S07 E24"))
        assertEquals(EpisodeRef("FR ★ New York, police judiciaire", 14, 16), M3uEpisodes.parse("FR ★ New York, police judiciaire S14 E16"))
        assertEquals(EpisodeRef("FR ★ Dragon Ball Z [Multi Audio]", 3, 5), M3uEpisodes.parse("FR ★ Dragon Ball Z [Multi Audio] S03 E05"))
        assertEquals(EpisodeRef("FR ★ Bluey", 3, 44), M3uEpisodes.parse("FR ★ Bluey S03 E44"))
    }

    @Test
    fun readsOtherCommonPatterns() {
        assertEquals(EpisodeRef("Seven Seconds", 1, 3), M3uEpisodes.parse("Seven Seconds - S01E03"))
        assertEquals(EpisodeRef("Lupin", 2, 10), M3uEpisodes.parse("Lupin 2x10"))
        // « 1883 » est le nom de la série, pas un épisode.
        assertEquals(EpisodeRef("FR ★ 1883", 1, 2), M3uEpisodes.parse("FR ★ 1883 S01 E02"))
        // « SUISSE » ne doit pas être lu comme une saison.
        assertEquals(EpisodeRef("FR ★ Tschugger SUISSE", 1, 1), M3uEpisodes.parse("FR ★ Tschugger SUISSE S01 E01"))
    }

    @Test
    fun unrecognizedTitlesAreKeptApart() {
        assertNull(M3uEpisodes.parse("FR ★ Le grand documentaire"))
        assertNull(M3uEpisodes.parse("S01 E01"))
        assertEquals(EpisodeRef("FR ★ Le grand documentaire", 0, 3), M3uEpisodes.fallback("FR ★ Le grand documentaire", 3))
    }

    @Test
    fun groupsEpisodesBySeriesAndSeason() {
        val collector = SeriesCollector()
        collector.add("FR ◉ FRANÇAISES", 11, "FR ★ Braquo S01 E02", null, "u11")
        collector.add("FR ◉ FRANÇAISES", 10, "FR ★ Braquo S01 E01", null, "u10")
        collector.add("FR ◉ FRANÇAISES", 20, "FR ★ Braquo S02 E01", null, "u20")
        collector.add("FR ◉ FRANÇAISES", 12, "FR ★ Braquo S01 E02", null, "u12") // doublon
        collector.add("FR ◉ FRANÇAISES", 30, "FR ★ Mytho S01 E03", "http://logo/mytho.jpg", "u30")
        collector.add("FR ◉ FRANÇAISES", 40, "FR ★ Un titre sans numéro", null, "u40")
        collector.add("FR ◉ NETFLIX", 50, "FR ★ Lupin S01 E01", null, "u50")
        val built = collector.build(mapOf("FR ◉ FRANÇAISES" to "FR", "FR ◉ NETFLIX" to "FR"))

        assertEquals(listOf("FR ◉ FRANÇAISES", "FR ◉ NETFLIX"), built.categories.map { it.name })
        assertEquals(listOf(3, 1), built.categories.map { it.seriesCount })
        assertEquals(listOf("FR ★ Braquo", "FR ★ Mytho", "FR ★ Un titre sans numéro", "FR ★ Lupin"), built.series.map { it.name })
        assertEquals("http://logo/mytho.jpg", built.series[1].coverUrl)

        val braquo = built.series[0].seriesId
        val braquoEpisodes = built.episodes.filter { it.seriesId == braquo }
        assertEquals(listOf(1 to 1, 1 to 2, 2 to 1), braquoEpisodes.map { it.season to it.number })
        assertEquals(listOf(10L, 11L, 20L), braquoEpisodes.map { it.id })
        assertEquals(0, built.episodes.first { it.id == 40L }.season)
    }

    @Test
    fun realVodGroupsAreDetected() {
        assertEquals("FR", LanguageDetector.detect("FR ✪ DRAME"))
        assertEquals("FR", LanguageDetector.detect("FR ✪ FILMS[4K]"))
        assertEquals("FR", LanguageDetector.detect("FR ◉ FRANÇAISES"))
        assertEquals("FR", LanguageDetector.detect("FR ◉ ANIME [VOSTFR]"))
        assertEquals("EN", LanguageDetector.detect("EN ◉ SERIES"))
        assertEquals("EN", LanguageDetector.detect("UK ◉ UK SERIES"))
        assertEquals("AR", LanguageDetector.detect("AR  ✪ اطفال مدبلج"))
    }

    @Test
    fun extensionComesFromTheUrl() {
        assertEquals("mkv", M3uLive.extensionOf("http://srv/movie/u/p/12.mkv"))
        assertEquals("mp4", M3uLive.extensionOf("http://srv/movie/u/p/12"))
    }
}
