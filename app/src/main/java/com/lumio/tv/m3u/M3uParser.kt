package com.lumio.tv.m3u

import java.io.Reader
import java.util.Locale

/** Une entrée du fichier M3U : ligne `#EXTINF` suivie de l'URL du flux. */
data class M3uEntry(
    val name: String,
    /** `group-title` (ou `#EXTGRP`), vide s'il n'y en a pas. */
    val group: String,
    val logoUrl: String?,
    /** `tvg-chno`, 0 s'il n'y en a pas. */
    val number: Int,
    /** URL du flux. Elle contient souvent les identifiants : jamais journalisée ni affichée. */
    val url: String,
) {
    override fun toString(): String = "M3uEntry($name, $group)"
}

enum class M3uKind { LIVE, MOVIE, SERIES }

/**
 * Entrée lue mais pas encore analysée : seul le groupe est extrait (rapide).
 * Le nom, le logo et le numéro ne sont analysés ([parse]) que pour les entrées gardées :
 * sur la Mi Box, analyser les centaines de milliers d'entrées d'un gros fichier prend du temps.
 */
class M3uRawEntry internal constructor(private val info: String, private val extGroup: String?, val url: String) {
    /** `group-title` (ou `#EXTGRP`), vide s'il n'y en a pas. */
    val group: String = M3uParser.groupOf(info, extGroup)

    fun parse(): M3uEntry = M3uParser.entry(info, extGroup, url)

    override fun toString(): String = "M3uRawEntry($group)"
}

/**
 * Lecture d'un fichier M3U en flux, ligne par ligne : seule l'entrée en cours est en mémoire.
 * Chaque entrée est passée à [onEntry] dès qu'elle est complète.
 */
object M3uParser {

    /** Une ligne plus longue est tronquée : un fichier sans retour à la ligne ne peut pas saturer la mémoire. */
    const val MAX_LINE_CHARS = 32 * 1024

    private val ATTRIBUTE = Regex("""([A-Za-z0-9_-]+)\s*=\s*"([^"]*)"""")
    private val VOD_EXTENSIONS = setOf("mp4", "mkv", "avi", "mov", "wmv", "m4v", "flv")

    /** Lit tout le fichier ; renvoie le nombre d'entrées lues. */
    fun parse(reader: Reader, onEntry: (M3uRawEntry) -> Unit): Int {
        val lines = BoundedLineReader(reader, MAX_LINE_CHARS)
        var count = 0
        var info: String? = null
        var extGroup: String? = null
        while (true) {
            val raw = lines.readLine() ?: break
            val line = raw.trim().let { if (it.startsWith('\uFEFF')) it.substring(1) else it }
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    info = line
                    extGroup = null
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> extGroup = line.substring(8).trim()
                line.startsWith("#") -> Unit
                info != null -> {
                    onEntry(M3uRawEntry(info, extGroup, line))
                    count++
                    info = null
                    extGroup = null
                }
                // URL sans #EXTINF : pas de nom ni de groupe, on l'ignore.
                else -> Unit
            }
        }
        return count
    }

    /** `#EXTINF:-1 tvg-logo="…" group-title="FR | Sport",TF1 HD` + URL → entrée. */
    internal fun entry(info: String, extGroup: String?, url: String): M3uEntry {
        val comma = titleComma(info)
        val head = if (comma >= 0) info.substring(0, comma) else info
        val title = if (comma >= 0) info.substring(comma + 1).trim() else ""
        val attributes = HashMap<String, String>()
        ATTRIBUTE.findAll(head).forEach { attributes[it.groupValues[1].lowercase(Locale.ROOT)] = it.groupValues[2].trim() }
        val name = title.ifEmpty { attributes["tvg-name"].orEmpty() }.ifEmpty { "Sans nom" }
        return M3uEntry(
            name = name,
            group = groupOf(info, extGroup),
            logoUrl = attributes["tvg-logo"]?.takeIf { it.startsWith("http", ignoreCase = true) },
            number = attributes["tvg-chno"]?.toIntOrNull()?.takeIf { it > 0 } ?: 0,
            url = url,
        )
    }

