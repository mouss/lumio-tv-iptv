package com.lumio.tv.player

import com.lumio.tv.player.tracks.TrackLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackLabelsTest {

    @Test
    fun normalizesLanguageCodes() {
        assertEquals("fr", TrackLabels.normalizeLanguage("fre"))
        assertEquals("fr", TrackLabels.normalizeLanguage("fra"))
        assertEquals("fr", TrackLabels.normalizeLanguage("fr-FR"))
        assertEquals("en", TrackLabels.normalizeLanguage("eng"))
        assertEquals("de", TrackLabels.normalizeLanguage("ger"))
        assertNull(TrackLabels.normalizeLanguage("und"))
        assertNull(TrackLabels.normalizeLanguage(""))
    }

    @Test
    fun audioLabels() {
        assertEquals("Français · AC3 5.1", TrackLabels.audio("fre", null, "audio/ac3", 6, 0))
        assertEquals("Anglais · E-AC3 5.1", TrackLabels.audio("eng", null, "audio/eac3", 6, 1))
        assertEquals("Anglais · Commentaires · AAC 2.0", TrackLabels.audio("en", "Commentaires", "audio/mp4a-latm", 2, 2))
        assertEquals("Piste 2", TrackLabels.audio(null, null, null, 0, 1))
    }

    @Test
    fun textLabels() {
        assertEquals("Français", TrackLabels.text("fra", null, false, 0))
        assertEquals("Français · forcés", TrackLabels.text("fr", null, true, 0))
        assertEquals("Anglais · SDH", TrackLabels.text("eng", "SDH", false, 1))
        assertEquals("Sous-titres 3", TrackLabels.text(null, null, false, 2))
    }

    /** Libellés réels vus dans les fichiers du fournisseur (novembre 2026). */
    @Test
    fun realFileLabels() {
        assertEquals("Français · AAC 2.0", TrackLabels.audio("fre", "French", "audio/mp4a-latm", 2, 0))
        assertEquals("Français · E-AC3 5.1", TrackLabels.audio("fre", "French (France)", "audio/eac3", 6, 0))
        assertEquals("Français · VFF · E-AC3 7.1", TrackLabels.audio("fre", "VFF", "audio/eac3", 8, 0))
        assertEquals("Anglais · SDH", TrackLabels.text("eng", "English SDH", false, 0))
        assertEquals("Français · VFQ", TrackLabels.text("fre", "VFQ", false, 1))
        assertEquals("Français · SDH", TrackLabels.text("fre", "French (France) SDH", false, 2))
        assertEquals("Français · FR Forced : SRT · forcés", TrackLabels.text("fre", "FR Forced : SRT", true, 3))
    }
}
