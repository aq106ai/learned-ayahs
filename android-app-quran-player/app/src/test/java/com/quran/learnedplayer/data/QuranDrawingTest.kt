package com.quran.learnedplayer.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.security.MessageDigest

/**
 * The Madinah mushaf font writes the marks its own way ([QuranCoding]). These hold what we draw with
 * it to Quran.com's text in that coding, word by word, for the whole Qur'an. The web app's
 * quranDrawing.test.js does the same with the same files.
 */
@RunWith(RobolectricTestRunner::class) // for org.json
class QuranDrawingTest {
    private val main = File("src/main")
    private val catalog = ContentCatalog.parse(File(main, "assets/content_catalog.json").readText())
    private val coding = catalog.coding("uthmani-madinah")!!
    private val reference = JSONObject(File("src/test/resources/kfgqpc_hafs_reference.json").readText())
    private val text = JSONObject(File(main, "assets/quran_text.json").readText())

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun eachAyah(block: (String, List<Pair<String, Boolean>>) -> Unit) = text.keys().forEach { key ->
        val words = text.getJSONObject(key).getJSONArray("words")
        block(key, List(words.length()) { i -> words.getJSONObject(i).let { it.getString("text") to (it.getString("char_type") == "end") } })
    }

    @Test fun every_word_is_drawn_as_quran_com_writes_it_for_the_font_but_for_the_differences_listed() {
        // The reference has the words that differ and a hash of all of them. With those put in the place
        // of ours the hash is right only if every other word is the same, mark by mark.
        val listed = reference.getJSONObject("theirs")
        val theirs = mutableListOf<String>()
        var pauses = 0
        var others = 0
        eachAyah { key, words ->
            words.forEachIndexed { i, (word, end) ->
                val ours = coding.code(word)
                if (end) return@forEachIndexed assertEquals(key, word, ours)
                val place = "$key:${i + 1}"
                theirs += if (listed.has(place)) {
                    val other = listed.getString(place)
                    assertNotEquals(place, other, ours)
                    val pause = Regex("[\u06D6-\u06DB]")
                    if (pause.replace(other, "") == pause.replace(ours, "")) pauses++ else others++
                    other
                } else {
                    ours
                }
            }
            // Whole ayahs are drawn from their words joined by spaces.
            assertEquals(key, words.joinToString(" ") { coding.code(it.first) }, coding.code(words.joinToString(" ") { it.first }))
        }
        assertEquals(reference.getInt("words"), theirs.size)
        assertEquals(reference.getString("sha256"), sha256(theirs.joinToString("\n").toByteArray()))
        assertEquals("words with another pause mark", 352, pauses)
        assertEquals("other words: check_kfgqpc_font.py lists them", 31, others)
    }

    @Test fun our_own_pause_marks_are_kept() = eachAyah { key, words ->
        val rest = Regex("[^\u06D6-\u06DB]")
        for ((word, _) in words) assertEquals(key, rest.replace(word, ""), rest.replace(coding.code(word), ""))
    }

    @Test fun the_font_is_the_file_its_owner_published() {
        // Byte for byte: its licence allows no change to it.
        assertEquals(reference.getString("fontSha256"), sha256(File(main, "res/font/kfgqpc_hafs.ttf").readBytes()))
    }

    @Test fun every_place_that_shows_the_quran_draws_it_for_the_chosen_font() {
        // QuranText and quranFace put the words in the font's coding; a font handed about on its own, or a
        // word put in a plain Text, would skip that.
        val allowed = setOf("QuranText.kt", "Type.kt", "QuranPen.kt")
        val word = Regex("""\bText\((text = )?((word|w)(\.text|\.orEmpty\(\))?|it\.text),""")
        val offenders = File(main, "java").walkTopDown().filter { it.extension == "kt" && it.name !in allowed }.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line ->
                val bad = "QuranArabicFamily" in line || "QuranArabicStyle" in line || "R.font.kfgqpc" in line || word.containsMatchIn(line)
                if (bad && !line.contains("QuranText(")) "${file.name}:${i + 1} ${line.trim()}" else null
            }
        }.toList()
        assertTrue(offenders.joinToString("\n"), offenders.isEmpty())
    }
}
