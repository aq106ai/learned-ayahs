package com.quran.learnedplayer

import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.service.PlayerStateHolder
import com.quran.learnedplayer.ui.TAG_FULLSCREEN_WHOLE_AYAH
import com.quran.learnedplayer.ui.StartTip
import com.quran.learnedplayer.ui.home.GuideChoice
import com.quran.learnedplayer.ui.home.GuidePage
import com.quran.learnedplayer.ui.home.TAG_ADD_BY_DESCRIPTION
import com.quran.learnedplayer.ui.home.TAG_CHOOSE_KNOWN
import com.quran.learnedplayer.ui.home.TAG_GUIDE
import com.quran.learnedplayer.ui.home.TAG_GUIDE_BACK
import com.quran.learnedplayer.ui.home.TAG_GUIDE_DEMO
import com.quran.learnedplayer.ui.home.TAG_GUIDE_LISTEN
import com.quran.learnedplayer.ui.home.TAG_GUIDE_MORE
import com.quran.learnedplayer.ui.home.TAG_GUIDE_NEXT
import com.quran.learnedplayer.ui.home.TAG_GUIDE_RECITE
import com.quran.learnedplayer.ui.home.TAG_GUIDE_SKIP
import com.quran.learnedplayer.ui.home.TAG_MARK_MYSELF
import com.quran.learnedplayer.ui.home.TAG_MARK_WHOLE_QURAN_CONFIRM
import com.quran.learnedplayer.ui.home.TAG_SURAH_LIST
import com.quran.learnedplayer.ui.home.guideChoiceTag
import com.quran.learnedplayer.ui.home.guidePageTag
import com.quran.learnedplayer.ui.home.surahRowTag
import com.quran.learnedplayer.ui.recite.TAG_RECITE_PANEL
import com.quran.learnedplayer.ui.settings.TAG_DESCRIPTION_APPLY
import com.quran.learnedplayer.ui.settings.TAG_DESCRIPTION_FIELD
import com.quran.learnedplayer.ui.startTipTag
import com.quran.learnedplayer.ui.surah.TAG_BACK_TO_MAIN
import com.quran.learnedplayer.ui.surah.ayahRowTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The welcome guide on a real first run, and where each way through it leads. Its pages are WelcomeGuidePagesTest's. */
@RunWith(AndroidJUnit4::class)
class WelcomeGuideTest : BaseAppTest() {
    private val learned get() = LearnedAyahsStore.learnedIds.value

    override fun beforeLaunch() {
        PlayerSettings.seenIntro = false
        PlayerSettings.seenStartTip = false
    }

    private fun viewModel(): PlayerViewModel {
        lateinit var viewModel: PlayerViewModel
        composeRule.activityRule.scenario.onActivity { viewModel = ViewModelProvider(it)[PlayerViewModel::class.java] }
        return viewModel
    }

    /** The player answers only on its own thread. */
    private fun listening(): Boolean = composeRule.runOnUiThread { PlayerStateHolder.isListening() }

