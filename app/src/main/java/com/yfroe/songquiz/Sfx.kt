package com.yfroe.songquiz

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private const val RATE = 44100

// Ausklang fuer den Hall, haengt an jedem Sound.
internal const val TAIL = 0.6

// BELL: FM-Glocke wie ein Glockenspiel. BRASS: Blechblaeser, wird beim Anblasen heller.
// WOOD: kurzer Holzblock-Klick.
enum class Voice { BELL, BRASS, WOOD }

// slide: Tonhoehe gleitet ueber die Notenlaenge um so viele Halbtoene (negativ = nach unten).
class Note(
    val freq: Double,
    val start: Double,
    val length: Double,
    val voice: Voice = Voice.BELL,
    val slide: Double = 0.0,
)

// Mischt die Noten, legt etwas Hall darueber und normiert auf volume (16-Bit-PCM, mono).
fun synth(notes: List<Note>, volume: Double = 0.5, wet: Double = 0.25): ShortArray {
    val dry = DoubleArray(((notes.maxOf { it.start + it.length } + TAIL) * RATE).toInt())
    for (n in notes) {
        val from = (n.start * RATE).toInt()
        var phase = 0.0
        for (i in 0 until (n.length * RATE).toInt()) {
            if (from + i >= dry.size) break
            val t = i.toDouble() / RATE
            val brass = n.voice == Voice.BRASS
            // Kurz ein- und ausblenden, sonst knackt es; Blech klingt etwas laenger aus.
            val edges = min(1.0, t / 0.004) * min(1.0, (n.length - t) / if (brass) 0.12 else 0.03)
            // Blech bekommt ein Vibrato, das erst nach dem Anblasen einsetzt.
            val vibrato = if (brass) 1 + 0.006 * sin(2 * PI * 5.5 * t) * min(1.0, t / 0.25) else 1.0
            val freq = n.freq * 2.0.pow(n.slide * t / n.length / 12) * vibrato
            phase += 2 * PI * freq / RATE
            dry[from + i] += edges * voice(n.voice, phase, freq, t, n.length)
        }
    }
    val mixed = reverb(dry, wet)
    val peak = mixed.maxOf { abs(it) }.coerceAtLeast(1e-9)
    val fade = 0.1 * RATE // Hallende ausblenden statt abschneiden
    return ShortArray(mixed.size) {
        (mixed[it] / peak * volume * min(1.0, (mixed.size - it) / fade) * Short.MAX_VALUE).toInt().toShort()
    }
}

private fun voice(voice: Voice, phase: Double, freq: Double, t: Double, length: Double) = when (voice) {
    // Modulator auf dem 4-fachen der Frequenz: heller, metallischer Anschlag, der schnell zum reinen Ton ausklingt.
    Voice.BELL -> {
        val index = 2.5 * exp(-t * 14)
        (sin(phase + index * sin(4 * phase)) + 0.2 * sin(2 * phase) * exp(-t * 6)) * exp(-t * 4.5 / length)
    }
    // Saegezahn aus Obertoenen; je lauter, desto mehr Obertoene - so klingt Blech.
    Voice.BRASS -> {
        val swell = min(1.0, t / 0.05) * (0.75 + 0.25 * exp(-t * 3))
        val harmonics = min(14, (9000 / freq).toInt())
        var wave = 0.0
        for (k in 1..harmonics) wave += sin(k * phase) / k * exp(-(k - 1) * (1.15 - swell) * 0.9)
        wave * swell * 0.6
    }
    // Zwei unharmonische Teiltoene, die in wenigen Millisekunden verklingen.
    Voice.WOOD -> (sin(phase) + 0.45 * sin(2.76 * phase)) * exp(-t / 0.012)
}

// Schlichter Freeverb: vier gedaempfte Kammfilter parallel, dann zwei Allpaesse. Gibt dem Sound Raum.
private fun reverb(dry: DoubleArray, wet: Double): DoubleArray {
    val tail = DoubleArray(dry.size)
    for (delay in intArrayOf(1116, 1188, 1277, 1356)) {
        val buf = DoubleArray(delay)
        var damped = 0.0
        for (i in dry.indices) {
            val y = buf[i % delay]
            damped = y * 0.75 + damped * 0.25
            buf[i % delay] = dry[i] + damped * 0.8
            tail[i] += y / 4
        }
    }
    for (delay in intArrayOf(556, 441)) {
        val buf = DoubleArray(delay)
        for (i in tail.indices) {
            val b = buf[i % delay]
            buf[i % delay] = tail[i] + b * 0.5
            tail[i] = b - tail[i]
        }
    }
    return DoubleArray(dry.size) { dry[it] + wet * tail[it] }
}

