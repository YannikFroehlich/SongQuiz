package com.yfroe.songquiz

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.random.Random

// Alles zum aktuellen Song. Neuer Song = Round(), Rueckgaengig merkt sich einfach die alte.
data class Round(
    val song: Song? = null,
    val cover: ImageBitmap? = null,
    val year: Int? = null,
    // true = Jahr von MusicBrainz/Gemini/Korrektur (oder aus dem Cache), false = nur Deezer-Datum, das oft ein Remaster/Best-of ist.
    val yearChecked: Boolean = false,
    // Hat beim Buzzer-Modus schon jemand gedrueckt? Dann steht er in turn.
    val buzzed: Boolean = false,
    // Buzzer: wer bei diesem Song schon gedrueckt und es doch nicht gewusst hat
    val out: List<Int> = emptyList(),
    // Klassisch: Tipp mit den Anfangsbuchstaben genommen, kostet 1 Punkt
    val hint: Boolean = false,
    // Intro und Cover: aktuelle Stufe (Index in stages)
    val step: Int = 0,
    // Klassisch: vor dem Aufloesen eingetipptes Jahr; dann wertet die App "Jahr ±1" und "exakt" selbst
    val guess: String = "",
    // Hitster: gewaehlter Platz in der Zeitleiste des Spielers am Zug
    val slot: Int? = null,
    // Hitster: Karte fuer 3 Tokens gekauft, sie liegt automatisch richtig
    val bought: Boolean = false,
    // Hitster: Klauversuche vor dem Aufloesen, Spieler -> Platz in der Zeitleiste des Spielers am Zug
    val challenges: Map<Int, Int> = emptyMap(),
    // Multiple Choice: 4 Antworten (Titel, Kuenstler), rightOption ist die richtige, picked die getippte.
    val options: List<Pair<String, String>> = emptyList(),
    val rightOption: Int = -1,
    val picked: Int? = null,
    // Jahres-Duell: Spieler -> eingetipptes Jahr
    val guesses: Map<Int, String> = emptyMap(),
    // Hoeher/Tiefer: Tipp des Spielers am Zug, true = neuer als der vorherige Song, null = nichts getippt
    val newer: Boolean? = null,
    // Risiko-Wette ("Doppelt oder -2") fuer diesen Zug eingeschaltet
    val risk: Boolean = false,
    // Tatsaechlicher Effekt dieses Songs (bei CHAOS vor dem Song ausgewuerfelt)
    val activeEffect: Effect = Effect.NONE,
    // Blitz: beim Tippen eingefrorene Geschwindigkeits-Punkte (4..1)
    val blitzPointsLocked: Int = 0,
)