    private fun tap(tag: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    /** The buttons at the edges, which do not scroll. */
    private fun press(tag: String) {
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    private fun at(page: GuidePage) = awaitTag(guidePageTag(page))

    private fun toStart(vararg choices: GuideChoice) {
        at(GuidePage.WHAT)
        press(TAG_GUIDE_NEXT)
        at(GuidePage.KNOW)
        choices.forEach { tap(guideChoiceTag(it)) }
        press(TAG_GUIDE_NEXT)
        at(GuidePage.START)
    }

    private fun toMore() {
        at(GuidePage.WHAT)
        press(TAG_GUIDE_NEXT)
        tap(TAG_GUIDE_MORE)
        at(GuidePage.MORE)
    }

    private fun assertGuideOver() {
        composeRule.waitUntil(10_000) { PlayerSettings.seenIntro }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_GUIDE).assertDoesNotExist()
    }

    /** The player has exactly this many learned ayahs to play, and the guide is over. */
    private fun assertRevising(count: Int) {
        assertGuideOver()
        val viewModel = viewModel()
        composeRule.waitUntil(20_000) { viewModel.uiState.value.let { it.mode == PlaybackMode.REVISE && it.tracks.size == count } }
        composeRule.onNodeWithTag(TAG_SURAH_LIST).assertDoesNotExist()
    }

    @Test
    fun listen_plays_what_was_chosen_and_back_does_not_lead_to_the_surah_list() {
        at(GuidePage.WHAT)
        composeRule.onNodeWithTag(TAG_GUIDE_DEMO).assertIsDisplayed()
        toStart(GuideChoice.JUZ_30)
        press(TAG_GUIDE_LISTEN)
        composeRule.waitUntil(20_000) { listening() }
        assertRevising(564)
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
        // The player is the first screen, as at the next start: Back leaves the app.
        Espresso.pressBackUnconditionally()
        composeRule.waitUntil(10_000) { composeRule.activityRule.scenario.state != Lifecycle.State.RESUMED }
        assertEquals(GuideChoice.JUZ_30.ids.toSet(), learned)
    }

    @Test
    fun recite_opens_recite_and_review_without_a_sound() {
        toStart(GuideChoice.LAST_10)
        press(TAG_GUIDE_RECITE)
        awaitTag(TAG_RECITE_PANEL)
        assertRevising(48)
        assertFalse(listening())
    }

    @Test
    fun skip_opens_the_surah_list_with_nothing_playing_and_nothing_marked() {
        at(GuidePage.WHAT)
        composeRule.onNodeWithTag(TAG_GUIDE_SKIP).assertTextEquals("Skip")
        press(TAG_GUIDE_SKIP)
        awaitTag(TAG_SURAH_LIST)
        assertGuideOver()
        composeRule.onNodeWithTag(TAG_SURAH_LIST).assertIsDisplayed()
        assertFalse(listening())
        assertEquals(emptySet<Int>(), learned)

        // The player's first tip still comes with the first surah that is on.
        press(surahRowTag(1))
        awaitTag(ayahRowTag(1))
        press(ayahRowTag(1))
        composeRule.waitUntil(20_000) { listening() }
        assertFalse(PlayerSettings.seenStartTip)
        press(TAG_BACK_TO_MAIN)
        awaitTag(startTipTag(StartTip.START))

        // From there the guide opens at the question, and what is playing waits.
        press(TAG_CHOOSE_KNOWN)
        at(GuidePage.KNOW)
        composeRule.waitUntil(10_000) { !listening() }
        composeRule.onNodeWithTag(TAG_GUIDE_BACK).assertDoesNotExist()
        tap(guideChoiceTag(GuideChoice.FATIHA))
        press(TAG_GUIDE_NEXT)
        press(TAG_GUIDE_LISTEN)
        assertRevising(7)
        composeRule.onNodeWithTag(startTipTag(StartTip.START)).assertDoesNotExist()
    }

    @Test
    fun the_systems_back_goes_one_step_back_and_a_guide_left_unfinished_is_there_the_next_time() {
        toStart(GuideChoice.FATIHA)
        Espresso.pressBack()
        at(GuidePage.KNOW)
        composeRule.onNodeWithTag(guideChoiceTag(GuideChoice.FATIHA)).assertIsOn()
        Espresso.pressBack()
        at(GuidePage.WHAT)
        Espresso.pressBackUnconditionally()
        composeRule.waitUntil(10_000) { composeRule.activityRule.scenario.state != Lifecycle.State.RESUMED }
        assertFalse(PlayerSettings.seenIntro)
    }

    @Test
    fun typed_ayahs_lead_to_the_last_step() {
        toMore()
        tap(TAG_ADD_BY_DESCRIPTION)
        awaitTag(TAG_DESCRIPTION_FIELD)
        composeRule.onNodeWithTag(TAG_GUIDE).assertDoesNotExist()
        composeRule.onNodeWithTag(TAG_DESCRIPTION_FIELD).performTextInput("112, 2:255")
        tap(TAG_DESCRIPTION_APPLY)
        at(GuidePage.START)
        assertEquals(5, learned.size)
        press(TAG_GUIDE_SKIP)
        assertRevising(5)
        assertFalse("Skip makes no sound over a choice", listening())
    }

    @Test
    fun leaving_the_typing_page_comes_back_to_the_guide_also_after_the_activity_is_made_again() {
        toMore()
        tap(TAG_ADD_BY_DESCRIPTION)
        awaitTag(TAG_DESCRIPTION_FIELD)
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_DESCRIPTION_FIELD)
        composeRule.onNodeWithTag(TAG_GUIDE).assertDoesNotExist()
        Espresso.pressBack()
        at(GuidePage.MORE)
        assertFalse(PlayerSettings.seenIntro)
    }

