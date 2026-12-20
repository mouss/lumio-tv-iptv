package com.lumio.tv.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AccountLabelTest {

    @Test
    fun m3uLabelShowsOnlyTheHost() {
        val label = StoredAccount("7", M3uAccount("http://iptv.example.com:8080/get.php?username=alice&password=s3cret&type=m3u_plus")).label(2)
        assertEquals("Compte 2 · M3U · iptv.example.com", label)
        assertFalse(label.contains("alice"))
        assertFalse(label.contains("s3cret"))
    }

    @Test
    fun xtreamLabelShowsOnlyTheHost() {
        val label = StoredAccount("1", XtreamAccount("server.example.net:80", "alice", "s3cret", null)).label(1)
        assertEquals("Compte 1 · Xtream · server.example.net", label)
    }

    @Test
    fun unreadableAddressGivesNoHost() {
        assertEquals("Compte 3 · M3U", StoredAccount("3", M3uAccount("pas une adresse")).label(3))
    }
}