class GameViewModel(app: Application) : AndroidViewModel(app) {
    var screen by mutableStateOf(Screen.SETUP)
        private set
    val names = mutableStateListOf("", "", "", "")
    // Frei waehlbares Party-Emoji pro Spieler (Index wie names, "" = Anfangsbuchstabe) + gemerkt pro Spielername.
    val avatars = mutableStateListOf<String>()
    private var knownAvatars = mutableMapOf<String, String>()
    fun avatar(i: Int) = avatars.getOrElse(i) { "" }
    fun avatarForName(playerName: String) = knownAvatars[playerName.trim().lowercase()].orEmpty()
    fun setAvatar(i: Int, icon: String) {
        while (avatars.size <= i) avatars += ""
        avatars[i] = icon
        val key = names.getOrNull(i)?.trim()?.lowercase().orEmpty()
        if (key.isNotEmpty()) {
            if (icon.isEmpty()) knownAvatars.remove(key) else knownAvatars[key] = icon
        }
        sound(Sfx.Sound.STEP)
        saveSettings()
    }
    fun removeLastSetupPlayer() {
        if (names.size <= 1) return
        val last = names.lastIndex
        names.removeAt(last)
        if (last < avatars.size) avatars.removeAt(last)
        if (last < playerModes.size) playerModes.removeAt(last)
    }
    // Erst die festen PLAYLISTS, dahinter die eigenen (gespeichert in "settings").
    val playlists = mutableStateListOf<Pair<String, List<Long>>>()
    // Ausgewaehlte Playlists (Index in playlists); mehrere werden zusammengemischt.
    var chosen by mutableStateOf(setOf(0))
        private set
    var target by mutableStateOf(10) // 0 = ohne Punkteziel
    var maxRounds by mutableStateOf(0) // 0 = ohne Rundenlimit
    var countdown by mutableStateOf(30) // Sekunden zum Raten, 0 = aus
    var sounds by mutableStateOf(true)
    var clip by mutableStateOf(0) // Sekunden Hoerprobe ab zufaelliger Stelle, 0 = ganze Hoerprobe ab Anfang
    // Effekt auf die Hoerprobe (Effects.kt), weil sie meist der Refrain mit dem Titel ist
    var effect by mutableStateOf(Effect.NONE)
    // Jeder 5. Song zaehlt doppelt (nicht im Hitster, da zaehlen Karten)
    var bonusRounds by mutableStateOf(true)
    // Erlaubt dem Spieler am Zug, vor dem Aufloesen "Risiko" (Doppelt oder -2) zu setzen
    var riskAllowed by mutableStateOf(true)
    // Nur die bekanntere Haelfte jeder Playlist (nach Deezer-Beliebtheit "rank")
    var hitsOnly by mutableStateOf(false)
    // Ansagen per Sprachausgabe: wer dran ist, wer gewinnt
    var speech by mutableStateOf(false)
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
    // Gemischt: Modus pro Spieler (Index wie names). Fehlt einer, z.B. mitten im Spiel dazugekommen: Klassisch.
    val playerModes = mutableStateListOf<Mode>()
    fun playerMode(i: Int) = playerModes.getOrElse(i) { Mode.CLASSIC }
    fun setPlayerMode(i: Int, m: Mode) {
        while (playerModes.size <= i) playerModes += Mode.CLASSIC
        playerModes[i] = m
    }
    // Nach diesen Regeln wird gerade gespielt: bei Gemischt die des Spielers am Zug.
    val playMode get() = if (mode == Mode.MIXED) playerMode(turn) else mode
    // Hitster-Modus: jeder baut eine Zeitleiste; Punkte = Anzahl Karten.
    val hitster get() = mode == Mode.HITSTER
    val buzzer get() = mode == Mode.BUZZER
    val choice get() = playMode == Mode.CHOICE
    val blitz get() = playMode == Mode.BLITZ
    val anyChoice get() = choice || blitz
    val duel get() = mode == Mode.DUEL
    val snippet get() = playMode == Mode.SNIPPET
    val pixel get() = playMode == Mode.PIXEL
    val survival get() = mode == Mode.SURVIVAL
    val higher get() = mode == Mode.HIGHER || survival
    // Blitz: verstrichene Zeit seit Musikstart (0..BLITZ_WINDOW_MS), steuert den schrumpfenden Punktebalken
    var blitzElapsedMs by mutableStateOf(0L)
        private set
    val blitzLivePoints get() = blitzTier(blitzElapsedMs)
    // Survival: laengste Serie aller Spiele, gespeichert in "settings"
    var record by mutableStateOf(0)
        private set
    var newRecord by mutableStateOf(false)
        private set
    // Gemischt: Multiple Choice bringt 3 statt 2, damit es mit den anderen (bis 4) mithaelt. Bei 4 Antworten trifft
    // auch Raten oft, darum nicht ganz 4.
    val choicePoints get() = if (mode == Mode.MIXED) 3 else 2
    // Intro und Cover: in Stufen raten, jede zeigt mehr und bringt weniger Punkte.
    val stepped get() = snippet || pixel
    // Alles zum aktuellen Song (siehe Round). Die Felder darunter sind nur Abkuerzungen dafuer.
    var round by mutableStateOf(Round())
        private set
    val song get() = round.song
    val cover get() = round.cover
    val year get() = round.year
    val yearChecked get() = round.yearChecked
    val options get() = round.options
    val rightOption get() = round.rightOption
    val picked get() = round.picked
    var guesses: Map<Int, String>
        get() = round.guesses
        set(v) { round = round.copy(guesses = v) }
    val newer get() = round.newer
    val activeEffect get() = round.activeEffect
    val blitzPointsLocked get() = round.blitzPointsLocked
    // Risiko geht in allen Zug-Modi mit Punkten (nicht Hitster, Survival, Buzzer oder Duell).
    val canRisk get() = riskAllowed && answering != null && !hitster && !survival && !buzzer && !duel
    var risk: Boolean
        get() = round.risk
        set(v) {
            round = round.copy(risk = v)
            sound(if (v) Sfx.Sound.RISIKO else Sfx.Sound.STEP)
        }
    // Hoeher/Tiefer: Vergleichssong fuer den ersten Song, solange noch keiner gewertet ist
    private var firstCard by mutableStateOf<Card?>(null)
    val buzzed get() = round.buzzed
    val out get() = round.out
    var hint: Boolean
        get() = round.hint
        set(v) { round = round.copy(hint = v) }
    val step get() = round.step
    val stages get() = if (pixel) COVER_PIXELS else SNIPPET_SECONDS
    // Erkannt auf der ersten Stufe = so viele Punkte, wie es Stufen gibt, jede weitere 1 weniger.
    fun stepPoints(step: Int) = stages.size - step
    var guess: String
        get() = round.guess
        set(v) { round = round.copy(guess = v) }
    val bought get() = round.bought
    var challenges: Map<Int, Int>
        get() = round.challenges
        set(v) { round = round.copy(challenges = v) }
    var slot: Int?
        get() = round.slot
        set(v) { round = round.copy(slot = v) }
    var game by mutableStateOf(Game(emptyList()))
        private set
    val scores get() = game.scores
    val timelines get() = game.timelines
    // Hitster-Tokens wie im Original: Start mit 2, +1 fuer Titel und Kuenstler, Klauen kostet 1.
    val tokens get() = game.tokens
    // Alle gewerteten Songs dieses Spiels, fuer die Liste am Ende.
    val history get() = game.history
    // Punkte pro Spieler aus dem letzten Werten, fuer das "+3" am Punktestand des naechsten Zugs. Leer = nichts zeigen.
    var lastGain by mutableStateOf<List<Int>>(emptyList())
        private set
    val turn get() = game.turn
    // Wer gerade raet: der Spieler am Zug, beim Buzzer erst nach dem Druecken. null = noch niemand bzw. alle (Duell).
    val answering get() = if ((buzzer && !buzzed) || duel) null else turn
    // Ueber alle Spiele, gespeichert in "settings" (wird in init geladen)
    var stats by mutableStateOf<Map<String, Stats>>(emptyMap())
        private set
    // Nimmt das letzte Werten zurueck (falsch abgehakt). Gilt nur bis zum naechsten Aufloesen.
    var undo by mutableStateOf<(() -> Unit)?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var addingPlayer by mutableStateOf(false)
        private set
    var errorText by mutableStateOf<String?>(null)
        private set

