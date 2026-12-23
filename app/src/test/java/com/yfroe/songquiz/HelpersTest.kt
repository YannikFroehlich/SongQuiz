package com.yfroe.songquiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun errorMessage() {
        assertEquals("Kein Internet – bitte Verbindung prüfen", errorMessage(java.net.UnknownHostException("api.deezer.com")))
        assertFalse("deezer.com/track" in errorMessage(java.io.FileNotFoundException("https://api.deezer.com/track/1")))
        assertEquals(errorMessage(java.io.FileNotFoundException("x")), errorMessage(HttpError(503)))
        assertEquals("Fehler: Nichts gefunden", errorMessage(java.io.IOException("Nichts gefunden")))
    }

    // Nur ein verschwundener Song darf uebersprungen werden, sonst frisst Quota oder Sperre das ganze Deck.
    @Test
    fun deezerError() {
        assertNull(deezerError(org.json.JSONObject("""{"id":1}""")))
        assertTrue(deezerError(org.json.JSONObject("""{"error":{"message":"no data","code":800}}""")) is GoneFromDeezer)
        val quota = deezerError(org.json.JSONObject("""{"error":{"message":"Quota limit exceeded","code":4}}"""))
        assertFalse(quota is GoneFromDeezer)
        assertEquals("Quota limit exceeded", quota?.message)
        // MusicBrainz schickt "error" als Text.
        assertNull(deezerError(org.json.JSONObject("""{"error":"Not Found"}""")))
    }

    @Test
    fun evenMix() {
        val small = List(10) { "s$it" }
        val big = List(100) { "b$it" }
        val mixed = evenMix(listOf(small, big, emptyList()), kotlin.random.Random(1))
        assertEquals((small + big).toSet(), mixed.toSet())
        assertEquals(110, mixed.size)
        // Am Anfang etwa halb und halb, nicht 1 zu 10 wie die Laengen.
        assertTrue(mixed.take(16).count { it in small } in 4..12)
    }

    @Test
    fun songKey() {
        assertEquals(songKey("ABBA", "Dancing Queen"), songKey("abba ", "Dancing Queen - Remastered 2014"))
        assertFalse(songKey("ABBA", "Dancing Queen") == songKey("ABBA", "Mamma Mia"))
    }

    @Test
    fun hintFor() {
        assertEquals("B_______ R_______", hintFor("Bohemian Rhapsody"))
        assertEquals("9_ L__________", hintFor("99 Luftballons"))
        assertEquals("M_____ M_____-W" + "_".repeat(11), hintFor("Marius Müller-Westernhagen")) // ü zaehlt als Buchstabe
        assertEquals("D__'t S___ M_ N__", hintFor("Don't Stop Me Now"))
    }

    @Test
    fun parseYear() {
        assertEquals(1975, parseYear("1975"))
        assertEquals(1975, parseYear("Der Song erschien 1975."))
        assertEquals(2001, parseYear("2001-03-12"))
        assertNull(parseYear("unbekannt"))
    }

    @Test
    fun fitsSlot() {
        val years = listOf(1985, 1992, 2003)
        assertTrue(fitsSlot(emptyList(), 0, 1999)) // erste Karte passt immer
        assertTrue(fitsSlot(years, 0, 1980))
        assertFalse(fitsSlot(years, 0, 1990))
        assertTrue(fitsSlot(years, 1, 1990))
        assertTrue(fitsSlot(years, 1, 1992)) // gleiches Jahr passt auf beide Seiten
        assertTrue(fitsSlot(years, 2, 1992))
        assertFalse(fitsSlot(years, 2, 2010))
        assertTrue(fitsSlot(years, 3, 2010))
        assertFalse(fitsSlot(years, 3, 2000))
    }

    @Test
    fun freshFirst() {
        // 5 und 2 wurden gespielt, 5 ist laenger her als 2
        assertEquals(listOf(4L, 1L, 3L, 5L, 2L), freshFirst(listOf(4L, 5L, 1L, 2L, 3L), listOf(9L, 5L, 2L)))
        assertEquals(listOf(3L, 1L), freshFirst(listOf(3L, 1L), emptyList()))
    }

    @Test
    fun synth() {
        // Laenge = spaetestes Notenende plus Hall, Pegel auf volume normiert und ohne Uebersteuern
        val notes = listOf(Note(440.0, 0.0, 0.1), Note(880.0, 0.05, 0.1, Voice.WOOD), Note(110.0, 0.0, 0.1, Voice.BRASS, slide = -2.0))
        val pcm = synth(notes, volume = 0.5)
        assertEquals(((0.15 + TAIL) * 44100).toInt(), pcm.size)
        val peak = pcm.maxOf { kotlin.math.abs(it.toInt()) }
        assertEquals(Short.MAX_VALUE / 2.0, peak.toDouble(), 2.0)
    }

    @Test
    fun removeVocals() {
        // Stereo-Testsignal, links und rechts je als Funktion der Zeit; Ergebnis ohne die Einschwingzeit des Filters
        fun peak(rate: Int = 44100, left: (Double) -> Double, right: (Double) -> Double): Int {
            val stereo = ShortArray(2 * rate) { i -> (if (i % 2 == 0) left(i / 2.0 / rate) else right(i / 2.0 / rate)).toInt().toShort() }
            return removeVocals(stereo, rate).drop(rate / 2).maxOf { kotlin.math.abs(it.toInt()) }
        }
        fun sine(f: Double) = { t: Double -> 10000 * kotlin.math.sin(2 * Math.PI * f * t) }
        assertTrue(peak(left = sine(1000.0), right = sine(1000.0)) < 500) // Stimme in der Mitte: weg
        assertTrue(peak(left = sine(1000.0), right = { -sine(1000.0)(it) }) > 9000) // Instrument im Stereobild: bleibt
        assertTrue(peak(left = sine(60.0), right = sine(60.0)) > 7000) // Bass in der Mitte: bleibt
    }

    @Test
    fun effects() {
        val stereo = shortArrayOf(100, 300, -200, 0, 50, 50) // drei Stereo-Samples
        assertTrue(shortArrayOf(200, -100, 50).contentEquals(mono(stereo, 2)))
        assertTrue(shortArrayOf(50, -100, 200).contentEquals(applyEffect(stereo, 2, 44100, Effect.REVERSE)))
        assertNull(applyEffect(stereo, 2, 44100, Effect.NONE))
        assertNull(applyEffect(shortArrayOf(1, 2, 3), 1, 44100, Effect.NO_VOCALS)) // mono: kein Gesang zu trennen

        // Durch die Wand: 100 Hz plus gleich lauter 3000-Hz-Ton. Danach bleibt nur der tiefe Ton, auf volle Lautstaerke
        // gebracht. Ein reiner 100-Hz-Sinus aendert sich von Sample zu Sample um hoechstens ~430, ein 3000-Hz-Rest viel mehr.
        val rate = 44100
        val mixed = ShortArray(rate) { (10000 * (kotlin.math.sin(2 * Math.PI * 100 * it / rate) + kotlin.math.sin(2 * Math.PI * 3000 * it / rate))).toInt().toShort() }
        val out = muffle(mixed, rate).drop(rate / 2)
        assertTrue(out.maxOf { kotlin.math.abs(it.toInt()) } > 25000)
        assertTrue(out.zipWithNext { a, b -> kotlin.math.abs(b - a) }.max() < 600)

        // Zerhackt: die ersten 140 ms sind da (mit weicher Flanke), danach bis 350 ms komplette Stille.
        val constant = ShortArray(rate) { 12000 }
        val chopped = applyEffect(constant, 1, rate, Effect.STUTTER)!!
        assertEquals(0, chopped[0].toInt()) // Rampe beginnt bei 0, kein Knacksen
        assertEquals(12000, chopped[(0.07 * rate).toInt()].toInt()) // Mitte des Schnipsels: voller Pegel
        assertEquals(0, chopped[(0.20 * rate).toInt()].toInt()) // Pause zwischen zwei Schnipseln
        assertEquals(12000, chopped[(0.42 * rate).toInt()].toInt()) // naechster Schnipsel wieder voll da

        assertNull(applyEffect(stereo, 2, rate, Effect.SLOW))
        assertNull(applyEffect(stereo, 2, rate, Effect.CHAOS))
        assertTrue(CHAOS_EFFECTS.none { it == Effect.NONE || it == Effect.CHAOS })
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
