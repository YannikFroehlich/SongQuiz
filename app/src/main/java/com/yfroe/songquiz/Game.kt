package com.yfroe.songquiz

import org.json.JSONArray
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.math.abs
import kotlin.random.Random

// Spielregeln, Daten und Hilfsfunktionen ohne Android - alles hier ist mit Unit-Tests pruefbar.

// Redaktionelle Deezer-Playlists: von Deezer selbst gepflegt, verschwinden nicht so schnell wie User-Playlists.
val PLAYLISTS = listOf(
    "Alles gemischt" to listOf(620264073L, 1470022445L, 867825522L, 878989033L, 248297032L, 715215865L, 13693477641L),
    "60er" to listOf(620264073L),
    "70er" to listOf(1470022445L),
    "80er" to listOf(867825522L),
    "90er" to listOf(878989033L),
    "2000er" to listOf(248297032L),
    "2010er" to listOf(715215865L),
    "2020er" to listOf(13693477641L),
    // "Deutschland, deine Hits" 80er bis 10er
    "Deutsch" to listOf(10457025082L, 10453961322L, 10396822102L, 10396828062L),
    "Party" to listOf(2097558104L),
    "Rock" to listOf(1306931615L),
    "Schlager" to listOf(8699026122L),
)

// Waehlbare Party-Icons fuer die Spieler-Avatare (leer = automatisch der Anfangsbuchstabe).
val PARTY_AVATARS = listOf("🎸", "🪩", "👑", "🦊", "🚀", "🔥", "🦄", "😎", "👾", "⚡", "🐱", "🍕", "🎤", "🎷", "🦖", "💎")

// "Bohemian Rhapsody - Remastered 2011" -> "Bohemian Rhapsody"; normale Klammern wie "(Da Ba Dee)" bleiben.
private val VERSION_SUFFIX = Regex(
    """\s*(\s-\s|[(\[])[^()\[\]]*?\b(remaster(ed)?|version|edit|live|mono|stereo|mix|radio|single|soundtrack)\b.*$""",
    RegexOption.IGNORE_CASE,
)

fun cleanTitle(title: String) = title.replace(VERSION_SUFFIX, "").trim()

// Erkennt denselben Song unter verschiedenen Deezer-IDs: "ABBA" + "Dancing Queen - Remastered" = "abba" + "Dancing Queen".
fun songKey(artist: String, title: String) = artist.trim().lowercase() + "|" + cleanTitle(title).lowercase()

// Tipp: nur die Anfangsbuchstaben bleiben, "Billie Jean" -> "B_____ J___". (?U) damit Umlaute als Buchstaben zaehlen.
fun hintFor(text: String) = text.replace(Regex("""(?U)\B\w"""), "_")

// HTTP-Fehler mit Statuscode. Android selbst wirft bei jedem (404, 429, 503) nur FileNotFoundException mit der URL.
class HttpError(val code: Int) : IOException("HTTP $code")

// Deezer hat den Song nicht mehr. Anders als bei Netzwerkfehlern oder Quota hilft hier der naechste Song.
class GoneFromDeezer : IOException("Nicht mehr bei Deezer")

// Deezer meldet Fehler mit HTTP 200 und einem "error"-Objekt, 800 = gibt es nicht (mehr).
fun deezerError(json: JSONObject) = json.optJSONObject("error")?.let {
    if (it.optInt("code") == 800) GoneFromDeezer() else IOException(it.optString("message"))
}

// Text fuers Fehler-Banner: Netzwerkfehler verstaendlich statt Java-Meldung, eigene ("Nichts gefunden") bleiben.
fun errorMessage(e: Exception) = when (e) {
    is SocketTimeoutException -> "Keine Antwort vom Server – bitte nochmal versuchen"
    is UnknownHostException, is ConnectException -> "Kein Internet – bitte Verbindung prüfen"
    is HttpError, is FileNotFoundException -> "Deezer hat nicht geantwortet – nochmal versuchen oder anderer Song"
    else -> "Fehler: ${e.message}"
}

fun parseYear(text: String) = Regex("""\b(19|20)\d{2}\b""").find(text)?.value?.toInt()

