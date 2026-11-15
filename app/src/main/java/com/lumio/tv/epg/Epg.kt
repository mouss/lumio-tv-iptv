package com.lumio.tv.epg

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Base64

/** Un programme, horaires en secondes Unix. */
data class EpgProgramme(val title: String, val start: Long, val stop: Long)

/** Programme en cours et suivant d'une chaîne (l'un ou l'autre peut manquer). */
data class EpgNowNext(val current: EpgProgramme?, val next: EpgProgramme?) {
    val isEmpty: Boolean get() = current == null && next == null
}

/** Logique pure, sans Android : testée par des tests unitaires. */
object EpgLogic {

    /** Choisit le programme en cours à [nowSec] et le suivant parmi ceux renvoyés par `get_short_epg`. */
    fun nowNext(programmes: List<EpgProgramme>, nowSec: Long): EpgNowNext {
        val valid = programmes.filter { it.stop > it.start }.sortedBy { it.start }
        val current = valid.firstOrNull { it.start <= nowSec && nowSec < it.stop }
        val after = current?.stop ?: nowSec
        val next = valid.firstOrNull { it !== current && it.start >= after }
        return EpgNowNext(current, next)
    }

    /**
     * Les titres de `get_short_epg` sont souvent en base64, parfois en clair selon les serveurs.
     * On ne garde le décodage que s'il donne un texte UTF-8 valide et lisible.
     */
    fun decodeText(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) return text
        val bytes = try {
            Base64.getDecoder().decode(text)
        } catch (e: IllegalArgumentException) {
            return text
        }
        val decoded = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: CharacterCodingException) {
            return text
        }
        val readable = decoded.isNotBlank() && decoded.none { it.isISOControl() && it != '\n' && it != '\t' }
        return if (readable) decoded.trim() else text
    }
}