    private var deck = mutableListOf<Long>()
    // Song -> Songs seiner Playlist, fuer Multiple Choice.
    // ponytail: nicht gespeichert, nach einem Neustart kommen die falschen Antworten aus dem ganzen Deck.
    private var pools = emptyMap<Long, List<Long>>()
    private var pos = 0
    private var player: MediaPlayer? = null
    private var ready by mutableStateOf(false)
    private var background = false
    private var held = false
    private val stopped get() = background || held || focusLost
    private var resumeLater = false
    private var pausedByBuzz = false
    private var clipStart = 0
    private var job: Job? = null
    private var timer: Job? = null
    private var clipWatch: Job? = null
    private var blitzWatch: Job? = null
    private var prefetch: Job? = null
    private var nextCover: Pair<Long, ImageBitmap?>? = null
    // "_mb": neuer Cache, damit alte reine Gemini-Jahre nicht ueber MusicBrainz gewinnen.
    private val years = app.getSharedPreferences("years_mb", Context.MODE_PRIVATE)
    private val settings = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    // Zuletzt gespielte Songs, aelteste zuerst - damit ein neues Spiel erst frische Songs bringt.
    private val played = LinkedHashSet(settings.getString("played", "")!!.split(',').mapNotNull { it.toLongOrNull() })
    private val musicAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val audio = app.getSystemService(AudioManager::class.java)
    // Anruf oder andere Musik-App: Musik und Countdown stehen wie im Hintergrund. Nach einer kurzen Stoerung kommt GAIN.
    private var focusLost = false
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(musicAttributes)
        .setAcceptsDelayedFocusGain(true)
        .setOnAudioFocusChangeListener({ change ->
            focusLost = change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
            applyPause()
        }, Handler(Looper.getMainLooper()))
        .build()
    // Sprachausgabe startet erst beim ersten Satz. Bis sie bereit ist, wartet der neueste Satz in pendingSay.
    // Muss vor init stehen: Ein fortgesetztes Spiel ruft dort schon say() auf, ein spaeterer Startwert wuerde tts wieder loeschen.
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSay = ""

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
        val savedAvatars = JSONArray(settings.getString("avatars", "[]"))
        for (i in 0 until savedAvatars.length()) avatars += savedAvatars.getString(i)
        val savedKnownAvatars = JSONObject(settings.getString("known_avatars", "{}")!!)
        savedKnownAvatars.keys().forEach { k ->
            savedKnownAvatars.optString(k).takeIf { it.isNotEmpty() }?.let { knownAvatars[k] = it }
        }
        // "playlist": einzelne Playlist von vor dem Mischen
        chosen = (settings.getString("chosen", null)?.split(',')?.mapNotNull { it.toIntOrNull() } ?: listOf(settings.getInt("playlist", 0)))
            .filter { it in playlists.indices }.toSet().ifEmpty { setOf(0) }
        target = settings.getInt("target", target)
        maxRounds = settings.getInt("max_rounds", maxRounds)
        countdown = settings.getInt("countdown", countdown)
        // "hitster": Einstellung von vor dem Buzzer-Modus
        mode = Mode.valueOf(settings.getString("mode", null) ?: if (settings.getBoolean("hitster", false)) "HITSTER" else "CLASSIC")
        playerModes += settings.getString("player_modes", "")!!.split(',').mapNotNull { m -> Mode.entries.firstOrNull { it.name == m } }
        sounds = settings.getBoolean("sounds", sounds)
        clip = settings.getInt("clip", clip)
        // "vocals": Einstellung von vor den Effekten
        effect = Effect.valueOf(settings.getString("effect", null) ?: if (settings.getBoolean("vocals", true)) "NONE" else "NO_VOCALS")
        bonusRounds = settings.getBoolean("bonus", bonusRounds)
        riskAllowed = settings.getBoolean("risk_allowed", riskAllowed)
        hitsOnly = settings.getBoolean("hits", hitsOnly)
        speech = settings.getBoolean("speech", speech)
        stats = loadStats()
        record = settings.getInt("survival_record", 0)
        // Laufendes Spiel fortsetzen (z.B. nachdem Android die App im Hintergrund beendet hat).
        // Der Spieler am Zug bekommt einen neuen Song, weil der alte Preview-Link abgelaufen ist.
        if (resumeGame()) {
            screen = Screen.TURN
            launchJob { loadSong(announce = true) }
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
        names.forEachIndexed { i, raw ->
            val key = raw.trim().lowercase()
            if (key.isNotEmpty()) {
                val av = avatar(i)
                if (av.isNotEmpty()) knownAvatars[key] = av
            }
        }
        val knownJson = JSONObject().apply { knownAvatars.forEach { (k, v) -> put(k, v) } }
        settings.edit()
            .putString("names", JSONArray(names.toList()).toString())
            .putString("avatars", JSONArray(avatars.toList()).toString())
            .putString("known_avatars", knownJson.toString())
            .putString("chosen", chosen.joinToString(","))
            .putInt("target", target)
            .putInt("max_rounds", maxRounds)
            .putInt("countdown", countdown)
            .putString("mode", mode.name)
            .putString("player_modes", playerModes.joinToString(",") { it.name })
            .putBoolean("sounds", sounds)
            .putInt("clip", clip)
            .putString("effect", effect.name)
            .putBoolean("bonus", bonusRounds)
            .putBoolean("risk_allowed", riskAllowed)
            .putBoolean("hits", hitsOnly)
            .putBoolean("speech", speech)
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
                val lists = coroutineScope {
                    chosen.flatMap { playlists[it].second }.distinct().map { id ->
                        async {
                            // ponytail: nur die ersten 2000 Songs einer Playlist, reicht fuer jede Party.
                            val data = getJson(tracksUrl(id)).getJSONArray("data")
                            (0 until data.length()).map { data.getJSONObject(it) }
                                .filter { it.optBoolean("readable") && it.optString("preview").isNotEmpty() }
                                // Pro Playlist, damit beim Mischen die 60er nicht gegen die heute beliebteren 2010er verlieren.
                                .let { tracks -> if (hitsOnly) tracks.sortedByDescending { it.optInt("rank") }.take((tracks.size + 1) / 2) else tracks }
                        }
                    }.awaitAll()
                }
                deck = lists
                    // Jede Playlist gleich oft, sonst kommen die 60er (60 Songs) seltener dran als die 80er (100).
                    .let(::evenMix)
                    // Derselbe Song unter mehreren Deezer-IDs (Single, Album, Compilation) kommt nur einmal dran.
                    .distinctBy { songKey(it.getJSONObject("artist").getString("name"), it.optString("title_short").ifEmpty { it.getString("title") }) }
                    .map { it.getLong("id") }
                    .let { freshFirst(it, played.toList()) }.toMutableList()
                check(deck.isNotEmpty()) { "Keine abspielbaren Songs gefunden" }
                pools = poolsOf(lists.map { list -> list.map { it.getLong("id") } }, deck.toSet())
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
                lastGain = emptyList()
                firstCard = null
                saveGame()
                screen = Screen.TURN
                loadSong(announce = true)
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
                val q = URLEncoder.encode(text.trim(), "UTF-8")
                suspend fun results(type: String) = getJson("https://api.deezer.com/search/$type?limit=25&q=$q").getJSONArray("data")
                    .let { data -> (0 until data.length()).map { data.getJSONObject(it) } }
                // Kuenstler zuerst, hoechstens 2: Deezer sortiert sie schlecht, die mit den meisten Fans sind gemeint.
                val artists = results("artist").sortedByDescending { it.optInt("nb_fan") }.take(2).map {
                    FoundPlaylist(-it.getLong("id"), "🎤 " + it.getString("name"), "Künstler · Top-Songs")
                }
                val lists = results("playlist").take(15).map {
                    FoundPlaylist(
                        it.getLong("id"),
                        it.getString("title"),
                        "${it.optInt("nb_tracks")} Songs · " + it.optJSONObject("user")?.optString("name").orEmpty(),
                    )
                }
                found.clear()
                found += artists + lists
                if (found.isEmpty()) throw IOException("Nichts gefunden")
            } finally {
                busy = false
            }
        }
    }

    fun addFound(p: FoundPlaylist) {
        found.clear()
        add(p.title, p.id)
    }

    // Neue Playlist kommt zur Auswahl dazu. Ersetzen wuerde die vorher gewaehlten still abwaehlen.
    private fun add(title: String, id: Long) {
        playlists += title to listOf(id)
        chosen = chosen + playlists.lastIndex
        saveCustomPlaylists()
    }

    // Antippen waehlt dazu oder ab; mindestens eine bleibt ausgewaehlt.
    fun togglePlaylist(i: Int) {
        chosen = if (i in chosen) (chosen - i).ifEmpty { chosen } else chosen + i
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
        chosen = chosen.filter { it != i }.map { if (it > i) it - 1 else it }.toSet().ifEmpty { setOf(0) }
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
        blitzWatch?.cancel()
        undo = null
        screen = Screen.REVEAL
        // Mit Effekt lief der Song verfremdet, im Cover-Modus noch gar nicht - beim Aufloesen kommt er im Original.
        val s = song
        if ((activeEffect != Effect.NONE || pixel) && s != null) {
            stopMusic()
            play(s.preview, null)
        } else if (snippet || clip > 0) {
            // Intro oder kurze Hoerprobe: Jetzt laeuft die ganze Hoerprobe von vorn (clipMillis ist beim Aufloesen 0).
            replay()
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

    // Blitz: tickt ab dem Ende des 3-2-1 in 80-ms-Schritten bis 12 s fuer den flüssigen Live-Punktebalken (4 -> 1).
    private fun startBlitzClock() {
        blitzWatch?.cancel()
        blitzElapsedMs = 0L
        if (!blitz) return
        blitzWatch = viewModelScope.launch {
            while (blitzElapsedMs < BLITZ_WINDOW_MS) {
                delay(80)
                if (!stopped && ready) blitzElapsedMs = (blitzElapsedMs + 80).coerceAtMost(BLITZ_WINDOW_MS)
            }
        }
    }

    // Zaehlt nur, solange die App im Vordergrund ist (wie die Musik) und die Hoerprobe geladen (Cover-Modus hat keine).
    // Loest bei 0 automatisch auf.
    private fun runTimer() {
        timer?.cancel()
        if (countdown == 0) return
        timer = viewModelScope.launch {
            while (remaining > 0) {
                delay(1000)
                if (!stopped && (ready || pixel)) {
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
        round = round.copy(year = y, yearChecked = true)
        years.edit().putInt(s.id.toString(), y).apply()
    }

    fun replay() {
        // Nach "Rueckgaengig" gibt es keinen Player mehr.
        val s = song
        if (player == null && s != null) return play(s.preview, null)
        takeFocus()
        resumeLater = false
        // watchClip zuerst: setzt die Lautstaerke fuers Einblenden, bevor der Ton losgeht. Beim Aufloesen von vorn.
        if (ready && !stopped) player?.run { seekTo(if (screen == Screen.TURN) clipStart else 0); watchClip(); start(); playing = true }
    }

    // Andere Musik (Spotify) stoppt, sobald das Spiel Ton hat. Nicht aus dem Hintergrund, dort hoert man vielleicht gerade etwas anderes.
    private fun takeFocus() {
        if (!background) focusLost = audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun releaseFocus() {
        audio.abandonAudioFocusRequest(focus)
        focusLost = false
    }

    // Intro und Cover: naechste Stufe, der Countdown beginnt neu. Intro: Die Hoerprobe laeuft nochmal von vorn und laenger.
    fun nextStep() {
        if (step == stages.lastIndex) return
        sound(Sfx.Sound.STEP)
        round = round.copy(step = step + 1)
        if (snippet) replay()
        startTimer()
    }

    // Wie lange die Hoerprobe am Stueck laeuft, 0 = ganz. Beim Aufloesen immer ganz, im Intro so lange wie die Stufe.
    private val clipMillis get() = when {
        screen != Screen.TURN -> 0
        snippet -> SNIPPET_SECONDS[step] * 1000
        else -> clip * 1000
    }

    // Haelt die kurze Hoerprobe nach clipMillis an. Zaehlt nur, solange wirklich Musik laeuft,
    // damit eine Pause im Hintergrund nicht mitzaehlt. Blendet weich ein (0,5 s) und aus (1 s) statt hart zu schneiden,
    // bei kurzen Intro-Stufen entsprechend schneller.
    private fun watchClip() {
        clipWatch?.cancel()
        val p = player ?: return
        p.setVolume(1f, 1f) // falls ein abgebrochenes Ausblenden sie leise zurueckgelassen hat
        val total = clipMillis
        if (total == 0) return
        clipWatch = viewModelScope.launch {
            val fadeIn = minOf(500, total / 10).toFloat()
            val fadeOut = minOf(1000, total / 4).toFloat()
            var played = 0
            while (played < total) {
                val volume = minOf(1f, played / fadeIn, (total - played) / fadeOut)
                p.setVolume(volume, volume)
                delay(50)
                if (p.isPlaying) played += 50
            }
            p.pause()
            p.setVolume(1f, 1f)
            playing = false
        }
    }

    fun setBackground(bg: Boolean) {
        background = bg
        // Einstellungen beim Verlassen sichern, nicht erst beim naechsten Spielstart.
        if (bg) {
            saveSettings()
            releaseFocus()
        } else if (player != null) {
            takeFocus()
        }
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

    // Freie "Anderer Song"-Versuche des Spielers am Zug. null = kostet gerade nichts: Es antwortet noch keiner
    // (Buzzer, Duell), der Song laeuft noch nicht oder ist kaputt.
    val skipsLeft get() = answering?.takeIf { song != null && intro == 0 && errorText == null && (ready || pixel) }?.let(game::skipsLeft)

    fun skip() {
        val left = skipsLeft
        if (left == 0) return
        if (left != null) {
            game = game.skipped(turn)
            saveGame()
        }
        launchJob { loadSong() }
    }

    // Buzzer: Musik und Countdown anhalten, Spieler i antwortet.
    fun buzz(i: Int) {
        if (buzzed || i in out) return
        game = game.copy(turn = i)
        round = round.copy(buzzed = true)
        timer?.cancel()
        pausedByBuzz = ready && player?.isPlaying == true
        if (pausedByBuzz) player?.pause()
        playing = false
        sound(Sfx.Sound.BUZZ)
    }

    // Wer gedrueckt hat, weiss es doch nicht: fuer diesen Song raus, die anderen duerfen wieder.
    fun pass() {
        game = game.buzzMissed(turn)
        saveGame()
        round = round.copy(out = out + turn, buzzed = false)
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
        if (at != slot) challenges += player to at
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
            mapOf(turn to (placedRight == true && !bought)),
        )

    // Hitster wie im Original: 3 Tokens, und die Karte kommt ohne Raten an den richtigen Platz.
    fun buyCard() {
        val y = year ?: return
        // Gekaufte Karte kann keiner klauen, also behalten Klauer ihren Token.
        round = round.copy(slot = rightSlot(timelines[turn].map(Card::year), y), bought = true, challenges = emptyMap())
        reveal()
    }

    // Bonusrunde: jeder 5. Song zaehlt doppelt.
    val bonus get() = bonusRounds && !hitster && !survival && game.bonus

    val streaks get() = game.streaks

    // So viel bringt "Weiter" dem Spieler fuer points: Bonusrunde, ggf. Risiko und Serien-Bonus.
    fun gain(player: Int?, points: Int, withRisk: Boolean = canRisk && risk): Int {
        val p = applyModifiers(points, bonus, withRisk)
        return p + (player?.let { game.streakBonus(it, p) } ?: 0)
    }

    // Buzzer und Jahres-Duell: Alle raten jeden Song, es gibt keine Zugfolge.
    private val takesTurns get() = !buzzer && !duel

    // Ziel oder Rundenlimit erreicht, aber Gleichstand an der Spitze: Es wird weitergespielt.
    val tiebreak get() = !survival && game.finished(target, maxRounds, takesTurns) && game.tied

    // "Runde 3/10" fuer den Punktestand, null = ohne Rundenlimit. Im Stechen bleibt die letzte stehen.
    val roundText get() = if (maxRounds == 0 || survival) null else "${if (takesTurns) "Runde" else "Song"} ${game.round(takesTurns).coerceAtMost(maxRounds)}/$maxRounds"

    // exact = Jahr genau getroffen (fuer die Highlights).
    fun score(points: Int, exact: Boolean = false) {
        val p = answering
        val usedRisk = canRisk && risk
        val modified = applyModifiers(points, bonus, usedRisk)
        val next = game.scored(
            currentCard(),
            p,
            modified,
            buzzer = buzzer,
            exact = exact,
            riskWon = usedRisk && points > 0,
        )
        commit(next, if (p != null) mapOf(p to (points > 0)) else emptyMap())
    }

    // Multiple Choice & Blitz: Antwort tippen friert die Blitz-Punkte ein und loest gleich auf.
    fun choose(i: Int) {
        round = round.copy(picked = i, blitzPointsLocked = blitzLivePoints)
        reveal()
    }

    // Hoeher/Tiefer: der zuletzt gewertete Song, vor dem ersten die Startkarte. Jahr 0 = beim Werten unbekannt, zaehlt nicht.
    val previous get() = history.lastOrNull { it.year > 0 } ?: firstCard

    // Hoeher/Tiefer: Antippen loest gleich auf.
    fun pickNewer(n: Boolean) {
        round = round.copy(newer = n)
        reveal()
    }

    // null, solange das Jahr noch gesucht wird. Nichts getippt (Countdown abgelaufen) = falsch.
    val higherResult: Boolean?
        get() {
            val y = year ?: return null
            val p = previous ?: return null
            return newer?.let { higherRight(p.year, y, it) } ?: false
        }

    // Jahres-Duell: nur vierstellige Jahre zaehlen, halb Getipptes nicht.
    private val duelGuesses get() = guesses.mapNotNull { (p, text) -> text.takeIf { it.length == 4 }?.toIntOrNull()?.let { p to it } }.toMap()

    // null, solange das Jahr noch gesucht wird.
    val duelResult get() = year?.let { duelPoints(duelGuesses, it) }

    fun scoreDuel() {
        val y = year ?: return
        val points = duelPoints(duelGuesses, y).mapValues { (_, n) -> if (bonus) 2 * n else n }
        val next = game.dueled(currentCard(), points, exact = duelGuesses.filterValues { it == y }.keys)
        commit(next, duelGuesses.mapValues { (p, _) -> p in points })
    }

    // Survival: richtig = 1 Karte und weiter, falsch = Schluss. Ueber owner statt answering,
    // denn die Punkte sind die Serie und der Serien-Bonus wuerde sie verfaelschen.
    fun scoreSurvival() {
        val right = higherResult == true
        commit(game.scored(currentCard(), null, 0, owner = if (right) turn else null), mapOf(turn to right), over = !right)
    }

    private fun saveRecord(r: Int) {
        record = r
        settings.edit().putInt("survival_record", r).apply()
    }

    private fun currentCard() = song?.let { Card(year ?: 0, it.title, it.artist, it.id) }

    // Neuen Spielstand uebernehmen, Rueckgaengig vorbereiten, dann naechster Song oder Spielende.
    // hits: wer bei diesem Song geraten hat -> ob mit Erfolg (fuer die Statistik).
    private fun commit(next: Game, hits: Map<Int, Boolean>, over: Boolean = next.over(target, takesTurns, maxRounds)) {
        val back = snapshot()
        val y = year
        if (y != null) saveStats(hits.entries.fold(stats) { s, (p, hit) -> s.withSong(names[p].trim(), y, hit) })
        lastGain = next.scores.zip(game.scores) { n, o -> n - o }
        game = next
        if (over) {
            end()
        } else {
            saveGame()
            screen = Screen.TURN
            launchJob { loadSong(announce = true) }
        }
        undo = back
    }

    // Stand vor dem Werten. Zurueck geht es auf "Aufloesen" beim selben Song, der naechste wird verworfen.
    private fun snapshot(): () -> Unit {
        val oldGame = game
        val oldRound = round
        val oldStats = stats
        val oldRecord = record
        val oldNewRecord = newRecord
        return {
            job?.cancel()
            timer?.cancel()
            blitzWatch?.cancel()
            stopMusic()
            game = oldGame
            round = oldRound
            lastGain = emptyList()
            intro = 0 // falls der naechste Song gerade im 3-2-1 war
            saveStats(oldStats) // auch die Siege, falls das Werten das Spiel beendet hatte
            saveRecord(oldRecord)
            newRecord = oldNewRecord
            undo = null
            errorText = null
            saveGame()
            screen = Screen.REVEAL
            // Jahr war beim Werten noch nicht da: Suche neu starten (meist kommt es dann aus dem Cache).
            val s = oldRound.song
            if (oldRound.year == null && s != null) launchJob { lookupYear(s) }
        }
    }

    fun end() {
        undo = null
        // Survival spielen alle zusammen: kein Sieger fuer die Statistik, dafuer die Serie.
        if (survival) {
            newRecord = scores.sum() > record
            if (newRecord) saveRecord(scores.sum())
        } else if (history.isNotEmpty()) {
            // Nur Spiele mit mindestens einem gewerteten Song zaehlen.
            saveStats(stats.withGame(names.map { it.trim() }, scores))
        }
        job?.cancel()
        timer?.cancel()
        blitzWatch?.cancel()
        stopMusic()
        releaseFocus()
        clearGame()
        sound(Sfx.Sound.WIN)
        screen = Screen.END
        // Nach der Fanfare
        viewModelScope.launch {
            delay(1500)
            say(winnerText)
        }
    }

    // "Anna gewinnt!", "Anna & Ben gewinnen!" oder "Unentschieden!" - fuer Endbildschirm und Ansage.
    val winnerText: String
        get() {
            val best = scores.maxOrNull() ?: 0
            val winners = scores.indices.filter { scores[it] == best }
            return when {
                survival -> "Serie: ${scores.sum()}" + if (newRecord) " – neuer Rekord!" else " · Rekord ${record}"
                isDraw(scores) -> "Unentschieden!"
                winners.size > 1 -> winners.joinToString(" & ") { name(it) } + " gewinnen!"
                else -> winners.joinToString { name(it) } + " gewinnt!"
            }
        }

    fun newGame() {
        screen = Screen.SETUP
    }

    // Spieler kommt mitten im Spiel dazu, hinten in der Reihenfolge. Hitster: mit Startkarte und 2 Tokens.
    // Eigener Job + Sperre gegen Doppelklicks waehrend die Startkarte geladen wird.
    fun addPlayer(name: String) {
        if (names.size >= 8 || addingPlayer) return
        addingPlayer = true
        viewModelScope.launch {
            try {
                val start = if (hitster) listOf(startCard()) else emptyList()
                if (names.size >= 8) return@launch
                val trimmed = name.trim()
                names += trimmed
                val remembered = avatarForName(trimmed)
                if (remembered.isNotEmpty()) {
                    while (avatars.size < names.size) avatars += ""
                    avatars[names.lastIndex] = remembered
                }
                game = game.withPlayer(start, if (hitster) 2 else 0)
                playersChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorText = errorMessage(e)
            } finally {
                addingPlayer = false
            }
        }
    }

    // Spieler geht. Antwortet er gerade, gibt es einen neuen Song fuer den Naechsten.
    fun removePlayer(i: Int) {
        if (names.size <= 1) return
        val answeringNow = i == answering
        names.removeAt(i)
        if (i < avatars.size) avatars.removeAt(i)
        if (i < playerModes.size) playerModes.removeAt(i)
        game = game.without(i)
        fun shift(p: Int) = if (p > i) p - 1 else p
        round = round.copy(
            challenges = challenges.filterKeys { it != i }.mapKeys { shift(it.key) },
            out = out.filter { it != i }.map(::shift),
            guesses = guesses.filterKeys { it != i }.mapKeys { shift(it.key) },
        )
        playersChanged()
        if (answeringNow) launchJob { loadSong(announce = true) }
    }

    // Rueckgaengig kennt noch die alte Spielerzahl.
    private fun playersChanged() {
        undo = null
        lastGain = emptyList()
        saveSettings()
        saveGame()
    }

    fun showStats() {
        screen = Screen.STATS
    }

    fun deleteStats(name: String) = saveStats(stats - name)

    // Name aus der Statistik uebernehmen: ins erste leere Feld, sonst als neuer Spieler (hoechstens 8), samt gemerktem Avatar.
    fun addKnown(name: String) {
        val i = names.indexOfFirst { it.isBlank() }
        val slot = when {
            i >= 0 -> i.also { names[it] = name }
            names.size < 8 -> names.size.also { names += name }
            else -> return
        }
        val remembered = avatarForName(name)
        if (remembered.isNotEmpty() || avatar(slot).isNotEmpty()) {
            while (avatars.size <= slot) avatars += ""
            avatars[slot] = remembered
        }
    }

    private val sfx = Sfx()

    fun sound(s: Sfx.Sound) {
        if (sounds) sfx.play(s)
    }

    fun say(text: String) {
        if (!speech || text.isBlank()) return
        pendingSay = text
        if (ttsReady) return speakPending()
        if (tts == null) tts = TextToSpeech(getApplication()) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.setLanguage(Locale.GERMAN)
                ttsReady = true
                speakPending()
            }
        }
    }

    private fun speakPending() {
        tts?.speak(pendingSay, TextToSpeech.QUEUE_FLUSH, null, null)
    }

    override fun onCleared() {
        stopMusic()
        releaseFocus()
        sfx.release()
        tts?.shutdown()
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
                errorText = errorMessage(e)
            }
        }
    }

    // announce = neuer Zug (nicht bei "Anderer Song"): Ansage, wer dran ist, waehrend der Song laedt.
    private suspend fun loadSong(announce: Boolean = false) {
        timer?.cancel()
        blitzWatch?.cancel()
        stopMusic()
        intro = 0
        blitzElapsedMs = 0L
        round = Round()
        if (announce) {
            say(listOfNotNull("${name(turn)} ist dran.".takeIf { !buzzer && !duel }, "Alle schätzen!".takeIf { duel }, "Bonusrunde!".takeIf { bonus }, "Stechen!".takeIf { tiebreak }).joinToString(" "))
        }
        // Hoeher/Tiefer: Der erste Song braucht einen zum Vergleichen, wie die Startkarte im Hitster.
        if (higher && previous == null) firstCard = startCard()
        // Hoerprobe immer frisch holen: Deezer-Preview-Links laufen nach ein paar Minuten ab.
        val t = nextTrack()
        val s = songOf(t)
        suspend fun loadCover() = nextCover?.takeIf { it.first == s.id }?.second ?: coverOf(t)
        // Cover-Modus: Ohne Cover gibt es nichts zu raten. Musik erst beim Aufloesen, also auch kein Effekt.
        // ponytail: Sampler-Cover verraten den Kuenstler nicht, dann hilft "Anderer Song"; Filter, falls es oft vorkommt.
        val image = if (pixel) loadCover() ?: throw IOException("Kein Cover - nimm einen anderen Song") else null
        val chosenEffect = when {
            pixel -> Effect.NONE
            effect == Effect.CHAOS -> CHAOS_EFFECTS.random()
            else -> effect
        }
        val nativeSpeed = chosenEffect == Effect.CHIPMUNK || chosenEffect == Effect.SLOW
        val wav = if (pixel || chosenEffect == Effect.NONE || nativeSpeed) null else withEffect(s.preview, chosenEffect)
        if (anyChoice) {
            // Falsche Antworten: 3 andere Songs aus derselben Playlist, gleichzeitig geholt. Doppelte gibt es
            // nicht, das Deck ist beim Start nach Kuenstler und Titel bereinigt.
            val others = coroutineScope {
                (pools[s.id]?.takeIf { it.size > 3 } ?: deck).filter { it != s.id }.shuffled().take(3).map { id ->
                    async {
                        try {
                            songOf(getJson("https://api.deezer.com/track/$id"))
                        } catch (e: GoneFromDeezer) {
                            null // Dann eben eine Antwort weniger.
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val all = (others + s).shuffled()
            round = round.copy(options = all.map { it.title to it.artist }, rightOption = all.indexOf(s))
        }
        round = round.copy(song = s, cover = image, activeEffect = chosenEffect)
        if (!pixel) play(s.preview, wav, speedEffect = chosenEffect) // laedt schon waehrend des 3-2-1
        // 3-2-1 vor jedem Song, fuer die Spannung. Musik und Rate-Countdown starten erst danach.
        for (n in 3 downTo 1) {
            intro = n
            sound(if (n == 3 && bonus) Sfx.Sound.BONUS else Sfx.Sound.COUNT)
            delay(1000)
        }
        intro = 0
        startIfReady()
        startTimer()
        startBlitzClock()
        // Jahr und Cover laden waehrend der Song laeuft, damit beim Aufloesen alles da ist.
        lookupYear(s)
        if (cover == null) loadCover()?.let { round = round.copy(cover = it) }
        prefetchNext()
    }

    // Klappt der Effekt nicht (z.B. Decoder-Fehler), laeuft der Song eben normal.
    private suspend fun withEffect(url: String, chosen: Effect) = withContext(Dispatchers.IO) {
        try {
            effectWav(url, chosen)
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

    // Song von Deezer zurueckgezogen oder ohne Hoerprobe: gleich der naechste. Netzwerkfehler gehen durch, sonst
    // wuerde ein Funkloch Songs verbrauchen.
    private suspend fun nextTrack(): JSONObject {
        repeat(3) {
            if (pos >= deck.size) {
                deck.shuffle()
                pos = 0
            }
            val t = try {
                getJson("https://api.deezer.com/track/${deck[pos++]}")
            } catch (e: GoneFromDeezer) {
                null
            }
            if (t != null && t.optString("preview").isNotEmpty()) {
                markPlayed(t.getLong("id"))
                return t
            }
        }
        throw IOException("Kein Hörbeispiel - nimm einen anderen Song")
    }

    private fun songOf(t: JSONObject) = Song(
        id = t.getLong("id"),
        artist = t.getJSONObject("artist").getString("name"),
        title = cleanTitle(t.getString("title_short")),
        preview = t.getString("preview"),
        deezerYear = parseYear(t.optString("release_date")),
        isrc = t.optString("isrc"),
    )

    // Schnell zuerst: ein Song vom Deck-Ende, dessen Jahr schon im Cache steht. Dort liegen die zuletzt gespielten
    // (freshFirst), also kein MusicBrainz und die frischen Songs bleiben zum Raten. Er rueckt vor und wird als naechster gezogen.
    // Sonst wie bei einem normalen Zug: gesichert, sonst laut Deezer. Ganz ohne Jahr kommt der naechste Song.
    private suspend fun startCard(): Card {
        val i = deck.indexOfLast { years.getInt(it.toString(), 0) > 0 }
        if (i >= pos) deck.add(pos, deck.removeAt(i))
        repeat(5) {
            val s = songOf(nextTrack())
            (quickYear(s) ?: s.deezerYear)?.let { return Card(it, s.title, s.artist, s.id) }
        }
        throw IOException("Keine Startkarten gefunden")
    }

    private suspend fun loadImage(url: String) = withContext(Dispatchers.IO) {
        connect(url).getInputStream().use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
    }

    private suspend fun lookupYear(s: Song) {
        val found = quickYear(s)
        // Wurde waehrend der Suche schon korrigiert, gewinnt die Korrektur.
        if (year != null) return
        round = round.copy(year = found ?: s.deezerYear, yearChecked = found != null)
    }

    // Faellt MusicBrainz aus, dauern die Versuche Minuten und das Spiel steht. Darum hoechstens 8 s warten.
    // Eigene Coroutine, weil blockierendes HTTP nicht abbrechbar ist; was spaeter kommt, landet im Cache.
    private suspend fun quickYear(s: Song): Int? {
        val lookup = viewModelScope.async { checkedYear(s) }
        return withTimeoutOrNull(8_000) { lookup.await() }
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
            } catch (e: HttpError) {
                if (e.code == 404) return null // MusicBrainz kennt die ISRC nicht
                delay(1500) // 503: MusicBrainz erlaubt 1 Anfrage pro Sekunde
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

    // wav = Hoerprobe mit Effekt aus dem Speicher, sonst wird url gestreamt. CHIPMUNK / SLOW aendern Tempo & Tonhoehe direkt.
    private fun play(url: String, wav: ByteArray?, speedEffect: Effect = Effect.NONE) {
        ready = false
        takeFocus()
        player = MediaPlayer().apply {
            setAudioAttributes(musicAttributes)
            if (wav != null) setDataSource(BytesSource(wav)) else setDataSource(url)
            // Vor prepare setzen: Danach wuerde es die Wiedergabe sofort starten, auch waehrend des 3-2-1.
            when (speedEffect) {
                Effect.CHIPMUNK -> playbackParams = PlaybackParams().setSpeed(1.25f).setPitch(1.6f)
                Effect.SLOW -> playbackParams = PlaybackParams().setSpeed(0.78f).setPitch(0.70f)
                else -> {}
            }
            setOnPreparedListener {
                // Kurze Hoerprobe an zufaelliger Stelle, damit es nicht immer das Intro ist. Intro, Cover und Aufloesen: ab Anfang.
                clipStart = if (clip > 0 && !stepped && screen == Screen.TURN) Random.nextInt((it.duration - clip * 1000).coerceAtLeast(1)) else 0
                it.seekTo(clipStart)
                ready = true
                watchClip()
                startIfReady()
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
        val connection = connect(url).apply { setRequestProperty("User-Agent", "SongQuiz/${BuildConfig.VERSION_NAME} (private Android app)") }
        // Selbst pruefen: Android wirft sonst bei 404 wie bei 503 dieselbe FileNotFoundException.
        (connection as HttpURLConnection).responseCode.let { if (it >= 400) throw HttpError(it) }
        JSONObject(connection.getInputStream().bufferedReader().use { it.readText() }).also { json ->
            deezerError(json)?.let { throw it }
        }
    }

    // Ohne Zeitlimit wartet Java bei einem haengenden Server endlos.
    private fun connect(url: String) = URL(url).openConnection().apply {
        connectTimeout = 10_000
        readTimeout = 10_000
    }
}