// "https://www.deezer.com/de/playlist/123?utm=..." oder nur "123" -> 123
fun playlistIdIn(text: String) =
    Regex("""playlist/(\d+)""").find(text)?.groupValues?.get(1)?.toLong() ?: text.trim().toLongOrNull()

// Hitster: Platz 0 = vor der ersten Karte, Platz years.size = nach der letzten. Gleiches Jahr passt auf beide Seiten.
fun fitsSlot(years: List<Int>, slot: Int, year: Int) =
    (slot == 0 || years[slot - 1] <= year) && (slot == years.size || year <= years[slot])

// Mischt mehrere Listen so, dass jede gleich oft drankommt, egal wie lang: Jeder Song wird aus einer zufaelligen
// noch nicht leeren Liste gezogen. Erst wenn die kurzen leer sind, kommt nur noch der Rest der langen.
fun <T> evenMix(lists: List<List<T>>, random: Random = Random): List<T> {
    val rest = lists.filter { it.isNotEmpty() }.map { it.shuffled(random).toMutableList() }.toMutableList()
    val out = mutableListOf<T>()
    while (rest.isNotEmpty()) {
        val i = random.nextInt(rest.size)
        out += rest[i].removeAt(rest[i].lastIndex)
        if (rest[i].isEmpty()) rest.removeAt(i)
    }
    return out
}

// Ungespielte Songs zuerst (Reihenfolge bleibt wie gemischt), danach gespielte - am laengsten her zuerst.
// played ist aelteste zuerst sortiert.
fun freshFirst(shuffled: List<Long>, played: List<Long>): List<Long> {
    val age = played.withIndex().associate { (i, id) -> id to i }
    return shuffled.sortedBy { age[it] ?: -1 }
}

class Song(val id: Long, val artist: String, val title: String, val preview: String, val deezerYear: Int?, val isrc: String)

// id = Deezer-Track, fuer den Link in der Songliste am Ende. year 0 = Jahr war beim Werten noch unbekannt.
data class Card(val year: Int, val title: String, val artist: String, val id: Long)

// Party-Auszeichnung fuer die Siegerehrung am Ende.
data class Award(val emoji: String, val title: String, val winner: String, val detail: String)

private fun cardsJson(cards: List<Card>) =
    JSONArray(cards.map { JSONObject().put("year", it.year).put("title", it.title).put("artist", it.artist).put("id", it.id) })

// optLong: Spielstaende von vor der Songliste haben noch keine id.
private fun cardsOf(json: JSONArray) = List(json.length()) {
    val c = json.getJSONObject(it)
    Card(c.getInt("year"), c.getString("title"), c.getString("artist"), c.optLong("id"))
}

