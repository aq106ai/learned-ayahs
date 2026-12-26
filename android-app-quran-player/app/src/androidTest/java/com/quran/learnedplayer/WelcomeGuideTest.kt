package com.quran.learnedplayer

import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.quran.learnedplayer.data.Juz
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.ui.TAG_FULLSCREEN_WHOLE_AYAH
import com.quran.learnedplayer.ui.home.TAG_ADD_BY_DESCRIPTION
import com.quran.learnedplayer.ui.home.TAG_INTRO_DIALOG
import com.quran.learnedplayer.ui.home.TAG_INTRO_DISMISS
import com.quran.learnedplayer.ui.home.TAG_INTRO_NEXT
import com.quran.learnedplayer.ui.home.TAG_MARK_MYSELF
import com.quran.learnedplayer.ui.home.TAG_SURAH_LIST
import com.quran.learnedplayer.ui.home.TAG_WHOLE_QURAN
import com.quran.learnedplayer.ui.home.TAG_WHOLE_QURAN_UNDO
import com.quran.learnedplayer.ui.home.TAG_MARK_BY_JUZ
import com.quran.learnedplayer.ui.home.juzTag
import com.quran.learnedplayer.ui.settings.TAG_DESCRIPTION_APPLY
import com.quran.learnedplayer.ui.settings.TAG_DESCRIPTION_FIELD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Where the welcome guide leads on a real first run, by every way of marking in it. */
@RunWith(AndroidJUnit4::class)
class WelcomeGuideTest : BaseAppTest() {
    private val learned get() = LearnedAyahsStore.learnedIds.value

    override fun beforeLaunch() {
        PlayerSettings.seenIntro = false
    }

    private fun viewModel(): PlayerViewModel {
        lateinit var viewModel: PlayerViewModel
        composeRule.activityRule.scenario.onActivity { viewModel = ViewModelProvider(it)[PlayerViewModel::class.java] }
        return viewModel
    }

