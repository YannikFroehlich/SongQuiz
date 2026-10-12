package com.yfroe.songquiz

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import kotlin.random.Random

// Redaktionelle Deezer-Playlists: von Deezer selbst gepflegt, verschwinden nicht so schnell wie User-Playlists.
val PLAYLISTS = listOf(
    "Alles gemischt" to listOf(620264073L, 1470022445L, 867825522L, 878989033L, 248297032L, 715215865L),
    "60er" to listOf(620264073L),
    "70er" to listOf(1470022445L),
    "80er" to listOf(867825522L),
    "90er" to listOf(878989033L),
    "2000er" to listOf(248297032L),
    "2010er" to listOf(715215865L),
    // "Deutschland, deine Hits" 80er bis 10er
    "Deutsch" to listOf(10457025082L, 10453961322L, 10396822102L, 10396828062L),
    "Rock" to listOf(1306931615L),
    "Schlager" to listOf(8699026122L),
)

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

fun parseYear(text: String) = Regex("""\b(19|20)\d{2}\b""").find(text)?.value?.toInt()

// "https://www.deezer.com/de/playlist/123?utm=..." oder nur "123" -> 123
fun playlistIdIn(text: String) =
    Regex("""playlist/(\d+)""").find(text)?.groupValues?.get(1)?.toLong() ?: text.trim().toLongOrNull()

// Hitster: Platz 0 = vor der ersten Karte, Platz years.size = nach der letzten. Gleiches Jahr passt auf beide Seiten.
fun fitsSlot(years: List<Int>, slot: Int, year: Int) =
    (slot == 0 || years[slot - 1] <= year) && (slot == years.size || year <= years[slot])

// Ungespielte Songs zuerst (Reihenfolge bleibt wie gemischt), danach gespielte - am laengsten her zuerst.
// played ist aelteste zuerst sortiert.
fun freshFirst(shuffled: List<Long>, played: List<Long>): List<Long> {
    val age = played.withIndex().associate { (i, id) -> id to i }
    return shuffled.sortedBy { age[it] ?: -1 }
}

class Song(val id: Long, val artist: String, val title: String, val preview: String, val deezerYear: Int?, val isrc: String)