// Spielstand ohne Android-Abhaengigkeiten, damit die Regeln ohne Geraet testbar sind (GameTest).
// Unveraenderlich: Rueckgaengig merkt sich einfach den alten Stand.
data class Game(
    val scores: List<Int>,
    val timelines: List<List<Card>> = List(scores.size) { emptyList() },
    val tokens: List<Int> = List(scores.size) { 0 },
    val history: List<Card> = emptyList(),
    val turn: Int = 0,
    // Wer angefangen hat: Kommt er wieder dran, ist eine Runde um.
    val starter: Int = 0,
    // Pro gewertetem Song (wie history): wer geantwortet hat (-1 = keiner) und seine Punkte. Fuer die Highlights.
    val answers: List<Pair<Int, Int>> = emptyList(),
    // Pro Spieler: wie oft das Jahr genau getroffen. Fuer die Highlights.
    val exactYears: List<Int> = List(scores.size) { 0 },
    // Pro Spieler: Songs in Folge mit Punkten, fuer den Serien-Bonus (siehe streakBonus).
    val streaks: List<Int> = List(scores.size) { 0 },
    // Pro Spieler: wie oft "Anderer Song" schon etwas gekostet hat.
    val skips: List<Int> = List(scores.size) { 0 },
    // Pro Spieler: laengste Punkteserie in diesem Spiel, fuer die Party-Awards.
    val bestStreaks: List<Int> = List(scores.size) { 0 },
    // Pro Spieler: gewonnene Risiko-Wetten ("Doppelt oder -2").
    val riskWins: List<Int> = List(scores.size) { 0 },
    // Pro Spieler: erfolgreich geklaute Karten im Hitster.
    val steals: List<Int> = List(scores.size) { 0 },
    // Punktestand nach jedem gewerteten Song, fuer den Punkteverlauf-Graphen am Spielende.
    val scoreLog: List<List<Int>> = emptyList(),
) {
    fun skipsLeft(player: Int) = MAX_SKIPS - skips[player]

    fun skipped(player: Int) = copy(skips = skips.mapIndexed { i, n -> if (i == player) n + 1 else n })

    // Buzzer: "Weiß es nicht" nach dem Druecken, gleicher Abzug wie in scored.
    fun buzzMissed(player: Int) = copy(scores = scores.mapIndexed { i, n -> if (i == player) n - 1 else n })

    // Song gewertet: answering bekommt points (und ggf. den Serien-Bonus), owner die Karte in die Zeitleiste und dafuer 1 Punkt.
    // Danach ist der Naechste dran, ausser beim Buzzer (dort bestimmt das Druecken, wer antwortet).
    // exact = answering hat das Jahr genau getroffen.
    fun scored(
        card: Card?,
        answering: Int?,
        points: Int,
        owner: Int? = null,
        buzzer: Boolean = false,
        exact: Boolean = false,
        riskWon: Boolean = false,
    ): Game {
        val s = scores.toMutableList()
        val t = timelines.toMutableList()
        if (card != null && owner != null) {
            t[owner] = (t[owner] + card).sortedBy { it.year }
            s[owner]++
        }
        val extra = answering?.let { streakBonus(it, points) } ?: 0
        if (answering != null) s[answering] += points + extra
        // Buzzer: gedrueckt und nichts gewusst kostet 1 Punkt, sonst lohnt sich blindes Druecken.
        if (buzzer && answering != null && points == 0) s[answering]--
        // Wer mitgeraten hat: beim Buzzer alle, sonst der Antwortende. Hitster (keiner antwortet) zaehlt keine Serien.
        val guessed = if (buzzer) scores.indices.associateWith { if (it == answering) points else 0 } else answering?.let { mapOf(it to points) }.orEmpty()
        val nextStreaks = streaksAfter(guessed)
        return copy(
            scores = s,
            timelines = t,
            history = if (card != null) history + card else history,
            answers = if (card != null) answers + ((answering ?: -1) to if (answering != null) points + extra else 0) else answers,
            exactYears = exactYears.mapIndexed { i, n -> if (exact && i == answering) n + 1 else n },
            turn = if (buzzer) turn else (turn + 1) % scores.size,
            streaks = nextStreaks,
            bestStreaks = bestStreaks.mapIndexed { i, best -> maxOf(best, nextStreaks[i]) },
            riskWins = riskWins.mapIndexed { i, n -> if (riskWon && i == answering) n + 1 else n },
            scoreLog = if (card != null) scoreLog + listOf(s.toList()) else scoreLog,
        )
    }

    // Jahres-Duell: alle schaetzen gleichzeitig, points pro Spieler (siehe duelPoints), exact = wer das Jahr
    // genau hatte. Kein Zugwechsel. Fuer die Highlights zaehlt der Spieler mit den meisten Punkten.
    fun dueled(card: Card?, points: Map<Int, Int>, exact: Set<Int>): Game {
        val total = points.mapValues { (p, n) -> n + streakBonus(p, n) }
        val best = total.maxByOrNull { it.value }
        val nextScores = scores.mapIndexed { i, s -> s + (total[i] ?: 0) }
        val nextStreaks = streaksAfter(scores.indices.associateWith { points[it] ?: 0 })
        return copy(
            scores = nextScores,
            history = if (card != null) history + card else history,
            answers = if (card != null) answers + ((best?.key ?: -1) to (best?.value ?: 0)) else answers,
            exactYears = exactYears.mapIndexed { i, n -> if (i in exact) n + 1 else n },
            streaks = nextStreaks,
            bestStreaks = bestStreaks.mapIndexed { i, b -> maxOf(b, nextStreaks[i]) },
            scoreLog = if (card != null) scoreLog + listOf(nextScores) else scoreLog,
        )
    }

    // Serien-Bonus: Wird dieser Song mit Punkten der 3., 6., 9. ... in Folge, gibt es 1 Punkt extra.
    fun streakBonus(player: Int, points: Int) = if (points > 0 && streaks[player] % 3 == 2) 1 else 0

    // Serien nach einem Song: Wer mitgeraten hat, zaehlt mit Punkten weiter, ohne Punkte beginnt er von vorn.
    private fun streaksAfter(points: Map<Int, Int>) = streaks.mapIndexed { i, n -> points[i]?.let { if (it > 0) n + 1 else 0 } ?: n }

    // Neuer Spieler mitten im Spiel: hinten dran, mit seinen Startkarten (Hitster) als Punkten.
    fun withPlayer(start: List<Card>, startTokens: Int) = copy(
        scores = scores + start.size,
        timelines = timelines + listOf(start),
        tokens = tokens + startTokens,
        exactYears = exactYears + 0,
        streaks = streaks + 0,
        skips = skips + 0,
        bestStreaks = bestStreaks + 0,
        riskWins = riskWins + 0,
        steals = steals + 0,
        scoreLog = scoreLog.map { it + start.size },
    )

    // Spieler i geht, mit Punkten und Karten. Wer nach ihm kam, rueckt eine Nummer vor;
    // war er dran oder hat angefangen, uebernimmt der Naechste.
    fun without(i: Int): Game {
        fun shift(p: Int) = if (p > i) p - 1 else p
        val left = scores.size - 1
        return copy(
            scores = scores.filterIndexed { k, _ -> k != i },
            timelines = timelines.filterIndexed { k, _ -> k != i },
            tokens = tokens.filterIndexed { k, _ -> k != i },
            exactYears = exactYears.filterIndexed { k, _ -> k != i },
            streaks = streaks.filterIndexed { k, _ -> k != i },
            skips = skips.filterIndexed { k, _ -> k != i },
            bestStreaks = bestStreaks.filterIndexed { k, _ -> k != i },
            riskWins = riskWins.filterIndexed { k, _ -> k != i },
            steals = steals.filterIndexed { k, _ -> k != i },
            scoreLog = scoreLog.map { row -> row.filterIndexed { k, _ -> k != i } },
            answers = answers.map { (p, points) -> (if (p == i) -1 else shift(p)) to points },
            turn = shift(turn) % left,
            starter = shift(starter) % left,
        )
    }

    // Highlights fuers Ende als (Ueberschrift, Text). Punkte gibt es nur ausserhalb des Hitster
    // und nur, wenn sie zu jedem Song bekannt sind (Spielstaende von vor den Highlights haben keine).
    fun highlights(name: (Int) -> String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        fun song(c: Card) = "${c.title} – ${c.artist}"
        val dated = history.filter { it.year > 0 }
        if (dated.size >= 2) {
            val oldest = dated.minBy { it.year }
            val newest = dated.maxBy { it.year }
            out += "Ältester Song" to "${oldest.year} · ${song(oldest)}"
            out += "Neuester Song" to "${newest.year} · ${song(newest)}"
        }
        if (answers.size == history.size) {
            val best = answers.withIndex().filter { it.value.first >= 0 }.maxByOrNull { it.value.second }
            if (best != null && best.value.second > 0) {
                out += "Bester Song" to "${name(best.value.first)} +${best.value.second} · ${song(history[best.index])}"
                val none = answers.count { it.second <= 0 }
                if (none > 0) out += "Ohne Punkte" to "$none von ${history.size} Songs"
            }
        }
        val exact = exactYears.withIndex().filter { it.value > 0 }.sortedByDescending { it.value }
        if (exact.isNotEmpty()) out += "Jahr exakt getroffen" to exact.joinToString { "${name(it.index)} ${it.value}×" }
        return out
    }

    // Party-Auszeichnungen fuer den Siegerbildschirm. Bei Gleichstand an der Spitze werden alle Gewinner genannt.
    fun awards(name: (Int) -> String): List<Award> {
        val out = mutableListOf<Award>()
        fun topPlayers(values: List<Int>, min: Int): Pair<String, Int>? {
            val best = values.maxOrNull() ?: return null
            if (best < min) return null
            val winners = values.indices.filter { values[it] == best }.joinToString(" & ") { name(it) }
            return winners to best
        }
        topPlayers(bestStreaks, min = 2)?.let { (who, n) ->
            out += Award("🔥", "Heißgelaufen", who, "$n Songs in Folge gepunktet")
        }
        topPlayers(exactYears, min = 1)?.let { (who, n) ->
            out += Award("🎯", "Zeitmaschinist", who, "${n}× das exakte Jahr getroffen")
        }
        topPlayers(riskWins, min = 1)?.let { (who, n) ->
            out += Award("🎲", "Zockerkönig", who, "${n}× mit Risiko verdoppelt")
        }
        topPlayers(steals, min = 1)?.let { (who, n) ->
            out += Award("🕵️", "Meisterdieb", who, "${n}× eine Karte geklaut")
        }
        val bestSingle = answers.filter { it.first >= 0 }.maxOfOrNull { it.second } ?: 0
        if (bestSingle >= 4) {
            val winners = answers.filter { it.first >= 0 && it.second == bestSingle }
                .map { it.first }.distinct().joinToString(" & ") { name(it) }
            out += Award("⚡", "Abräumer", winners, "+$bestSingle Punkte mit einem Song")
        }
        return out
    }

    // Hitster: richtig gelegt = Karte in die eigene Zeitleiste. Wer vor dem Aufloesen klauen wollte
    // (challengers), zahlt 1 Token, auch wenn er falsch lag. Liegt der Spieler am Zug falsch, bekommt
    // thief (der Klauer mit dem richtigen Platz) die Karte.
    // named = Spieler am Zug hat Titel und Kuenstler genannt, dafuer gibt es 1 Token (hoechstens 5).
    // bought = Karte fuer 3 Tokens gekauft statt geraten.
    fun placed(
        card: Card?,
        right: Boolean,
        named: Boolean,
        challengers: Collection<Int> = emptyList(),
        thief: Int? = null,
        bought: Boolean = false,
    ): Game {
        val k = tokens.toMutableList()
        if (named) k[turn] = minOf(k[turn] + 1, 5)
        if (bought) k[turn] -= 3
        challengers.forEach { k[it]-- }
        val st = steals.mapIndexed { i, n -> if (!right && thief == i) n + 1 else n }
        return copy(tokens = k, steals = st).scored(card, null, 0, owner = if (right) turn else thief)
    }

    // Laufende Runde ab 1. Eine Runde = jeder einmal dran; ohne Zugfolge (Buzzer, Jahres-Duell) = ein Song.
    // ponytail: zaehlt Songs durch aktuelle Spielerzahl, Spielerwechsel verschieben die Runde; eigener Zaehler, falls das stoert.
    fun round(rounds: Boolean) = history.size / (if (rounds) scores.size else 1) + 1

    // Punkteziel erreicht oder alle Runden gespielt (limit 0 = ohne Rundenlimit).
    fun finished(target: Int, limit: Int, rounds: Boolean) = reached(target) || (limit > 0 && round(rounds) > limit)

    // Ziel erst am Rundenende pruefen, damit alle gleich oft dran waren. Ohne Runden (Buzzer, Jahres-Duell:
    // alle raten jeden Song) nach jedem Song. Gleichstand an der Spitze: Stechen, bis einer vorne liegt.
    fun over(target: Int, rounds: Boolean, limit: Int = 0) = finished(target, limit, rounds) && (!rounds || turn == starter) && !tied

    fun reached(target: Int) = target > 0 && scores.any { it >= target }

    val tied get() = scores.count { it == scores.maxOrNull() } > 1

    // Der naechste Song ist der 5., 10., 15. ... gewertete. Bei 5 Spielern jeder 6., sonst traefe es immer denselben.
    val bonus get() = (history.size + 1) % (if (scores.size == 5) 6 else 5) == 0
}

