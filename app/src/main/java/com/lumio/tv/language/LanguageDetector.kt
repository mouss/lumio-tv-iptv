package com.lumio.tv.language

import java.text.Normalizer
import java.util.Locale

/**
 * Déduit la langue d'une catégorie à partir de son nom.
 *
 * 1. Préfixe en tête : `|FR|`, `[FR]`, `FR |`, `FR:`, `FR -`, ou `FR ` suivi d'un mot.
 * 2. Code de langue ou de pays (`|UK|` → EN, `|DE|` → DE).
 * 3. Code de région (`|EU|`, `|NA|`…) : la langue vient du pays ou du mot qui suit
 *    (`|EU| FRANCE SPORTS` → FR, `|NA| CANADA FR` → FR, `|NA| USA NEWS` → EN).
 * 4. Films et séries (« VOD - ACTION [FR] », « SRS - DRAME [FR] ») : code de langue entre crochets
 *    en fin de nom ; sinon « VOD - » / « SRS - » est retiré et les règles ci-dessus s'appliquent au reste,
 *    puis un premier mot de langue ou de pays (« FRENCH 4K », « GERMANY NETFLIX »),
 *    puis l'écriture arabe.
 * 5. Groupes canadiens (`CA ◉ QUEBECOISE`, `|CA| QUÉBEC`…) : FR s'ils parlent du Québec
 *    (« Québec », « Québécois(e)(s) », avec ou sans accent) ; les autres groupes `CA` restent hors FR.
 * 6. Groupes africains à symbole (`AF ❖ SENEGAL`, `AF ✪ …`) : FR si le nom commence par un pays
 *    d'Afrique francophone ou par Canal+ (même table que `|AF|`) ; les autres restent hors FR.
 * Tout ce qui reste douteux renvoie [OTHER].
 */
object LanguageDetector {

    const val OTHER = "AUTRES"

    /** Préfixe → langue, quand le préfixe désigne directement une langue ou un pays. */
    private val PREFIX_LANGUAGES = mapOf(
        "FR" to "FR",
        "EN" to "EN", "UK" to "EN", "GB" to "EN", "US" to "EN", "USA" to "EN",
        "IE" to "EN", "AU" to "EN", "NZ" to "EN",
        "AR" to "AR",
        "ES" to "ES",
        "DE" to "DE",
        "IT" to "IT",
        "PT" to "PT", "BR" to "PT",
        "NL" to "NL",
        "PL" to "PL",
        "GR" to "EL",
        "ALB" to "SQ",
        "BLN" to "SR",
        "TR" to "TR",
        "RU" to "RU",
        "TH" to "TH",
        "MT" to "MT",
        "AZ" to "AZ",
    )

    /** Codes acceptés sans séparateur (`FR Sport`) : liste courte pour éviter « AL JAZEERA », « NO LIMIT »… */
    private val BARE_CODES = setOf("FR", "EN", "UK", "US", "USA", "AR", "ES", "DE", "IT", "PT", "NL", "PL", "TR")

    /** Préfixes de région : la langue dépend de ce qui suit. */
    private val REGIONS = setOf("EU", "NA", "AM", "AF", "AS", "SA")

