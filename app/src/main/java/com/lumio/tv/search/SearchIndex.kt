package com.lumio.tv.search

import com.lumio.tv.data.SearchRow
import java.text.Normalizer

/** Résultats d'un groupe (Direct, Films ou Séries) : les premiers, et le nombre total. */
data class SearchGroup(val rows: List<SearchRow>, val total: Int)

data class SearchResults(val live: SearchGroup, val movies: SearchGroup, val series: SearchGroup) {
    companion object {
        val EMPTY = SearchResults(SearchGroup(emptyList(), 0), SearchGroup(emptyList(), 0), SearchGroup(emptyList(), 0))
    }
}

/**
 * Index de recherche en mémoire, construit depuis la base locale (langues retenues seulement).
 * Les noms sont normalisés une fois (sans accents, minuscules, ponctuation retirée) :
 * chaque frappe ne fait ensuite qu'un parcours de chaînes courtes.
 */
class SearchIndex(live: List<SearchRow>, movies: List<SearchRow>, series: List<SearchRow>) {
    private val live = live.map { Entry(it, normalize(it.name)) }
    private val movies = movies.map { Entry(it, normalize(it.name)) }
    private val series = series.map { Entry(it, normalize(it.name)) }

    val size: Int get() = live.size + movies.size + series.size

    fun search(query: String, limit: Int = 60): SearchResults {
        val tokens = normalize(query).split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return SearchResults.EMPTY
        return SearchResults(group(live, tokens, limit), group(movies, tokens, limit), group(series, tokens, limit))
    }

    private class Entry(val row: SearchRow, val text: String)

    private fun group(entries: List<Entry>, tokens: List<String>, limit: Int): SearchGroup {
        val seen = HashSet<Long>()
        val matches = ArrayList<Pair<Int, SearchRow>>()
        for (entry in entries) {
            if (tokens.all { entry.text.contains(it) } && seen.add(entry.row.id)) {
                matches += rank(entry.text, tokens) to entry.row
            }
        }
        // Tri stable : à rang égal, l'ordre des catégories et du serveur est gardé.
        matches.sortBy { it.first }
        return SearchGroup(matches.take(limit).map { it.second }, matches.size)
    }

    companion object {
        private val MARKS = Regex("\\p{Mn}+")
        private val NOT_ALNUM = Regex("[^a-z0-9]+")

        /** « FR ★ Évasion » → « fr evasion ». */
        fun normalize(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFD)
                .replace(MARKS, "")
                .lowercase()
                .replace(NOT_ALNUM, " ")
                .trim()

        /** 0 : un mot commence par la recherche entière ; 1 : chaque mot cherché commence un mot ; 2 : ailleurs. */
        internal fun rank(text: String, tokens: List<String>): Int {
            val words = text.split(' ')
            val phrase = tokens.joinToString(" ")
            return when {
                text.startsWith(phrase) || text.contains(" $phrase") -> 0
                tokens.all { t -> words.any { it.startsWith(t) } } -> 1
                else -> 2
            }
        }
    }
}