// Statistik ueber alle Spiele, pro Spielername. decades: Jahrzehnt (z.B. 1980) -> Treffer von gespielten Songs.
// Treffer = mindestens 1 Punkt fuer den Song, im Hitster richtig gelegt (gekauft zaehlt nicht).
data class Stats(val games: Int = 0, val wins: Int = 0, val decades: Map<Int, Hits> = emptyMap())

data class Hits(val hit: Int, val total: Int)

// "anna" und "Anna " landen beim vorhandenen Eintrag "Anna".
private fun Map<String, Stats>.keyFor(name: String) = keys.firstOrNull { it.equals(name.trim(), ignoreCase = true) } ?: name.trim()

fun Map<String, Stats>.withSong(name: String, year: Int, hit: Boolean): Map<String, Stats> {
    if (name.isBlank()) return this
    val key = keyFor(name)
    val s = this[key] ?: Stats()
    val d = year / 10 * 10
    val h = s.decades[d] ?: Hits(0, 0)
    return this + (key to s.copy(decades = s.decades + (d to Hits(h.hit + if (hit) 1 else 0, h.total + 1))))
}

// Alle gleich viele Punkte, z.B. Abbruch bei 0:0. Allein spielen ist nie unentschieden.
fun isDraw(scores: List<Int>) = scores.size > 1 && scores.distinct().size == 1