    private fun tap(tag: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun toMarking() {
        awaitTag(TAG_INTRO_DIALOG)
        repeat(5) {
            composeRule.onNodeWithTag(TAG_INTRO_NEXT).performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("Mark what you know").assertIsDisplayed()
    }

    private fun finish() {
        composeRule.onNodeWithTag(TAG_INTRO_DISMISS).performClick()
        composeRule.waitForIdle()
    }

    /** The player is on screen with exactly this many learned ayahs to play, and the guide is over. */
    private fun assertRevising(count: Int) {
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
        composeRule.onNodeWithTag(TAG_INTRO_DIALOG).assertDoesNotExist()
        composeRule.onNodeWithTag(TAG_SURAH_LIST).assertDoesNotExist()
        assertTrue(PlayerSettings.seenIntro)
        val viewModel = viewModel()
        composeRule.waitUntil(20_000) { viewModel.uiState.value.let { it.mode == PlaybackMode.REVISE && it.tracks.size == count } }
    }

    @Test
    fun a_hafiz_goes_straight_to_the_player_with_the_whole_quran() {
        toMarking()
        tap(TAG_WHOLE_QURAN)
        assertEquals(6236, learned.size)
        // Undo takes the player away again as well.
        tap(TAG_WHOLE_QURAN_UNDO)
        assertEquals(0, learned.size)
        composeRule.onNodeWithText("Begin").assertIsDisplayed()
        tap(TAG_WHOLE_QURAN)
        composeRule.onNodeWithText("Start revising").assertIsDisplayed()
        finish()
        assertRevising(6236)
    }

    @Test
    fun a_marked_juz_leads_to_the_player_and_back_does_not_lead_to_the_surah_list() {
        toMarking()
        tap(TAG_MARK_BY_JUZ)
        tap(juzTag(30))
        finish()
        assertRevising(564)
        // The player is the first screen, as at the next start: Back leaves the app.
        Espresso.pressBackUnconditionally()
        composeRule.waitUntil(10_000) { composeRule.activityRule.scenario.state != Lifecycle.State.RESUMED }
        assertEquals(Juz.ids(30).toSet(), learned)
    }

    @Test
    fun typed_ayahs_lead_to_the_player() {
        toMarking()
        tap(TAG_ADD_BY_DESCRIPTION)
        awaitTag(TAG_DESCRIPTION_FIELD)
        composeRule.onNodeWithTag(TAG_INTRO_DIALOG).assertDoesNotExist()
        composeRule.onNodeWithTag(TAG_DESCRIPTION_FIELD).performTextInput("112, 2:255")
        tap(TAG_DESCRIPTION_APPLY)
        assertRevising(5)
    }

    @Test
    fun leaving_the_typing_page_comes_back_to_the_guide_also_after_the_activity_is_made_again() {
        toMarking()
        tap(TAG_ADD_BY_DESCRIPTION)
        awaitTag(TAG_DESCRIPTION_FIELD)
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_DESCRIPTION_FIELD)
        composeRule.onNodeWithTag(TAG_INTRO_DIALOG).assertDoesNotExist()
        Espresso.pressBack()
        awaitTag(TAG_INTRO_DIALOG)
        composeRule.onNodeWithText("Mark what you know").assertIsDisplayed()
        composeRule.onNodeWithText("Begin").assertIsDisplayed()
        assertEquals(false, PlayerSettings.seenIntro)
    }

    /** The system's file picker cannot be driven here; what follows its choice can. */
    @Test
    fun an_imported_file_leads_to_the_player() {
        toMarking()
        val viewModel = viewModel()
        val file = File(composeRule.activity.cacheDir, "guide-import.json")
        file.writeText("""{"format": "learned-ayahs", "version": 1, "ayahs": ["112", "2:255"]}""")
        try {
            composeRule.runOnUiThread { viewModel.importExportedFile(Uri.fromFile(file)) }
            assertRevising(5)
        } finally {
            file.delete()
        }
    }

    @Test
    fun marking_by_oneself_leads_to_the_surah_list() {
        toMarking()
        tap(TAG_MARK_MYSELF)
        awaitTag(TAG_SURAH_LIST)
        composeRule.onNodeWithTag(TAG_INTRO_DIALOG).assertDoesNotExist()
        assertTrue(PlayerSettings.seenIntro)
    }

    @Test
    fun finishing_or_skipping_with_nothing_marked_leads_to_the_surah_list() {
        toMarking()
        finish()
        awaitTag(TAG_SURAH_LIST)
        composeRule.onNodeWithTag(TAG_INTRO_DIALOG).assertDoesNotExist()

        composeRule.runOnUiThread { PlayerSettings.seenIntro = false }
        awaitTag(TAG_INTRO_DIALOG)
        composeRule.onNodeWithText("Skip").performClick()
        awaitTag(TAG_SURAH_LIST)
        composeRule.onNodeWithTag(TAG_INTRO_DIALOG).assertDoesNotExist()
    }

    /** Choosing a language makes the activity again: the guide keeps its page and what was marked before it. */
    @Test
    fun the_guide_keeps_its_page_when_the_activity_is_made_again() {
        awaitTag(TAG_INTRO_DIALOG)
        composeRule.onNodeWithTag(TAG_INTRO_NEXT).performClick()
        composeRule.waitForIdle()
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_INTRO_DIALOG)
        composeRule.onNodeWithText("Make it yours").assertIsDisplayed()
    }

    @Test
    fun opened_again_from_settings_it_goes_to_the_player_only_if_something_was_marked_in_it() {
        LearnedAyahsStore.addAll(listOf(1, 2, 3))
        composeRule.runOnUiThread { PlayerSettings.seenIntro = true }
        awaitTag(TAG_SURAH_LIST)

        // Read again, nothing marked: it closes, and leaves the reader where they were.
        composeRule.runOnUiThread { PlayerSettings.guideOpen.value = true }
        toMarking()
        composeRule.onNodeWithText("Close").assertIsDisplayed()
        finish()
        composeRule.onNodeWithTag(TAG_INTRO_DIALOG).assertDoesNotExist()
        composeRule.onNodeWithTag(TAG_SURAH_LIST).assertIsDisplayed()

        // It starts at its first page again.
        composeRule.runOnUiThread { PlayerSettings.guideOpen.value = true }
        toMarking()
        tap(TAG_MARK_BY_JUZ)
        tap(juzTag(30))
        finish()
        assertRevising(567)
    }
}
