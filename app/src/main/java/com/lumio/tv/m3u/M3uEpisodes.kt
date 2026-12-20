package com.lumio.tv.m3u

/** Série, saison et épisode lus dans le titre d'une entrée M3U. */
data class EpisodeRef(val seriesName: String, val season: Int, val number: Int)

/**
 * Lecture de « FR ★ Esprits criminels S07 E24 » → série « FR ★ Esprits criminels », saison 7, épisode 24.
 * Motifs reconnus : `S07E24`, `S07 E24`, `S7.E24`, `7x24`. Le dernier motif du titre fait foi
 * (« 1883 S01 E02 » : 1883 est le nom de la série).
 */
object M3uEpisodes {

    private val SEASON_EPISODE = Regex("""(?i)(?<![A-Za-z0-9])S(\d{1,2})\s*[.\-_]?\s*E(\d{1,4})(?![0-9])""")
    private val CROSS = Regex("""(?<![0-9])(\d{1,2})x(\d{1,4})(?![0-9])""")
    private val TRAILING_SEPARATORS = charArrayOf(' ', '-', '–', '|', ':', '.', '_', ',')

    /** Null si le titre ne contient ni saison ni épisode : l'entrée est alors gardée à part (voir [fallback]). */
    fun parse(title: String): EpisodeRef? {
        val match = SEASON_EPISODE.findAll(title).lastOrNull() ?: CROSS.findAll(title).lastOrNull() ?: return null
        val name = title.substring(0, match.range.first).trimEnd(*TRAILING_SEPARATORS).trim()
        if (name.isEmpty()) return null
        return EpisodeRef(name, match.groupValues[1].toInt(), match.groupValues[2].toInt())
    }

    /** Entrée de série sans motif reconnu : une série à son nom, rangée en « Bonus » (saison 0). */
    fun fallback(title: String, order: Int): EpisodeRef = EpisodeRef(title.trim().ifEmpty { "Sans nom" }, 0, order)
}