// Platzierung ab 1 pro Spieler: Bei Gleichstand teilen sich Spieler denselben Platz (z.B. 10, 10, 7 -> 1, 1, 3).
fun ranksOf(scores: List<Int>) = scores.map { s -> scores.count { it > s } + 1 }

// Spielende: jeder Benannte hat ein Spiel mehr, alle mit der hoechsten Punktzahl einen Sieg (ausser bei Unentschieden).
// Ohne Namen ("Spieler 1") zaehlt nichts, sonst landen verschiedene Leute im selben Eintrag.
fun Map<String, Stats>.withGame(names: List<String>, scores: List<Int>): Map<String, Stats> {
    val best = scores.maxOrNull() ?: return this
    val draw = isDraw(scores)
    return this + names.indices.filter { names[it].isNotBlank() }.map { i ->
        val key = keyFor(names[i])
        val s = this[key] ?: Stats()
        key to s.copy(games = s.games + 1, wins = s.wins + if (scores[i] == best && !draw) 1 else 0)
    }
}

// Wer kennt welches Jahrzehnt am besten: hoechste Trefferquote, ab 3 Songs, damit ein Glueckstreffer nicht reicht.
fun bestByDecade(stats: Map<String, Stats>): Map<Int, Pair<String, Hits>> =
    stats.flatMap { (name, s) -> s.decades.map { (d, h) -> Triple(d, name, h) } }
        .filter { it.third.total >= 3 }
        .groupBy { it.first }
        .mapValues { (_, list) -> list.maxBy { it.third.hit.toDouble() / it.third.total }.let { it.second to it.third } }
        .toSortedMap()

