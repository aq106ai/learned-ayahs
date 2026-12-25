package com.quran.learnedplayer.recite

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Samples a second, of the microphone and of everything after it. */
const val RECITE_RATE = 16_000

/**
 * What the student just recited, in memory only, so that a mistake can be heard again. Nothing here
 * is written to disk or sent anywhere. Port of web-app/static/js/core/recording.js.
 *
 * Its clock is the engine's: time zero is the first sample pushed, so the judge's frames point
 * straight into it.
 */
class Recording(keepSeconds: Int = 120) {
    private val keep = keepSeconds.toLong() * RECITE_RATE
    private val chunks = ArrayDeque<Pair<Long, ShortArray>>() // first sample's number, samples
    private var now = 0L

    val nowMs: Double get() = now * 1000.0 / RECITE_RATE

    fun push(pcm: ShortArray) {
        chunks.addLast(now to pcm)
        now += pcm.size
        while (chunks.isNotEmpty() && chunks.first().first < now - keep) chunks.removeFirst()
    }

    /** A WAV file of that stretch, loud enough to hear, or null if it is gone. */
    fun wav(fromMs: Int, toMs: Int): ByteArray? {
        val from = max(0L, fromMs.toLong() * RECITE_RATE / 1000)
        val to = min(now, toMs.toLong() * RECITE_RATE / 1000)
        if (to <= from || chunks.isEmpty() || chunks.first().first > from) return null
        val samples = ShortArray((to - from).toInt())
        for ((at, pcm) in chunks) {
            val a = max(from, at)
            val b = min(to, at + pcm.size)
            if (b > a) pcm.copyInto(samples, (a - from).toInt(), (a - at).toInt(), (b - at).toInt())
        }
        val peak = samples.maxOf { abs(it.toInt()) }.coerceAtLeast(1)
        val gain = min(8f, 0.8f * Short.MAX_VALUE / peak)
        val out = ByteBuffer.allocate(44 + samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(36 + samples.size * 2).put("WAVEfmt ".toByteArray())
        out.putInt(16).putShort(1).putShort(1).putInt(RECITE_RATE).putInt(RECITE_RATE * 2).putShort(2).putShort(16)
        out.put("data".toByteArray()).putInt(samples.size * 2)
        for (x in samples) out.putShort((x * gain).roundToInt().coerceIn(-32768, 32767).toShort())
        return out.array()
    }
}