    /** The system's file picker cannot be driven here; what follows its choice can. */
    @Test
    fun an_imported_file_leads_to_the_last_step() {
        toMore()
        val viewModel = viewModel()
        val file = File(composeRule.activity.cacheDir, "guide-import.json")
        file.writeText("""{"format": "learned-ayahs", "version": 1, "ayahs": ["112", "2:255"]}""")
        try {
            composeRule.runOnUiThread { viewModel.importExportedFile(Uri.fromFile(file)) }
            at(GuidePage.START)
            assertEquals(5, learned.size)
        } finally {
            file.delete()
        }
    }

    @Test
    fun marking_by_oneself_leads_to_the_surah_list() {
        toMore()
        tap(TAG_MARK_MYSELF)
        awaitTag(TAG_SURAH_LIST)
        assertGuideOver()
        composeRule.onNodeWithTag(TAG_CHOOSE_KNOWN).assertIsDisplayed()
    }

    /** Choosing a language makes the activity again: the guide keeps its page and what was marked before it. */
    @Test
    fun the_guide_keeps_its_page_when_the_activity_is_made_again() {
        toStart(GuideChoice.FATIHA)
        composeRule.activityRule.scenario.recreate()
        at(GuidePage.START)
        press(TAG_GUIDE_BACK)
        at(GuidePage.KNOW)
        tap(guideChoiceTag(GuideChoice.FATIHA))
        assertEquals("marked in the guide, so a tap takes it away", emptySet<Int>(), learned)
    }

    @Test
    fun opened_again_it_closes_where_it_was_and_asks_before_marking_everything() {
        val had = setOf(1, 2, 3)
        LearnedAyahsStore.addAll(had)
        composeRule.runOnUiThread { PlayerSettings.seenIntro = true }
        awaitTag(TAG_SURAH_LIST)

        composeRule.runOnUiThread { PlayerSettings.guideOpen.value = true }
        toStart()
        composeRule.onNodeWithTag(TAG_GUIDE_SKIP).assertTextEquals("Close")
        press(TAG_GUIDE_SKIP)
        composeRule.onNodeWithTag(TAG_GUIDE).assertDoesNotExist()
        composeRule.onNodeWithTag(TAG_SURAH_LIST).assertIsDisplayed()

        // It starts at its first page again.
        composeRule.runOnUiThread { PlayerSettings.guideOpen.value = true }
        at(GuidePage.WHAT)
        press(TAG_GUIDE_NEXT)
        tap(guideChoiceTag(GuideChoice.WHOLE))
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()
        assertEquals(had, learned)
        tap(guideChoiceTag(GuideChoice.WHOLE))
        press(TAG_MARK_WHOLE_QURAN_CONFIRM)
        assertEquals(6236, learned.size)
        tap(guideChoiceTag(GuideChoice.WHOLE))
        assertEquals("what was there before stays", had, learned)
        Espresso.pressBack()
        at(GuidePage.WHAT)
        Espresso.pressBack()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_GUIDE).assertDoesNotExist()
        assertTrue(PlayerSettings.seenIntro)
    }
}