// Laufendes Spiel fuer "settings", damit es nach einem Neustart weitergeht. deck/pos = Songs und naechster Song.
fun gameJson(game: Game, deck: List<Long>, pos: Int): JSONObject = JSONObject()
    .put("scores", JSONArray(game.scores))
    .put("turn", game.turn)
    .put("starter", game.starter)
    .put("pos", pos)
    .put("deck", JSONArray(deck))
    .put("timelines", JSONArray(game.timelines.map(::cardsJson)))
    .put("history", cardsJson(game.history))
    .put("tokens", JSONArray(game.tokens))
    .put("answers", JSONArray(game.answers.map { JSONArray(listOf(it.first, it.second)) }))
    .put("exact", JSONArray(game.exactYears))
    .put("streaks", JSONArray(game.streaks))
    .put("skips", JSONArray(game.skips))
    .put("best_streaks", JSONArray(game.bestStreaks))
    .put("risk_wins", JSONArray(game.riskWins))
    .put("steals", JSONArray(game.steals))
    .put("score_log", JSONArray(game.scoreLog.map { JSONArray(it) }))

fun gameOf(json: JSONObject): Triple<Game, List<Long>, Int> {
    val scores = json.getJSONArray("scores")
    val timelines = json.getJSONArray("timelines")
    // Spielstaende von vor den Tokens bzw. der Songliste: Tokens 0, Liste leer
    val tokens = json.optJSONArray("tokens")
    val deck = json.getJSONArray("deck")
    val logJson = json.optJSONArray("score_log")
    val game = Game(
        scores = List(scores.length()) { scores.getInt(it) },
        timelines = List(scores.length()) { cardsOf(timelines.getJSONArray(it)) },
        tokens = List(scores.length()) { tokens?.optInt(it) ?: 0 },
        history = json.optJSONArray("history")?.let(::cardsOf) ?: emptyList(),
        turn = json.getInt("turn"),
        starter = json.optInt("starter"), // aeltere Spielstaende: Spieler 1
        answers = json.optJSONArray("answers")?.let { a -> List(a.length()) { a.getJSONArray(it).let { p -> p.getInt(0) to p.getInt(1) } } }
            ?: emptyList(),
        exactYears = List(scores.length()) { json.optJSONArray("exact")?.optInt(it) ?: 0 },
        streaks = List(scores.length()) { json.optJSONArray("streaks")?.optInt(it) ?: 0 },
        skips = List(scores.length()) { json.optJSONArray("skips")?.optInt(it) ?: 0 },
        bestStreaks = List(scores.length()) { json.optJSONArray("best_streaks")?.optInt(it) ?: 0 },
        riskWins = List(scores.length()) { json.optJSONArray("risk_wins")?.optInt(it) ?: 0 },
        steals = List(scores.length()) { json.optJSONArray("steals")?.optInt(it) ?: 0 },
        scoreLog = if (logJson == null) emptyList() else List(logJson.length()) { r ->
            val row = logJson.getJSONArray(r)
            List(row.length()) { row.getInt(it) }
        },
    )
    return Triple(game, List(deck.length()) { deck.getLong(it) }, json.getInt("pos"))
}

