package com.quran.learnedplayer.recite

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject

/** What the judge (web-app/static/js/core/reciteJudge.js) says of a word. The names are its own. */
enum class WordResult(val key: String) {
    CORRECT("correct"), MISTAKE("mistake"), NOT_REACHED("notReached"), NOT_SURE("notSure");

    companion object {
        fun of(key: String) = entries.first { it.key == key }
    }
}

/** Why, as the judge names it; [FORGOTTEN] is a word the app had to give, [PEEKED] one the student asked to see. */
object Reason {
    const val MISSED = "missed"
    const val DIFFERENT = "different"
    const val PARTLY = "partly"
    const val UNCLEAR = "unclear"
    const val OPENING = "opening"
    const val LAST = "last"
    const val ENDING = "ending"
    const val FORGOTTEN = "forgotten"
    const val PEEKED = "peeked"

    /** Whether the student's own voice at a word that is in the list for this reason holds something wrong. */
    fun hearsMistake(reason: String?) = reason != MISSED && reason != FORGOTTEN && reason != PEEKED
}

/** The student's own voice as a WAV file, in memory only. */
class OwnVoice(val wav: ByteArray)

/** [past]: from an attempt before this one. */
data class Mark(val result: WordResult, val reason: String? = null, val own: OwnVoice? = null, val past: Boolean = false)

/**
 * The judge's answer for one turn. A null mark: this turn did not hear the word (it began later).
 * [around]: for a wrong or doubtful word, the first and last frame of what was said there. [complete]:
 * the whole ayah was recited.
 */
data class Judged(val marks: List<Mark?>, val endFrame: Int, val around: List<IntRange?>, val complete: Boolean = false)

/** What to do next: whatNow() in reciteJudge.js. */
data class Act(val type: String, val word: Int = -1)

data class Heard(
    val judged: Judged,
    val confirmed: List<Int> = emptyList(),
    val hint: Int = -1,
    val heardAny: Boolean = true,
    val clockMs: Double = 0.0,
    val now: Act? = null,
    /** The word to show a student who asks for the next one: nextToShow() in reciteJudge.js. */
    val look: Int = 0,
)

interface TurnListener {
    fun onUpdate(heard: Heard)
    fun onDone(heard: Heard)
    fun onError()
}

/** One recitation of one ayah. */
interface Turn {
    fun push(pcm: ShortArray)
    fun stop()
    fun drop()
}

/** The ear and the judge. Everything here is called, and answers, on the main thread. */
interface ReciteEngine {
    /** [onFailed]: unsupported, integrity or engine; also when it dies later. */
    fun open(onReady: () -> Unit, onFailed: (code: String) -> Unit)

    /** [after] (a frame, from the turn before) carries on listening from there instead of afresh. */
    fun begin(surah: Int, ayah: Int, from: Int, after: Int?, underWay: Boolean, on: TurnListener): Turn

    fun close()
}

/** The web app's engine and judge, in a hidden WebView ([ReciteEngineHost]). */
class WebReciteEngine(private val context: Context, private val model: ReciteModel) : ReciteEngine {
    private val main = Handler(Looper.getMainLooper())
    private var host: ReciteEngineHost? = null
    private var turnId = 0
    private var listener: TurnListener? = null
    private var onReady: () -> Unit = {}
    private var onFailed: (String) -> Unit = {}
    private val tooLong = Runnable { fail("engine") }

    override fun open(onReady: () -> Unit, onFailed: (String) -> Unit) {
        this.onReady = onReady
        this.onFailed = onFailed
        main.postDelayed(tooLong, LOAD_MS)
        main.post { if (this.onFailed === onFailed) create() }
    }

    private fun create() {
        if (ReciteEngineHost.missing(context) != null) return fail("unsupported")
        try {
            host = ReciteEngineHost(context, ReciteModel.directory(context), ::receive).also { it.open() }
        } catch (_: RuntimeException) { // no WebView on this phone, or it is being updated
            fail("unsupported")
        }
    }

    private fun receive(message: JSONObject) {
        when (message.getString("type")) {
            "open" -> host?.send(
                JSONObject().put("type", "load").put("tier", "lite").put("base", ReciteEngineHost.MODELS).put("keep", false),
            )
            "ready" -> {
                main.removeCallbacks(tooLong)
                onReady()
            }
            "failed" -> {
                // Only its checksum says that the model is damaged. Nothing else may cost another download.
                val damaged = message.optString("code") == "integrity"
                if (damaged) model.remove()
                fail(if (damaged) "integrity" else "engine")
            }
            else -> if (message.optInt("id") == turnId) {
                val on = listener ?: return
                when (message.getString("type")) {
                    "update" -> on.onUpdate(ReciteMessages.heard(message))
                    "done" -> { listener = null; on.onDone(ReciteMessages.heard(message)) }
                    "error" -> { listener = null; on.onError() }
                }
            }
        }
    }

    private fun fail(code: String) {
        val tell = onFailed
        val turn = listener
        close()
        if (turn != null) turn.onError() else tell(code)
    }

    override fun begin(surah: Int, ayah: Int, from: Int, after: Int?, underWay: Boolean, on: TurnListener): Turn {
        val id = ++turnId
        listener = on
        host?.send(
            JSONObject().put("type", "start").put("id", id).put("surah", surah).put("ayah", ayah).put("from", from)
                .put("after", after ?: JSONObject.NULL).put("underWay", underWay),
        )
        return object : Turn {
            override fun push(pcm: ShortArray) {
                if (id != turnId) return
                val bytes = ByteArray(pcm.size * 2)
                for (i in pcm.indices) {
                    bytes[i * 2] = pcm[i].toByte()
                    bytes[i * 2 + 1] = (pcm[i].toInt() shr 8).toByte()
                }
                host?.sendAudio(bytes)
            }

            override fun stop() = tell("stop")

            override fun drop() {
                if (id == turnId) listener = null
                tell("drop")
            }

            private fun tell(type: String) {
                host?.send(JSONObject().put("type", type).put("id", id))
            }
        }
    }

    override fun close() {
        main.removeCallbacks(tooLong)
        listener = null
        onReady = {}
        onFailed = {}
        host?.close()
        host = null
    }

    private companion object {
        /** Ten times what a modest phone needs: it is not going to answer. */
        const val LOAD_MS = 75_000L
    }
}

/** The worker's JSON (services/reciteWorker.js, with bridge.js's additions) as Kotlin values. */
object ReciteMessages {
    fun heard(m: JSONObject): Heard {
        val judged = m.getJSONObject("judged")
        val words = judged.getJSONArray("words")
        val around = m.optJSONArray("around") ?: JSONArray()
        return Heard(
            judged = Judged(
                marks = List(words.length()) { i ->
                    words.optJSONObject(i)?.let { Mark(WordResult.of(it.getString("result")), if (it.isNull("reason")) null else it.optString("reason")) }
                },
                endFrame = judged.optInt("endFrame", -1),
                around = List(words.length()) { i -> around.optJSONArray(i)?.let { it.getInt(0)..it.getInt(1) } },
                complete = judged.optBoolean("complete"),
            ),
            confirmed = m.optJSONArray("confirmed")?.let { a -> List(a.length()) { a.getInt(it) } }.orEmpty(),
            hint = m.optInt("hint", -1),
            heardAny = m.optBoolean("heardAny"),
            clockMs = m.optDouble("clockMs", 0.0),
            now = m.optJSONObject("now")?.let { Act(it.getString("type"), it.optInt("word", -1)) },
            look = m.optInt("look", 0),
        )
    }
}