    /** Début du nom (après le préfixe de région) → langue. Le plus long est testé en premier. */
    private val START_PHRASES: List<Pair<String, String>> = listOf(
        // Français
        "FRANCE" to "FR", "BELGIQUE" to "FR", "BELGIUM WL" to "FR", "LIGUE 1" to "FR",
        "L'EQUIPE" to "FR", "CANAL+" to "FR", "C+ " to "FR", "LE " to "FR", "LES " to "FR",
        "SENEGAL" to "FR", "MALI" to "FR", "CONGO" to "FR", "GABON" to "FR",
        "CAMEROON" to "FR", "CAMEROUN" to "FR", "COTE D'IVOIRE" to "FR", "COTE D IVOIRE" to "FR",
        "GUINEE" to "FR", "BENIN" to "FR", "TOGO" to "FR", "BURKINA" to "FR", "NIGER " to "FR",
        // Anglais
        "USA" to "EN", "UNITED STATES" to "EN", "CANADA" to "EN", "AHL" to "EN", "NHL" to "EN",
        "ENGLISH" to "EN", "24/7 ENGLISH" to "EN", "IRELAND" to "EN", "AUSTRALIA" to "EN",
        "NEW ZEALAND" to "EN", "GHANA" to "EN", "NIGERIA" to "EN",
        // Espagnol
        "TELEMUNDO" to "ES", "UNIVISION" to "ES", "TUDN" to "ES", "SPAIN" to "ES", "ESPANA" to "ES",
        "MEXICO" to "ES", "ARGENTINA" to "ES", "PANAMA" to "ES", "ECUADOR" to "ES", "BOLIVIA" to "ES",
        "CHILE" to "ES", "COLOMBIA" to "ES", "PERU" to "ES", "HONDURAS" to "ES", "DOMINICANA" to "ES",
        "EL SALVADOR" to "ES", "GUATEMALA" to "ES", "PARAGUAY" to "ES", "URUGUAY" to "ES",
        "COSTA RICA" to "ES", "NICARAGUA" to "ES", "LATINO" to "ES",
        // Autres langues d'Europe et d'Asie
        "BRAZIL" to "PT", "BRASIL" to "PT", "PORTUGAL" to "PT",
        "BELGIUM VL" to "NL", "NEDERLAND" to "NL",
        "AUSTRIA" to "DE", "GERMANY" to "DE",
        "SWEDEN" to "SV", "SW " to "SV", "DENMARK" to "DA", "NORWAY" to "NO", "FINLAND" to "FI",
        "CZECH" to "CS", "ROMANIA" to "RO", "RUSSIA" to "RU", "BELARUS" to "RU", "BULGARIA" to "BG",
        "HUNGARY" to "HU", "LITHUANIA" to "LT", "LATVIA" to "LV", "UKRAINE" to "UA", "ISRAEL" to "HE",
        "GEORGIE" to "KA", "GEORGIA" to "KA", "CYPRUS" to "EL", "GREECE" to "EL", "TURKEY" to "TR",
        "HONGKONG" to "ZH", "HONG KONG" to "ZH", "CHINA" to "ZH", "SOUTH KOREA" to "KO", "KOREA" to "KO",
        "VIETNAM" to "VI", "MALAYSIA" to "MS", "IRAN" to "FA", "PAKISTAN" to "UR", "INDONESIA" to "ID",
        "ARMENIA" to "HY", "KURDISTAN" to "KU",
    ).sortedByDescending { it.first.length }

    private val PREFIX = Regex(
        """^\s*(?:\|\s*([A-Za-z]{2,3})\s*\||\[\s*([A-Za-z]{2,3})\s*]|([A-Za-z]{2,3})\s*[|:\-]\s*|([A-Za-z]{2,3})\s+(?=\S))""",
    )
    private val WORD_SEPARATORS = Regex("""[^A-Z0-9+']+""")

    /** Code en fin de nom, entre crochets → langue. Absent de la table (ex. MULTISUB) : douteux. */
    private val SUFFIX_LANGUAGES = mapOf(
        "FR" to "FR", "QC" to "FR", "EN" to "EN", "UK" to "EN", "US" to "EN",
        "NL" to "NL", "DE" to "DE", "PL" to "PL", "ES" to "ES", "IT" to "IT", "PT" to "PT",
        "DK" to "DA", "NO" to "NO", "IS" to "IS", "FI" to "FI", "SE" to "SV",
        "BG" to "BG", "TR" to "TR", "RU" to "RU", "RO" to "RO", "HU" to "HU",
        "GR" to "EL", "AR" to "AR", "AL" to "SQ", "ALB" to "SQ", "IR" to "FA", "EXYU" to "SR",
    )

    /** Premier mot d'un nom sans préfixe → langue (« FRENCH 4K », « GERMANY ANIME »). */
    private val FIRST_WORD_LANGUAGES = mapOf(
        "FRENCH" to "FR", "FRANCE" to "FR", "ENGLISH" to "EN",
        "GERMANY" to "DE", "GERMAN" to "DE", "SPAIN" to "ES", "SPANISH" to "ES", "ITALY" to "IT",
        "PORTUGAL" to "PT", "TURKEY" to "TR", "RUSSIA" to "RU", "ROMANIA" to "RO", "BULGARIA" to "BG",
        "DANMARK" to "DA", "DENMARK" to "DA", "NETHERLAND" to "NL", "NETHERLANDS" to "NL",
        "POLISH" to "PL", "POLAND" to "PL", "HUNGARIA" to "HU", "HUNGARY" to "HU",
    )