// {"Anna": {"games": 3, "wins": 1, "decades": {"1980": [5, 8]}}}
fun statsJson(stats: Map<String, Stats>) = JSONObject().apply {
    stats.forEach { (name, s) ->
        val d = JSONObject()
        s.decades.forEach { (k, h) -> d.put(k.toString(), JSONArray(listOf(h.hit, h.total))) }
        put(name, JSONObject().put("games", s.games).put("wins", s.wins).put("decades", d))
    }
}

fun statsOf(json: JSONObject): Map<String, Stats> = json.keys().asSequence().associateWith { name ->
    val p = json.getJSONObject(name)
    val d = p.optJSONObject("decades") ?: JSONObject()
    val decades = d.keys().asSequence().associate { k -> k.toInt() to d.getJSONArray(k).let { Hits(it.getInt(0), it.getInt(1)) } }
    Stats(p.optInt("games"), p.optInt("wins"), decades)
}

// Jahres-Duell: wer am naechsten dran ist, bekommt 1 Punkt, genau getroffen 2. Gleich nah: alle.
fun duelPoints(guesses: Map<Int, Int>, year: Int): Map<Int, Int> {
    val best = guesses.values.minOfOrNull { abs(it - year) } ?: return emptyMap()
    return guesses.filterValues { abs(it - year) == best }.mapValues { if (best == 0) 2 else 1 }
}

// Hoeher/Tiefer: Tipp "neuer" (newer) oder "aelter" gegen das Jahr des vorherigen Songs. Gleiches Jahr zaehlt fuer beide.
fun higherRight(previous: Int, year: Int, newer: Boolean) = if (newer) year >= previous else year <= previous

// Multiple Choice: zu jedem Song die Songs seiner Playlist, die im Deck sind (nicht die als Doppelte aussortierten).
fun poolsOf(playlists: List<List<Long>>, deck: Set<Long>): Map<Long, List<Long>> =
    playlists.map { list -> list.filter { it in deck } }.flatMap { pool -> pool.map { it to pool } }.toMap()

