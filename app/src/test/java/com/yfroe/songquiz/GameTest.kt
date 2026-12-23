package com.yfroe.songquiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.json.JSONObject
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
        val next = g.placed(song, right = true, named = true)
        assertEquals(listOf(1970, 1985, 2000), next.timelines[0].map { it.year })
        assertEquals(listOf(3, 1), next.scores)
        assertEquals(listOf(5, 2), next.tokens) // hoechstens 5 Tokens
        assertEquals(1, next.turn)
    }

    @Test
    fun hitsterStealCostsTokenAndGivesCardToThief() {
        val g = Game(listOf(1, 1, 1), timelines = List(3) { listOf(card(1970 + 10 * it)) }, tokens = listOf(2, 2, 2))
        // Spieler 1 klaut richtig, Spieler 2 falsch: beide zahlen, nur 1 bekommt die Karte
        val next = g.placed(song, right = false, named = false, challengers = listOf(1, 2), thief = 1)
        assertEquals(listOf(1970), next.timelines[0].map { it.year })
        assertEquals(listOf(1980, 1985), next.timelines[1].map { it.year })
        assertEquals(listOf(1, 2, 1), next.scores)
        assertEquals(listOf(2, 1, 1), next.tokens)
        // Spieler am Zug lag richtig: der Klauversuch kostet trotzdem
        val failed = g.placed(song, right = true, named = false, challengers = listOf(2))
        assertEquals(listOf(2, 1, 1), failed.scores)
        assertEquals(listOf(2, 2, 1), failed.tokens)
        // Falsch und keiner klaut: Karte ist weg, aber in der Songliste
        val lost = g.placed(song, right = false, named = false)
        assertEquals(g.timelines, lost.timelines)
        assertEquals(listOf(song), lost.history)
    }

    @Test
    fun boughtCardCostsThreeTokens() {
        val g = Game(listOf(1, 1), timelines = listOf(listOf(card(1970)), listOf(card(1990))), tokens = listOf(4, 2))
        val next = g.placed(song, right = true, named = false, bought = true)
        assertEquals(listOf(1970, 1985), next.timelines[0].map { it.year })
        assertEquals(listOf(2, 1), next.scores)
        assertEquals(listOf(1, 2), next.tokens)
    }

    @Test
    fun statsCountSongsGamesAndBestDecade() {
        var stats = emptyMap<String, Stats>()
        repeat(3) { stats = stats.withSong("Anna", 1984, hit = it < 2) } // 2 von 3 in den 80ern
        repeat(3) { stats = stats.withSong("Ben", 1989, hit = true) }
        stats = stats.withSong("Ben", 1999, hit = true) // nur 1 Song in den 90ern: zaehlt noch nicht
        stats = stats.withSong("", 1985, hit = true) // ohne Namen: nichts
        assertEquals(Hits(2, 3), stats.getValue("Anna").decades[1980])
        assertEquals(mapOf(1980 to ("Ben" to Hits(3, 3))), bestByDecade(stats))

        // Der Spieler ohne Namen gewinnt: Anna und Ben haben ein Spiel mehr, aber keinen Sieg
        stats = stats.withGame(listOf("Anna", "Ben", ""), listOf(5, 5, 7))
        assertEquals(Stats(1, 0, stats.getValue("Anna").decades), stats.getValue("Anna"))
        // Gleichstand an der Spitze: beide gewinnen
        stats = stats.withGame(listOf("Anna", "Ben", ""), listOf(4, 4, 1))
        assertEquals(1, stats.getValue("Anna").wins)
        // Alle gleich (Abbruch bei 0:0): Unentschieden, keiner gewinnt
        stats = stats.withGame(listOf("Anna", "Ben"), listOf(0, 0))
        assertEquals(1, stats.getValue("Ben").wins)
        assertEquals(3, stats.getValue("Ben").games)
        assertFalse("" in stats)

        // Gross-/Kleinschreibung und Leerzeichen: gleiche Person; allein gewinnt man immer
        stats = stats.withGame(listOf("anna "), listOf(1)).withSong(" ANNA", 1984, hit = true)
        assertEquals(setOf("Anna", "Ben"), stats.keys)
        assertEquals(4, stats.getValue("Anna").games)
        assertEquals(2, stats.getValue("Anna").wins)
        assertEquals(Hits(3, 4), stats.getValue("Anna").decades[1980])
    }

    @Test
    fun savedGameRoundTrip() {
        val g = Game(
            listOf(2, 1),
            timelines = listOf(listOf(card(1970), song), listOf(card(1990))),
            tokens = listOf(3, 0),
            history = listOf(song),
            turn = 1,
            starter = 1,
            answers = listOf(-1 to 0),
            exactYears = listOf(0, 2),
            streaks = listOf(2, 0),
        )
        assertEquals(Triple(g, listOf(5L, 6L, 7L), 2), gameOf(gameJson(g, listOf(5L, 6L, 7L), 2)))
    }

    @Test
    fun oldSavedGameStillLoads() {
        // Stand von vor Tokens, Songliste und Karten-id
        val old = JSONObject(
            """{"scores":[1,0],"turn":1,"pos":3,"deck":[11,12],"timelines":[[{"year":1985,"title":"Take On Me","artist":"a-ha"}],[]]}"""
        )
        val (g, deck, pos) = gameOf(old)
        assertEquals(listOf(1, 0), g.scores)
        assertEquals(listOf(Card(1985, "Take On Me", "a-ha", 0L)), g.timelines[0])
        assertEquals(listOf(0, 0), g.tokens)
        assertEquals(emptyList<Card>(), g.history)
        assertEquals(listOf(11L, 12L), deck)
        assertEquals(3, pos)
    }

    @Test
    fun statsRoundTrip() {
        val stats = mapOf("Anna" to Stats(3, 1, mapOf(1980 to Hits(5, 8), 2000 to Hits(1, 1))), "Ben" to Stats())
        assertEquals(stats, statsOf(statsJson(stats)))
        assertEquals(emptyMap<String, Stats>(), statsOf(JSONObject("{}")))
    }

    @Test
    fun boughtSlotAndThief() {
        val years = listOf(1970, 1985, 2000)
        for (y in listOf(1960, 1970, 1980, 1985, 1999, 2000, 2020)) assertTrue("$y", fitsSlot(years, rightSlot(years, y), y))
        // 1990 gehoert zwischen 1985 und 2000 (Platz 2): Spieler 4 lag daneben, Spieler 2 richtig
        assertEquals(2, thiefOf(years, 1990, mapOf(4 to 3, 2 to 2)))
        assertEquals(null, thiefOf(years, 1990, mapOf(4 to 0)))
    }

    @Test
    fun everyFifthSongIsBonus() {
        val played = (1..9).map { card(1980 + it) }
        assertEquals(listOf(4, 9), (0..9).filter { Game(listOf(0), history = played.take(it)).bonus })
    }

    @Test
    fun bonusRotatesThroughFivePlayers() {
        var g = Game(List(5) { 0 })
        val got = mutableSetOf<Int>()
        repeat(30) {
            if (g.bonus) got += g.turn
            g = g.scored(card(1980), g.turn, 0)
        }
        assertEquals(5, got.size)
    }

    @Test
    fun wrongBuzzCostsOnePoint() {
        val g = Game(listOf(2, 0))
        assertEquals(listOf(1, 0), g.scored(card(1980), answering = 0, points = 0, buzzer = true).scores)
        assertEquals(listOf(4, 0), g.scored(card(1980), answering = 0, points = 2, buzzer = true).scores)
        assertEquals(listOf(1, 0), g.buzzMissed(0).scores)
        assertEquals(listOf(2, 0), g.scored(card(1980), answering = 0, points = 0).scores) // nur im Buzzer
    }

    @Test
    fun poolsKeepOnlyDeckSongsOfTheSamePlaylist() {
        val pools = poolsOf(listOf(listOf(1L, 2L, 3L), listOf(4L)), setOf(1L, 2L, 4L))
        assertEquals(mapOf(1L to listOf(1L, 2L), 2L to listOf(1L, 2L), 4L to listOf(4L)), pools)
    }

    @Test
    fun survivalCardsCountWithoutStreakBonus() {
        var g = Game(listOf(0))
        repeat(6) { g = g.scored(card(1980), null, 0, owner = g.turn) }
        assertEquals(listOf(6), g.scores)
        assertEquals(listOf(0), g.streaks)
    }

    @Test
    fun skipsCountPerPlayerAndSurviveSaving() {
        val g = Game(listOf(0, 0)).skipped(1)
        assertEquals(MAX_SKIPS, g.skipsLeft(0))
        assertEquals(MAX_SKIPS - 1, g.skipsLeft(1))
        assertEquals(listOf(1), g.without(0).skips)
        assertEquals(listOf(0, 1, 0), g.withPlayer(emptyList(), 0).skips)
        assertEquals(g, gameOf(gameJson(g, listOf(5L), 0)).first)
    }

    @Test
    fun roundLimitEndsAfterEveryoneHadTheirTurns() {
        var g = Game(listOf(0, 0))
        repeat(3) {
            g = g.scored(card(1980), g.turn, if (g.turn == 0) 1 else 0)
            assertFalse(g.over(target = 0, rounds = true, limit = 2))
        }
        g = g.scored(card(1980), g.turn, 0)
        assertTrue(g.over(target = 0, rounds = true, limit = 2))
        assertFalse(g.over(target = 0, rounds = true)) // ohne Limit endlos
        // Gleichstand: Stechen statt Ende
        val tie = g.copy(scores = listOf(3, 3))
        assertTrue(tie.finished(target = 0, limit = 2, rounds = true))
        assertFalse(tie.over(target = 0, rounds = true, limit = 2))
        // Ohne Zugfolge zaehlt jeder Song als Runde
        val songs = Game(listOf(1, 0), history = List(1) { card(1980) })
        assertFalse(songs.over(target = 0, rounds = false, limit = 2))
        assertTrue(songs.copy(history = List(2) { card(1980) }).over(target = 0, rounds = false, limit = 2))
    }

    @Test
    fun highlightsFromScoredSongs() {
        val g = Game(listOf(0, 0))
            .scored(card(1990), answering = 0, points = 2)
            .scored(song, answering = 1, points = 4) // 1985
            .scored(card(2001), answering = 0, points = 0)
            .scored(card(1977), answering = null, points = 0, buzzer = true)
        assertEquals(
            listOf(
                "Ältester Song" to "1977 · Song 1977 – Artist",
                "Neuester Song" to "2001 · Song 2001 – Artist",
                "Bester Song" to "P1 +4 · Take On Me – a-ha",
                "Ohne Punkte" to "2 von 4 Songs",
            ),
            g.highlights { "P$it" },
        )
        // Hitster (keiner antwortet mit Punkten) und alte Spielstaende ohne answers: nur die Jahre
        assertEquals(2, g.copy(answers = emptyList()).highlights { "P$it" }.size)
        assertEquals(emptyList<Pair<String, String>>(), Game(listOf(0)).highlights { "P$it" })
    }

    @Test
    fun duelClosestScoresExactDouble() {
        assertEquals(mapOf(1 to 1, 2 to 1), duelPoints(mapOf(0 to 1970, 1 to 1983, 2 to 1987), 1985))
        assertEquals(mapOf(0 to 2), duelPoints(mapOf(0 to 1985, 1 to 1986), 1985))
        assertEquals(emptyMap<Int, Int>(), duelPoints(emptyMap(), 1985))

        // Alle punkten gleichzeitig, kein Zugwechsel; exakte Jahre zaehlen fuer die Highlights
        val g = Game(listOf(1, 0, 0), turn = 2).dueled(song, mapOf(0 to 2, 2 to 1), exact = setOf(0))
        assertEquals(listOf(3, 0, 1), g.scores)
        assertEquals(2, g.turn)
        assertEquals(listOf(0 to 2), g.answers)
        assertEquals(listOf(1, 0, 0), g.exactYears)
        val classic = Game(listOf(0, 0)).scored(song, answering = 1, points = 4, exact = true).scored(song, answering = 0, points = 2)
        assertEquals(listOf(0, 1), classic.exactYears)
        assertEquals("Jahr exakt getroffen" to "P2 3×, P0 1×", g.copy(exactYears = listOf(1, 0, 3)).highlights { "P$it" }.last())
    }

    @Test
    fun higherLowerComparesWithPreviousYear() {
        assertTrue(higherRight(1982, 1985, newer = true))
        assertFalse(higherRight(1982, 1985, newer = false))
        assertTrue(higherRight(1982, 1975, newer = false))
        // Gleiches Jahr: beide Tipps richtig
        assertTrue(higherRight(1982, 1982, newer = true))
        assertTrue(higherRight(1982, 1982, newer = false))
    }

    @Test
    fun everyThirdScoredSongInARowGivesStreakBonus() {
        // Spieler 0 punktet 3x hintereinander (Spieler 1 dazwischen ohne Punkte): beim 3. Mal +1
        var g = Game(listOf(0, 0))
        repeat(3) { g = g.scored(song, answering = 0, points = 2).scored(song, answering = 1, points = 0) }
        assertEquals(listOf(7, 0), g.scores)
        assertEquals(listOf(3, 0), g.streaks)
        assertEquals(0 to 3, g.answers[4]) // der Bonus zaehlt beim "Besten Song" mit
        // Ohne Punkte beginnt die Serie von vorn
        assertEquals(0, g.scored(song, answering = 0, points = 0).streaks[0])
        // Buzzer: Wer nicht antwortet, verliert seine Serie. Hitster aendert nichts.
        val streaky = Game(listOf(0, 0), streaks = listOf(2, 2))
        val buzzed = streaky.scored(song, answering = 1, points = 2, buzzer = true)
        assertEquals(listOf(0, 3), buzzed.scores)
        assertEquals(listOf(0, 3), buzzed.streaks)
        assertEquals(listOf(2, 2), streaky.placed(song, right = true, named = false).streaks)
        // Duell: der Bonus kommt zu den Duellpunkten, wer leer ausgeht, beginnt von vorn
        val duel = streaky.dueled(song, mapOf(0 to 1), exact = emptySet())
        assertEquals(listOf(2, 0), duel.scores)
        assertEquals(listOf(3, 0), duel.streaks)
    }

    @Test
    fun playersJoinAndLeave() {
        val g = Game(
            listOf(5, 3, 7), tokens = listOf(1, 2, 3), turn = 1, starter = 2, answers = listOf(1 to 3, 2 to 1),
            exactYears = listOf(4, 0, 1), streaks = listOf(2, 0, 1),
        )
        val joined = g.withPlayer(listOf(card(1980)), startTokens = 2)
        assertEquals(listOf(5, 3, 7, 1), joined.scores)
        assertEquals(listOf(card(1980)), joined.timelines[3])
        assertEquals(listOf(1, 2, 3, 2), joined.tokens)
        assertEquals(listOf(4, 0, 1, 0), joined.exactYears)
        assertEquals(listOf(2, 0, 1, 0), joined.streaks)
        // Spieler 0 geht: alle ruecken vor, der am Zug bleibt am Zug
        val left = g.without(0)
        assertEquals(listOf(3, 7), left.scores)
        assertEquals(listOf(2, 3), left.tokens)
        assertEquals(listOf(0, 1), left.exactYears)
        assertEquals(listOf(0, 1), left.streaks)
        assertEquals(0, left.turn)
        assertEquals(1, left.starter)
        assertEquals(listOf(0 to 3, 1 to 1), left.answers)
        // Der am Zug geht: der Naechste ist dran; der Letzte geht: wieder von vorn
        assertEquals(1, g.without(1).turn)
        assertEquals(listOf(1 to 3, -1 to 1), g.without(2).answers)
        assertEquals(0, g.without(2).starter)
    }

    @Test
    fun targetOnlyAtRoundEndExceptBuzzer() {
        val g = Game(listOf(10, 4), turn = 1)
        assertFalse(g.over(target = 10, rounds = true)) // Spieler 1 ist noch dran
        assertTrue(g.copy(turn = 0).over(target = 10, rounds = true))
        assertTrue(g.over(target = 10, rounds = false))
        assertFalse(g.copy(turn = 0).over(target = 0, rounds = true)) // Endlos
        // Hat Spieler 1 angefangen, ist die Runde erst um, wenn er wieder dran ist
        val second = Game(listOf(10, 4), turn = 0, starter = 1)
        assertFalse(second.over(target = 10, rounds = true))
        assertTrue(second.copy(turn = 1).over(target = 10, rounds = true))
        // Gleichstand an der Spitze: Stechen, auch beim Buzzer
        val tie = Game(listOf(11, 11, 3))
        assertFalse(tie.over(target = 10, rounds = true))
        assertFalse(tie.over(target = 10, rounds = false))
        assertTrue(tie.copy(scores = listOf(12, 11, 3)).over(target = 10, rounds = true))
    }

    @Test
    fun blitzTiersAndRiskModifiers() {
        assertEquals(4, blitzTier(0L))
        assertEquals(4, blitzTier(2_999L))
        assertEquals(3, blitzTier(3_000L))
        assertEquals(2, blitzTier(6_500L))
        assertEquals(1, blitzTier(9_000L))
        assertEquals(1, blitzTier(20_000L))

        // Risiko verdoppelt positive Punkte (auch zusammen mit Bonusrunde) und zieht ohne Punkte 2 ab.
        assertEquals(6, applyModifiers(points = 3, bonus = false, risk = true))
        assertEquals(12, applyModifiers(points = 3, bonus = true, risk = true))
        assertEquals(RISK_PENALTY, applyModifiers(points = 0, bonus = true, risk = true))
        assertEquals(RISK_PENALTY, applyModifiers(points = BLITZ_WRONG, bonus = true, risk = true))
        // Ohne Risiko verdoppelt die Bonusrunde niemals Strafpunkte.
        assertEquals(BLITZ_WRONG, applyModifiers(points = BLITZ_WRONG, bonus = true, risk = false))
    }

    @Test
    fun awardsScoreLogAndExtendedRoundTrip() {
        var g = Game(listOf(0, 0))
            .scored(card(1980), answering = 0, points = 6, exact = true, riskWon = true)
            .scored(card(1990), answering = 1, points = 2)
            .scored(card(1985), answering = 0, points = 4, riskWon = true)
        assertEquals(listOf(listOf(6, 0), listOf(6, 2), listOf(10, 2)), g.scoreLog)
        assertEquals(listOf(2, 1), g.bestStreaks)
        assertEquals(listOf(2, 0), g.riskWins)

        val hitster = g.copy(timelines = listOf(listOf(card(1970)), listOf(card(1980))), tokens = listOf(2, 2))
            .placed(song, right = false, named = false, challengers = listOf(1), thief = 1)
        assertEquals(listOf(0, 1), hitster.steals)

        val titles = hitster.awards { "P$it" }.associate { it.title to (it.winner to it.detail) }
        assertEquals("P0" to "2 Songs in Folge gepunktet", titles["Heißgelaufen"])
        assertEquals("P0" to "1× das exakte Jahr getroffen", titles["Zeitmaschinist"])
        assertEquals("P0" to "2× mit Risiko verdoppelt", titles["Zockerkönig"])
        assertEquals("P1" to "1× eine Karte geklaut", titles["Meisterdieb"])
        assertEquals("P0" to "+6 Punkte mit einem Song", titles["Abräumer"])

        assertEquals(Triple(hitster, listOf(1L, 2L), 1), gameOf(gameJson(hitster, listOf(1L, 2L), 1)))

        // Gleichstand: echte geteilte Plaetze und alle Co-Gewinner in den Auszeichnungen.
        assertEquals(listOf(1, 1, 3, 4), ranksOf(listOf(10, 10, 7, 2)))
        val tiedAwards = Game(
            scores = listOf(8, 8),
            bestStreaks = listOf(3, 3),
            exactYears = listOf(2, 2),
            answers = listOf(0 to 6, 1 to 6),
        ).awards { "P$it" }.associate { it.title to it.winner }
        assertEquals("P0 & P1", tiedAwards["Heißgelaufen"])
        assertEquals("P0 & P1", tiedAwards["Zeitmaschinist"])
        assertEquals("P0 & P1", tiedAwards["Abräumer"])
    }
}
