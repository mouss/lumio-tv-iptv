package com.lumio.tv.search

import com.lumio.tv.data.SearchRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchIndexTest {

    private fun rows(vararg names: String) = names.mapIndexed { i, n -> SearchRow("c", i.toLong() + 1, n, null) }

    private val index = SearchIndex(
        live = rows("FR ★ TF1 FHD", "FR ★ BEIN SPORTS 1 FHD", "FR ★ beIN SPORTS 2", "AR ★ Sports Max", "FR ★ BeinSports 3"),
        movies = rows("FR ★ Inception - 2010 [HD]", "FR ★ Le Dîner de cons - 1998", "FR ★ Évasion - 2013", "FR ★ La Reine des neiges"),
        series = rows("FR ★ Esprits criminels", "FR ★ Élite"),
    )

    @Test
    fun ignoresCaseAndAccents() {
        assertEquals(listOf("FR ★ Évasion - 2013"), index.search("EVASION").movies.rows.map { it.name })
        assertEquals(listOf("FR ★ Le Dîner de cons - 1998"), index.search("diner").movies.rows.map { it.name })
        assertEquals(listOf("FR ★ Élite"), index.search("élite").series.rows.map { it.name })
    }

    @Test
    fun findsBeinChannels() {
        val live = index.search("bein").live
        assertEquals(3, live.total)
        assertTrue(live.rows.all { it.name.contains("bein", ignoreCase = true) })
        assertEquals(0, index.search("bein").movies.total)
    }

    @Test
    fun everyWordMustMatch() {
        assertEquals(listOf("FR ★ La Reine des neiges"), index.search("reine neige").movies.rows.map { it.name })
        assertEquals(0, index.search("reine tf1").movies.total)
    }

    @Test
    fun wordStartsComeFirst() {
        // « sonic » au début d'un mot passe avant « sonic » au milieu d'un mot, même s'il vient après dans la liste.
        val idx = SearchIndex(emptyList(), rows("FR ★ Supersonic", "FR ★ Sonic 2"), emptyList())
        assertEquals(listOf("FR ★ Sonic 2", "FR ★ Supersonic"), idx.search("sonic").movies.rows.map { it.name })
    }

    @Test
    fun emptyQueryGivesNothing() {
        assertEquals(SearchResults.EMPTY, index.search("  ★ "))
        assertEquals("fr evasion 2013", SearchIndex.normalize("FR ★ Évasion - 2013"))
    }
}
