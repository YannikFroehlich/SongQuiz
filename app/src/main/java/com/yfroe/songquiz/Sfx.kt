package com.yfroe.songquiz

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

private const val RATE = 44100

class Note(val freq: Double, val start: Double, val length: Double, val square: Boolean = false)

// Mischt Toene mit kurzem Anschlag und abklingender Huelle zu 16-Bit-PCM, auf volume normiert.
fun synth(notes: List<Note>, volume: Double = 0.5): ShortArray {
    val out = DoubleArray((notes.maxOf { it.start + it.length } * RATE).toInt())
    for (n in notes) {
        val from = (n.start * RATE).toInt()
        for (i in 0 until (n.length * RATE).toInt()) {
            if (from + i >= out.size) break
            val t = i.toDouble() / RATE
            val envelope = min(1.0, t / 0.005) * exp(-4.0 * t / n.length)
            val phase = 2 * PI * n.freq * t
            // Sinus mit Oberton klingt nach Glocke, Rechteck nach Quiz-Buzzer.
            val wave = if (n.square) sign(sin(phase)) * 0.6 else sin(phase) + 0.3 * sin(2 * phase)
            out[from + i] += wave * envelope
        }
    }
    val peak = out.maxOf { abs(it) }.coerceAtLeast(1e-9)
    return ShortArray(out.size) { (out[it] / peak * volume * Short.MAX_VALUE).toInt().toShort() }
}

// Kurze Soundeffekte, komplett im Code erzeugt - keine Audiodateien, keine Lizenzfragen.
class Sfx {
    enum class Sound { TICK, RIGHT, WRONG, TIME_UP, WIN, BUZZ }

    private val tracks = mutableMapOf<Sound, AudioTrack>()

    fun play(sound: Sound) {
        val track = tracks.getOrPut(sound) { build(synth(notes(sound))) }
        track.stop()
        track.reloadStaticData()
        track.play()
    }

    fun release() {
        tracks.values.forEach { it.release() }
        tracks.clear()
    }

    private fun notes(sound: Sound) = when (sound) {
        Sound.TICK -> listOf(Note(1500.0, 0.0, 0.05))
        // C6-E6-G6, helles Aufwaerts-Glockenspiel
        Sound.RIGHT -> listOf(Note(1046.5, 0.0, 0.35), Note(1318.5, 0.09, 0.35), Note(1568.0, 0.18, 0.5))
        // Zwei tiefe, leicht verstimmte Buzzer-Stoesse
        Sound.WRONG -> listOf(
            Note(110.0, 0.0, 0.22, square = true), Note(104.0, 0.0, 0.22, square = true),
            Note(110.0, 0.27, 0.32, square = true), Note(104.0, 0.27, 0.32, square = true),
        )
        // G5 nach C5: "Zeit ist um"
        Sound.TIME_UP -> listOf(Note(784.0, 0.0, 0.3), Note(523.3, 0.22, 0.5))
        // C5-E5-G5 und ein langer C-Dur-Schlussakkord
        Sound.WIN -> listOf(
            Note(523.3, 0.0, 0.25), Note(659.3, 0.12, 0.25), Note(784.0, 0.24, 0.25),
            Note(1046.5, 0.36, 0.9), Note(784.0, 0.36, 0.9), Note(659.3, 0.36, 0.9),
        )
        // A5-D6, kurzes Quizshow-"Ding-Dong" beim Buzzern
        Sound.BUZZ -> listOf(Note(880.0, 0.0, 0.14, square = true), Note(1174.7, 0.11, 0.3, square = true))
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