    private val SUFFIX = Regex("""\[\s*([A-Za-z]{2,5})\s*]\s*$""")
    private val CATALOG_PREFIX = Regex("""^\s*(VOD|SRS|SERIES)\s*[-|:]\s*""", RegexOption.IGNORE_CASE)
    private val ARABIC = Regex("""\p{InArabic}""")

    fun detect(name: String): String {
        SUFFIX.find(name)?.let { match ->
            return SUFFIX_LANGUAGES[match.groupValues[1].uppercase(Locale.ROOT)] ?: OTHER
        }
        val withoutVod = name.replace(CATALOG_PREFIX, "")
        if (isQuebecGroup(withoutVod)) return "FR"
        if (isFrenchAfricaGroup(withoutVod)) return "FR"
        val byPrefix = detectPrefixed(withoutVod)
        if (byPrefix != OTHER) return byPrefix
        val firstWord = normalize(withoutVod).split(WORD_SEPARATORS).firstOrNull { it.isNotEmpty() }
        FIRST_WORD_LANGUAGES[firstWord]?.let { return it }
        if (ARABIC.containsMatchIn(name)) return "AR"
        return OTHER
    }

    /**
     * Préfixe `CA` seul (pas `CAR`, `CAN`…), sous l'une des formes de préfixe connues,
     * suivi d'un nom qui mentionne le Québec.
     */
    private val CANADA_PREFIX = Regex("""^\s*(?:\|\s*CA\s*\||\[\s*CA\s*]|CA(?![A-Za-z0-9]))""", RegexOption.IGNORE_CASE)
    private val QUEBEC_WORD = Regex("""(?<![A-Z])QUEBEC(?:OIS|OISE|OISES)?(?![A-Z])""")

    private fun isQuebecGroup(name: String): Boolean {
        val match = CANADA_PREFIX.find(name) ?: return false
        return QUEBEC_WORD.containsMatchIn(normalize(name.substring(match.range.last + 1)))
    }

    /** Préfixe `AF` suivi d'un symbole décoratif (`❖`, `✪`, `◉`…), pas d'une lettre ni d'un séparateur connu. */
    private val AFRICA_SYMBOL_PREFIX = Regex("""^\s*AF\s*[^\p{L}\p{N}\s|\[\]:\-]+\s*""", RegexOption.IGNORE_CASE)

    private fun isFrenchAfricaGroup(name: String): Boolean {
        val match = AFRICA_SYMBOL_PREFIX.find(name) ?: return false
        return fromRegion("AF", name.substring(match.range.last + 1)) == "FR"
    }

    private fun detectPrefixed(name: String): String {
        var rest = name
        var code: String? = null
        while (true) {
            val match = PREFIX.find(rest) ?: break
            val (pipe, bracket, separated, bare) = match.destructured
            val candidate = (pipe.ifEmpty { bracket }.ifEmpty { separated }.ifEmpty { bare }).uppercase(Locale.ROOT)
            val accepted = when {
                pipe.isNotEmpty() || bracket.isNotEmpty() -> true
                separated.isNotEmpty() -> candidate in PREFIX_LANGUAGES || candidate in REGIONS
                else -> candidate in BARE_CODES
            }
            if (!accepted) break
            // Un même préfixe peut être répété (« |AM| |AM| NICARAGUA ») ; un autre code s'arrête là.
            if (code != null && candidate != code) break
            code = candidate
            rest = rest.substring(match.range.last + 1)
        }
        code ?: return OTHER
        PREFIX_LANGUAGES[code]?.let { return it }
        if (code in REGIONS) return fromRegion(code, rest)
        return OTHER
    }

    private fun fromRegion(region: String, rest: String): String {
        val text = normalize(rest)
        val words = text.split(WORD_SEPARATORS).filter { it.isNotEmpty() }
        if ("FR" in words) return "FR"
        if ("ENGLISH" in words) return "EN"
        val padded = "$text "
        START_PHRASES.firstOrNull { (phrase, _) -> padded.startsWith(phrase) }?.let { return it.second }
        // En Amérique du Nord, ce qui n'est ni français ni espagnol est en anglais.
        return if (region == "NA") "EN" else OTHER
    }

    /** Majuscules sans accents : « GÉNÉRAL » → « GENERAL ». */
    private fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "")
            .uppercase(Locale.ROOT)
            .trim()
}
