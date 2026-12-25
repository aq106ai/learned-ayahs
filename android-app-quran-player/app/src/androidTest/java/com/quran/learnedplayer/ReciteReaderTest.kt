package com.quran.learnedplayer

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.AyahTrack
import com.quran.learnedplayer.data.AyahWord
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.recite.RecitePhase
import com.quran.learnedplayer.recite.ReciteUi
import com.quran.learnedplayer.ui.common.WordByWordFlow
import com.quran.learnedplayer.ui.recite.ReciteReader
import com.quran.learnedplayer.ui.recite.TAG_RECITE_READER
import com.quran.learnedplayer.ui.recite.reciteWordTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Parts of the readers on their own, where the real text layout matters (the JVM tests have none). */
class ReciteReaderTest {
    @get:Rule val compose = createComposeRule()

    @Before fun setUp() = PlayerSettings.init(InstrumentationRegistry.getInstrumentation().targetContext)

    private val track = AyahTrack(
        index = 0, globalId = AyahMapping.surahAyahToGlobal(2, 282), surah = 2, ayah = 282,
        filename = AyahMapping.ayahFilename(2, 282), remoteUrl = AyahMapping.remoteUrl(2, 282),
    )
    private fun showing(focus: Int) =
        ReciteUi(RecitePhase.RESULTS, track, List(128) { "وَٱسۡتَشۡهِدُواْ" }, "", focus = focus)

    /** Sideways or with large text there is room for little more than a line. */
    @Test fun the_whole_word_is_in_sight_however_little_room_there_is() {
        var ui by mutableStateOf(showing(0))
        var height by mutableStateOf(90.dp)
        var font by mutableStateOf(1f)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) {
                ReciteReader(ui, {}, {}, Modifier.width(400.dp).height(height))
            }
        }
        for ((room, scale) in listOf(90.dp to 1f, 120.dp to 1f, 150.dp to 1.5f, 300.dp to 1f)) {
            height = room
            font = scale
            for (i in listOf(0, 60, 61, 90, 127, 45, 3)) {
                ui = showing(i)
                compose.waitForIdle()
                val reader = compose.onNodeWithTag(TAG_RECITE_READER).fetchSemanticsNode()
                val word = compose.onNodeWithTag(reciteWordTag(i)).fetchSemanticsNode()
                // positionInRoot and size, not boundsInRoot: those are cut to what is in sight.
                val top = word.positionInRoot.y - reader.positionInRoot.y
                assertTrue("word taller than the room: a bad test", word.size.height < reader.size.height)
                assertTrue("word $i, $room at $scale: $top", top >= 0 && top + word.size.height <= reader.size.height)
            }
        }
    }

    /** In the ayah's own direction "(is) Allah" would be shown as "Allah (is)". */
    @Test fun each_meaning_runs_in_its_own_languages_direction() {
        val meanings = listOf("(is) Allah" to ResolvedTextDirection.Ltr, "(ہے) اللہ" to ResolvedTextDirection.Rtl)
        compose.setContent { WordByWordFlow(meanings.map { AyahWord(text = "ٱللَّهُ", translation = it.first, isEnd = false) }, fontSize = 34f) }
        for ((text, direction) in meanings) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
            assertEquals(text, direction, layouts.single().getParagraphDirection(0))
        }
    }
}
