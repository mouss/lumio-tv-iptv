package com.lumio.tv.m3u

import com.lumio.tv.account.M3uAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Reader
import java.io.StringReader

class M3uParserTest {

    private fun parseAll(text: String): List<M3uEntry> {
        val entries = mutableListOf<M3uEntry>()
        M3uParser.parse(StringReader(text)) { entries += it.parse() }
        return entries
    }

    @Test
    fun parsesXtreamStyleEntries() {
        val entries = parseAll(
            "\uFEFF#EXTM3U\r\n" +
                "#EXTINF:-1 tvg-id=\"tf1.fr\" tvg-name=\"FR: TF1 HD\" tvg-logo=\"http://logo/tf1.png\" group-title=\"|EU| FRANCE HD\",FR: TF1 HD\r\n" +
                "http://srv:8080/live/user/pass/1234.ts\r\n" +
                "#EXTINF:-1 tvg-chno=\"12\" group-title=\"VOD - ACTION [FR]\",Film, avec une virgule\n" +
                "http://srv:8080/movie/user/pass/99.mkv\n",
        )
        assertEquals(2, entries.size)
        val tf1 = entries[0]
        assertEquals("FR: TF1 HD", tf1.name)
        assertEquals("|EU| FRANCE HD", tf1.group)
        assertEquals("http://logo/tf1.png", tf1.logoUrl)
        assertEquals("http://srv:8080/live/user/pass/1234.ts", tf1.url)
        assertEquals("Film, avec une virgule", entries[1].name)
        assertEquals(12, entries[1].number)
    }

    @Test
    fun commaInsideAttributeDoesNotCutTheTitle() {
        val entry = M3uParser.entry("#EXTINF:-1 group-title=\"Sport, Foot\" tvg-logo=\"\",beIN 1", null, "http://x/1")
        assertEquals("Sport, Foot", entry.group)
        assertEquals("beIN 1", entry.name)
        assertNull(entry.logoUrl)
    }

    @Test
    fun usesExtGrpAndTvgNameAsFallbacks() {
        val entries = parseAll(
            "#EXTM3U\n#EXTINF:-1 tvg-name=\"France 2\",\n#EXTGRP:FR | Généraliste\n#EXTVLCOPT:http-user-agent=x\nhttp://x/2\n" +
                "#EXTINF:-1,Sans groupe\nhttp://x/3\n" +
                "http://orpheline/4\n",
        )
        assertEquals(2, entries.size)
        assertEquals("France 2", entries[0].name)
        assertEquals("FR | Généraliste", entries[0].group)
        assertEquals("", entries[1].group)
    }

    @Test
    fun groupIsReadWithoutFullParsing() {
        assertEquals("|EU| FRANCE HD", M3uParser.groupOf("#EXTINF:-1 tvg-id=\"a\" group-title=\"|EU| FRANCE HD\",TF1", null))
        assertEquals("FR", M3uParser.groupOf("#EXTINF:-1 GROUP-TITLE=\"FR\",TF1", null))
        assertEquals("Sport", M3uParser.groupOf("#EXTINF:-1 group-title = \"Sport\",beIN", null))
        assertEquals("Info", M3uParser.groupOf("#EXTINF:-1 group-title=\"\",France 24", "Info"))
        assertEquals("", M3uParser.groupOf("#EXTINF:-1,Sans groupe", null))
    }

    @Test
    fun sortsEntriesByUrl() {
        assertEquals(M3uKind.LIVE, M3uParser.kind("http://srv:8080/user/pass/1234"))
        assertEquals(M3uKind.LIVE, M3uParser.kind("http://srv:8080/live/user/pass/1234.ts"))
        assertEquals(M3uKind.LIVE, M3uParser.kind("https://cdn/stream/index.m3u8?token=a.mkv"))
        assertEquals(M3uKind.MOVIE, M3uParser.kind("http://srv:8080/movie/user/pass/99.mp4"))
        assertEquals(M3uKind.MOVIE, M3uParser.kind("http://cdn/films/Le_Film.MKV"))
        assertEquals(M3uKind.SERIES, M3uParser.kind("http://srv:8080/series/user/pass/555.mkv"))
        assertEquals(M3uKind.LIVE, M3uParser.kind("http://srv:8080/live/user/pass/1.ts?ref=/movie/x"))
        assertEquals(M3uKind.LIVE, M3uParser.kind("http://srv.example.com:8080/user/pass/1234"))
    }

    @Test
    fun streamIdComesFromTheUrl() {
        assertEquals(1234L, M3uParser.streamId("http://srv:8080/live/user/pass/1234.ts"))
        assertEquals(1234L, M3uParser.streamId("http://srv:8080/user/pass/1234"))
        val a = M3uParser.streamId("https://cdn/a/index.m3u8")
        val b = M3uParser.streamId("https://cdn/b/index.m3u8")
        assertNotEquals(a, b)
        assertTrue(a > 0 && b > 0)
        assertEquals(a, M3uParser.streamId("https://cdn/a/index.m3u8"))
    }

    @Test
    fun credentialsAreNeverStored() {
        val credentials = M3uCredentials.of(M3uAccount("http://srv:8080/get.php?username=moi&password=s3cret&type=m3u_plus&output=ts"))
        val stored = credentials.strip("http://srv:8080/live/moi/s3cret/1234.ts")
        assertTrue("moi" !in stored && "s3cret" !in stored)
        assertEquals("http://srv:8080/live/moi/s3cret/1234.ts", credentials.resolve(stored))
        // Lien sans identifiants dans l'URL : rien à remplacer.
        val plain = M3uCredentials.of(M3uAccount("https://exemple.org/liste.m3u"))
        assertEquals("https://cdn/a.m3u8", plain.resolve(plain.strip("https://cdn/a.m3u8")))
    }

    @Test
    fun hugeLineIsTruncatedNotLoaded() {
        val long = "x".repeat(200_000)
        val entries = parseAll("#EXTM3U\n#EXTINF:-1 group-title=\"FR\",$long\nhttp://x/1\n")
        assertEquals(1, entries.size)
        assertTrue(entries[0].name.length < M3uParser.MAX_LINE_CHARS)
    }

    /** Fichier de ~80 Mo généré au fil de la lecture : jamais présent en entier en mémoire. */
    @Test
    fun parsesAVeryLargeFileAsAStream() {
        val count = 400_000
        val reader = object : Reader() {
            private var index = 0
            private var pending = "#EXTM3U\n"
            private var offset = 0
            override fun read(cbuf: CharArray, off: Int, len: Int): Int {
                if (offset >= pending.length) {
                    if (index >= count) return -1
                    val group = if (index % 2 == 0) "|EU| FRANCE SPORTS" else "|AR| MBC"
                    pending = "#EXTINF:-1 tvg-id=\"c$index\" tvg-name=\"Chaine $index\" tvg-logo=\"http://logos.example/$index.png\" " +
                        "group-title=\"$group\",Chaine numéro $index avec un nom assez long pour faire du volume\n" +
                        "http://srv:8080/live/user/pass/$index.ts\n"
                    offset = 0
                    index++
                }
                val n = minOf(len, pending.length - offset)
                pending.toCharArray(cbuf, off, offset, offset + n)
                offset += n
                return n
            }
            override fun close() = Unit
        }
        var french = 0
        val read = M3uParser.parse(reader) { if (it.group.contains("FRANCE")) french++ }
        assertEquals(count, read)
        assertEquals(count / 2, french)
    }
}
