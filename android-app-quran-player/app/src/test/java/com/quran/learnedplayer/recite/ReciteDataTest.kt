package com.quran.learnedplayer.recite

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.quran.learnedplayer.data.LearnedAyahsExport
import com.quran.learnedplayer.data.QuranDataRepository
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/** The model's download, the list's file, the student's voice, and the engine's reference. */
@RunWith(RobolectricTestRunner::class)
class ReciteDataTest {
    @get:Rule val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val web = File("../../web-app/static/js")

    // -- pinned to the web app's engine ---------------------------------------------------------

    @Test fun the_model_and_the_ayahs_left_out_are_the_web_apps() {
        val js = web.resolve("core/reciteEngine.js").readText()
        val lite = js.substringAfter("\"lite\": {").substringBefore("}")
        assertTrue("\"path\": \"${ReciteModel.PATH}\"" in lite)
        assertTrue("\"bytes\": ${ReciteModel.BYTES}," in lite)
        assertTrue("\"sha256\": \"${ReciteModel.SHA256}\"" in lite)
        val left = Regex("\"(\\d+):(\\d+)\"").findAll(js.substringAfter("UNAVAILABLE")).map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }.toSet()
        assertEquals(left, ReciteModel.UNAVAILABLE)
    }

    @Test fun the_engine_counts_the_words_of_every_other_ayah_as_this_app_does() {
        val ayahs = JSONObject(web.resolve("lib/recite/ref-v3.json").readText()).getJSONArray("ayahs")
        assertEquals(6236, ayahs.length())
        val quran = QuranDataRepository(context)
        val differ = (0 until ayahs.length()).map { ayahs.getJSONObject(it) }
            .filter { it.getJSONArray("w").length() != quran.contentWordCount(it.getInt("s"), it.getInt("a")) }
            .map { it.getInt("s") to it.getInt("a") }.toSet()
        assertEquals(ReciteModel.UNAVAILABLE, differ)
    }

    // -- the download ---------------------------------------------------------------------------

    private val good = ByteArray(200_000) { (it * 7).toByte() }
    private fun model(input: () -> InputStream) = ReciteModel(
        folder.root, listOf("https://example.invalid/model"), good.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(good).joinToString("") { "%02x".format(it) },
    ) { input() }

    private fun files() = folder.root.walk().filter { it.isFile }.toList()

    private fun failure(input: () -> InputStream): String = runBlocking {
        try {
            model(input).download { _, _ -> }
            error("should have failed")
        } catch (e: ReciteFailure) {
            assertTrue("nothing is kept of it", files().isEmpty())
            e.code
        }
    }

    @Test fun a_whole_and_checked_model_is_kept_and_can_be_removed() = runBlocking {
        val model = model { ByteArrayInputStream(good) }
        assertFalse(model.isHere)
        var last = 0L to 0L
        model.download { loaded, total -> last = loaded to total }
        assertEquals(good.size.toLong() to good.size.toLong(), last)
        assertTrue(model.isHere)
        assertEquals(1, files().size)
        assertTrue(model.remove())
        assertFalse(model.isHere)
        assertFalse(model.remove())
    }

    @Test fun a_damaged_short_long_or_broken_download_is_refused() {
        assertEquals("integrity", failure { ByteArrayInputStream(good.copyOf().also { it[5]++ }) })
        assertEquals("network", failure { ByteArrayInputStream(good.copyOf(1000)) })
        assertEquals("integrity", failure { ByteArrayInputStream(good + 1) })
        assertEquals("network", failure { throw IOException("no route") })
    }

    @Test fun the_second_copy_is_fetched_when_the_first_is_gone_or_damaged() {
        for (first in listOf<() -> InputStream>({ throw IOException("404") }, { ByteArrayInputStream(good + 1) }, { ByteArrayInputStream(good.copyOf(1000)) })) {
            val asked = mutableListOf<String>()
            val model = ReciteModel(
                folder.root, listOf("ours", "theirs"), good.size.toLong(),
                MessageDigest.getInstance("SHA-256").digest(good).joinToString("") { "%02x".format(it) },
            ) { url -> asked += url; if (url == "ours") first() else ByteArrayInputStream(good) }
            runBlocking { model.download { _, _ -> } }
            assertEquals(listOf("ours", "theirs"), asked)
            assertTrue(good.contentEquals(model.file.readBytes()))
            assertEquals(1, files().size)
            model.remove()
        }
    }

    @Test fun no_room_for_the_model_is_said_and_never_a_crash() {
        fun codeIn(dir: File, bytes: Long) = runBlocking {
            try {
                ReciteModel(dir, listOf("https://example.invalid/model"), bytes, "") { error("nothing may be fetched") }.download { _, _ -> }
                "none"
            } catch (e: ReciteFailure) { e.code }
        }
        assertEquals("space", codeIn(folder.root, Long.MAX_VALUE))
        // A place where nothing can be made stands in for a phone with not one byte left.
        assertEquals("space", codeIn(folder.newFile("not-a-directory"), 1))
    }

    @Test fun the_model_and_the_list_are_where_no_backup_goes() {
        val safe = context.noBackupFilesDir.canonicalPath + File.separator
        assertTrue(ReciteModel.of(context).file.canonicalPath.startsWith(safe))
        assertTrue(MistakesStore.file(context).canonicalPath.startsWith(safe))
        assertTrue(MistakesStore.checksFile(context).canonicalPath.startsWith(safe))
        // And the backup rules still name only the preferences and the saved recitations.
        for (rules in listOf("backup_rules", "data_extraction_rules")) {
            val included = Regex("<include domain=\"(\\w+)\" path=\"([^\"]+)\"").findAll(File("src/main/res/xml/$rules.xml").readText()).map { it.groupValues[1] to it.groupValues[2] }.toSet()
            assertTrue(included.toString(), (included - setOf("sharedpref" to ".", "file" to "audio/")).isEmpty())
        }
    }

    // -- the list -------------------------------------------------------------------------------

    @Test fun the_list_survives_a_restart_counts_and_forgets_nothing_it_should_keep() {
        val file = folder.root.resolve("list/mistakes.json")
        MistakesStore(file).apply {
            note(5, 1, Reason.MISSED)
            note(6, 0, Reason.FORGOTTEN)
            note(5, 1, Reason.DIFFERENT)
        }
        val again = MistakesStore(file)
        assertEquals(listOf(Mistake(5, 1, Reason.DIFFERENT, 2), Mistake(6, 0, Reason.FORGOTTEN)), again.list.value)
        again.remove(5, 1)
        again.clear()
        assertFalse(file.exists())
        repeat(MistakesStore.MAX + 5) { again.note(it + 1, 0, Reason.MISSED) }
        assertEquals(MistakesStore.MAX, again.list.value.size)
        file.writeText("[{\"id\":99999,\"word\":0,\"kind\":\"missed\"},{\"id\":3,\"word\":2,\"kind\":\"missed\",\"times\":4}]")
        assertEquals(listOf(Mistake(3, 2, "missed", 4)), MistakesStore(file).list.value)
        file.writeText("not json")
        assertTrue(MistakesStore(file).list.value.isEmpty())
    }

    @Test fun the_list_is_in_no_export() {
        MistakesStore.of(context).note(5, 1, Reason.MISSED)
        MistakesStore.checksOf(context).note(6, 1, Reason.UNCLEAR)
        assertEquals("two lists", listOf(5), MistakesStore.of(context).list.value.map { it.id })
        val export = LearnedAyahsExport.export(setOf(1, 2))
        assertFalse("missed" in export)
        assertFalse("mistake" in export.lowercase())
        assertFalse("unclear" in export || "check" in export.lowercase())
        MistakesStore.of(context).clear()
        MistakesStore.checksOf(context).clear()
    }

    // -- the student's voice --------------------------------------------------------------------

    @Test fun a_stretch_of_the_recording_is_a_wav_from_its_own_time_and_loud_enough() {
        val recording = Recording()
        repeat(10) { block -> recording.push(ShortArray(1600) { (block * 100).toShort() }) } // 100 ms each
        val wav = recording.wav(250, 450)!!
        val data = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertArrayEquals("RIFF".toByteArray(), wav.copyOf(4))
        assertEquals(RECITE_RATE, data.getInt(24))
        assertEquals(3200 * 2, data.getInt(40))
        assertEquals(200 * 8, data.getShort(44).toInt()) // block 2, eight times louder at most
        assertEquals(400 * 8, data.getShort(44 + 3199 * 2).toInt())
        assertEquals(1000.0, recording.nowMs, 0.0)
    }

    @Test fun a_long_recitation_keeps_only_its_last_stretch() {
        val recording = Recording(keepSeconds = 1)
        repeat(30) { recording.push(ShortArray(1600)) }
        assertNull(recording.wav(0, 500))
        assertNotNull(recording.wav(2500, 2900))
        assertNull(recording.wav(5000, 6000))
    }

    // -- the engine's messages ------------------------------------------------------------------

    @Test fun reads_what_the_worker_and_the_bridge_send() {
        val heard = ReciteMessages.heard(
            JSONObject(
                """{"type":"update","id":1,"confirmed":[1],"hint":2,"heardAny":true,"clockMs":1234.5,
                "judged":{"words":[null,{"result":"correct"},{"result":"mistake","reason":"missed"},{"result":"notReached"}],"endFrame":31},
                "around":[null,null,[4,9],null],"now":{"type":"mistake","word":2},"look":2}""",
            ),
        )
        assertEquals(listOf(null, Mark(WordResult.CORRECT), Mark(WordResult.MISTAKE, "missed"), Mark(WordResult.NOT_REACHED)), heard.judged.marks)
        assertEquals(31, heard.judged.endFrame)
        assertEquals(4..9, heard.judged.around[2])
        assertEquals(Act("mistake", 2), heard.now)
        assertEquals(listOf(1), heard.confirmed)
        assertEquals(2, heard.look)
        assertNull(ReciteMessages.heard(JSONObject("""{"judged":{"words":[]},"now":null}""")).now)
    }

    @Test fun every_reason_the_judge_gives_has_an_explanation_of_its_own() {
        val js = web.resolve("core/reciteJudge.js").readText().substringAfter("Reason = Object.freeze({").substringBefore("});")
        val reasons = Regex("[A-Z]+: '(\\w+)'").findAll(js).map { it.groupValues[1] }.toSet()
        assertEquals(setOf(Reason.MISSED, Reason.DIFFERENT, Reason.PARTLY, Reason.UNCLEAR, Reason.OPENING, Reason.LAST, Reason.ENDING), reasons)
        if (reasons.map { ReciteTexts.explain(Mark(WordResult.NOT_SURE, it)) }.toSet().size < 4) fail("explanations run together")
    }
}