// id = Deezer-Track, fuer den Link in der Songliste am Ende. year 0 = Jahr war beim Werten noch unbekannt.
data class Card(val year: Int, val title: String, val artist: String, val id: Long)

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
) {
    // Song gewertet: answering bekommt points, owner die Karte in die Zeitleiste und dafuer 1 Punkt.
    // Danach ist der Naechste dran, ausser beim Buzzer (dort bestimmt das Druecken, wer antwortet).
    fun scored(card: Card?, answering: Int?, points: Int, owner: Int? = null, buzzer: Boolean = false): Game {
        val s = scores.toMutableList()
        val t = timelines.toMutableList()
        if (card != null && owner != null) {
            t[owner] = (t[owner] + card).sortedBy { it.year }
            s[owner]++
        }
        if (answering != null) s[answering] += points
        return copy(
            scores = s,
            timelines = t,
            history = if (card != null) history + card else history,
            turn = if (buzzer) turn else (turn + 1) % scores.size,
        )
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
        return copy(tokens = k).scored(card, null, 0, owner = if (right) turn else thief)
    }

    // Ziel erst am Rundenende pruefen, damit alle gleich oft dran waren. Beim Buzzer gibt es keine Runden.
    fun over(target: Int, buzzer: Boolean) = target > 0 && (buzzer || turn == starter) && scores.any { it >= target }

    // Der naechste Song ist der 5., 10., 15. ... gewertete.
    val bonus get() = (history.size + 1) % 5 == 0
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

// Spielende: jeder Benannte hat ein Spiel mehr, alle mit der hoechsten Punktzahl einen Sieg.
// Ohne Namen ("Spieler 1") zaehlt nichts, sonst landen verschiedene Leute im selben Eintrag.
fun Map<String, Stats>.withGame(names: List<String>, scores: List<Int>): Map<String, Stats> {
    val best = scores.maxOrNull() ?: return this
    return this + names.indices.filter { names[it].isNotBlank() }.map { i ->
        val key = keyFor(names[i])
        val s = this[key] ?: Stats()
        key to s.copy(games = s.games + 1, wins = s.wins + if (scores[i] == best) 1 else 0)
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

fun gameOf(json: JSONObject): Triple<Game, List<Long>, Int> {
    val scores = json.getJSONArray("scores")
    val timelines = json.getJSONArray("timelines")
    // Spielstaende von vor den Tokens bzw. der Songliste: Tokens 0, Liste leer
    val tokens = json.optJSONArray("tokens")
    val deck = json.getJSONArray("deck")
    val game = Game(
        scores = List(scores.length()) { scores.getInt(it) },
        timelines = List(scores.length()) { cardsOf(timelines.getJSONArray(it)) },
        tokens = List(scores.length()) { tokens?.optInt(it) ?: 0 },
        history = json.optJSONArray("history")?.let(::cardsOf) ?: emptyList(),
        turn = json.getInt("turn"),
        starter = json.optInt("starter"), // aeltere Spielstaende: Spieler 1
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

// Hitster: Platz, an den ein Song mit diesem Jahr gehoert (fuer "Karte kaufen").
fun rightSlot(years: List<Int>, year: Int) = years.count { it < year }

// Hitster: der erste Klauer (Spieler -> Platz), dessen Platz passt.
fun thiefOf(years: List<Int>, year: Int, challenges: Map<Int, Int>) =
    challenges.entries.firstOrNull { fitsSlot(years, it.value, year) }?.key

class FoundPlaylist(val id: Long, val title: String, val tracks: Int, val owner: String)

enum class Screen { SETUP, TURN, REVEAL, END, STATS }

// Buzzer: wie Klassisch, aber alle raten gleichzeitig und wer zuerst drueckt, antwortet.
enum class Mode { CLASSIC, HITSTER, BUZZER }

class GameViewModel(app: Application) : AndroidViewModel(app) {
    var screen by mutableStateOf(Screen.SETUP)
        private set
    val names = mutableStateListOf("", "", "", "")
    // Erst die festen PLAYLISTS, dahinter die eigenen (gespeichert in "settings").
    val playlists = mutableStateListOf<Pair<String, List<Long>>>()
    var playlist by mutableStateOf(0)
    var target by mutableStateOf(10) // 0 = ohne Punkteziel
    var countdown by mutableStateOf(30) // Sekunden zum Raten, 0 = aus
    var sounds by mutableStateOf(true)
    var clip by mutableStateOf(0) // Sekunden Hoerprobe ab zufaelliger Stelle, 0 = ganze Hoerprobe ab Anfang
    // Effekt auf die Hoerprobe (Effects.kt), weil sie meist der Refrain mit dem Titel ist
    var effect by mutableStateOf(Effect.NONE)
    // Jeder 5. Song zaehlt doppelt (nicht im Hitster, da zaehlen Karten)
    var bonusRounds by mutableStateOf(true)
    // Treffer der Playlist-Suche
    val found = mutableStateListOf<FoundPlaylist>()
    var remaining by mutableStateOf(0)
        private set
    // 3-2-1 vor jedem Song; 0 = vorbei, dann laufen Musik und Rate-Countdown
    var intro by mutableStateOf(0)
        private set
    // Laeuft die Hoerprobe gerade hoerbar? Steuert die drehende Schallplatte und den Equalizer.
    var playing by mutableStateOf(false)
        private set
    var mode by mutableStateOf(Mode.CLASSIC)
    // Hitster-Modus: jeder baut eine Zeitleiste; Punkte = Anzahl Karten.
    val hitster get() = mode == Mode.HITSTER
    val buzzer get() = mode == Mode.BUZZER
    // Hat beim Buzzer-Modus schon jemand gedrueckt? Dann steht er in turn.
    var buzzed by mutableStateOf(false)
        private set
    // Buzzer: wer bei diesem Song schon gedrueckt und es doch nicht gewusst hat
    val out = mutableStateListOf<Int>()
    // Klassisch: Tipp mit den Anfangsbuchstaben genommen, kostet 1 Punkt
    var hint by mutableStateOf(false)
    // Klassisch: vor dem Aufloesen eingetipptes Jahr; dann wertet die App "Jahr ±1" und "exakt" selbst
    var guess by mutableStateOf("")
    // Hitster: Karte fuer 3 Tokens gekauft, sie liegt automatisch richtig
    var bought by mutableStateOf(false)
        private set
    // Hitster: Klauversuche vor dem Aufloesen, Spieler -> Platz in der Zeitleiste des Spielers am Zug
    val challenges = mutableStateMapOf<Int, Int>()
    var slot by mutableStateOf<Int?>(null)
    var game by mutableStateOf(Game(emptyList()))
        private set
    val scores get() = game.scores
    val timelines get() = game.timelines
    // Hitster-Tokens wie im Original: Start mit 2, +1 fuer Titel und Kuenstler, Klauen kostet 1.
    val tokens get() = game.tokens
    // Alle gewerteten Songs dieses Spiels, fuer die Liste am Ende.
    val history get() = game.history
    val turn get() = game.turn
    // Wer gerade raet: der Spieler am Zug, beim Buzzer erst nach dem Druecken. null = noch niemand.
    val answering get() = if (buzzer && !buzzed) null else turn
    // Ueber alle Spiele, gespeichert in "settings" (wird in init geladen)
    var stats by mutableStateOf<Map<String, Stats>>(emptyMap())
        private set
    // Nimmt das letzte Werten zurueck (falsch abgehakt). Gilt nur bis zum naechsten Aufloesen.
    var undo by mutableStateOf<(() -> Unit)?>(null)
        private set
    var song by mutableStateOf<Song?>(null)
        private set
    var cover by mutableStateOf<ImageBitmap?>(null)
        private set
    var year by mutableStateOf<Int?>(null)
        private set
    // true = Jahr von MusicBrainz/Gemini/Korrektur (oder aus dem Cache), false = nur Deezer-Datum, das oft ein Remaster/Best-of ist.
    var yearChecked by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var errorText by mutableStateOf<String?>(null)
        private set

    private var deck = mutableListOf<Long>()
    private var pos = 0
    private var player: MediaPlayer? = null
    private var ready = false
    private var background = false
    private var held = false
    private val stopped get() = background || held
    private var resumeLater = false
    private var pausedByBuzz = false
    private var clipStart = 0
    private var job: Job? = null
    private var timer: Job? = null
    private var clipWatch: Job? = null
    private var prefetch: Job? = null
    private var nextCover: Pair<Long, ImageBitmap?>? = null
    // "_mb": neuer Cache, damit alte reine Gemini-Jahre nicht ueber MusicBrainz gewinnen.
    private val years = app.getSharedPreferences("years_mb", Context.MODE_PRIVATE)
    private val settings = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    // Zuletzt gespielte Songs, aelteste zuerst - damit ein neues Spiel erst frische Songs bringt.
    private val played = LinkedHashSet(settings.getString("played", "")!!.split(',').mapNotNull { it.toLongOrNull() })

    init {
        playlists += PLAYLISTS
        val saved = JSONArray(settings.getString("custom_playlists", "[]"))
        for (i in 0 until saved.length()) {
            val p = saved.getJSONObject(i)
            playlists += p.getString("title") to listOf(p.getLong("id"))
        }
        // Einstellungen vom letzten Spielstart
        val savedNames = JSONArray(settings.getString("names", "[]"))
        if (savedNames.length() > 0) {
            names.clear()
            for (i in 0 until savedNames.length()) names += savedNames.getString(i)
        }
        playlist = settings.getInt("playlist", 0).coerceIn(0, playlists.lastIndex)
        target = settings.getInt("target", target)
        countdown = settings.getInt("countdown", countdown)
        // "hitster": Einstellung von vor dem Buzzer-Modus
        mode = Mode.valueOf(settings.getString("mode", null) ?: if (settings.getBoolean("hitster", false)) "HITSTER" else "CLASSIC")
        sounds = settings.getBoolean("sounds", sounds)
        clip = settings.getInt("clip", clip)
        // "vocals": Einstellung von vor den Effekten
        effect = Effect.valueOf(settings.getString("effect", null) ?: if (settings.getBoolean("vocals", true)) "NONE" else "NO_VOCALS")
        bonusRounds = settings.getBoolean("bonus", bonusRounds)
        stats = loadStats()
        // Laufendes Spiel fortsetzen (z.B. nachdem Android die App im Hintergrund beendet hat).
        // Der Spieler am Zug bekommt einen neuen Song, weil der alte Preview-Link abgelaufen ist.
        if (resumeGame()) {
            screen = Screen.TURN
            launchJob { loadSong() }
        }
    }

    // Spielstand nach jedem Zug sichern; Einstellungen und Namen speichert schon saveSettings().
    private fun saveGame() = settings.edit().putString("game", gameJson(game, deck, pos).toString()).apply()

    private fun clearGame() = settings.edit().remove("game").apply()

    private fun loadStats() = statsOf(JSONObject(settings.getString("stats", "{}")!!))

    private fun saveStats(new: Map<String, Stats>) {
        stats = new
        settings.edit().putString("stats", statsJson(new).toString()).apply()
    }

    private fun resumeGame(): Boolean {
        val json = settings.getString("game", null) ?: return false
        return try {
            val (saved, savedDeck, savedPos) = gameOf(JSONObject(json))
            if (saved.scores.size != names.size || savedDeck.isEmpty()) return false
            game = saved
            deck = savedDeck.toMutableList()
            pos = savedPos
            true
        } catch (e: JSONException) {
            clearGame()
            false
        }
    }

    private fun saveSettings() {
        settings.edit()
            .putString("names", JSONArray(names.toList()).toString())
            .putInt("playlist", playlist)
            .putInt("target", target)
            .putInt("countdown", countdown)
            .putString("mode", mode.name)
            .putBoolean("sounds", sounds)
            .putInt("clip", clip)
            .putString("effect", effect.name)
            .putBoolean("bonus", bonusRounds)
            .apply()
    }

    private fun markPlayed(id: Long) {
        played.remove(id)
        played.add(id)
        while (played.size > 1000) played.remove(played.first())
        settings.edit().putString("played", played.joinToString(",")).apply()
    }

    private val gemini by lazy {
        // Ohne google-services.json gibt es keine FirebaseApp - dann bleibt es beim Deezer-Jahr.
        if (FirebaseApp.getApps(app).isEmpty()) return@lazy null
        // ponytail: Debug-Provider reicht fuer private Builds; vor einem Play-Store-Release Play Integrity einbauen.
        Firebase.appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
        Firebase.ai(backend = GenerativeBackend.googleAI())
            .generativeModel("gemini-3.5-flash-lite", generationConfig = generationConfig { temperature = 0f })
    }

    fun name(i: Int) = names[i].ifBlank { "Spieler ${i + 1}" }

    fun start() {
        saveSettings()
        busy = true
        launchJob {
            try {
                deck = playlists[playlist].second.flatMap { id ->
                    // ponytail: nur die ersten 2000 Songs einer Playlist, reicht fuer jede Party.
                    val data = getJson("https://api.deezer.com/playlist/$id/tracks?limit=2000").getJSONArray("data")
                    (0 until data.length()).map { data.getJSONObject(it) }
                        .filter { it.optBoolean("readable") && it.optString("preview").isNotEmpty() }
                }
                    // Derselbe Song unter mehreren Deezer-IDs (Single, Album, Compilation) kommt nur einmal dran.
                    .distinctBy { songKey(it.getJSONObject("artist").getString("name"), it.optString("title_short").ifEmpty { it.getString("title") }) }
                    .map { it.getLong("id") }
                    .shuffled().let { freshFirst(it, played.toList()) }.toMutableList()
                check(deck.isNotEmpty()) { "Keine abspielbaren Songs gefunden" }
                pos = 0
                // Hitster: wie im Original startet jeder mit einer offenen Karte, und sie zaehlt mit.
                val startCards = List(names.size) { if (hitster) listOf(startCard()) else emptyList() }
                // Wer anfaengt, entscheidet der Zufall.
                val first = Random.nextInt(names.size)
                game = Game(
                    scores = startCards.map { it.size },
                    timelines = startCards,
                    tokens = List(names.size) { if (hitster) 2 else 0 },
                    turn = first,
                    starter = first,
                )
                undo = null
                saveGame()
                screen = Screen.TURN
                loadSong()
            } finally {
                busy = false
            }
        }
    }

    // Links (auch Kurzlinks) kommen direkt dazu, alles andere ist ein Suchbegriff fuer Deezer.
    fun findPlaylist(text: String) {
        if ("://" in text || "playlist/" in text) return addPlaylist(text)
        busy = true
        launchJob {
            try {
                val url = "https://api.deezer.com/search/playlist?limit=15&q=" + URLEncoder.encode(text.trim(), "UTF-8")
                val data = getJson(url).getJSONArray("data")
                found.clear()
                found += (0 until data.length()).map { data.getJSONObject(it) }.map {
                    FoundPlaylist(it.getLong("id"), it.getString("title"), it.optInt("nb_tracks"), it.optJSONObject("user")?.optString("name").orEmpty())
                }
                if (found.isEmpty()) throw IOException("Keine Playlist gefunden")
            } finally {
                busy = false
            }
        }
    }

    fun addFound(p: FoundPlaylist) {
        found.clear()
        add(p.title, p.id)
    }

    private fun add(title: String, id: Long) {
        playlists += title to listOf(id)
        playlist = playlists.lastIndex
        saveCustomPlaylists()
    }

    private fun addPlaylist(link: String) {
        busy = true
        launchJob {
            try {
                // Kurzlinks aus der Deezer-App (link.deezer.com/s/...) leiten per 302 auf die Playlist weiter.
                val id = playlistIdIn(link) ?: Regex("""https?://\S+""").find(link)?.value?.let { url ->
                    withContext(Dispatchers.IO) {
                        val connection = connect(url)
                        connection.getInputStream().close()
                        playlistIdIn(connection.url.toString())
                    }
                } ?: throw IOException("Kein Deezer-Playlist-Link")
                val title = try {
                    getJson("https://api.deezer.com/playlist/$id").getString("title")
                } catch (e: IOException) {
                    throw IOException("Playlist nicht gefunden oder privat")
                }
                add(title, id)
            } finally {
                busy = false
            }
        }
    }

    fun removePlaylist(i: Int) {
        playlists.removeAt(i)
        playlist = when {
            playlist == i -> 0
            playlist > i -> playlist - 1
            else -> playlist
        }
        saveCustomPlaylists()
    }

    private fun saveCustomPlaylists() {
        val custom = JSONArray()
        playlists.drop(PLAYLISTS.size).forEach { (title, ids) ->
            custom.put(JSONObject().put("title", title).put("id", ids.first()))
        }
        settings.edit().putString("custom_playlists", custom.toString()).apply()
    }

    fun reveal() {
        timer?.cancel()
        undo = null
        screen = Screen.REVEAL
        // Mit Effekt lief der Song verfremdet - beim Aufloesen kommt er im Original.
        val s = song
        if (effect != Effect.NONE && s != null) {
            stopMusic()
            play(s.preview, null)
        } else if (pausedByBuzz) {
            // Buzzer: Beim Druecken angehaltene Musik laeuft beim Aufloesen weiter.
            player?.run { start(); playing = true }
            pausedByBuzz = false
        }
    }

    private fun startTimer() {
        remaining = countdown
        runTimer()
    }

    // Zaehlt nur, solange die App im Vordergrund ist (wie die Musik), und loest bei 0 automatisch auf.
    private fun runTimer() {
        timer?.cancel()
        if (countdown == 0) return
        timer = viewModelScope.launch {
            while (remaining > 0) {
                delay(1000)
                if (!stopped) {
                    remaining--
                    if (remaining in 1..5) sound(Sfx.Sound.TICK)
                }
            }
            sound(Sfx.Sound.TIME_UP)
            reveal()
        }
    }

    fun correctYear(y: Int) {
        val s = song ?: return
        year = y
        yearChecked = true
        years.edit().putInt(s.id.toString(), y).apply()
    }

    fun replay() {
        if (ready) player?.run { seekTo(clipStart); start(); playing = true; watchClip() }
    }

    // Haelt die kurze Hoerprobe nach clip Sekunden an. Zaehlt nur, solange wirklich Musik laeuft,
    // damit eine Pause im Hintergrund nicht mitzaehlt.
    private fun watchClip() {
        clipWatch?.cancel()
        val p = player ?: return
        if (clip == 0) return
        clipWatch = viewModelScope.launch {
            var left = clip * 1000
            while (left > 0) {
                delay(100)
                if (p.isPlaying) left -= 100
            }
            p.pause()
            playing = false
        }
    }

    fun setBackground(bg: Boolean) {
        background = bg
        // Einstellungen beim Verlassen sichern, nicht erst beim naechsten Spielstart.
        if (bg) saveSettings()
        applyPause()
    }

    // Solange die Frage "Spiel beenden?" offen ist, stehen Musik und Countdown.
    fun hold(h: Boolean) {
        held = h
        applyPause()
    }

    // Musik pausieren, solange die App im Hintergrund ist oder angehalten, und danach weiterspielen.
    private fun applyPause() {
        val p = player ?: return
        if (stopped && ready && p.isPlaying) {
            p.pause()
            playing = false
            resumeLater = true
        } else if (!stopped && resumeLater) {
            p.start()
            playing = true
            resumeLater = false
        }
    }

    fun skip() = launchJob { loadSong() }

    // Buzzer: Musik und Countdown anhalten, Spieler i antwortet.
    fun buzz(i: Int) {
        if (buzzed || i in out) return
        game = game.copy(turn = i)
        buzzed = true
        timer?.cancel()
        pausedByBuzz = ready && player?.isPlaying == true
        if (pausedByBuzz) player?.pause()
        playing = false
        sound(Sfx.Sound.BUZZ)
    }

    // Wer gedrueckt hat, weiss es doch nicht: fuer diesen Song raus, die anderen duerfen wieder.
    fun pass() {
        out += turn
        buzzed = false
        if (out.size == scores.size) return reveal()
        if (pausedByBuzz) player?.run { start(); playing = true }
        pausedByBuzz = false
        runTimer()
    }

    // null, solange das Jahr noch gesucht wird. Leere Zeitleiste: erste Karte ist immer richtig.
    // Kein Platz gewaehlt (Countdown abgelaufen) = falsch.
    val placedRight: Boolean?
        get() {
            if (bought) return true // auch nach einer Jahr-Korrektur, die Karte wird nach Jahr einsortiert
            val cards = timelines[turn]
            if (cards.isNotEmpty() && slot == null) return false
            return year?.let { fitsSlot(cards.map(Card::year), slot ?: 0, it) }
        }

    // Klauen geht nur auf einen anderen Platz als den des Spielers am Zug.
    fun challenge(player: Int, at: Int) {
        if (at != slot) challenges[player] = at
    }

    // Klaut die Karte: nur wenn der Spieler am Zug falsch liegt, dann der erste Klauer mit passendem Platz.
    val thief: Int?
        get() {
            val y = year ?: return null
            if (placedRight != false) return null
            return thiefOf(timelines[turn].map(Card::year), y, challenges)
        }

    fun placeCard(named: Boolean) =
        commit(
            game.placed(currentCard(), placedRight == true, named, challenges.keys.toList(), thief, bought),
            player = turn,
            hit = placedRight == true && !bought,
        )

    // Hitster wie im Original: 3 Tokens, und die Karte kommt ohne Raten an den richtigen Platz.
    fun buyCard() {
        val y = year ?: return
        slot = rightSlot(timelines[turn].map(Card::year), y)
        bought = true
        reveal()
    }

    // Bonusrunde: jeder 5. Song zaehlt doppelt.
    val bonus get() = bonusRounds && !hitster && game.bonus

    fun score(points: Int) =
        commit(game.scored(currentCard(), answering, if (bonus) 2 * points else points, buzzer = buzzer), answering, points > 0)

    private fun currentCard() = song?.let { Card(year ?: 0, it.title, it.artist, it.id) }

    // Neuen Spielstand uebernehmen, Rueckgaengig vorbereiten, dann naechster Song oder Spielende.
    private fun commit(next: Game, player: Int?, hit: Boolean) {
        val back = snapshot()
        val y = year
        if (player != null && y != null) saveStats(stats.withSong(names[player].trim(), y, hit))
        game = next
        if (game.over(target, buzzer)) {
            end()
        } else {
            saveGame()
            screen = Screen.TURN
            launchJob { loadSong() }
        }
        undo = back
    }

    // Stand vor dem Werten. Zurueck geht es auf "Aufloesen" beim selben Song, der naechste wird verworfen.
    private fun snapshot(): () -> Unit {
        val oldGame = game
        val oldBuzzed = buzzed
        val oldHint = hint
        val oldGuess = guess
        val oldBought = bought
        val oldChallenges = challenges.toMap()
        val oldStats = stats
        val oldSong = song
        val oldCover = cover
        val oldYear = year
        val oldChecked = yearChecked
        val oldSlot = slot
        return {
            job?.cancel()
            timer?.cancel()
            stopMusic()
            game = oldGame
            intro = 0 // falls der naechste Song gerade im 3-2-1 war
            buzzed = oldBuzzed
            hint = oldHint
            guess = oldGuess
            bought = oldBought
            challenges.clear()
            challenges += oldChallenges
            saveStats(oldStats) // auch die Siege, falls das Werten das Spiel beendet hatte
            song = oldSong
            cover = oldCover
            year = oldYear
            yearChecked = oldChecked
            slot = oldSlot
            undo = null
            errorText = null
            saveGame()
            screen = Screen.REVEAL
            // Jahr war beim Werten noch nicht da: Suche neu starten (meist kommt es dann aus dem Cache).
            if (oldYear == null && oldSong != null) launchJob { lookupYear(oldSong) }
        }
    }

    fun end() {
        undo = null
        // Nur Spiele mit mindestens einem gewerteten Song zaehlen.
        if (history.isNotEmpty()) saveStats(stats.withGame(names.map { it.trim() }, scores))
        job?.cancel()
        timer?.cancel()
        stopMusic()
        clearGame()
        sound(Sfx.Sound.WIN)
        screen = Screen.END
    }

    fun newGame() {
        screen = Screen.SETUP
    }

    fun showStats() {
        screen = Screen.STATS
    }

    fun deleteStats(name: String) = saveStats(stats - name)

    // Name aus der Statistik uebernehmen: ins erste leere Feld, sonst als neuer Spieler (hoechstens 8).
    fun addKnown(name: String) {
        val i = names.indexOfFirst { it.isBlank() }
        if (i >= 0) names[i] = name else if (names.size < 8) names += name
    }

    private val sfx = Sfx()

    fun sound(s: Sfx.Sound) {
        if (sounds) sfx.play(s)
    }

    override fun onCleared() {
        stopMusic()
        sfx.release()
    }

    private fun launchJob(block: suspend () -> Unit) {
        job?.cancel()
        errorText = null
        job = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorText = if (e is SocketTimeoutException) "Keine Antwort vom Server – bitte nochmal versuchen" else "Fehler: ${e.message}"
            }
        }
    }

    private suspend fun loadSong() {
        timer?.cancel()
        stopMusic()
        intro = 0
        song = null
        cover = null
        year = null
        slot = null
        buzzed = false
        out.clear()
        hint = false
        guess = ""
        bought = false
        challenges.clear()
        // Hoerprobe immer frisch holen: Deezer-Preview-Links laufen nach ein paar Minuten ab.
        val t = nextTrack()
        if (t.optString("preview").isEmpty()) throw IOException("Kein Hörbeispiel - nimm einen anderen Song")
        val s = songOf(t)
        val wav = if (effect == Effect.NONE) null else withEffect(s.preview)
        song = s
        play(s.preview, wav) // laedt schon waehrend des 3-2-1
        // 3-2-1 vor jedem Song, fuer die Spannung. Musik und Rate-Countdown starten erst danach.
        for (n in 3 downTo 1) {
            intro = n
            sound(Sfx.Sound.COUNT)
            delay(1000)
        }
        intro = 0
        startIfReady()
        startTimer()
        // Jahr und Cover laden waehrend der Song laeuft, damit beim Aufloesen alles da ist.
        lookupYear(s)
        cover = nextCover?.takeIf { it.first == s.id }?.second ?: coverOf(t)
        prefetchNext()
    }

    // Klappt der Effekt nicht (z.B. Decoder-Fehler), laeuft der Song eben normal.
    private suspend fun withEffect(url: String) = withContext(Dispatchers.IO) {
        try {
            effectWav(url, effect)
        } catch (e: Exception) {
            Log.w("SongQuiz", "Effekt fehlgeschlagen, spiele normal", e)
            null
        }
    }

    // Fehlt das Cover, egal.
    private suspend fun coverOf(t: JSONObject) = t.optJSONObject("album")?.optString("cover_big")?.takeIf { it.isNotEmpty() }?.let {
        try {
            loadImage(it)
        } catch (e: IOException) {
            null
        }
    }

    // Jahr (landet im Cache) und Cover des naechsten Songs schon jetzt holen, damit nach "Weiter" nichts mehr
    // gesucht werden muss. Die Hoerprobe selbst nicht: Ihr Link laeuft ab und wird beim Laden frisch geholt.
    private fun prefetchNext() {
        val id = deck.getOrNull(pos) ?: return
        prefetch?.cancel()
        prefetch = viewModelScope.launch {
            try {
                val t = getJson("https://api.deezer.com/track/$id")
                checkedYear(songOf(t))
                nextCover = id to coverOf(t)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Nur ein Vorgriff - klappt es nicht, wird beim Laden ganz normal gesucht.
            }
        }
    }

    private suspend fun nextTrack(): JSONObject {
        if (pos >= deck.size) {
            deck.shuffle()
            pos = 0
        }
        return getJson("https://api.deezer.com/track/${deck[pos++]}").also { markPlayed(it.getLong("id")) }
    }

    private fun songOf(t: JSONObject) = Song(
        id = t.getLong("id"),
        artist = t.getJSONObject("artist").getString("name"),
        title = cleanTitle(t.getString("title_short")),
        preview = t.getString("preview"),
        deezerYear = parseYear(t.optString("release_date")),
        isrc = t.optString("isrc"),
    )

    // Jahr wie bei einem normalen Zug: gesichert, sonst laut Deezer. Ganz ohne Jahr kommt der naechste Song.
    private suspend fun startCard(): Card {
        repeat(5) {
            val s = songOf(nextTrack())
            (checkedYear(s) ?: s.deezerYear)?.let { return Card(it, s.title, s.artist, s.id) }
        }
        throw IOException("Keine Startkarten gefunden")
    }

    private suspend fun loadImage(url: String) = withContext(Dispatchers.IO) {
        connect(url).getInputStream().use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
    }

    private suspend fun lookupYear(s: Song) {
        val found = checkedYear(s)
        // Wurde waehrend der Suche schon korrigiert, gewinnt die Korrektur.
        if (year != null) return
        year = found ?: s.deezerYear
        yearChecked = found != null
    }

    // Aus dem Cache, sonst MusicBrainz, sonst Gemini. null = nur das Deezer-Jahr ist bekannt.
    private suspend fun checkedYear(s: Song): Int? {
        val key = s.id.toString()
        years.getInt(key, 0).takeIf { it > 0 }?.let { return it }
        // MusicBrainz ist eine echte Datenbank und gewinnt; Gemini nur, wenn es dort keine Single gibt.
        val found = musicBrainzYear(s) ?: geminiYear(s) ?: return null
        // Eine Korrektur waehrend der Suche steht schon im Cache und bleibt.
        if (!years.contains(key)) years.edit().putInt(key, found).apply()
        return found
    }

    // Zuerst ueber die ISRC von Deezer: Sie gehoert zur Aufnahme, und MusicBrainz kennt deren erste
    // Veroeffentlichung - auch bei Remastern und reinen Albumtracks. Sonst fruehestes Jahr aller passenden Singles.
    private suspend fun musicBrainzYear(s: Song): Int? {
        if (s.isrc.isNotEmpty()) musicBrainz("isrc/${s.isrc}?fmt=json", "recordings")?.let { return it }
        fun quoted(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        val query = "releasegroup:${quoted(s.title)} AND artist:${quoted(s.artist)} AND primarytype:single"
        return musicBrainz("release-group?fmt=json&limit=25&query=" + URLEncoder.encode(query, "UTF-8"), "release-groups")
    }

    // Fruehestes "first-release-date" der Treffer. Suchtreffer unter 90 % passen nicht sicher genug;
    // ISRC-Treffer haben keinen score und zaehlen immer.
    private suspend fun musicBrainz(path: String, key: String): Int? {
        repeat(3) {
            try {
                val items = getJson("https://musicbrainz.org/ws/2/$path").optJSONArray(key) ?: return null
                return (0 until items.length()).map { items.getJSONObject(it) }
                    .filter { it.optInt("score", 100) >= 90 }
                    .mapNotNull { parseYear(it.optString("first-release-date")) }
                    .minOrNull()
            } catch (e: CancellationException) {
                throw e
            } catch (e: FileNotFoundException) {
                return null // 404: MusicBrainz kennt die ISRC nicht
            } catch (e: Exception) {
                // MusicBrainz erlaubt 1 Anfrage pro Sekunde und antwortet unter Last mit 503.
                delay(1500)
            }
        }
        return null
    }

    private suspend fun geminiYear(s: Song) = try {
        gemini?.generateContent(
            "In welchem Jahr wurde der Song \"${s.title}\" von ${s.artist} erstmals veröffentlicht? " +
                "Gemeint ist die Originalversion, nicht Remaster, Live-Version oder Compilation. " +
                "Antworte nur mit der Jahreszahl."
        )?.text?.let(::parseYear)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("SongQuiz", "Gemini fehlgeschlagen, nehme Deezer-Jahr", e)
        null
    }

    // Musik startet erst, wenn sie geladen ist und das 3-2-1 vorbei - was spaeter kommt, ruft das hier auf.
    private fun startIfReady() {
        val p = player ?: return
        if (!ready || intro > 0) return
        when {
            stopped -> resumeLater = true
            buzzed && screen == Screen.TURN -> pausedByBuzz = true
            else -> {
                p.start()
                playing = true
            }
        }
    }

    // wav = Hoerprobe ohne Gesang aus dem Speicher, sonst wird url gestreamt.
    private fun play(url: String, wav: ByteArray?) {
        ready = false
        player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            if (wav != null) setDataSource(BytesSource(wav)) else setDataSource(url)
            setOnPreparedListener {
                // Kurze Hoerprobe an zufaelliger Stelle, damit es nicht immer das Intro ist.
                clipStart = if (clip > 0) Random.nextInt((it.duration - clip * 1000).coerceAtLeast(1)) else 0
                it.seekTo(clipStart)
                ready = true
                startIfReady()
                watchClip()
            }
            setOnCompletionListener { playing = false }
            setOnErrorListener { _, _, _ ->
                errorText = "Song konnte nicht abgespielt werden - nimm einen anderen"
                true
            }
            prepareAsync()
        }
    }

    private fun stopMusic() {
        clipWatch?.cancel()
        player?.release()
        player = null
        ready = false
        playing = false
        resumeLater = false
        pausedByBuzz = false
    }

    private suspend fun getJson(url: String) = withContext(Dispatchers.IO) {
        // MusicBrainz sperrt Anfragen ohne aussagekraeftigen User-Agent.
        val connection = connect(url).apply { setRequestProperty("User-Agent", "SongQuiz/0.1 (private Android app)") }
        JSONObject(connection.getInputStream().bufferedReader().use { it.readText() }).also { json ->
            // Deezer meldet Fehler (z.B. Quota) mit HTTP 200 und einem "error"-Objekt.
            json.optJSONObject("error")?.let { throw IOException(it.optString("message")) }
        }
    }

    // Ohne Zeitlimit wartet Java bei einem haengenden Server endlos.
    private fun connect(url: String) = URL(url).openConnection().apply {
        connectTimeout = 10_000
        readTimeout = 10_000
    }
}
