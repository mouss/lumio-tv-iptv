package com.lumio.tv.player.tracks

import java.util.Locale

/** Libellés lisibles des pistes : « Français · AC3 5.1 », « Anglais (SDH) ». Logique pure, testée. */
object TrackLabels {

    /** « fre », « fra », « fr », « fr-FR » → « fr » ; vide ou « und » → null. */
    fun normalizeLanguage(code: String?): String? {
        val raw = code?.trim()?.lowercase(Locale.ROOT)?.substringBefore('-')?.substringBefore('_')
        if (raw.isNullOrEmpty() || raw == "und" || raw == "mul" || raw == "zxx") return null
        if (raw.length == 2) return raw
        return BIBLIOGRAPHIC[raw] ?: runCatching { Locale(raw).language }.getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.let { iso3 -> Locale.getISOLanguages().firstOrNull { Locale(it).isO3Language == iso3 } ?: iso3 }
    }

    /** Nom de la langue en français, avec majuscule : « fr » → « Français ». Inconnue → null. */
    fun languageName(code: String?): String? {
        val normalized = normalizeLanguage(code) ?: return null
        val name = Locale(normalized).getDisplayLanguage(Locale.FRENCH)
        if (name.isEmpty() || name.equals(normalized, ignoreCase = true)) return normalized.uppercase(Locale.ROOT)
        return name.replaceFirstChar { it.titlecase(Locale.FRENCH) }
    }

    /** Type MIME audio → nom court : « audio/ac3 » → « AC3 ». */
    fun codecName(mime: String?): String? = when (mime?.lowercase(Locale.ROOT)) {
        null, "" -> null
        "audio/mp4a-latm", "audio/aac" -> "AAC"
        "audio/ac3" -> "AC3"
        "audio/eac3", "audio/eac3-joc" -> "E-AC3"
        "audio/vnd.dts", "audio/vnd.dts.hd" -> "DTS"
        "audio/true-hd" -> "TrueHD"
        "audio/mpeg", "audio/mpeg-l2" -> "MP3"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/flac" -> "FLAC"
        else -> null
    }

    /** 2 → « 2.0 », 6 → « 5.1 », 8 → « 7.1 ». */
    fun channelsLabel(count: Int): String? = when {
        count <= 0 -> null
        count == 1 -> "mono"
        count == 2 -> "2.0"
        count == 6 -> "5.1"
        count == 8 -> "7.1"
        else -> "$count canaux"
    }

    /**
     * Partie utile du libellé écrit dans le fichier : on retire le nom de la langue en anglais
     * et le pays entre parenthèses (« French (France) SDH » → « SDH », « English » → rien).
     */
    fun usefulLabel(language: String?, label: String?): String? {
        if (label.isNullOrBlank()) return null
        val normalized = normalizeLanguage(language) ?: return label.trim()
        var rest: String = label
        listOf(Locale(normalized).getDisplayLanguage(Locale.ENGLISH), Locale(normalized).getDisplayLanguage(Locale.FRENCH))
            .filter { it.isNotEmpty() }
            .forEach { rest = rest.replace(it, "", ignoreCase = true) }
        rest = rest.replace(PARENTHESES, "").trim().trim('-', '·', ':', ' ')
        return rest.ifEmpty { null }
    }

    private val PARENTHESES = Regex("""\([^)]*\)""")

    /** Libellé complet d'une piste audio. */
    fun audio(language: String?, label: String?, mime: String?, channels: Int, index: Int): String {
        val name = languageName(language) ?: label?.takeIf { it.isNotBlank() } ?: "Piste ${index + 1}"
        val extra = listOfNotNull(
            usefulLabel(language, label)?.takeIf { languageName(language) != null },
            listOfNotNull(codecName(mime), channelsLabel(channels)).joinToString(" ").ifEmpty { null },
        )
        return (listOf(name) + extra).joinToString(" · ")
    }

    /** Libellé complet d'une piste de sous-titres. */
    fun text(language: String?, label: String?, forced: Boolean, index: Int): String {
        val name = languageName(language) ?: label?.takeIf { it.isNotBlank() } ?: "Sous-titres ${index + 1}"
        val extra = listOfNotNull(
            usefulLabel(language, label)?.takeIf { languageName(language) != null },
            if (forced) "forcés" else null,
        )
        return (listOf(name) + extra).joinToString(" · ")
    }

    /** Codes ISO 639-2/B (bibliographiques) fréquents dans les fichiers, absents des tables Java. */
    private val BIBLIOGRAPHIC = mapOf(
        "fre" to "fr", "ger" to "de", "dut" to "nl", "chi" to "zh", "cze" to "cs", "gre" to "el",
        "per" to "fa", "rum" to "ro", "slo" to "sk", "alb" to "sq", "arm" to "hy", "baq" to "eu",
        "bur" to "my", "geo" to "ka", "ice" to "is", "mac" to "mk", "mao" to "mi", "may" to "ms",
        "tib" to "bo", "wel" to "cy",
    )
}