    private const val GROUP_ATTRIBUTE = "group-title=\""

    /** `group-title="…"` lu sans expression régulière (cas courant), sinon par l'analyse complète des attributs. */
    internal fun groupOf(info: String, extGroup: String?): String {
        var at = info.indexOf(GROUP_ATTRIBUTE)
        if (at < 0) at = info.indexOf(GROUP_ATTRIBUTE, ignoreCase = true)
        val group = if (at >= 0) {
            val start = at + GROUP_ATTRIBUTE.length
            val end = info.indexOf('"', start)
            if (end >= start) info.substring(start, end).trim() else ""
        } else if (info.contains("group-title", ignoreCase = true)) {
            // Écriture inhabituelle (`group-title = "…"`).
            ATTRIBUTE.findAll(info).firstOrNull { it.groupValues[1].equals("group-title", ignoreCase = true) }
                ?.groupValues?.get(2)?.trim().orEmpty()
        } else {
            ""
        }
        return group.ifEmpty { extGroup.orEmpty() }
    }

    /** Première virgule hors guillemets : le titre peut contenir des virgules, les attributs aussi. */
    private fun titleComma(info: String): Int {
        var quoted = false
        for (i in info.indices) {
            when (info[i]) {
                '"' -> quoted = !quoted
                ',' -> if (!quoted) return i
            }
        }
        return -1
    }

    /** Direct, film ou épisode, d'après l'URL (format Xtream : `/movie/`, `/series/`). */
    fun kind(url: String): M3uKind {
        // Sans copie de l'URL : appelé pour chaque entrée du fichier.
        val query = url.indexOf('?').let { if (it < 0) url.length else it }
        val movie = url.indexOf("/movie/", ignoreCase = true)
        if (movie in 0 until query) return M3uKind.MOVIE
        val series = url.indexOf("/series/", ignoreCase = true)
        if (series in 0 until query) return M3uKind.SERIES
        val dot = url.lastIndexOf('.', query - 1)
        if (dot > url.lastIndexOf('/', query - 1)) {
            val extension = url.substring(dot + 1, query).lowercase(Locale.ROOT)
            if (extension in VOD_EXTENSIONS) return M3uKind.MOVIE
        }
        return M3uKind.LIVE
    }

    /**
     * Identifiant stable d'un flux : le numéro en fin d'URL (format Xtream `…/12345.ts`),
     * sinon une empreinte de l'URL.
     */
    fun streamId(url: String): Long {
        val last = url.substringBefore('?').trimEnd('/').substringAfterLast('/').substringBefore('.')
        if (last.length in 1..15 && last.all { it.isDigit() }) return last.toLong()
        return stableId(url)
    }

    /** Empreinte FNV-1a 64 bits, positive et décalée pour ne pas croiser un numéro de flux. */
    fun stableId(text: String): Long {
        var hash = -0x340d631b7bdddcdbL
        for (c in text) {
            hash = hash xor c.code.toLong()
            hash *= 0x100000001b3L
        }
        return (hash and Long.MAX_VALUE) or (1L shl 62)
    }
}

/**
 * Découpe un flux de caractères en lignes, avec un tampon fixe et une longueur maximale par ligne.
 * Plus rapide que `read()` caractère par caractère sur la Mi Box.
 */
internal class BoundedLineReader(private val reader: Reader, private val maxChars: Int) {
    private val buffer = CharArray(64 * 1024)
    private var pos = 0
    private var len = 0
    private val line = StringBuilder()

    fun readLine(): String? {
        line.setLength(0)
        var readSomething = false
        while (true) {
            if (pos >= len) {
                len = reader.read(buffer)
                pos = 0
                if (len <= 0) {
                    len = 0
                    return if (readSomething) line.toString().trimEnd('\r') else null
                }
            }
            readSomething = true
            var end = pos
            while (end < len && buffer[end] != '\n') end++
            val room = maxChars - line.length
            if (room > 0) line.append(buffer, pos, minOf(end - pos, room))
            if (end < len) {
                pos = end + 1
                return line.toString().trimEnd('\r')
            }
            pos = len
        }
    }
}
