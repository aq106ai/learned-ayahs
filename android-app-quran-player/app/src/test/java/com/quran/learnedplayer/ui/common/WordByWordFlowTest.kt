package com.quran.learnedplayer.ui.common

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextDirection
import androidx.test.core.app.ApplicationProvider
import com.quran.learnedplayer.data.AyahWord
import com.quran.learnedplayer.player.PlayerSettings
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WordByWordFlowTest {
    @get:Rule val compose = createComposeRule()

    @Before fun setUp() = PlayerSettings.init(ApplicationProvider.getApplicationContext<Context>())

    /** In the ayah's own direction "(is) Allah" would be shown as "Allah (is)". */
    @Test fun each_meaning_runs_in_its_own_languages_direction() {
        val meanings = listOf("(is) Allah", "(ہے) اللہ")
        compose.setContent { WordByWordFlow(meanings.map { AyahWord(text = "ٱللَّهُ", translation = it, isEnd = false) }, fontSize = 34f) }
        for (text in meanings) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
            // What it comes to is ReciteReaderTest's, on a device: there is no real text layout here.
            assertEquals(text, TextDirection.Content, layouts.single().layoutInput.style.textDirection)
        }
    }
}
