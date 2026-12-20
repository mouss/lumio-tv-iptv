package com.lumio.tv.language

import com.lumio.tv.language.LanguageDetector.OTHER
import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageDetectorTest {

    private fun assertLanguage(expected: String, name: String) =
        assertEquals("« $name »", expected, LanguageDetector.detect(name))

    /** Noms réels de l'abonnement de Moussa (get_live_categories, novembre 2026). */
    @Test
    fun realCategoryNames_french() {
        assertLanguage("FR", "|FR| EUROSPORTS 360")
        assertLanguage("FR", "|EU| FRANCE HEVC")
        assertLanguage("FR", "|EU| FRANCE GÉNÉRAL")
        assertLanguage("FR", "|EU| FRANCE SPORTS")
        assertLanguage("FR", "|EU| LIGUE 1+ VIP")
        assertLanguage("FR", "|EU| FR SOCCER PPV")
        assertLanguage("FR", "|EU| L'EQUIPE LIVE")
        assertLanguage("FR", "|EU| LE MEILLEUR DES FILMS")
        assertLanguage("FR", "|EU| FRANCE CARRIBEAN")
        assertLanguage("FR", "|EU| BELGIQUE HD")
        assertLanguage("FR", "|EU| BELGIUM WL")
        assertLanguage("FR", "|NA| CANADA FR")
        assertLanguage("FR", "|AF| C+ AFRIQUE")
        assertLanguage("FR", "|AF| SENEGAL")
    }

    @Test
    fun realCategoryNames_english() {
        assertLanguage("EN", "|EN| 24/7 ENGLISH 4K")
        assertLanguage("EN", "|UK| GENERAL")
        assertLanguage("EN", "|UK| EPL+ PPV")
        assertLanguage("EN", "|IE| SETANTA PPV")
        assertLanguage("EN", "|AU| AFL PPV")
        assertLanguage("EN", "|NZ| NEW ZEALAND")
        assertLanguage("EN", "|NA| USA NEWS")
        assertLanguage("EN", "|NA| USA CW & MY")
        assertLanguage("EN", "|NA| HOCKEY LEAGUE")
        assertLanguage("EN", "|NA| 24/7 ENGLISH")
        assertLanguage("EN", "|AM| CANADA DAZN PPV")
        assertLanguage("EN", "|AS| ENGLISH")
        assertLanguage("EN", "|AF| NIGERIA")
    }

    @Test
    fun realCategoryNames_otherLanguages() {
        assertLanguage("AR", "|AR| BEIN SPORTS 4K")
        assertLanguage("AR", "|AR| BEIN SPORTS (UK)")
        assertLanguage("AR", "|AR| MOROCCO")
        assertLanguage("ES", "|ES| ESPAÑA HEVC")
        assertLanguage("ES", "|NA| TELEMUNDO")
        assertLanguage("ES", "|AM| |AM| NICARAGUA")
        assertLanguage("PT", "|AM| BRAZIL")
        assertLanguage("DE", "|DE| SKY FILM UND SERIE")
        assertLanguage("DE", "|EU| AUSTRIA HD")
        assertLanguage("NL", "|EU| BELGIUM VL")
        assertLanguage("EL", "|GR| Ντοκιμαντέρ")
        assertLanguage("TR", "|AS| TURKEY | SPOR")
        assertLanguage("SV", "|EU| SW MAX PPV")
    }

    @Test
    fun doubtfulOrUnprefixed_goToOther() {
        assertLanguage(OTHER, "|EU| DISNEY+ PPV")
        assertLanguage(OTHER, "|EU| DAZN LA LIGA")
        assertLanguage(OTHER, "|EU| BE DAZN PPV")
        assertLanguage(OTHER, "|EU| SWISS HD")
        assertLanguage(OTHER, "|AF| AFRIQUE OTHERS")
        assertLanguage(OTHER, "|AS| SPORTS")
        assertLanguage(OTHER, "|SA| HAITI")
        assertLanguage(OTHER, "FORMULA 1 + MOTO GP")
        assertLanguage(OTHER, "4K UHD")
        assertLanguage(OTHER, "WORLD CRICKET")
        assertLanguage(OTHER, "JAPAN")
    }

    /** Formats de préfixe prévus par le plan (§1). */
    @Test
    fun prefixFormats() {
        assertLanguage("FR", "FR | Sport")
        assertLanguage("FR", "FR: Cinéma")
        assertLanguage("FR", "FR - Info")
        assertLanguage("FR", "|FR| Jeunesse")
        assertLanguage("FR", "[FR] Docs")
        assertLanguage("FR", "FR Sport")
        assertLanguage("AR", "[AR] News")
        assertLanguage("EN", "uk: news")
    }

    @Test
    fun bareWordsAreNotMistakenForCodes() {
        assertLanguage(OTHER, "AL JAZEERA")
        assertLanguage(OTHER, "NO LIMIT TV")
        assertLanguage(OTHER, "LA LIGA")
        assertLanguage(OTHER, "TV5 MONDE")
    }

    /** Noms réels des catégories de films (get_vod_categories, novembre 2026). */
    @Test
    fun realMovieCategoryNames() {
        assertLanguage("FR", "VOD - ACTION [FR]")
        assertLanguage("FR", "VOD - RÉCEMMENT AJOUTER [FR]")
        assertLanguage("FR", "VOD - FILMOGRAPHIE LOUIS DE FUNES [FR]")
        assertLanguage("FR", "VOD - FRENCH 4K")
        assertLanguage("EN", "VOD - NEW ADDED [EN]")
        assertLanguage("EN", "VOD - CHRISTMAS MOVIES [EN]")
        assertLanguage("EN", "VOD - ENGLISH 4K")
        assertLanguage("NL", "VOD - BIOSCOOP KIDS [NL]")
        assertLanguage("ES", "VOD - NIÑOS y FAMILIA [ES]")
        assertLanguage("DE", "VOD - GERMANY 4K [DE]")
        assertLanguage("DE", "VOD - GERMANY NETFLIX")
        assertLanguage("DA", "VOD - DANMARK [DK]")
        assertLanguage("SR", "VOD - FILMOVI [EXYU]")
        assertLanguage("AR", "VOD - أفلام عربية")
        assertLanguage("AR", "القرآن الكريم - THE HOLY QUR'AN")
        assertLanguage(OTHER, "VOD - NETFLIX [MULTISUB]")
        assertLanguage(OTHER, "VOD - TOP 500 IMDB")
        assertLanguage(OTHER, "VOD - DISNEY+ KIDS")
        assertLanguage(OTHER, "VOD - ADULT +18")
        assertLanguage(OTHER, "VOD - INDIA")
    }

    /** Noms réels des catégories de séries (get_series_categories, novembre 2026). */
    @Test
    fun realSeriesCategoryNames() {
        assertLanguage("FR", "SRS - SERIES 2026 [FR]")
        assertLanguage("FR", "SRS - CANAL+/TF1 [FR]")
        assertLanguage("FR", "SRS - CRIME/MYSTERE [FR]")
        assertLanguage("FR", "SRS - QUEBEC SERIES [QC]")
        assertLanguage("EN", "SRS - NEW ADDED [EN]")
        assertLanguage("EN", "SRS - TURKISH SERIES SUB [EN]")
        assertLanguage("ES", "SRS - MOVISTAR+ [ES]")
        assertLanguage("SQ", "SRS - ALBANIAN SERIES [ALB]")
        assertLanguage("PL", "SRS - POLISH KIDS")
        assertLanguage("HU", "SRS - HUNGARIA SOROZAT")
        assertLanguage("AR", "مسلسلات مصريه")
        assertLanguage("AR", "TABII | تابي")
        assertLanguage(OTHER, "SRS - NETFLIX [MULTISUB]")
        assertLanguage(OTHER, "SRS - DISNEY+ KIDS")
        assertLanguage(OTHER, "SRS - INDIA")
        assertLanguage(OTHER, "SRS -  SOMALIA TURKISH SERIES [SO]")
    }

    /** Étape 18 : vrais groupes du compte M3U de Moussa (décembre 2026). */
    @Test
    fun quebecGroups_areFrench() {
        assertLanguage("FR", "CA ◉ QUEBECOISE")
        assertLanguage("FR", "CA ✪ QUEBEC DOCUMENTAIRE")
        assertLanguage("FR", "CA ✪ QUEBEC FILMS")
        assertLanguage("FR", "CA ✪ QUEBEC NOËL")
        assertLanguage("FR", "CA ✪ QUEBEC SPECTACLES")
        assertLanguage("FR", "CA ❖ QUEBEC")
        // Accents, minuscules, autres formes de préfixe.
        assertLanguage("FR", "CA ◉ Québécois")
        assertLanguage("FR", "|CA| QUÉBEC SPORTS")
        assertLanguage("FR", "[CA] Québécoises")
        assertLanguage("FR", "CA: TVA Québec")
    }

    @Test
    fun otherCanadianGroups_stayOutOfFrench() {
        assertLanguage(OTHER, "CA ❖ CBC PPV")
        assertLanguage(OTHER, "CA ❖ DAZN")
        assertLanguage(OTHER, "CA ❖ ENTERTAINMENT")
        assertLanguage(OTHER, "CA ❖ GENERAL")
        assertLanguage(OTHER, "CA ❖ KIDS")
        assertLanguage(OTHER, "CA ❖ MUSIC")
        assertLanguage(OTHER, "CA ❖ PLUTO TV")
        assertLanguage(OTHER, "CA ❖ PRIME PPV")
        assertLanguage(OTHER, "CA ❖ SPORTS")
        assertLanguage(OTHER, "CA ❖ SPORTSNET +")
        assertLanguage(OTHER, "CA ❖ TSN+")
        // Hors règle (le plan ne range en FR que les groupes qui parlent du Québec).
        assertLanguage(OTHER, "CA ◉ TÉLÉRÉALITÉS ET VARIÉTÉS")
        // Préfixe CAR (Caraïbes) et mots qui contiennent seulement « QUEBEC ».
        assertLanguage(OTHER, "CAR ❖  CARAÏBES")
        assertLanguage(OTHER, "CAR ❖ CARIBBEAN")
        assertLanguage(OTHER, "CAR ❖ QUEBEC")
        assertLanguage(OTHER, "CA ❖ QUEBECTEL")
        // Un code de langue en fin de nom reste prioritaire.
        assertLanguage("EN", "CA ❖ QUEBEC HOCKEY [EN]")
    }

    /** Compte Xtream de Moussa : déjà détectés avant l'étape 18, ne doivent pas changer. */
    @Test
    fun xtreamCanadianCategories_unchanged() {
        assertLanguage("FR", "|NA| CANADA FR")
        assertLanguage("EN", "|AM| CANADA")
        assertLanguage("EN", "|AM| CANADA DAZN PPV")
        assertLanguage("FR", "SRS - QUEBEC SERIES [QC]")
    }

    /** Étape 19 : vrais groupes africains du compte M3U de Moussa (décembre 2026). */
    @Test
    fun frenchAfricaGroups_areFrench() {
        assertLanguage("FR", "AF ❖ SENEGAL")
        assertLanguage("FR", "AF ❖ MALI")
        assertLanguage("FR", "AF ❖ COTE D IVOIRE")
        assertLanguage("FR", "AF ❖ CAMEROON")
        assertLanguage("FR", "AF ❖ CONGO")
        assertLanguage("FR", "AF ❖ GUINEE")
        assertLanguage("FR", "AF ❖ CANAL+")
        // Autres symboles, accents et pays prévus par le plan.
        assertLanguage("FR", "AF ✪ Sénégal")
        assertLanguage("FR", "AF ◉ BÉNIN")
        assertLanguage("FR", "AF ❖ TOGO")
        assertLanguage("FR", "AF ❖ BURKINA FASO")
        assertLanguage("FR", "AF ❖ NIGER")
        assertLanguage("FR", "|AF| GUINEE")
    }

    @Test
    fun otherAfricaGroups_stayOutOfFrench() {
        for (name in listOf(
            "AF ✪ AFRICA", "AF ✪ NOLLYWOOD", "AF ✪ SOUTH AFRICA", "AF ❖ DSTV", "AF ❖ GENERAL",
            "AF ❖ GHANA", "AF ❖ KENYA", "AF ❖ KIDS", "AF ❖ MOVIES", "AF ❖ MUSIC", "AF ❖ NEW WORLD SPORT",
            "AF ❖ NIGERIA", "AF ❖ OTHERS AFRICA", "AF ❖ RELIGIOUS", "AF ❖ SOMALIA", "AF ❖ SUPER SPORTS",
            "AF ❖ UGANDA", "AF ❖ ZAMBIA", "AF ❖ ZIMBABWE",
        )) {
            assert(LanguageDetector.detect(name) != "FR") { "« $name » ne doit pas être FR" }
        }
        // Le préfixe d'un autre continent n'est pas concerné.
        assertLanguage(OTHER, "CAR ❖ SENEGAL")
        // Xtream : inchangé.
        assertLanguage("EN", "|AF| NIGERIA")
        assertLanguage("FR", "|AF| SENEGAL")
    }
}