// So oft darf jeder Spieler pro Spiel einen Song ablehnen, den er schon hoeren konnte.
const val MAX_SKIPS = 2

// Intro: so viele Sekunden laeuft die Hoerprobe pro Stufe, immer ab ihrem Anfang.
val SNIPPET_SECONDS = listOf(1, 3, 8, 15)

// Cover: so viele Pixel breit ist das Cover pro Stufe.
val COVER_PIXELS = listOf(6, 12, 24, 48)

// Hitster: Platz, an den ein Song mit diesem Jahr gehoert (fuer "Karte kaufen").
fun rightSlot(years: List<Int>, year: Int) = years.count { it < year }

// Hitster: der erste Klauer (Spieler -> Platz), dessen Platz passt.
fun thiefOf(years: List<Int>, year: Int, challenges: Map<Int, Int>) =
    challenges.entries.firstOrNull { fitsSlot(years, it.value, year) }?.key

// Suchtreffer: Playlist oder Kuenstler (id negativ, siehe tracksUrl). info = zweite Zeile in der Trefferliste.
class FoundPlaylist(val id: Long, val title: String, val info: String)

// ponytail: Kuenstler stehen mit negativer id in der Playlist-Liste (-id = Deezer-Kuenstler, dessen Top-Songs).
// Spart einen eigenen Typ samt Umbau der gespeicherten Playlists; eigener Typ, falls noch mehr Quellen dazukommen.
fun tracksUrl(id: Long) =
    if (id < 0) "https://api.deezer.com/artist/${-id}/top?limit=100" else "https://api.deezer.com/playlist/$id/tracks?limit=2000"

// Blitz-Choice: alle 3 Sekunden sinkt die Ausbeute von 4 auf 1 Punkt. Falsch getippt kostet 1 Punkt.
const val BLITZ_WINDOW_MS = 12_000L
const val BLITZ_WRONG = -1

fun blitzTier(elapsedMs: Long) = when {
    elapsedMs < 3_000L -> 4
    elapsedMs < 6_000L -> 3
    elapsedMs < 9_000L -> 2
    else -> 1
}

// Risiko-Einsatz: verdoppelt positive Punkte, kostet aber 2 Punkte, wenn der Zug ohne Punkte ausgeht.
// Bonusrunde verdoppelt nur positive Punkte, niemals Abzuege.
const val RISK_PENALTY = -2

fun applyModifiers(points: Int, bonus: Boolean, risk: Boolean): Int = when {
    risk && points <= 0 -> RISK_PENALTY
    points <= 0 -> points
    else -> points * (if (bonus) 2 else 1) * (if (risk) 2 else 1)
}

enum class Screen { SETUP, TURN, REVEAL, END, STATS }

// Buzzer: wie Klassisch, aber alle raten gleichzeitig und wer zuerst drueckt, antwortet.
// CHOICE: der Spieler am Zug tippt eine von 4 Antworten. BLITZ: 4 Antworten gegen einen 12-s-Punktebalken (4->1, falsch -1).
// DUEL: alle schaetzen das Jahr, der Naechste punktet.
// SNIPPET ("Intro" in der App): die Hoerprobe laeuft erst 1 s, dann immer laenger, fuer immer weniger Punkte.
// PIXEL ("Cover" in der App): das Album-Cover erst grob verpixelt, dann immer schaerfer, Musik erst beim Aufloesen.
// MIXED ("Gemischt" in der App): jeder Spieler spielt CLASSIC, CHOICE, BLITZ, SNIPPET oder PIXEL, reihum.
// HIGHER ("Höher/Tiefer" in der App): der Spieler am Zug tippt, ob der Song aelter oder neuer ist als der vorherige.
// SURVIVAL: wie HIGHER, aber alle spielen zusammen und der erste Fehler beendet die Serie.
enum class Mode { CLASSIC, HITSTER, BUZZER, CHOICE, BLITZ, DUEL, SNIPPET, PIXEL, MIXED, HIGHER, SURVIVAL }

