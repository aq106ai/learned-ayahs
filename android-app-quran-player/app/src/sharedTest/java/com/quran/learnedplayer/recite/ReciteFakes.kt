package com.quran.learnedplayer.recite

import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.AyahTrack

fun trackOf(surah: Int, ayah: Int) = AyahTrack(
    index = ayah, globalId = AyahMapping.surahAyahToGlobal(surah, ayah), surah = surah, ayah = ayah,
    filename = AyahMapping.ayahFilename(surah, ayah), remoteUrl = AyahMapping.remoteUrl(surah, ayah),
)

/** An engine that hears what the test says it hears. */
class FakeEngine : ReciteEngine {
    inner class Started(val surah: Int, val ayah: Int, val from: Int, val after: Int?, val underWay: Boolean, val on: TurnListener) : Turn {
        var samples = 0
        var stopped = false
        var dropped = false
        override fun push(pcm: ShortArray) { samples += pcm.size }
        override fun stop() { stopped = true }
        override fun drop() { dropped = true }
    }

    val turns = mutableListOf<Started>()
    val turn get() = turns.last()
    var closed = false
    var failWith: String? = null
    var answersOpen = true
    lateinit var ready: () -> Unit
    lateinit var failed: (String) -> Unit

    override fun open(onReady: () -> Unit, onFailed: (code: String) -> Unit) {
        ready = onReady
        failed = onFailed
        if (!answersOpen) return
        failWith?.let(onFailed) ?: onReady()
    }

    override fun begin(surah: Int, ayah: Int, from: Int, after: Int?, underWay: Boolean, on: TurnListener): Turn =
        Started(surah, ayah, from, after, underWay, on).also { turns += it }

    override fun close() { closed = true }

    /** [marks], a letter a word: C correct, M mistake, ? not sure, . not reached, - not heard in this turn. */
    fun heard(marks: String, now: Act? = null, endFrame: Int = 100, reason: String? = null, heardAny: Boolean = true, confirmed: List<Int>? = null, clockMs: Double = 0.0) = Heard(
        Judged(
            marks.map {
                when (it) {
                    'C' -> Mark(WordResult.CORRECT)
                    'M' -> Mark(WordResult.MISTAKE, reason ?: Reason.DIFFERENT)
                    '?' -> Mark(WordResult.NOT_SURE, reason ?: Reason.UNCLEAR)
                    '.' -> Mark(WordResult.NOT_REACHED)
                    else -> null
                }
            },
            endFrame,
            marks.map { if (it == 'M' || it == '?') 0..1 else null },
            complete = '.' !in marks,
        ),
        confirmed ?: marks.indices.filter { marks[it] == 'C' }, -1, heardAny, clockMs, now,
        look = marks.indexOfLast { it == 'C' || it == '-' } + 1 + marks.drop(marks.indexOfLast { it == 'C' || it == '-' } + 1).takeWhile { it == '?' }.length,
    )

    fun update(marks: String, now: Act? = null, endFrame: Int = 100, confirmed: List<Int>? = null, clockMs: Double = 0.0) =
        turn.on.onUpdate(heard(marks, now, endFrame, confirmed = confirmed, clockMs = clockMs))

    fun done(marks: String, heardAny: Boolean = true, reason: String? = null) = turn.on.onDone(heard(marks, heardAny = heardAny, reason = reason))
}

class FakeMicrophone : Microphone {
    var allowed = true
    var failWith: String? = null
    var opened = 0
    var openNow = 0
    private var onSamples: ((ShortArray) -> Unit)? = null
    private var onLost: ((String) -> Unit)? = null

    override fun allowed() = allowed

    override fun open(onSamples: (ShortArray) -> Unit, onLost: (code: String) -> Unit): Microphone.Open {
        failWith?.let { throw ReciteFailure(it) }
        opened++
        openNow++
        this.onSamples = onSamples
        this.onLost = onLost
        var released = false
        return object : Microphone.Open {
            override fun release() {
                if (!released) openNow--
                released = true
            }
        }
    }

    /** [ms] of a steady sound, in one block. */
    fun say(ms: Int = 100) = onSamples!!(ShortArray(ms * 16) { 3000 })
    fun lose(code: String = "interrupted") = onLost!!(code)
}

class FakeClips : ReciteClips {
    val played = mutableListOf<String>()
    private var then: (() -> Unit)? = null
    override val playing get() = then != null
    override fun word(surah: Int, ayah: Int, word: Int, then: () -> Unit) {
        played += "$surah:$ayah:$word"
        this.then = then
    }
    override fun own(voice: OwnVoice) {
        played += "own"
        then = {}
    }
    override fun stop() { then = null }
    override fun release() = stop()

    /** The clip has been played. */
    fun end() = then.also { then = null }!!.invoke()
}
