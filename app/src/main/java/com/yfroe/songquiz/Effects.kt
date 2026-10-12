package com.yfroe.songquiz

import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp

// Effekte auf die Hoerprobe, damit der Titel im Refrain nicht einfach mitgesungen wird: ohne Gesang, rueckwaerts
// oder gedaempft wie durch die Wand. Die Melodie bleibt erkennbar, der Text kaum.
// CHIPMUNK (Mickey Maus, schneller und hoeher) braucht keine Umrechnung, das macht MediaPlayer selbst.
enum class Effect { NONE, NO_VOCALS, REVERSE, MUFFLED, CHIPMUNK }

// Rechnet die Hoerprobe um, Ergebnis immer mono. null = nichts zu tun (oder ohne Gesang bei Mono-Aufnahme).
fun applyEffect(pcm: ShortArray, channels: Int, rate: Int, effect: Effect): ShortArray? = when (effect) {
    Effect.NONE, Effect.CHIPMUNK -> null
    Effect.NO_VOCALS -> if (channels == 2) removeVocals(pcm, rate) else null
    Effect.REVERSE -> mono(pcm, channels).reversedArray()
    Effect.MUFFLED -> muffle(mono(pcm, channels), rate)
}

fun mono(pcm: ShortArray, channels: Int) = ShortArray(pcm.size / channels) { i ->
    ((0 until channels).sumOf { pcm[i * channels + it].toInt() } / channels).toShort()
}

// Durch die Wand: vierfacher Tiefpass bei 350 Hz (24 dB/Oktave). Grundtoene und Bass bleiben, Konsonanten und damit
// der Text verschwinden. Danach wieder auf normale Lautstaerke gebracht, weil der Filter viel Pegel wegnimmt.
fun muffle(mono: ShortArray, rate: Int): ShortArray {
    val a = 1 - exp(-2 * PI * 350.0 / rate)
    val low = DoubleArray(4)
    val out = DoubleArray(mono.size) { i ->
        var x = mono[i].toDouble()
        for (k in low.indices) {
            low[k] += a * (x - low[k])
            x = low[k]
        }
        x
    }
    val gain = 30000 / out.maxOf { abs(it) }.coerceAtLeast(1.0)
    return ShortArray(out.size) { (out[it] * gain).toInt().toShort() }
}

// Karaoke-Trick gegen den Refrain, in dem der Titel gesungen wird: Gesang ist fast immer genau in der Mitte
// abgemischt, links und rechts gleich. Links minus rechts loescht ihn, Instrumente im Stereobild bleiben.
// Bass und Kick liegen auch in der Mitte; die kommen tiefpassgefiltert (120 Hz, 12 dB/Oktave) wieder dazu.
// ponytail: Hall und breit abgemischte Chorstimmen bleiben hoerbar, echte Stimmtrennung waere ein KI-Modell.
fun removeVocals(stereo: ShortArray, rate: Int): ShortArray {
    val a = 1 - exp(-2 * PI * 120.0 / rate)
    var low1 = 0.0
    var low2 = 0.0
    return ShortArray(stereo.size / 2) { i ->
        val l = stereo[2 * i].toDouble()
        val r = stereo[2 * i + 1].toDouble()
        low1 += a * ((l + r) / 2 - low1)
        low2 += a * (low1 - low2)
        ((l - r) / 2 + low2).coerceIn(-32768.0, 32767.0).toInt().toShort()
    }
}

// Hoerprobe mit Effekt als WAV im Speicher (nichts landet auf dem Geraet). null = normal abspielen.
// Blockiert: auf Dispatchers.IO aufrufen.
fun effectWav(url: String, effect: Effect): ByteArray? {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(url)
        val format = extractor.getTrackFormat(0)
        extractor.selectTrack(0)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            val pcm = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            while (true) {
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o >= 0) {
                    val chunk = ByteArray(info.size)
                    codec.getOutputBuffer(o)!!.apply { position(info.offset) }.get(chunk)
                    pcm.write(chunk)
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            val out = codec.outputFormat
            val rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val shorts = ShortArray(pcm.size() / 2)
            ByteBuffer.wrap(pcm.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
            return applyEffect(shorts, out.getInteger(MediaFormat.KEY_CHANNEL_COUNT), rate, effect)?.let { wav(it, rate) }
        } finally {
            codec.release()
        }
    } finally {
        extractor.release()
    }
}

// 16-Bit-Mono-WAV: 44 Byte Kopf, dann die Samples.
private fun wav(samples: ShortArray, rate: Int): ByteArray {
    val bytes = samples.size * 2
    return ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVE".toByteArray())
        put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        put("data".toByteArray()).putInt(bytes)
        asShortBuffer().put(samples)
    }.array()
}

// Spielt ein Byte-Array ueber MediaPlayer ab, ohne Datei.
class BytesSource(private val bytes: ByteArray) : MediaDataSource() {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= bytes.size) return -1
        val n = minOf(size, bytes.size - position.toInt())
        System.arraycopy(bytes, position.toInt(), buffer, offset, n)
        return n
    }

    override fun getSize() = bytes.size.toLong()

    override fun close() {}
}
