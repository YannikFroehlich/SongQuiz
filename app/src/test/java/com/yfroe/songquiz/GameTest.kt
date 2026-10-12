package com.yfroe.songquiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameTest {
    private val song = Card(1985, "Take On Me", "a-ha", 1L)
    private fun card(year: Int) = Card(year, "Song $year", "Artist", year.toLong())

    @Test
    fun classicScoringRotatesTurn() {
        val g = Game(listOf(0, 0, 0)).scored(song, answering = 0, points = 3)
        assertEquals(listOf(3, 0, 0), g.scores)
        assertEquals(1, g.turn)
        assertEquals(listOf(song), g.history)
        // Letzter Spieler -> wieder Spieler 0
        assertEquals(0, g.copy(turn = 2).scored(song, 2, 0).turn)
    }

    @Test
    fun buzzerKeepsTurnAndNobodyScores() {
        val g = Game(listOf(1, 1), turn = 1)
        assertEquals(1, g.scored(song, answering = 1, points = 2, buzzer = true).turn)
        assertEquals(listOf(1, 1), g.scored(song, answering = null, points = 0, buzzer = true).scores)
    }

    @Test
    fun hitsterRightPlacementAddsCardSortedAndToken() {
        val g = Game(listOf(2, 1), timelines = listOf(listOf(card(1970), card(2000)), listOf(card(1990))), tokens = listOf(5, 2))
        val next = g.placed(song, right = true, thief = null, named = true)
        assertEquals(listOf(1970, 1985, 2000), next.timelines[0].map { it.year })
        assertEquals(listOf(3, 1), next.scores)
        assertEquals(listOf(5, 2), next.tokens) // hoechstens 5 Tokens
        assertEquals(1, next.turn)
    }

    @Test
    fun hitsterStealCostsTokenAndGivesCardToThief() {
        val g = Game(listOf(1, 1), timelines = listOf(listOf(card(1970)), listOf(card(1990))), tokens = listOf(2, 2))
        val next = g.placed(song, right = false, thief = 1, named = false)
        assertEquals(listOf(1970), next.timelines[0].map { it.year })
        assertEquals(listOf(1985, 1990), next.timelines[1].map { it.year })
        assertEquals(listOf(1, 2), next.scores)
        assertEquals(listOf(2, 1), next.tokens)
        // Falsch und keiner klaut: Karte ist weg, aber in der Songliste
        val lost = g.placed(song, right = false, thief = null, named = false)
        assertEquals(g.timelines, lost.timelines)
        assertEquals(listOf(song), lost.history)
    }

    @Test
    fun boughtCardCostsThreeTokens() {
        val g = Game(listOf(1, 1), timelines = listOf(listOf(card(1970)), listOf(card(1990))), tokens = listOf(4, 2))
        val next = g.placed(song, right = true, thief = null, named = false, bought = true)
        assertEquals(listOf(1970, 1985), next.timelines[0].map { it.year })
        assertEquals(listOf(2, 1), next.scores)
        assertEquals(listOf(1, 2), next.tokens)
    }

    @Test
    fun targetOnlyAtRoundEndExceptBuzzer() {
        val g = Game(listOf(10, 4), turn = 1)
        assertFalse(g.over(target = 10, buzzer = false)) // Spieler 1 ist noch dran
        assertTrue(g.copy(turn = 0).over(target = 10, buzzer = false))
        assertTrue(g.over(target = 10, buzzer = true))
        assertFalse(g.copy(turn = 0).over(target = 0, buzzer = false)) // Endlos
    }
}
