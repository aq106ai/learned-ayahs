package com.quran.learnedplayer.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.quran.learnedplayer.data.Juz
import com.quran.learnedplayer.ui.common.SourcesAndDisclaimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The welcome guide's last page and where the guide leads. The dialog round it cannot be shown here
 * (Robolectric never settles with one open); WelcomeGuideTest walks it on a device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h640dp")
class MarkingPageTest {
    @get:Rule val compose = createComposeRule()

    private val learned = mutableStateOf(emptySet<Int>())
    private val asked = mutableListOf<String>()

    private fun show() = compose.setContent {
        val scroll = rememberScrollState()
        Column(Modifier.verticalScroll(scroll)) {
            MarkingPage(
                learned = learned.value,
                onMark = { learned.value += it },
                onUnmark = { learned.value -= it.toSet() },
                onExport = { asked += "export" },
                onType = { asked += "type" },
                onImport = { asked += "import" },
                scroll = scroll,
                onMyself = { asked += "myself" },
            )
        }
    }

    private fun tap(tag: String) {
        compose.onNodeWithTag(tag).performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test
    fun a_hafiz_marks_everything_in_one_tap_and_undo_takes_it_back() {
        show()
        compose.onNodeWithTag(TAG_WHOLE_QURAN).assertTextContains("I'm a hafiz")
        tap(TAG_WHOLE_QURAN)
        assertEquals(6236, learned.value.size)
        tap(TAG_WHOLE_QURAN_UNDO)
        assertEquals(emptySet<Int>(), learned.value)
        // The juz are out of the way until they are asked for, and again after.
        compose.onNodeWithTag(juzTag(30)).assertDoesNotExist()
        tap(TAG_MARK_BY_JUZ)
        // All of them come into sight by themselves, and their heading stays.
        compose.onNodeWithTag(juzTag(30)).assertIsDisplayed()
        compose.onNodeWithTag(TAG_MARK_BY_JUZ).assertIsDisplayed()
        tap(juzTag(30))
        assertEquals(Juz.ids(30).toSet(), learned.value)
        tap(TAG_MARK_BY_JUZ)
        compose.onNodeWithTag(juzTag(30)).assertDoesNotExist()
        assertEquals(Juz.ids(30).toSet(), learned.value)
    }

    @Test
    fun every_other_way_of_marking_is_on_the_page() {
        show()
        tap(TAG_MARK_MYSELF)
        tap(TAG_ADD_BY_DESCRIPTION)
        tap(TAG_IMPORT)
        assertEquals(listOf("myself", "type", "import"), asked)
        assertEquals(emptySet<Int>(), learned.value)
    }

    @Test
    fun the_guide_leads_to_the_player_only_when_there_is_something_new_to_revise() {
        val some = setOf(1, 2, 3)
        assertEquals(GuideEnd.SURAHS, guideEnd(firstRun = true, had = emptySet(), learned = emptySet()))
        assertEquals(GuideEnd.PLAYER, guideEnd(firstRun = true, had = emptySet(), learned = some))
        assertEquals(GuideEnd.PLAYER, guideEnd(firstRun = true, had = some, learned = some))
        // Opened again from Settings.
        assertEquals(GuideEnd.STAY, guideEnd(firstRun = false, had = emptySet(), learned = emptySet()))
        assertEquals(GuideEnd.STAY, guideEnd(firstRun = false, had = some, learned = some))
        assertEquals(GuideEnd.STAY, guideEnd(firstRun = false, had = some, learned = setOf(1)))
        assertEquals(GuideEnd.PLAYER, guideEnd(firstRun = false, had = some, learned = some + 4))
    }

    @Test
    fun the_sources_credit_what_listens_in_recite_and_review() {
        val from = SourcesAndDisclaimer.sources.map { it.from }
        assertTrue(from.any { "github.com/yazinsai/tilawa" in it })
        assertTrue(from.any { "github.com/microsoft/onnxruntime" in it })
    }
}
