package com.lumio.tv.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class EpgLogicTest {

    private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))

    @Test
    fun decodesBase64Titles() {
        assertEquals("Journal de 20h", EpgLogic.decodeText(b64("Journal de 20h")))
        assertEquals("Les Experts : Miami", EpgLogic.decodeText(b64("Les Experts : Miami")))
        assertEquals("Ligue 1 : PSG - OM", EpgLogic.decodeText(b64("Ligue 1 : PSG - OM")))
    }

    @Test
    fun keepsPlainTitles() {
        // « News » est du base64 valide mais ne donne pas un texte UTF-8 lisible.
        assertEquals("News", EpgLogic.decodeText("News"))
        assertEquals("Télématin", EpgLogic.decodeText("Télématin"))
        assertEquals("Sport 24/7", EpgLogic.decodeText("Sport 24/7"))
    }

    private val p1 = EpgProgramme("Avant", 1_000, 2_000)
    private val p2 = EpgProgramme("Maintenant", 2_000, 3_000)
    private val p3 = EpgProgramme("Après", 3_000, 4_000)

    @Test
    fun picksCurrentAndNext() {
        val result = EpgLogic.nowNext(listOf(p3, p1, p2), nowSec = 2_500)
        assertEquals("Maintenant", result.current?.title)
        assertEquals("Après", result.next?.title)
    }

    @Test
    fun startBoundaryBelongsToNewProgramme() {
        val result = EpgLogic.nowNext(listOf(p1, p2, p3), nowSec = 2_000)
        assertEquals("Maintenant", result.current?.title)
    }

    @Test
    fun gapBetweenProgrammes_showsOnlyNext() {
        val result = EpgLogic.nowNext(listOf(p1, p3), nowSec = 2_500)
        assertNull(result.current)
        assertEquals("Après", result.next?.title)
    }

    @Test
    fun everythingInThePast_isEmpty() {
        assertTrue(EpgLogic.nowNext(listOf(p1, p2), nowSec = 5_000).isEmpty)
        assertTrue(EpgLogic.nowNext(emptyList(), nowSec = 5_000).isEmpty)
    }

    @Test
    fun ignoresBrokenProgrammes() {
        val broken = EpgProgramme("Cassé", 3_000, 3_000)
        val result = EpgLogic.nowNext(listOf(p2, broken), nowSec = 2_500)
        assertEquals("Maintenant", result.current?.title)
        assertNull(result.next)
    }
}
