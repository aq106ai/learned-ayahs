package com.quran.learnedplayer.ui.home

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.quran.learnedplayer.data.Juz
import com.quran.learnedplayer.ui.common.SourcesAndDisclaimer
import com.quran.learnedplayer.ui.settings.uiLanguageTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The welcome guide's pages on a small phone. Where they lead in the app is WelcomeGuideTest's, on a device. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h640dp")
class WelcomeGuidePagesTest {
    @get:Rule val compose = createComposeRule()

    private val learned = mutableStateOf(emptySet<Int>())
    private val page = mutableStateOf(GuidePage.WHAT)
    private val asked = mutableListOf<String>()
    private lateinit var system: OnBackPressedDispatcher

    private fun show(at: GuidePage = GuidePage.WHAT, from: GuidePage = GuidePage.WHAT, firstRun: Boolean = true, had: Set<Int> = emptySet()) {
        page.value = at
        learned.value = had
        compose.setContent {
            system = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            WelcomeGuide(
                page = page.value,
                onPage = { page.value = it },
                from = from,
                firstRun = firstRun,
                learned = learned.value,
                had = had,
                onMark = { learned.value += it },
                onUnmark = { learned.value -= it.toSet() },
                onType = { asked += "type" },
                onImport = { asked += "import" },
                onEnd = { asked += it.name },
            )
        }
    }

    private fun tap(tag: String, scroll: Boolean = true) {
        val node = compose.onNodeWithTag(tag)
        if (scroll) node.performScrollTo()
        node.performClick()
        compose.waitForIdle()
    }
    private fun next() = tap(TAG_GUIDE_NEXT, scroll = false)
    private fun back() {
        compose.runOnUiThread { system.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun three_steps_lead_to_listening_or_reciting() {
        show()
        compose.onNodeWithText("Mark what you've memorised, and this app will help you revise it.").assertIsDisplayed()
        // The languages come first, each in its own script; "Phone's language" would need reading.
        compose.onNodeWithText("اردو").assertIsDisplayed()
        compose.onNodeWithTag(uiLanguageTag("")).assertDoesNotExist()
        compose.onNodeWithTag(TAG_GUIDE_BACK).assertDoesNotExist()
        next()
        // Nothing is chosen for anyone, and there is no way on without a choice.
        compose.onNodeWithTag(TAG_GUIDE_NEXT).assertIsNotEnabled()
        compose.onNodeWithTag(guideChoiceTag(GuideChoice.FATIHA)).assertIsOff()
        tap(guideChoiceTag(GuideChoice.FATIHA))
        compose.onNodeWithTag(guideChoiceTag(GuideChoice.FATIHA)).assertIsOn()
        compose.onNodeWithTag(TAG_GUIDE_COUNT).assertTextEquals("7 ayahs marked")
        compose.onNodeWithTag(TAG_GUIDE_NEXT).assertIsEnabled()
        next()
        assertEquals(GuidePage.START, page.value)
        compose.onNodeWithTag(TAG_GUIDE_NEXT).assertDoesNotExist()
        // The microphone and the download are named before they are asked for.
        compose.onNodeWithText("microphone and needs a one-time download of up to 25 MB", substring = true).performScrollTo().assertIsDisplayed()
        tap(TAG_GUIDE_LISTEN)
        tap(TAG_GUIDE_RECITE)
        assertEquals(listOf("LISTEN", "RECITE"), asked)
    }

    @Test
    fun choices_add_up_and_a_second_tap_takes_one_back() {
        show(at = GuidePage.KNOW)
        tap(guideChoiceTag(GuideChoice.LAST_10))
        tap(guideChoiceTag(GuideChoice.JUZ_30))
        assertEquals(564, learned.value.size)
        tap(guideChoiceTag(GuideChoice.JUZ_30))
        assertEquals(GuideChoice.LAST_10.ids.toSet(), learned.value)
        // With nothing from before the guide, one tap marks everything, and another takes it back.
        tap(guideChoiceTag(GuideChoice.WHOLE))
        assertEquals(6236, learned.value.size)
        tap(guideChoiceTag(GuideChoice.WHOLE))
        assertEquals(GuideChoice.LAST_10.ids.toSet(), learned.value)
    }

    @Test
    fun back_goes_one_step_back_by_the_button_and_by_the_system() {
        show(at = GuidePage.START)
        tap(TAG_GUIDE_BACK, scroll = false)
        assertEquals(GuidePage.KNOW, page.value)
        tap(TAG_GUIDE_MORE)
        assertEquals(GuidePage.MORE, page.value)
        back()
        assertEquals(GuidePage.KNOW, page.value)
        back()
        assertEquals(GuidePage.WHAT, page.value)
        // From the first page of a first run it is the system's: the app is left, and nothing counts as seen.
        assertFalse(system.hasEnabledCallbacks())
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun opened_at_the_question_it_has_no_back_and_closes_where_it_was() {
        show(at = GuidePage.KNOW, from = GuidePage.KNOW, firstRun = false)
        compose.onNodeWithTag(TAG_GUIDE_BACK).assertDoesNotExist()
        compose.onNodeWithTag(TAG_GUIDE_SKIP).assertTextEquals("Close")
        tap(TAG_GUIDE_SKIP, scroll = false)
        back()
        assertEquals(listOf("STAY", "STAY"), asked)
    }

    @Test
    fun skip_leads_to_the_surah_list_and_after_a_choice_to_the_player() {
        show()
        compose.onNodeWithTag(TAG_GUIDE_SKIP).assertTextEquals("Skip")
        tap(TAG_GUIDE_SKIP, scroll = false)
        next()
        tap(guideChoiceTag(GuideChoice.FATIHA))
        tap(TAG_GUIDE_SKIP, scroll = false)
        assertEquals(listOf("SURAHS", "PLAYER"), asked)
    }

    @Test
    fun every_other_way_of_marking_is_behind_something_else() {
        show(at = GuidePage.MORE)
        compose.onNodeWithTag(TAG_WHOLE_QURAN).assertDoesNotExist() // a choice of its own already
        tap(TAG_MARK_MYSELF)
        tap(TAG_ADD_BY_DESCRIPTION)
        tap(TAG_IMPORT)
        assertEquals(listOf("SURAHS", "type", "import"), asked)
        // The juz are out of the way until they are asked for, and again after.
        compose.onNodeWithTag(juzTag(30)).assertDoesNotExist()
        tap(TAG_MARK_BY_JUZ)
        compose.onNodeWithTag(TAG_MARK_BY_JUZ).assertIsDisplayed()
        tap(juzTag(30))
        assertEquals(Juz.ids(30).toSet(), learned.value)
        tap(TAG_MARK_BY_JUZ)
        compose.onNodeWithTag(juzTag(30)).assertDoesNotExist()
        next()
        assertEquals(GuidePage.START, page.value)
    }

    @Test
    @Config(qualifiers = "w640dp-h320dp-land")
    fun held_sideways_the_buttons_scroll_with_the_page() {
        show()
        compose.onNodeWithTag(TAG_GUIDE_NEXT).performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        tap(guideChoiceTag(GuideChoice.FATIHA))
        compose.onNodeWithTag(TAG_GUIDE_NEXT).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(TAG_GUIDE_RECITE).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(TAG_GUIDE_BACK).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun the_sources_credit_what_listens_in_recite_and_review() {
        val from = SourcesAndDisclaimer.sources.map { it.from }
        assertTrue(from.any { "github.com/yazinsai/tilawa" in it })
        assertTrue(from.any { "github.com/microsoft/onnxruntime" in it })
    }
}
