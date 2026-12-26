package com.quran.learnedplayer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.quran.learnedplayer.data.Juz
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.data.PlaylistStore
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.service.PlayerStateHolder
import com.quran.learnedplayer.ui.TAG_FULLSCREEN_WHOLE_AYAH
import com.quran.learnedplayer.ui.home.TAG_INTRO_DIALOG
import com.quran.learnedplayer.ui.home.TAG_INTRO_NEXT
import com.quran.learnedplayer.ui.home.TAG_LEARNED_COUNT
import com.quran.learnedplayer.ui.home.TAG_MARK_MANY
import com.quran.learnedplayer.ui.home.TAG_MARK_MANY_SCREEN
import com.quran.learnedplayer.ui.home.TAG_MARK_WHOLE_QURAN_CONFIRM
import com.quran.learnedplayer.ui.home.TAG_REVISE
import com.quran.learnedplayer.ui.home.TAG_SEARCH_FIELD
import com.quran.learnedplayer.ui.home.TAG_SURAH_HINT
import com.quran.learnedplayer.ui.home.TAG_UNMARK_ALL
import com.quran.learnedplayer.ui.home.TAG_UNMARK_EXPORT
import com.quran.learnedplayer.ui.home.TAG_WHOLE_QURAN
import com.quran.learnedplayer.ui.home.TAG_WHOLE_QURAN_UNDO
import com.quran.learnedplayer.ui.home.TAG_MARK_BY_JUZ
import com.quran.learnedplayer.ui.home.juzTag
import com.quran.learnedplayer.ui.home.surahSelectAllTag
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The whole Qur'an, or a juz, marked in one go: in the welcome and on "Mark many ayahs at once". */
@RunWith(AndroidJUnit4::class)
class MarkManyTest : BaseAppTest() {
    private val learned get() = LearnedAyahsStore.learnedIds.value

    @Test
    fun the_welcome_marks_the_whole_quran_and_undo_puts_back_what_was_there() {
        LearnedAyahsStore.addAll(listOf(1, 2, 3))
        PlayerSettings.seenIntro = false
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_INTRO_DIALOG)
        repeat(5) {
            composeRule.onNodeWithTag(TAG_INTRO_NEXT).performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag(TAG_WHOLE_QURAN).performScrollTo().performClick()
        composeRule.waitForIdle()
        // Undo goes with the page, so a list already in use is asked about first.
        assertEquals(setOf(1, 2, 3), learned)
        composeRule.onNodeWithTag(TAG_MARK_WHOLE_QURAN_CONFIRM).performClick()
        composeRule.waitForIdle()
        assertEquals(6236, learned.size)
        composeRule.onNodeWithTag(TAG_WHOLE_QURAN_UNDO).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(setOf(1, 2, 3), learned)

        tap(TAG_MARK_BY_JUZ)
        composeRule.onNodeWithTag(juzTag(30)).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(setOf(1, 2, 3) + Juz.ids(30), learned)
        // The newest list is the one that plays, however quickly the taps came.
        composeRule.waitUntil(10_000) { PlaylistStore.latest?.tracks?.size == 567 }
    }

    private fun openMarkMany() {
        reachHome()
        composeRule.onNodeWithTag(TAG_MARK_MANY).performClick()
        awaitTag(TAG_MARK_MANY_SCREEN)
    }

    private fun tap(tag: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun a_list_in_use_is_asked_about_before_marking_everything_and_before_clearing_it() {
        openMarkMany()
        tap(TAG_MARK_BY_JUZ)
        tap(juzTag(1))
        assertEquals(Juz.ids(1).toSet(), learned)
        tap(TAG_WHOLE_QURAN)
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()
        assertEquals(148, learned.size)

        tap(TAG_WHOLE_QURAN)
        composeRule.onNodeWithTag(TAG_MARK_WHOLE_QURAN_CONFIRM).performClick()
        composeRule.waitForIdle()
        assertEquals(6236, learned.size)
        composeRule.onNodeWithTag(TAG_LEARNED_COUNT).assertTextContains("6236")
        composeRule.onNodeWithTag(TAG_WHOLE_QURAN_UNDO).assertIsDisplayed()

        // Undo goes with the page; after that everything can be unmarked, which asks.
        androidx.test.espresso.Espresso.pressBack()
        awaitTag(TAG_MARK_MANY)
        openMarkMany()
        tap(TAG_UNMARK_ALL)
        composeRule.onNodeWithTag(TAG_UNMARK_EXPORT).assertIsDisplayed()
        composeRule.onNodeWithTag(TAG_MARK_WHOLE_QURAN_CONFIRM).performClick()
        composeRule.waitForIdle()
        assertEquals(0, learned.size)
        // With nothing marked, one tap does it.
        tap(TAG_WHOLE_QURAN)
        assertEquals(6236, learned.size)
        tap(TAG_WHOLE_QURAN_UNDO)
        assertEquals(0, learned.size)
    }

    @Test
    fun a_second_tap_on_a_juz_unmarks_it() {
        openMarkMany()
        tap(TAG_MARK_BY_JUZ)
        tap(juzTag(1))
        tap(juzTag(1))
        assertEquals(emptySet<Int>(), learned)
    }

    /** What a beginner needs is there until something is marked, and a search has the page to itself. */
    @Test
    fun the_surah_list_explains_itself_only_while_nothing_is_marked() {
        reachHome()
        composeRule.onNodeWithTag(TAG_SURAH_HINT).assertIsDisplayed()
        composeRule.onNodeWithTag(TAG_REVISE).assertDoesNotExist()
        composeRule.onNodeWithTag(surahSelectAllTag(1)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_SURAH_HINT).assertDoesNotExist()
        composeRule.onNodeWithTag(TAG_LEARNED_COUNT).assertTextContains("ayahs marked learned, in 1 surah")
        composeRule.onNodeWithTag(TAG_SEARCH_FIELD).performTextInput("ikhlas")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_MARK_MANY).assertDoesNotExist()
        composeRule.onNodeWithTag(TAG_REVISE).performClick()
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
    }

