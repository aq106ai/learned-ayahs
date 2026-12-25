package com.quran.learnedplayer.recite

import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.webkit.WebView
import android.widget.TextView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Plays recorded clips into the real engine and writes what it said, one JSON object a line, to
 * results.jsonl. Driven by tools/recite-bench/bench.mjs, and only in a build made with -PreciteBench.
 */
class ReciteBenchActivity : Activity(), CoroutineScope by MainScope() {
    private var host: ReciteEngineHost? = null
    private var handler: (JSONObject) -> Unit = {}
    private lateinit var view: TextView
    private var turnId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view = TextView(this).apply { setPadding(40, 120, 40, 40); textSize = 16f }
        setContentView(view)
        val dir = File(getExternalFilesDir(null), "bench")
        launch {
            try {
                run(dir, intent.getStringExtra("plan") ?: "plan.json")
            } catch (e: Exception) {
                say(JSONObject().put("event", "error").put("message", e.toString()))
            }
        }
    }

    private fun say(line: JSONObject) {
        File(getExternalFilesDir(null), "bench/results.jsonl").appendText(line.toString() + "\n")
        view.text = line.toString().take(300)
    }

    private suspend fun run(dir: File, planName: String) {
        val plan = JSONObject(File(dir, planName).readText())
        val missing = ReciteEngineHost.missing(this)
        say(JSONObject().put("event", "webview").put("version", WebView.getCurrentWebViewPackage()?.versionName).put("missing", missing ?: "nothing"))
        if (missing != null) return
        val t0 = SystemClock.elapsedRealtime()
        val opened = CompletableDeferred<Unit>()
        val ready = CompletableDeferred<Unit>()
        handler = {
            when (it.getString("type")) {
                "open" -> opened.complete(Unit)
                "ready" -> ready.complete(Unit)
                "failed" -> ready.completeExceptionally(IllegalStateException(it.toString()))
            }
        }
        val engine = ReciteEngineHost(this, File(dir, "models")) { handler(it) }.also { host = it }
        val tCreated = SystemClock.elapsedRealtime()
        engine.open()
        opened.await()
        val tOpen = SystemClock.elapsedRealtime()
        engine.send(JSONObject().put("type", "load").put("tier", "lite").put("base", ReciteEngineHost.MODELS).put("keep", false))
        ready.await()
        val tReady = SystemClock.elapsedRealtime()
        say(JSONObject().put("event", "loaded").put("createMs", tCreated - t0).put("pageMs", tOpen - tCreated).put("engineMs", tReady - tOpen).put("totalMs", tReady - t0))
        val clips = plan.getJSONArray("clips")
        for (i in 0 until clips.length()) play(engine, dir, clips.getJSONObject(i))
        say(JSONObject().put("event", "finished"))
    }

    private suspend fun play(engine: ReciteEngineHost, dir: File, clip: JSONObject) {
        val pcm = withContext(Dispatchers.IO) { File(dir, clip.getString("file")).readBytes() }
        val live = clip.optString("pace") == "live"
        val last = clip.optInt("lastAyah", clip.getInt("ayah"))
        var ayah = clip.getInt("ayah")
        val blocks = (pcm.size + BLOCK - 1) / BLOCK
        val pushed = LongArray(blocks)
        val late = ArrayList<Long>(blocks)
        val moves = JSONArray()
        var stoppedAt: String? = null
        var firstAct: JSONObject? = null
        var answered = 0
        val done = CompletableDeferred<JSONObject>()
        fun begin(after: Int?) = engine.send(
            JSONObject().put("type", "start").put("id", ++turnId).put("surah", clip.getInt("surah")).put("ayah", ayah)
                .put("from", if (after == null) clip.optInt("from", 0) else 0).put("after", after ?: JSONObject.NULL).put("underWay", after != null),
        )
        handler = handler@{ m ->
            when (m.getString("type")) {
                "update" -> {
                    val now = SystemClock.elapsedRealtime()
                    // Each block is answered once; a block pushed for the turn before is not.
                    val block = (m.getDouble("clockMs") * 16 * 2 / BLOCK).toInt().coerceIn(1, blocks) - 1
                    late.add(now - pushed[block])
                    answered++
                    if (m.getInt("id") != turnId || m.isNull("now")) return@handler
                    val act = m.getJSONObject("now")
                    if (firstAct == null) firstAct = act
                    if (act.getString("type") == "next" && ayah < last) {
                        moves.put(JSONObject().put("ayah", ayah).put("clockMs", m.getDouble("clockMs")))
                        ayah++
                        begin(m.getJSONObject("judged").getInt("endFrame"))
                    } else if (act.getString("type") == "mistake" && last > clip.getInt("ayah") && stoppedAt == null) {
                        stoppedAt = "$ayah ${act}"
                    }
                }
                "done" -> done.complete(m)
                "error", "failed" -> done.completeExceptionally(IllegalStateException(m.toString()))
            }
        }
        begin(null)
        val start = SystemClock.elapsedRealtime()
        for (b in 0 until blocks) {
            if (live) {
                val due = start + (b + 1) * BLOCK_MS_X100 / 100
                val wait = due - SystemClock.elapsedRealtime()
                if (wait > 0) delay(wait)
            }
            pushed[b] = SystemClock.elapsedRealtime()
            engine.sendAudio(pcm.copyOfRange(b * BLOCK, minOf(pcm.size, (b + 1) * BLOCK)))
        }
        val tPushed = SystemClock.elapsedRealtime()
        engine.send(JSONObject().put("type", "stop").put("id", turnId))
        val end = done.await()
        val wall = SystemClock.elapsedRealtime() - start
        val audioMs = pcm.size / 32L
        val sorted = late.sorted()
        val judged = end.getJSONObject("judged").getJSONArray("words")
        val marks = StringBuilder()
        for (i in 0 until judged.length()) {
            marks.append(if (judged.isNull(i)) '-' else when (judged.getJSONObject(i).getString("result")) { "correct" -> 'C'; "mistake" -> 'M'; "notReached" -> '.'; else -> '?' })
        }
        val out = JSONObject().put("event", "clip").put("name", clip.getString("name")).put("pace", if (live) "live" else "fast").put("audioMs", audioMs)
            .put("wallMs", wall).put("tailMs", SystemClock.elapsedRealtime() - tPushed).put("marks", marks.toString()).put("firstAct", firstAct ?: JSONObject.NULL).put("answered", answered)
        if (live && sorted.isNotEmpty()) {
            fun at(q: Double) = sorted[((sorted.size - 1) * q).toInt()]
            // Late in each fifth of the clip: a backlog would make it grow.
            val fifths = JSONArray()
            late.chunked(maxOf(1, late.size / 5)).forEach { f -> fifths.put(f.sorted()[f.size / 2]) }
            out.put("lateP50", at(0.5)).put("lateP95", at(0.95)).put("lateMax", sorted.last()).put("lateMedianByFifth", fifths)
        }
        if (last > clip.getInt("ayah")) out.put("moves", moves).put("stoppedAt", stoppedAt ?: JSONObject.NULL)
        say(out)
        delay(300)
    }

    override fun onDestroy() {
        host?.close()
        cancel()
        super.onDestroy()
    }

    private companion object {
        const val BLOCK = 1365 * 2 // the web microphone's block: 85.3 ms at 16 kHz
        const val BLOCK_MS_X100 = 8531L
    }
}