// Kurze Soundeffekte, komplett im Code erzeugt - keine Audiodateien, keine Lizenzfragen.
class Sfx {
    enum class Sound { TICK, RIGHT, WRONG, TIME_UP, WIN, BUZZ, COUNT, BONUS, RISIKO, STEP }

    private val pcm = ConcurrentHashMap<Sound, ShortArray>()
    private val tracks = mutableMapOf<Sound, AudioTrack>()

    // Rechnen dauert ein paar hundert Millisekunden, also gleich beim Start im Hintergrund.
    init {
        thread(isDaemon = true) { Sound.entries.forEach(::render) }
    }

    private fun render(sound: Sound) = pcm.computeIfAbsent(sound) {
        if (sound == Sound.TICK) synth(notes(sound), wet = 0.08) else synth(notes(sound))
    }

    fun play(sound: Sound) {
        val track = tracks.getOrPut(sound) { build(render(sound)) }
        track.stop()
        track.reloadStaticData()
        track.play()
    }

    fun release() {
        tracks.values.forEach { it.release() }
        tracks.clear()
    }

    private fun notes(sound: Sound) = when (sound) {
        Sound.TICK -> listOf(Note(1050.0, 0.0, 0.08, Voice.WOOD))
        // C6-E6-G6-C7, funkelndes Glockenspiel nach oben
        Sound.RIGHT -> listOf(1046.5, 1318.5, 1568.0, 2093.0).mapIndexed { i, f -> Note(f, i * 0.07, 0.9) }
        // "Womp womp": Posaune, zwei Toene, der zweite rutscht nach unten
        Sound.WRONG -> listOf(
            Note(155.6, 0.0, 0.3, Voice.BRASS),
            Note(146.8, 0.33, 0.7, Voice.BRASS, slide = -1.5),
        )
        // G5-E5-C5, Glocken nach unten: "Zeit ist um"
        Sound.TIME_UP -> listOf(784.0, 659.3, 523.3).mapIndexed { i, f -> Note(f, i * 0.16, if (i == 2) 1.0 else 0.5) }
        // Fanfare "ta-ta-ta-taaa" mit C-Dur-Schlussakkord, oben drueber Glockenfunkeln
        Sound.WIN -> listOf(0.0, 0.14, 0.28).map { Note(392.0, it, 0.13, Voice.BRASS) } +
            listOf(261.6, 329.6, 392.0, 523.3).map { Note(it, 0.44, 1.3, Voice.BRASS) } +
            listOf(1046.5, 1318.5, 1568.0, 2093.0).mapIndexed { i, f -> Note(f, 0.44 + i * 0.08, 1.0) }
        // "Ding-dong" beim Buzzern, hell und kurz
        Sound.BUZZ -> listOf(Note(880.0, 0.0, 0.45), Note(1318.5, 0.1, 0.7))
        // 3-2-1 vor dem Song: tiefer Glockenschlag mit Oktave darunter, damit er Gewicht hat
        Sound.COUNT -> listOf(Note(440.0, 0.0, 0.6), Note(220.0, 0.0, 0.6, Voice.BRASS))
        // Glitzernder D-Dur-Aufstieg fuer Bonusrunden, Serien und gewonnene Risiko-Wetten
        Sound.BONUS -> listOf(587.3, 739.9, 880.0, 1174.7, 1479.9).mapIndexed { i, f -> Note(f, i * 0.055, 0.85) } +
            listOf(Note(293.7, 0.0, 0.65, Voice.BRASS))
        // Dramatischer Doppel-Hit beim Einschalten von "Risiko"
        Sound.RISIKO -> listOf(
            Note(220.0, 0.0, 0.15, Voice.BRASS),
            Note(329.6, 0.17, 0.45, Voice.BRASS),
            Note(1318.5, 0.17, 0.55, Voice.BELL),
        )
        // Kurzer Klick-Glocken-Impuls fuer Stufenwechsel und Auswahl
        Sound.STEP -> listOf(Note(784.0, 0.0, 0.08, Voice.WOOD), Note(1174.7, 0.04, 0.3, Voice.BELL))
    }

    private fun build(pcm: ShortArray) = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .setAudioFormat(
            AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
        )
        .setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(pcm.size * 2)
        .build()
        .apply { write(pcm, 0, pcm.size) }
}