    /** All 6236 in one queue: the player must open on it, not freeze or fall over. */
    @Test
    fun the_player_opens_with_every_ayah_marked() {
        LearnedAyahsStore.addAll((1..6236).toList())
        PlayerSettings.playbackMode = PlaybackMode.REVISE
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
        composeRule.waitUntil(20_000) { PlaylistStore.latest?.tracks?.size == 6236 }
    }

    /** The service keeps the queue it loaded: an ayah picked after marking more must still be that ayah. */
    @Test
    fun an_ayah_picked_after_the_list_grew_is_the_one_shown() {
        LearnedAyahsStore.addAll(Juz.ids(30).toList())
        PlayerSettings.playbackMode = PlaybackMode.REVISE
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
        lateinit var viewModel: PlayerViewModel
        composeRule.activityRule.scenario.onActivity { viewModel = ViewModelProvider(it)[PlayerViewModel::class.java] }
        composeRule.runOnUiThread { viewModel.refreshPlaylist() }
        composeRule.waitUntil(20_000) { PlayerStateHolder.isServiceReady() && viewModel.uiState.value.tracks.size == 564 }
        composeRule.runOnUiThread { viewModel.addLearned((1..6236).toList()) }
        composeRule.waitUntil(20_000) { PlaylistStore.latest?.tracks?.size == 6236 }
        composeRule.runOnUiThread { viewModel.selectTrack(PlaylistStore.latest!!.tracks[3]) }
        composeRule.waitUntil(20_000) { viewModel.uiState.value.let { it.tracks.size == 6236 && it.currentTrack?.globalId == 4 } }
    }

    /** With nothing marked the player can only do Full Surah; the first marks bring the learned list. */
    @Test
    fun the_first_marks_switch_to_the_learned_list_and_more_marks_reach_it() {
        lateinit var viewModel: PlayerViewModel
        composeRule.activityRule.scenario.onActivity { viewModel = ViewModelProvider(it)[PlayerViewModel::class.java] }
        composeRule.waitUntil(20_000) { PlaylistStore.latest != null && PlayerSettings.playbackMode == PlaybackMode.FULL_SURAH }
        composeRule.runOnUiThread { viewModel.addLearned(Juz.ids(30).toList()) }
        fun shows(count: Int) = viewModel.uiState.value.let { it.mode == PlaybackMode.REVISE && it.tracks.size == count }
        composeRule.waitUntil(20_000) { PlayerSettings.playbackMode == PlaybackMode.REVISE && shows(564) }
        // The service loads that list; the next juz must reach it as well.
        composeRule.runOnUiThread { viewModel.refreshPlaylist() }
        composeRule.waitUntil(20_000) { PlayerStateHolder.isServiceReady() }
        composeRule.runOnUiThread { viewModel.addLearned(Juz.ids(29).toList()) }
        composeRule.waitUntil(20_000) { shows(564 + 431) }
        // Full Surah chosen with ayahs marked is a choice: marking more keeps it.
        composeRule.runOnUiThread { viewModel.setMode(PlaybackMode.FULL_SURAH) }
        composeRule.runOnUiThread { viewModel.addLearned(Juz.ids(28).toList()) }
        composeRule.waitUntil(20_000) { PlaylistStore.latest?.tracks?.size == 564 + 431 + 137 }
        composeRule.waitForIdle()
        assertEquals(PlaybackMode.FULL_SURAH, PlayerSettings.playbackMode)
    }

    @Test
    fun settings_opens_the_guide_again_and_it_is_not_a_first_run() {
        composeRule.runOnUiThread { PlayerSettings.guideOpen.value = true }
        awaitTag(TAG_INTRO_DIALOG)
        assertEquals(true, PlayerSettings.seenIntro)
        composeRule.onNodeWithText("Skip").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_INTRO_DIALOG).assertDoesNotExist()
    }
}
