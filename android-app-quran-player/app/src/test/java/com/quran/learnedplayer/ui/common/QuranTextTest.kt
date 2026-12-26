package com.quran.learnedplayer.ui.common

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import com.quran.learnedplayer.data.AyahWord
import com.quran.learnedplayer.data.ContentRepository
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.ui.theme.QuranFonts
import com.quran.learnedplayer.ui.theme.arabicStyle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What is drawn is in the font's coding; what a screen reader is given never is. */
@RunWith(RobolectricTestRunner::class)
class QuranTextTest {
    @get:Rule val compose = createComposeRule()

    private val word = "كَفَرُوا۟"
    private val inFont = word.replace('\u06DF', '\u0652')

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PlayerSettings.init(context)
        ContentRepository.init(context)
        QuranFonts.drawsMadinah = { true } // Robolectric shapes no text; MadinahFontTest asks a real phone
    }

    @After fun tearDown() { PlayerSettings.mushafStyle = PlayerSettings.DEFAULT_MUSHAF_STYLE }

    private fun layoutOf(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        return layouts.single()
    }

    @Test fun changing_the_style_draws_the_words_again_and_a_screen_reader_keeps_our_text() {
        PlayerSettings.mushafStyle = QuranFonts.SCHEHERAZADE
        compose.setContent { QuranText(word, 26f) }
        assertEquals(word, layoutOf(word).layoutInput.text.text)
        PlayerSettings.mushafStyle = QuranFonts.MADINAH
        compose.waitForIdle()
        val layout = layoutOf(word)
        assertEquals(inFont, layout.layoutInput.text.text)
        assertEquals(QuranFonts.face(QuranFonts.MADINAH).family, layout.layoutInput.style.fontFamily)
        compose.onAllNodesWithText(inFont).assertCountEquals(0)
        PlayerSettings.mushafStyle = QuranFonts.AMIRI
        compose.waitForIdle()
        assertEquals(word, layoutOf(word).layoutInput.text.text)
    }

    @Test fun a_whole_ayah_is_drawn_the_same_way_and_other_arabic_never_in_that_font() {
        PlayerSettings.mushafStyle = QuranFonts.MADINAH
        val hadith = "تَعَاهَدُوا هَذَا الْقُرْآنَ"
        compose.setContent {
            Column {
                AyahArabicText(listOf(AyahWord(word, isEnd = false, translation = null), AyahWord("٦", isEnd = true, translation = null)), fontSize = 26f)
                androidx.compose.material3.Text(hadith, style = arabicStyle(22f))
            }
        }
        assertEquals("$inFont  ٦", layoutOf("$word  ٦").layoutInput.text.text)
        assertEquals(QuranFonts.face(QuranFonts.SCHEHERAZADE).family, layoutOf(hadith).layoutInput.style.fontFamily)
    }
}
