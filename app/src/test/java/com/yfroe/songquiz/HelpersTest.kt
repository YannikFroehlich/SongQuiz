package com.yfroe.songquiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HelpersTest {
    @Test
    fun cleanTitle() {
        assertEquals("Bohemian Rhapsody", cleanTitle("Bohemian Rhapsody - Remastered 2011"))
        assertEquals("Don't Stop Me Now", cleanTitle("Don't Stop Me Now (Live Aid)"))
        assertEquals("Bad", cleanTitle("Bad (2012 Remaster)"))
        assertEquals("Blue (Da Ba Dee)", cleanTitle("Blue (Da Ba Dee) - Gabry Ponte Ice Pop Radio"))
        assertEquals("Live Is Life", cleanTitle("Live Is Life"))
        assertEquals("Single Ladies (Put a Ring on It)", cleanTitle("Single Ladies (Put a Ring on It)"))
    }

    @Test
    fun parseYear() {
        assertEquals(1975, parseYear("1975"))
        assertEquals(1975, parseYear("Der Song erschien 1975."))
        assertEquals(2001, parseYear("2001-03-12"))
        assertNull(parseYear("unbekannt"))
    }

    @Test
    fun playlistIdIn() {
        assertEquals(867825522L, playlistIdIn("https://www.deezer.com/de/playlist/867825522?utm_source=x"))
        assertEquals(867825522L, playlistIdIn("Hör dir das an: https://www.deezer.com/playlist/867825522"))
        assertEquals(867825522L, playlistIdIn(" 867825522 "))
        assertNull(playlistIdIn("https://link.deezer.com/s/30abc"))
        assertNull(playlistIdIn("https://www.deezer.com/de/album/12345"))
    }
}
