package com.quran.learnedplayer

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.ContentRepository
import com.quran.learnedplayer.data.QuranConstants
import com.quran.learnedplayer.data.QuranDataRepository
import com.quran.learnedplayer.data.Reciter
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.ui.common.QuranText
import com.quran.learnedplayer.ui.theme.QuranFonts
import com.quran.learnedplayer.video.VideoAspect
import com.quran.learnedplayer.video.VideoExporter
import com.quran.learnedplayer.video.VideoRequest
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * The Madinah mushaf font as this phone's own text shaping draws it. The pictures are left in the
 * app's files, for a person to look at:
 * `adb exec-out run-as <application id> cat files/madinah-font/sheet_1.png > sheet_1.png`
 */
class MadinahFontTest {
    @get:Rule val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val quran by lazy { QuranDataRepository(context) }
    private var styleBefore = PlayerSettings.DEFAULT_MUSHAF_STYLE

    @Before fun setUp() {
        PlayerSettings.init(context)
        ContentRepository.init(context)
        styleBefore = PlayerSettings.mushafStyle
        PlayerSettings.mushafStyle = QuranFonts.MADINAH
    }

    /** Where the phone cannot draw it, it is neither offered nor used; the other tests are for the rest. */
    @Test fun a_phone_that_would_misdraw_it_uses_the_default() {
        val sdk = android.os.Build.VERSION.SDK_INT
        android.util.Log.i("MadinahFontTest", "sdk $sdk usable ${QuranFonts.usable(QuranFonts.MADINAH)}")
        val expected = if (QuranFonts.usable(QuranFonts.MADINAH)) QuranFonts.MADINAH else QuranFonts.SCHEHERAZADE
        assertEquals(QuranFonts.face(expected).fontRes, QuranFonts.face(QuranFonts.MADINAH).fontRes)
        if (sdk <= 26) assertFalse("Android 8 draws 13 as 31", QuranFonts.usable(QuranFonts.MADINAH))
        if (sdk >= 36) assertTrue(QuranFonts.usable(QuranFonts.MADINAH))
    }

    private fun onlyWhereItIsUsed() = org.junit.Assume.assumeTrue(QuranFonts.usable(QuranFonts.MADINAH))

    @After fun tearDown() { PlayerSettings.mushafStyle = styleBefore }

    /** The widths are HarfBuzz's own (check_kfgqpc_font.py). A mark that is a blob, or a joined form that is missed, is wider. */
    @Test fun every_word_has_its_glyphs_and_each_surah_the_width_it_should() {
        onlyWhereItIsUsed()
        val pen = QuranFonts.face(QuranFonts.MADINAH).pen(context)
        val paint = Paint(Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = pen.typeface
            textSize = UNITS_PER_EM
            hinting = Paint.HINTING_OFF
        }
        val expected = JSONArray(instrumentation.context.assets.open("kfgqpc_hafs_widths.json").bufferedReader().readText())
        for (surah in 1..114) {
            var width = 0.0
            var words = 0
            for (ayah in 1..QuranConstants.VERSE_COUNTS[surah - 1]) for (word in quran.wordsForSync(surah, ayah)) {
                val drawn = pen.draw(word.text)
                drawn.forEach { assertTrue("$surah:$ayah U+%04X".format(it.code), it == ' ' || paint.hasGlyph(it.toString())) }
                if (word.isEnd) continue
                width += paint.measureText(drawn)
                words++
            }
            assertTrue("surah $surah: $width, not ${expected.getLong(surah - 1)}", abs(width - expected.getLong(surah - 1)) <= words)
        }
    }

    /** Changing the style does not change how large the Qur'an is: the same words take as much room. */
    @Test fun its_letters_are_as_large_as_scheherazades() {
        onlyWhereItIsUsed()
        fun widthIn(style: String): Float {
            val pen = QuranFonts.face(style).pen(context)
            val paint = Paint(Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = pen.typeface; textSize = pen.size(100f) }
            return listOf(2, 18, 36, 67, 78).sumOf { surah ->
                (1..QuranConstants.VERSE_COUNTS[surah - 1]).sumOf { ayah ->
                    paint.measureText(pen.draw(quran.wordsForSync(surah, ayah).joinToString(" ") { it.text })).toDouble()
                }
            }.toFloat()
        }
        assertEquals(1f, widthIn(QuranFonts.MADINAH) / widthIn(QuranFonts.SCHEHERAZADE), 0.03f)
    }

    /** Long ayahs fit their layout. `reader.png` shows whether the lines leave room for the highest and lowest marks. */
    @Test fun the_reader_draws_whole_ayahs_in_the_fonts_coding() {
        onlyWhereItIsUsed()
        val texts = listOf(2 to 72, 2 to 104, 34 to 54, 6 to 99).map { (s, a) -> quran.wordsForSync(s, a).joinToString(" ") { it.text } }
        compose.setContent { Column(Modifier.verticalScroll(rememberScrollState())) { texts.forEachIndexed { i, t -> QuranText(t, 26f, Modifier.width(340.dp).testTag("ayah$i")) } } }
        texts.indices.forEach { i ->
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithTag("ayah$i").fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
            val layout = layouts.single()
            assertFalse(layout.hasVisualOverflow)
            assertEquals(QuranFonts.face(QuranFonts.MADINAH).draw(texts[i]), layout.layoutInput.text.text)
        }
        save(compose.onRoot().captureToImage().asAndroidBitmap(), "reader.png")
    }

    @Test fun pictures() {
        QuranSheet.AYAHS.forEachIndexed { i, ayahs -> save(QuranSheet.draw(context, ayahs), "sheet_${i + 1}.png") }
        val pen = QuranFonts.face(QuranFonts.MADINAH).pen(context)
        val request = VideoRequest(
            surah = 2, fromAyah = 6, toAyah = 6, reciter = Reciter.DEFAULT, aspect = VideoAspect.SQUARE,
            wordByWord = true, fullTranslation = false, opening = false, themeKey = null,
        )
        save(VideoExporter(context, pen).preview(request, 1080), "image.png")
    }

    private fun save(bitmap: Bitmap, name: String) {
        val file = File(File(context.filesDir, "madinah-font").apply { mkdirs() }, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }

    private companion object { const val UNITS_PER_EM = 2048f }
}
